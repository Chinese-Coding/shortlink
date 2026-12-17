# Caddy 反向代理与 HTTPS

## 背景

线上一直用 HTTP 访问，注册、登录的密码和每个请求带的 Session Token 都是明文传输。服务器上原来是 Nginx 只监听 80 端口。改用 Caddy 自动申请和续期 Let's Encrypt 证书。

## 方案

### Caddy

- 版本 v2.11.9，从 GitHub Releases 下载官方二进制并校验 sha512，systemd 单元用官方 `caddy.service`。
- 根目录 `Caddyfile` 就是线上配置，保留了原 Nginx 的行为：
  - `redir / /app/ 302`
  - `header_up X-Forwarded-For {remote_host}`、`X-Real-IP`：用真实 IP 覆盖而不是追加，后端取 XFF 第一个值做访问统计和验证码按 IP 限频
  - `flush_interval -1`：MCP SSE、AI 对话等流式响应不缓冲
  - 请求体上限 10MB
- IP 访问：Let's Encrypt 的 IP 证书只有短期证书，`tls { issuer acme { profile shortlived } }`，约 6 天，Caddy 自动续期。
- 全局 `default_sni`：浏览器访问 IP 时不发送 SNI（TLS 规定 SNI 不能是 IP），不设置的话 Caddy 不知道出示哪张证书，握手失败。
- 域名 `shortlink.xin` 的证书也已签发（TLS-ALPN-01 验证）。

### 短链接协议

后端返回给前端的短链接原来硬编码 `http://`（创建接口、短链接分页、回收站分页），新增配置 `short-link.domain.scheme`（`SHORTLINK_SCHEME`），默认 http，线上设为 https。前端 `toAbsoluteShortUrl` 给不带协议的短链接补协议时，改为沿用当前页面的协议。

跳转逻辑不受影响：Caddy 透传 `Host`，后端到 Caddy 之间是 HTTP，Tomcat 认为端口是 80，拼出的完整短链接不带端口。不要开启 Spring 的 `forward-headers-strategy`，否则端口会变成 443，拼出 `域名:443/短码`，所有跳转都查不到。

## 影响范围

- 服务器：安装 Caddy 并启用，Nginx `disable --now`（配置保留在 `/etc/nginx/conf.d/shortlink.conf`，回滚时停 Caddy、启 Nginx）。
- 代码：`LinkServiceImpl`、`RecycleBinServiceImpl`、`frontend/src/lib/shortUrl.ts`。
- 配置：`application.yaml`、`docker/application-docker.yaml`、`docker/docker-compose.yml`、`.env.example` 新增 `SHORTLINK_SCHEME`；`Caddyfile` 重写。
- 无数据库变更。

## 测试

- `https://47.95.229.38/` 302 到 `/app/`，`/app/` 200；`http://` 308 跳到 `https://`。
- 证书链 YE1 → Root YE → ISRG Root X2 → ISRG Root X1，校验通过。
- 在服务器本机经 Caddy（`--resolve shortlink.xin:443:127.0.0.1`）创建公开短链接并访问，302 到目标地址。
- 前端测试新增“页面为 https 时补 https”。

## 遗留问题

- `shortlink.xin` 未备案，阿里云拦截：80 端口返回 “Non-compliance ICP Filing” 403 页，443 按 SNI 重置连接。备案通过后无需改配置。
- 备案期间 `SHORTLINK_DOMAIN=shortlink.xin` 创建的短链接无法从外网访问。
- 已存在的短链接若带旧域名（如 IP），换域名后只能用旧域名访问。
