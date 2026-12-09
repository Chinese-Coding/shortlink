#!/usr/bin/env python3
"""
给本地开发环境造演示数据：普通用户、分组、短链接、访问记录。

所有数据都通过后端 HTTP 接口生成，不直接写数据库，所以分片、缓存、
布隆过滤器和统计消费链路都和真实使用时一致。

用法（后端需要已在运行）：
    python3 scripts/seed-demo-data.py                 # 默认 http://127.0.0.1:8068
    python3 scripts/seed-demo-data.py --base-url http://127.0.0.1:8069

演示账号用户名都以 demo_ 开头，密码统一为 --password（默认 Demo@123456）。
脚本可以重复执行：已存在的用户会直接登录，不会重复注册。
注意：短链接有效期最长 3 天，过期后需要重新执行。
"""
import argparse
import json
import random
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timedelta

ADMIN = "/api/short-link/admin/v1"

USERS = [
    ("demo_alice", "爱丽丝", "13800000001", "alice@example.com"),
    ("demo_bob", "鲍勃", "13800000002", "bob@example.com"),
    ("demo_carol", "卡罗尔", "13800000003", "carol@example.com"),
    ("demo_dave", "戴夫", "13800000004", "dave@example.com"),
    ("demo_erin", "艾琳", "13800000005", "erin@example.com"),
]

# 跳转地址必须在后端配置的域名白名单里（application.yaml 的 goto-domain.white-list）
GROUPS = {
    "技术文章": [
        ("https://github.com/spring-projects/spring-boot", "Spring Boot 源码"),
        ("https://juejin.cn/frontend", "掘金前端专栏"),
        ("https://www.cnblogs.com/", "博客园首页"),
        ("https://blog.csdn.net/", "CSDN 博客"),
        ("https://www.jianshu.com/", "简书"),
    ],
    "活动推广": [
        ("https://www.bilibili.com/", "B 站活动页"),
        ("https://weibo.com/", "微博话题"),
        ("https://www.toutiao.com/", "头条推广"),
        ("https://www.douban.com/", "豆瓣小组"),
    ],
    "社区讨论": [
        ("https://www.zhihu.com/hot", "知乎热榜"),
        ("https://www.zhihu.com/question/19550225", "知乎问答"),
        ("https://github.com/trending", "GitHub Trending"),
    ],
}

USER_AGENTS = [
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36",
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_5) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15",
    "Mozilla/5.0 (X11; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0",
    "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1",
    "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36",
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36 Edg/131.0",
]

# 国内各地公网 IP 段，用来让地区统计有分布
IP_PREFIXES = ["114.114", "202.96", "61.135", "218.30", "123.125", "221.130", "58.60", "117.136", "183.60", "112.80"]


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


opener = urllib.request.build_opener()
no_redirect_opener = urllib.request.build_opener(NoRedirect)


# 后端的用户级流控（short-link.flow-limit）限制每个用户 5 秒内最多 5 次写请求，
# 被限流时返回 A000300，等窗口过去再重试即可
FLOW_LIMIT_CODE = "A000300"


def call(base, method, path, body=None, token=None):
    for _ in range(10):
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(base + path, data=data, method=method)
        req.add_header("Content-Type", "application/json")
        if token:
            req.add_header("Authorization", f"Bearer {token}")
        try:
            with opener.open(req, timeout=10) as resp:
                payload = json.loads(resp.read() or b"null")
        except urllib.error.HTTPError as e:
            payload = json.loads(e.read() or b"null")
        if payload and payload.get("code") == FLOW_LIMIT_CODE:
            time.sleep(1.5)
            continue
        if not payload or payload.get("code") != "0":
            raise RuntimeError(f"{method} {path} 失败: {payload}")
        return payload.get("data")
    raise RuntimeError(f"{method} {path} 一直被限流")


def ensure_user(base, username, real_name, phone, mail, password):
    """注册（已存在则跳过）并登录，返回会话 token"""
    exists = call(base, "GET", f"{ADMIN}/user/exists?username={urllib.parse.quote(username)}")
    if not exists:
        call(base, "POST", f"{ADMIN}/user", {
            "username": username, "password": password,
            "realName": real_name, "phone": phone, "mail": mail,
        })
        print(f"  注册 {username}")
    return call(base, "POST", f"{ADMIN}/user/login", {"username": username, "password": password})["token"]


def ensure_groups(base, token, names):
    """创建缺少的分组，返回 {分组名: gid}"""
    existing = {g["name"]: g["gid"] for g in call(base, "GET", f"{ADMIN}/group", token=token)}
    for name in names:
        if name not in existing:
            call(base, "POST", f"{ADMIN}/group", {"name": name}, token=token)
    return {g["name"]: g["gid"] for g in call(base, "GET", f"{ADMIN}/group", token=token)}


def create_links(base, token, gid, links, rng):
    valid = (datetime.now() + timedelta(days=3) - timedelta(minutes=5)).strftime("%Y-%m-%d %H:%M:%S")
    created = []
    for origin, describe in rng.sample(links, k=rng.randint(2, len(links))):
        vo = call(base, "POST", f"{ADMIN}/create", {
            "originUrl": origin, "gid": gid, "describe": describe,
            "createdType": 1, "validDateType": 1, "validDate": valid,
        }, token=token)
        created.append(vo["fullShortUrl"])
    return created


def visit(base, full_short_url, rng, visitor_id):
    """模拟一次浏览器访问。Host 头要和短链接域名一致，否则后端找不到短链接"""
    parsed = urllib.parse.urlparse(full_short_url if "://" in full_short_url else "http://" + full_short_url)
    req = urllib.request.Request(base + parsed.path, method="GET")
    req.add_header("Host", parsed.netloc)
    req.add_header("User-Agent", rng.choice(USER_AGENTS))
    req.add_header("X-Forwarded-For", f"{rng.choice(IP_PREFIXES)}.{rng.randint(1, 254)}.{rng.randint(1, 254)}")
    req.add_header("Cookie", f"visitorId={visitor_id}")
    try:
        no_redirect_opener.open(req, timeout=10)
    except urllib.error.HTTPError as e:
        if e.code != 302:
            raise RuntimeError(f"访问 {full_short_url} 返回 {e.code}")


def main():
    parser = argparse.ArgumentParser(description="生成本地演示数据")
    parser.add_argument("--base-url", default="http://127.0.0.1:8068")
    parser.add_argument("--password", default="Demo@123456")
    parser.add_argument("--visits", type=int, default=400, help="总访问次数")
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()
    base = args.base_url.rstrip("/")
    rng = random.Random(args.seed)

    all_links = []
    print("创建用户、分组和短链接：")
    for username, real_name, phone, mail in USERS:
        token = ensure_user(base, username, real_name, phone, mail, args.password)
        group_names = rng.sample(list(GROUPS), k=rng.randint(1, len(GROUPS)))
        gids = ensure_groups(base, token, group_names)
        count = 0
        for name in group_names:
            links = create_links(base, token, gids[name], GROUPS[name], rng)
            all_links.extend(links)
            count += len(links)
        print(f"  {username}: {len(group_names)} 个分组，{count} 条短链接")

    # 访问量做成长尾分布：少数链接访问多，多数访问少
    weights = [1 / (i + 1) for i in range(len(all_links))]
    rng.shuffle(all_links)
    visitors = [f"demo-visitor-{i}" for i in range(80)]
    print(f"模拟 {args.visits} 次访问...")
    for i in range(args.visits):
        link = rng.choices(all_links, weights=weights)[0]
        visit(base, link, rng, rng.choice(visitors))
        if (i + 1) % 100 == 0:
            print(f"  {i + 1}/{args.visits}")

    print()
    print(f"完成：{len(USERS)} 个用户，{len(all_links)} 条短链接，{args.visits} 次访问。")
    print(f"演示账号：{', '.join(u[0] for u in USERS)}，密码 {args.password}")
    print("统计由 Redis Stream 异步入库，几秒后刷新页面即可看到。")


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, urllib.error.URLError) as e:
        print(f"失败：{e}", file=sys.stderr)
        sys.exit(1)
