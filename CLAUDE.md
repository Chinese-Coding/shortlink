# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

**开始任何开发工作前，必须先阅读 [notebook/rules/开发者准则.md](notebook/rules/开发者准则.md)。**

## Build & Run

```bash
# Build
mvn clean package -DskipTests

# Run
java -jar target/shortlink-all-1.0-SNAPSHOT.jar

# Docker（Docker 相关文件都在 docker/ 下；--env-file 指向根目录的 .env）
# app 镜像默认是本地构建的 shortlink:local 且不拉取，不要打成 CI 推送的 ghcr.io/chinese-coding/shortlink:latest
docker build -f docker/Dockerfile -t shortlink:local .
docker compose --env-file .env -f docker/docker-compose.yml up -d

# 生产环境用 Caddy 反向代理 + 自动 HTTPS，配置在根目录 Caddyfile；打包前先 scripts/build-frontend.sh（static/app 不进 git）

# 健康检查：Actuator 只开在管理端口 8069（本地只监听 127.0.0.1，Docker 不映射），业务端口 8068 上没有 /actuator/**
curl http://localhost:8069/actuator/health

# Frontend dev
cd frontend && npm install && npm run dev  # http://localhost:5173/app
```

Prerequisites: Java 25, Maven 3.6.3+, PostgreSQL 19, Redis 8.12.0.

Database init: `psql -h 127.0.0.1 -U linkapp -d db_shortlink -v ON_ERROR_STOP=1 -f link-postgresql.sql`

## Architecture

High-performance URL shortener. Spring Boot 4 backend + React frontend.

### Core Flow

```
短链接创建:  POST /api/short-link/v1/create → 号段分配 → 仿射变换 → Base62 → 6位短码
短链接跳转:  GET /{短码} → Caffeine → Redis → Bloom Filter → DB → 302 重定向
访问统计:    跳转 → XADD Redis Stream → Consumer Group → Lua(PFADD) → 异步入库
```

### Key Classes

| Class | Role |
|---|---|
| `LinkService` / `LinkServiceImpl` | 短链接 CRUD、跳转、缓存管理 |
| `ShortCodeUtil` | 号段 + 仿射置换 + Base62 短码生成 |
| `ShortCodeBootstrap` | 启动时初始化号段参数（a, b, N） |
| `LinkStatsService` | 访问统计查询 |
| `StatsConsumer` | Redis Stream 消费统计消息，Lua 脚本计算 UV/UIP |
| `GroupService` | 短链接分组管理 |
| `UserService` | 用户注册、登录、Token 管理 |
| `MailCodeService` | 邮箱验证码（注册、修改邮箱）：发送、限频、校验 |
| `RecycleBinService` | 回收站管理 |
| `SuperAdminService` | 超管：用户管理、下架短链接、审计日志 |
| `PermissionInterceptor` | 超管路径权限拦截，默认拒绝 |
| `Role` / `Permission` | 角色和权限码，角色到权限的映射写在代码里 |
| `Result<T>` | 统一 API 响应包装 |
| `GlobalExceptionHandler` | 全局异常处理 |

### Sharding

ShardingSphere 按 `gid` 哈希分 16 张表：`t_link_0` ~ `t_link_15`、`t_group_0` ~ `t_group_15`。

配置文件：`src/main/resources/shardingsphere-config.yaml`

### Multi-Level Cache

```
L1 Caffeine (空闲 5min，且不超过短链接有效期) → L2 Redis → L3 Bloom Filter → L4 空值缓存 (30min)
```

缓存未命中时使用 `Caffeine + ReentrantLock` 本地锁，避免分布式锁尾延迟。

布隆过滤器用 RedisBloom（Redis 8 内置的 `BF.*` 命令），不是 Redisson 的 `RBloomFilter`：
- `RedisBloomFilter` 通过 `lua/bloom_filter.lua` 执行命令。`StringRedisTemplate` 底层是 Redisson 连接，`execute("BF.ADD", ...)` 发不出去。
- key 为 `short-link:bloom:short-uri`、`short-link:bloom:username`，与 C# 版共用。
- 过滤器不存在时 `contains` 返回 true（退化为查空值缓存和数据库），`add` 不自动创建，避免建出空的小容量过滤器把已有数据判为不存在。
- `BloomFilterInitializer` 在 Web 服务器启动前检查，key 不存在就先回填到 `{key}:building`，完成后 `RENAME`。

### Message Queue

Redis Stream + Consumer Group 异步处理统计。`StatsConsumer` 消费后通过 Lua 脚本原子计算 HyperLogLog 增量，再批量入库。定时任务扫描 Pending 消息自动重试。

### Authentication

- **Admin 接口** (`/api/short-link/admin/v1/*`)：Session Token，`Authorization: Bearer <token>`
- **Core 接口** (`/api/short-link/v1/*`)：API Token（后台创建）
- **短链跳转** (`/{短码}`)：无需认证

### API 文档

- `/v3/api-docs`、Swagger UI（`/swagger-ui.html`）、`/scalar.html` 都不需要登录，由 `API_DOCS_ENABLED` 一个开关控制，同时写进 `springdoc.api-docs.enabled` 和 `springdoc.swagger-ui.enabled`。
- 本地 `application.yaml` 默认 true，Docker `application-docker.yaml` 默认 false：公网开着等于把全部接口和参数公开。
- `ScalarController` 用 `@ConditionalOnProperty(springdoc.api-docs.enabled)` 跟着开关注册，关闭时不暴露这个页面。
- `Caddyfile` 在边缘对这三个路径返回 404 做第二层拦截；临时开放接口文档要同时改应用开关和 Caddy。

### Roles & Permissions

- 角色存在 `t_user.role`：`USER`（默认）和 `SUPER_ADMIN`。账号状态存在 `t_user.status`：0 正常，1 已禁用。
- 超管接口全部在 `/api/short-link/admin/v1/super/` 下，只接受 Session Token，API Token 到不了这里。
- `PermissionInterceptor` 注册两份：超管路径默认拒绝，接口没标注 `@RequirePermission` 一律 403；其他 `/api/short-link/admin/v1/**`、`/api/short-link/v1/**` 路径只检查标注了的接口。代码里检查权限码，不检查角色。
- 超管只管理账号和审查短链接，不能管理自己的短链接：创建/修改短链接、分组写操作、回收站写操作、API Token 写操作都标注了 `Permission.OWN_LINK_MANAGE`，只有 `USER` 角色和匿名 `public` 用户拥有。新增这类写接口时必须加上该注解。
- 首个超管不能通过注册产生，需要手工执行 SQL：`UPDATE t_user SET role = 'SUPER_ADMIN' WHERE username = '...';`
- 注册和更新用户的请求 DTO 不能出现 `role`、`status` 字段（会被 `BeanUtil.toBean` 拷贝进 `UserDO` 造成提权），`RoleTest` 里有测试守卫。
- 短链接状态 `enableStatus`：0 启用，1 回收站，2 管理员下架。状态 2 的链接所有者无法恢复或删除，但会出现在回收站列表里。
- 超管统计接口在 `/super/stats/` 下（`SiteStatsController`，要求 `link:read-all`）：全站统计只查统计表和访问日志表，不 JOIN `t_link`，避免分片广播；查看任意分组或短链接的统计调用 `LinkStatsService` 的 `*WithoutOwnershipCheck` 方法，这些方法不校验归属，普通业务代码不能用。
- `GET /user/{username}` 返回 `role` 和 `permissions`，前端按权限码显示超管页面（`frontend/src/features/super/`），真正的校验仍在后端。
- 禁用用户不改链接状态，而是把其分组 gid 写进 Redis 集合 `short-link:banned-gids` 并清跳转缓存；`restoreUrl` 读库时检查该集合。启用用户时从集合移除。

### Mail Verification

- 开关 `short-link.mail-verify.enable`（环境变量 `MAIL_VERIFY_ENABLE`，默认 false）。开启后注册必须带 `mail` 和 `code`，邮箱唯一；`PUT /user` 把邮箱改成别的地址时也必须带发到新邮箱的 `code`，防止抢占别人的邮箱。注册和改邮箱共用发送接口。
- `GET /user/register-options`、`POST /user/mail-code` 不需要登录，写在 `UserTransmitFilter.ignoreUri`。
- Redis key 前缀 `short-link:mail-code:`。限频用 `lua/mail_code_send.lua`（同邮箱冷却、单 IP 和全站每日上限），校验用 `lua/mail_code_verify.lua`（正确即删除，输错 `maxAttempts` 次作废）。
- 单 IP 限制依赖 `X-Forwarded-For` 由反向代理覆盖而不是追加；全站每日上限兜底伪造 IP 的情况。
- 邮箱统一 `MailAddressUtil.normalize`（trim + 小写）后再存库、查重、拼 key。mail 列是 ShardingSphere AES 加密列，等值查询可用，但没有唯一索引。
- 容器里没有 `JavaMailSender`（没配 `spring.mail.host`）时只把验证码打印到日志，本地 `application.yaml` 就是这种情况；Docker 配置走阿里云邮件推送 SMTP（`smtpdm.aliyun.com:465`，SSL），发件人即 `MAIL_USERNAME`（控制台创建的发信地址）。

### AI 运营助手

- `short-link.ai.enabled` 且 `api-key` 非空才算可用。`GET /user/{username}` 返回 `aiEnabled`，前端据此显示入口。
- 按用户每日额度：`AiQuotaService` + `lua/ai_quota.lua`，key 为 `short-link:ai:daily:{yyyyMMdd}:{username}`。按对话请求计数，模型调用失败不退回。超额通过 SSE `error` 事件返回。
- Docker 部署只读 `docker/application-docker.yaml`，新增配置项要同时改它和本地 `application.yaml`。

## Environment Variables

See `.env.example`. Key ones:
- `POSTGRES_PASSWORD` — PostgreSQL Docker password
- `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` — Redis
- `SERVER_PORT` — 默认 8068
- `SHORTLINK_DOMAIN`、`SHORTLINK_SCHEME` — 短链接域名和返回给前端的协议（`short-link.domain.scheme`，默认 http，前面有 HTTPS 反向代理时设为 https）
- `MAIL_VERIFY_ENABLE`、`MAIL_HOST`、`MAIL_PORT`、`MAIL_USERNAME`、`MAIL_PASSWORD` — 注册邮箱验证码（SMTP）
- `SHORTLINK_AI_API_KEY`、`SHORTLINK_AI_MODEL`、`SHORTLINK_AI_BASE_URL`、`SHORTLINK_AI_ENABLE_THINKING`、`SHORTLINK_AI_DAILY_LIMIT` — AI 运营助手
- `API_DOCS_ENABLED` — 接口文档开关（`/v3/api-docs`、Swagger UI、`/scalar.html`），Docker 默认 false，本地默认 true

## Conventions

- 源码全部是 Kotlin，仍放在 `src/main/java/` 和 `src/test/java/` 下（Maven 的 Kotlin/javac 混编配置保留）。
- 用 Kotlin 属性和主构造器代替 Lombok；logger 放在伴生对象里（继承 MyBatis-Plus `ServiceImpl` 的类命名为 `logger`，避免与其 `log` 字段冲突）。
- 按字段比较的 VO、DTO、DO 优先用 `data class`，只把参与比较的属性放进主构造器。MyBatis-Plus 实体保留可写属性和无参构造能力。
- `data class` 生成的比较、字符串输出和 `copy()` 只涵盖主构造器属性。不要用 `copy()` 复制完整实体，继承的时间字段和 `UserDO` 的 `role`、`status` 会丢失。
- 继承 `BaseDO`、`PageReqDTO` 并独立比较自身属性的子类需覆写 `canEqual()`，保证父子类比较对称。`LinkAccessLogsDO` 还要比较父类字段，保留自定义实现。
- 注解按需加 use-site target（`@field:`、`@param:`），`@Value` 里的 `$` 需要转义。
- MyBatis-Plus for DB access (`BaseMapper`, `LambdaQueryWrapper`)
- 统一响应 `Result<T>`，错误码 `ErrorCode` 枚举
- DTO/VO 分层：`dto/req/` 请求参数，`vo/` 响应视图
- 前端颜色用 `frontend/src/styles.css` 里的语义色（`surface`、`body`、`accent` 等），深色模式在 `:root[data-theme="dark"]` 里整套覆盖，新页面不要直接写 `slate-*`、`white`
- 中文注释
- Lua 脚本放在 `src/main/resources/lua/`
