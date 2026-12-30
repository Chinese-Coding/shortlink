# ShortLink

高性能短链接服务，基于 Spring Boot 4 + Redis + ShardingSphere 构建。

## Features

- **短链接生成** - Redis 号段 + 仿射 Base62，6 位短码
- **302 跳转** - 多级缓存（Caffeine → Redis → Bloom Filter），毫秒级响应
- **访问统计** - Redis Stream 异步消费，多维度统计（PV/UV/地区/设备/浏览器）
- **限流保护** - Guava RateLimiter + Redis Lua 滑动窗口
- **分库分表** - ShardingSphere 16 表水平分片
- **邮箱验证码** - 注册和修改邮箱都需验证，SMTP 发信，Redis 存验证码（5 分钟有效、一次性、输错 5 次作废），Lua 原子限频（同邮箱 60 秒、单 IP / 全站每日上限），默认关闭
- **超级管理员** - 用户禁用与强制下线（同时封禁其全部短链接）、违规短链下架、操作审计日志（角色 + 权限码，超管路径默认拒绝）
- **深色模式** - 前端支持日间/夜间切换，默认跟随系统，手动选择后记住
- **MCP 集成** - 标准 SSE 端点，支持 AI 工具调用
- **AI 运营助手** - ReAct Agent 智能分析，SSE 流式对话，多轮上下文，6 个分析工具（流量统计/链接对比/异常检测/健康检查）

## 简历描述

LinkPilot 是一个基于 Spring Boot 4、Redis、PostgreSQL、ShardingSphere、Caffeine 和 React 构建的智能短链管理平台，支持短链创建、跳转、统计分析和运营管理。

- **分布式短码生成：** 使用 Redis `INCRBY` 按 1 万个序号批量分配号段，以本地原子递增和 20% 阈值异步预取降低远程取号频率；通过仿射置换与定长 Base62 编码生成不可顺序猜测且无算法碰撞的 6/7 位短码。
- **高并发跳转与缓存一致性：** 构建 Caffeine、Redis、Bloom Filter、空值缓存和数据库的分层查询链路，使用按短链隔离的本地锁与双重检查抑制缓存击穿；创建事务提交后再预热缓存，更新、回收和分组迁移同步失效缓存，避免脏读与悬空路由。
- **可靠异步统计：** 通过 Redis Stream 消费者组异步落库 PV、UV、UIP 及地域、设备等多维指标，以 Redis 幂等状态、数据库消息唯一键、业务成功后手动 ACK 和 `XAUTOCLAIM` 补偿保证可重试消费；使用带消息级增量缓存的 HyperLogLog Lua 脚本避免事务回滚后 UV/UIP 丢计。
- **分片与安全治理：** 使用 ShardingSphere 按 `gid` 将短链水平拆分为 16 张表，并在事务与读写锁内原子迁移分组路由；补齐 Session/API Token 双通道鉴权、资源归属校验、服务端请求 SSRF 防护、Guava 令牌桶及 Redis Lua 用户级滑动窗口限流。
- **AI 与全栈运营：** 基于 AgentScope ReAct Agent 构建按请求隔离的流式会话，通过 `RuntimeContext` 将用户身份安全注入 6 个统计分析工具，并提供标准 MCP 端点；React 控制台支持会话管理、流式中止、精确分组看板和短链全生命周期管理。

> 维护规则：仅描述仓库中已落地且可验证的能力；引入、删除或实质改变上述能力时，同步更新本节。性能数据必须注明压测条件和结果来源。

## Tech Stack

| 层级 | 技术 |
|------|------|
| 语言 | Java 25、Kotlin 2.4.21 |
| 框架 | Spring Boot 4.2.0 |
| 构建 | Maven（Java/Kotlin 混合编译） |
| ORM | MyBatis Plus 3.5.18 |
| 数据库 | PostgreSQL 19 + ShardingSphere 5.5.3（16 表分片） |
| 缓存 | Caffeine + Redis + RedisBloom（Redis 8 内置布隆过滤器） |
| 消息队列 | Redis Stream + Consumer Group |
| 限流 | Guava RateLimiter + Redis Lua 滑动窗口 |
| AI | AgentScope Java 2.0（ReAct Agent + SSE 流式） |
| IP 定位 | ip2region |
| 前端 | React 19 + TypeScript + Vite 8 + Tailwind CSS 4 |

## 本地启动

### 1. 环境准备

```bash
java -version  # JDK 25
mvn -version   # Maven 3.6.3+
psql --version # PostgreSQL 19
redis-cli ping  # Redis 8.12.0 → PONG
```

### 2. 初始化 PostgreSQL

以数据库管理员身份创建应用角色和数据库，然后用应用角色加载 schema：

```sql
CREATE ROLE linkapp LOGIN PASSWORD 'YourStrongPassword';
CREATE DATABASE db_shortlink OWNER linkapp;
```

```bash
psql -h 127.0.0.1 -U linkapp -d db_shortlink -v ON_ERROR_STOP=1 -f link-postgresql.sql
```

将 ShardingSphere 配置中的连接地址、密码及 AES 密钥设为部署值。Docker Compose 会在空 PostgreSQL 数据卷上初始化 schema。`link.sql` 保留了原 MySQL 表定义。已有实例按下方步骤导入数据并校验后再切换连接。

#### 导入已有 MySQL 数据

先在备份副本上演练。实际切换时暂停旧应用和统计消费者，备份 MySQL 和 Redis，并让新应用保持停止。用 `link-postgresql.sql` 初始化空的 PostgreSQL 目标库。请沿用旧应用的 AES 密钥、短链域名和 Redis 数据。

```bash
python3 -m venv /tmp/shortlink-migration-venv
/tmp/shortlink-migration-venv/bin/pip install 'PyMySQL[rsa]==1.2.4' 'psycopg[binary]==3.3.9'

export MYSQL_HOST=127.0.0.1 MYSQL_PORT=3306 MYSQL_USER=linkapp MYSQL_DATABASE=db_shortlink
export MYSQL_TIMEZONE=Asia/Shanghai  # MySQL datetime 的时区，默认 Asia/Shanghai
export PGHOST=127.0.0.1 PGPORT=5432 PGUSER=linkapp PGDATABASE=db_shortlink
read -rsp 'MySQL password: ' MYSQL_PASSWORD; echo
read -rsp 'PostgreSQL password: ' PGPASSWORD; echo
export MYSQL_PASSWORD PGPASSWORD

/tmp/shortlink-migration-venv/bin/python scripts/migrate-mysql-to-postgresql.py
/tmp/shortlink-migration-venv/bin/python scripts/migrate-mysql-to-postgresql.py --verify-only
unset MYSQL_PASSWORD PGPASSWORD
```

工具使用 MySQL 的只读一致性快照，按物理表复制记录和 ID，自动转换统计日期列和首访布尔值，按 `MYSQL_TIMEZONE` 把不带时区的 `datetime` 写入 PostgreSQL 的 `timestamptz`，并校准 PostgreSQL identity 序列。它在提交前逐表核对行数和内容摘要，任何错误都会回滚目标写入。目标已有记录时会拒绝导入。`--verify-only` 可以在启动新应用前独立重复核对。切换后请抽查旧短链、历史统计和账户数据。

### 3. 构建并启动

```bash
mvn clean package -DskipTests
java -jar target/shortlink-all-1.0-SNAPSHOT.jar
```

本地开发需要加载 `application-local.yaml`（本地数据库与 AI 配置）时：

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local
# 或：java -jar target/shortlink-all-1.0-SNAPSHOT.jar --spring.profiles.active=local
```

如果部署时使用自定义的 ShardingSphere 配置，请参考仓库中的两份分片 YAML，更新 `!SINGLE`、`autoTables` 和 `!ENCRYPT` 的 `cipher` 配置，并保留原有分片键、分片数量和 AES 密钥。自定义应用 YAML 也需设置 `spring.http.converters.preferred-json-mapper: jackson2`，以保留现有响应格式。

或使用当前源码构建 Docker 镜像：

```bash
mvn clean package
docker build -f docker/Dockerfile -t shortlink:local .
docker compose --env-file .env -f docker/docker-compose.yml up -d
```

Docker 相关文件（`Dockerfile`、`docker-compose.yml`、`docker-entrypoint.sh`、两份 Docker 专用 YAML）都在 `docker/` 下，构建上下文仍是仓库根目录。Compose 默认只读取 `docker/` 下的 `.env`，所以要用 `--env-file .env` 指向根目录的 `.env`（由 `.env.example` 复制而来）。漏掉这个参数时，密码等变量会静默退回默认值 `YourStrongPassword`。

健康检查用 Spring Boot Actuator 的 `/actuator/health`，会检查 PostgreSQL 和 Redis 连接（邮件服务不纳入）。它只开在单独的管理端口 8069 上：业务端口 8068 上没有 `/actuator/**`，Caddy 只转发 8068，Compose 也不映射 8069，所以公网和宿主机都访问不到，只有容器内的健康检查能访问。本地运行时管理端口只监听 `127.0.0.1`，可以执行 `curl http://localhost:8069/actuator/health` 查看。

Docker 部署前端已打包进 jar：构建镜像前先执行 `scripts/build-frontend.sh`，把 `frontend/dist` 复制到 `src/main/resources/static/app`（该目录不纳入 git），否则镜像里是旧前端。

#### HTTPS（Caddy）

生产环境用 Caddy 做反向代理并自动申请 Let's Encrypt 证书，配置见根目录 `Caddyfile`：

1. 安装 Caddy 2.10+，把 `Caddyfile` 复制到 `/etc/caddy/Caddyfile`，改成自己的 IP 和域名，`systemctl enable --now caddy`。80、443 端口要放行，且不能被 Nginx 等占用。
2. `.env` 中设置 `SHORTLINK_SCHEME=https`，重建应用容器，返回给前端的短链接就是 `https://` 开头。
3. `Caddyfile` 必须用真实客户端 IP 覆盖 `X-Forwarded-For`（后端按它统计访客 IP、限制验证码发送频率），不要删掉 `header_up` 两行。
4. 用 IP 访问时，`Caddyfile` 用 Let's Encrypt 的 IP 短期证书（`profile shortlived`，约 6 天，自动续期），并设置 `default_sni`，因为浏览器访问 IP 时不发送 SNI。
5. 中国大陆服务器的域名必须先完成 ICP 备案，否则云厂商会拦截 80/443 上的域名访问。

`shortlink.nginx.conf` 是 Nginx 的等价配置，仅供参考。

已有 Redis 数据卷的部署，升级前先暂停应用写入并备份完整的 `redis_data` 卷。保留 AOF 文件及其清单，先用副本试启动 Redis 8.12.0，并核对短码号段计数、Stream 消费组和待确认消息。需要回退时，用 Redis 7.0 启动升级前的备份。

### 4. 前端开发

```bash
cd frontend && npm install && npm run dev
```

### 5. 访问

- **前端应用**：http://127.0.0.1:8068/app
- **API 文档（Scalar）**：http://127.0.0.1:8068/scalar.html
- **Swagger UI**：http://127.0.0.1:8068/swagger-ui/index.html
- **MCP 端点**：http://127.0.0.1:8068/api/mcp

接口文档（Scalar、Swagger UI）只在本地默认开启。Docker 部署默认关闭，公网上访问这三个地址会返回 404。

### 可选启用注册邮箱验证码

在 `.env` 中设置 `MAIL_VERIFY_ENABLE=true` 和 `MAIL_HOST`、`MAIL_PORT`、`MAIL_USERNAME`、`MAIL_PASSWORD`，再重建应用容器。开启后注册必须填写邮箱，并输入发到该邮箱的 6 位验证码，一个邮箱只能注册一个账号；在个人设置里把邮箱改成别的地址时，也要输入发到新邮箱的验证码。

- 默认按阿里云邮件推送（DirectMail）配置：在控制台验证发信域名（如 `mail.shortlink.xin`，按提示添加 SPF、DKIM 等 DNS 记录）、创建发信地址并设置 SMTP 密码，`MAIL_USERNAME` 填发信地址，`MAIL_PASSWORD` 填 SMTP 密码。
- 也可以用 QQ 邮箱（`smtp.qq.com`）或 163 邮箱（`smtp.163.com`），`MAIL_PASSWORD` 填邮箱设置里生成的授权码。
- 阿里云服务器默认封禁出站 25 端口，端口用 465（SSL）。
- 本地运行（`application.yaml`）没有配置 `spring.mail`，开启后验证码只打印到应用日志，方便调试。
- 频率限制、有效期等参数见 `short-link.mail-verify`（`MailVerifyProperties`）。

### 可选启用接口文档

接口文档（`/v3/api-docs`、Swagger UI、`/scalar.html`）不需要登录，默认只在本地开启，Docker 部署默认关闭：公网开着等于把全部接口和参数公开。

临时排查时，在 `.env` 中设置 `API_DOCS_ENABLED=true` 并重建应用容器，同时去掉 `Caddyfile` 里对应的 404 规则（边缘还有一层拦截），排查完记得改回来。

### 可选启用 AI 运营助手

在 `.env` 中设置 `SHORTLINK_AI_API_KEY`，再重建应用容器。没有配置时侧边栏不显示入口。

- 模型服务需兼容 OpenAI 接口，默认是阿里云百炼的通义千问，可用 `SHORTLINK_AI_MODEL`、`SHORTLINK_AI_BASE_URL` 更换。
- 默认关闭思考模式（`SHORTLINK_AI_ENABLE_THINKING=false`）。换用不认识 `enable_thinking` 参数的服务时，把它设为空。
- `SHORTLINK_AI_DAILY_LIMIT` 是每个用户每天的对话次数上限，默认 20，`<=0` 表示不限制。这是按用户的限制，没有全站总量上限。

### 可选启用虚拟线程

本地运行时，在启动命令前设置 `SPRING_THREADS_VIRTUAL_ENABLED=true`。Docker Compose 部署可在 `.env` 中设置同名变量，再重建应用容器。默认关闭。启用后，Spring Boot 会为 Tomcat 请求处理和自动配置的调度器使用虚拟线程。Redis Stream 的消费者并发度仍由应用的消费者线程池配置决定。

## 核心设计

### 短码生成：号段 + 仿射置换

```
Redis INCRBY → 批量取号段 → 仿射变换 y=(ai+b)mod62^6 → Base62 → 6位短码
```

- 号段模式批量取号，减少 Redis 网络往返
- 异步预取：号段剩余 20% 时触发
- 仿射置换打散连续序号，短码不可预测

### 多级缓存

| 层级 | 组件 | TTL |
|------|------|-----|
| L1 | Caffeine | 空闲 5min，且不超过短链接有效期 |
| L2 | Redis | 跟随有效期 |
| L3 | Bloom Filter | 持久化 |
| L4 | 空值缓存 | 30min |

### 异步统计

跳转 → XADD Redis Stream → Consumer Group → Lua(PFADD) → 异步入库

> 详细架构说明见 [notebook/intro/核心架构.md](notebook/intro/核心架构.md)

## 性能压测

仓库提供参数化 JMeter 5.6.3 计划，分别测试短链创建与热点短链跳转。压测结果只在相同代码版本、机器配置、JVM 参数和数据状态下可比较；不要把并发线程数写成 QPS。

### 执行方法

先启动完整服务并创建一条长期有效的短链，再从项目根目录执行：

```bash
# 热点跳转：100 个工作线程，以固定 900 req/s 持续 40 秒
# HOST_HEADER 必须和短链域名一致（Docker 默认 SHORTLINK_DOMAIN=localhost:8068），否则请求会全部跳到 /page/notfound
SHORT_URI=abc123 HOST_HEADER=localhost:8068 THREADS=100 TARGET_RPS=900 DURATION_SECONDS=40 ./scripts/run-benchmark.sh redirect

# 创建短链：固定 400 req/s；登录压测时可额外传入 AUTH_HEADER 和 GID
THREADS=100 TARGET_RPS=400 DURATION_SECONDS=40 ./scripts/run-benchmark.sh create
```

阶梯压测会逐档运行，同时每秒采样容器资源和统计 Stream 的 pending/lag，然后生成图表：

```bash
HOST_HEADER=localhost:8068 SHORT_URI=abc123 OUTPUT_ROOT=benchmark/results/2026-12-07-rate ./scripts/run-rate-staircase.sh redirect
OUTPUT_ROOT=benchmark/results/2026-12-07-rate ./scripts/run-rate-staircase.sh create
python3 scripts/generate-rate-benchmark-charts.py benchmark/results/2026-12-07-rate "图表副标题"
```

脚本优先使用本机 JMeter，没有安装时使用 Docker 镜像。每次结果保存到 `benchmark/results/<时间>-<场景>/`：`samples.jtl` 是原始样本，`dashboard/index.html` 是 JMeter HTML 报告。原始样本和 HTML 报告默认不提交 Git；发布 README 数据时应将它们归档到 Release/CI Artifact，并至少记录以下信息：

| 项目 | 必填内容 |
| --- | --- |
| 代码版本 | Git commit SHA；工作区有改动时标记 `dirty` |
| 环境 | CPU、内存、操作系统、JDK/JVM 参数、JMeter 版本 |
| 拓扑 | 压测机与服务是否同机，应用/数据库/Redis 实例数 |
| 场景 | 接口、并发线程、爬升时间、稳定运行时间、数据预热方式 |
| 结果 | 吞吐量、平均延迟、P90/P95/P99、错误率、CPU/内存峰值 |

### 指标说明

| 指标 | 含义 | 阅读方法 |
| --- | --- | --- |
| 目标速率 | JMeter 计划每秒向服务发送的请求数 | 用于控制每档压力，例如目标 `500 req/s`，不是并发线程数。 |
| 实际吞吐 | 服务端实际完成的请求数，单位为 `req/s` | 越接近目标速率越好；明显低于目标通常说明服务或压测端已经排队。 |
| 平均延迟 | 全部请求响应时间的平均值 | 容易被少数极慢请求影响，只能作为整体参考。 |
| P95 | 95% 的请求响应时间不超过该值 | 比平均值更能反映大多数用户的真实体验。 |
| P99 | 99% 的请求响应时间不超过该值 | 用于观察最慢的 1% 请求和系统尾部抖动。 |
| 错误率 | HTTP 状态码或响应断言失败的请求占比 | 本测试超过限流上限后的错误主要是预期的 HTTP 429。 |
| CPU 峰值 | 采样期间容器使用 CPU 的最高值 | `100%` 表示占满一个 CPU 核，超过 `100%` 表示同时使用了多个核。 |
| 内存峰值 | 应用容器采样到的最高内存占用 | 用来检查随压力上升是否出现持续膨胀；本图单位为 MiB。 |

并发线程数表示“同时可以发请求的虚拟用户数”，请求速率表示“每秒实际发送多少请求”。线程会在收到响应后继续发送下一次请求，因此 10 个无限循环线程也可能产生每秒数千次请求；本项目使用固定目标速率避免把线程数误当成系统吞吐量。

### 已发布结果

测试时间：2026-07-11。测试对象为当前工作区构建的单应用实例，基线提交为 `1dde4f1`，包含统计查询模块重构；压测工具与 README 更新尚未提交，因此工作区为 `dirty`。使用 ARM 原生 JMeter、100 个工作线程和固定请求率阶梯加压；每个线程保留自己的 UV Cookie。应用/MySQL/Redis 运行在 Docker，压测端运行在 macOS 宿主机。

| 场景 | 目标速率 | 实际吞吐 | 平均延迟 | P95 | P99 | 错误率 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 创建短链（稳定档） | 500 req/s | 501.3 req/s | 4.70 ms | 10 ms | 25 ms | 0% |
| 创建短链（超过限流） | 550 req/s | 550.4 req/s | 12.01 ms | 22 ms | 25 ms | 6.31% |
| 热点跳转（稳定档） | 1,000 req/s | 998.1 req/s | 1.88 ms | 5 ms | 30 ms | 0% |
| 热点跳转（超过限流） | 1,100 req/s | 1,098.0 req/s | 3.19 ms | 6 ms | 9 ms | 6.76% |

![固定请求率阶梯压测](benchmark/results/2026-07-11-native-rate/rate-staircase.png)

![阶梯压测资源观测](benchmark/results/2026-07-11-native-rate/rate-resources.png)

测试环境：Apple M3 Pro（12 核）、18 GB 内存、macOS 26.5.1、Docker Desktop 29.5.2；应用容器使用 Java 21、`-Xms512m -Xmx1024m`，MySQL 8.0、Redis 7.0；压测端为宿主机 ARM 原生 JMeter 5.6.3。完整阶梯数据见 [summary.json](benchmark/results/2026-07-11-native-rate/summary.json)。

> 结果解读：在当前单机环境和配置的限流边界内，创建链路稳定达到 500 req/s，热点跳转稳定达到 1,000 req/s，且错误率为 0；超过配置上限后约 6% 请求被限流拒绝，符合预期。该结果用于同环境版本对比，不代表独立压测机或生产集群的容量上限。

### 2026-12-07 复测

测试时间：2026-12-07。代码基线为 `e2a436b`，工作区 `dirty`（含 9 个未提交的统计、Stream 恢复相关改动）。应用、PostgreSQL 19.0、Redis 8.12.0 各一个实例，运行在 Docker 29.10.1 中，容器不限资源；应用使用 Temurin 25.0.5，`-Xms1024m -Xmx2048m -XX:+UseG1GC`。
压测端是原生 JMeter 5.6.3，和服务在同一台机器上（Intel i9-14900K、125 GB 内存、Ubuntu 24.04.5）。限流保持默认配置。每档 100 个工作线程，10 秒爬升后稳定运行 30 秒，正式测试前已预热 JVM。

| 场景 | 目标速率 | 实际吞吐 | 平均延迟 | P95 | P99 | 错误率 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 创建短链（稳定档） | 500 req/s | 501.6 req/s | 5.47 ms | 7 ms | 9 ms | 0% |
| 创建短链（超过限流） | 550 req/s | 550.9 req/s | 13.05 ms | 24 ms | 25 ms | 6.39% |
| 热点跳转（稳定档） | 1,000 req/s | 1,001.0 req/s | 1.17 ms | 2 ms | 2 ms | 0% |
| 热点跳转（超过限流） | 1,100 req/s | 1,099.5 req/s | 2.70 ms | 6 ms | 6 ms | 6.22% |

![2026-12-07 固定请求率阶梯压测](benchmark/results/2026-12-07-rate/rate-staircase.png)

![2026-12-07 阶梯压测资源观测](benchmark/results/2026-12-07-rate/rate-resources.png)

完整阶梯数据见 [summary.json](benchmark/results/2026-12-07-rate/summary.json)，过程和分析见 [开发记录](notebook/dev/2026-12-07-压测.md)。

开启虚拟线程（`SPRING_THREADS_VIRTUAL_ENABLED=true`）后，用同样条件做了对照，结果见 [summary.json](benchmark/results/2026-12-07-rate-vt/summary.json)：

| 场景 | 目标速率 | 平台线程 平均 / P99 | 虚拟线程 平均 / P99 |
| --- | ---: | ---: | ---: |
| 创建短链 | 500 req/s | 5.47 ms / 9 ms | 3.46 ms / 8 ms |
| 热点跳转 | 1,000 req/s | 1.17 ms / 2 ms | 0.61 ms / 2 ms |

开启虚拟线程后平均延迟略低，P99、错误率和限流行为都没有变化。虚拟线程组创建 100 req/s 档出现过一次约 1 秒的延迟尖峰。排查后确认是宿主机磁盘 IO 争用导致 PostgreSQL WAL fsync 变慢，和线程模型无关：关闭虚拟线程后同样出现。

> 结果解读：在限流以内，两条链路的错误率都是 0，创建 P99 不超过 10 ms，跳转 P99 不超过 3 ms；超过限流后约 6% 请求返回 429。跳转统计的异步消费在本机约为 230–250 条/秒，跳转速率高于这个值时，统计消息会在 Redis Stream 中积压，压测结束后再消费完，没有丢失。
>
> 本次发现脚本默认发送的 Host 头（`127.0.0.1:8068`）和 Docker 环境的短链域名（`localhost:8068`）不一致，导致跳转请求全部落到 `/page/notfound`，但仍被判为成功。现在压测计划会把跳到 notfound 的请求判为失败，跳转压测需要传入 `HOST_HEADER`。07-11 的跳转数据使用的是同样的默认值，可能测到的是不存在短链的拦截路径。

## 技术亮点

- 短码生成：号段 + 仿射置换 + Base62
- 多级缓存：Caffeine → Redis → Bloom Filter → 空值缓存
- 异步统计：Redis Stream + Consumer Group + 幂等消费
- 分库分表：ShardingSphere 16 表水平分片
- 限流流控：Guava RateLimiter + Redis Lua 滑动窗口
- MCP 集成：标准 SSE 端点，AI Agent 可调用
- AI 运营助手：AgentScope ReAct Agent + SSE 流式 + 多轮上下文 + 异常检测

> 完整技术亮点见 [notebook/intro/技术亮点.md](notebook/intro/技术亮点.md)

## API 接口

> 完整接口文档见 [notebook/intro/API接口文档.md](notebook/intro/API接口文档.md) 或启动后访问 Scalar UI

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/{shortUri}` | 302 重定向 |
| POST | `/api/short-link/v1/create` | 创建短链接 |
| POST | `/api/short-link/v1/create/batch` | 批量创建 |
| POST | `/api/short-link/v1/update` | 更新短链接 |
| GET | `/api/short-link/v1/page` | 分页查询 |
| GET | `/api/short-link/v1/stats` | 访问统计 |
| GET | `/api/short-link/admin/v1/user/register-options` | 注册配置（是否要求邮箱验证码） |
| POST | `/api/short-link/admin/v1/user/mail-code` | 发送邮箱验证码（注册、修改邮箱） |
| POST | `/api/short-link/admin/v1/user` | 用户注册 |
| POST | `/api/short-link/admin/v1/user/login` | 用户登录 |
| GET | `/api/short-link/admin/v1/group` | 分组列表 |
| POST | `/api/short-link/admin/v1/ai/chat/stream` | AI 对话（SSE 流式） |
| GET | `/api/short-link/admin/v1/ai/sessions` | AI 会话列表 |

## 文档目录

| 文档 | 说明 |
|------|------|
| [核心架构](notebook/intro/核心架构.md) | 分层架构、核心流程、关键类职责 |
| [技术亮点](notebook/intro/技术亮点.md) | 短码生成、多级缓存、异步统计等 |
| [API 接口文档](notebook/intro/API接口文档.md) | REST API 详细说明 |
| [开发者准则](notebook/rules/开发者准则.md) | 分支管理、文档同步、提交规范等 |
| [未来计划](notebook/plan/未来计划.md) | 高级功能、高可用、开放平台等 |
| [开发记录](notebook/dev/) | 每次开发的变更记录 |

## Project Structure

```
src/main/java/dev/haotangyuan/shortlink/
├── common/           # 配置、过滤器、异常处理
├── controller/       # 接口层（admin + core）
├── service/          # 业务逻辑层
├── dao/              # 数据访问层（entity + mapper）
├── dto/              # 请求参数对象
├── vo/               # 响应视图对象
├── mq/               # Redis Stream 生产者/消费者
├── mcp/              # MCP AI 工具集成
├── ai/               # AI 运营助手（ReAct Agent + 分析工具）
└── toolkit/          # 工具类（短码生成、IP 地理位置）
```
