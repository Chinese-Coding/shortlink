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
# app 镜像默认是本地构建的 shortlink:local 且不拉取，不要打成 CI 推送的 ghcr.io/haotangyuan/shortlink:latest
docker build -f docker/Dockerfile -t shortlink:local .
docker compose --env-file .env -f docker/docker-compose.yml up -d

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

## Environment Variables

See `.env.example`. Key ones:
- `POSTGRES_PASSWORD` — PostgreSQL Docker password
- `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` — Redis
- `SERVER_PORT` — 默认 8068

## Conventions

- Java and Kotlin share `src/main/java/` and `src/test/java/`. Maven compiles Kotlin before javac for each source set.
- Keep the existing JVM signatures when migrating Java callers. Use `@JvmStatic` for Java static entry points and Kotlin annotation use-site targets for mapped fields.
- Use Lombok in Java (`@Slf4j`, `@RequiredArgsConstructor`, `@Data`) and Kotlin properties and constructors in Kotlin.
- MyBatis-Plus for DB access (`BaseMapper`, `LambdaQueryWrapper`)
- 统一响应 `Result<T>`，错误码 `ErrorCode` 枚举
- DTO/VO 分层：`dto/req/` 请求参数，`vo/` 响应视图
- 中文注释
- Lua 脚本放在 `src/main/resources/lua/`
