# 布隆过滤器改用 RedisBloom

## 背景

Java 版的两个布隆过滤器（短链接、用户名）用的是 Redisson 的 `RBloomFilter`。它在客户端算 HighwayHash，再用一组 `SETBIT`/`GETBIT` 操作 Redis 里的 bitmap，参数另存在 `{name}:config` 哈希里。这样有三个问题：

1. **占内存。** 容量按 1 亿、误判率 0.001 初始化，bitmap 一次撑到最大下标。本机 Redis 里两个过滤器各占约 192 MB（`MEMORY USAGE` 为 201,326,652 字节），实际只存了 15.8 万条短链接。
2. **只有 Redisson 能读。** C# 版要共用就得逐比特复刻 Redisson 的序列化、哈希和下标算法，所以 C# 版只能另用一个 key，切换版本时要重新回填。
3. **容量固定。** 超过预设容量后误判率会持续上升。

项目要求 Redis 8，布隆过滤器已经是内置的数据类型（RedisBloom，`BF.*` 命令），Redisson 的方案没有存在的理由了。

## 方案

- 新增 `common/bloom/RedisBloomFilter`，提供 `contains`、`add`、`reserve`、`addAll`。命令通过 `lua/bloom_filter.lua` 执行。`StringRedisTemplate` 的底层连接是 Redisson 的 `RedissonConnection`，它的 `execute(command, args)` 按命令名找同名 Java 方法，找不到就抛 `UnsupportedOperationException`，发不了 `BF.ADD`。
- key 与 C# 版一致：`short-link:bloom:short-uri`、`short-link:bloom:username`。初始容量 100 万，误判率 0.001，写满后自动扩容（扩容倍数 2）。
- **过滤器不存在时不误判。** `BF.ADD` 在 key 不存在时会自动建一个默认参数（容量 100）的空过滤器，之后所有已有短链接都会被判为不存在、直接跳 404。所以脚本先检查 key：
  - `exists` 返回 -1，`contains` 按“可能存在”返回 true，退化为查空值缓存和数据库；
  - `add` 返回 -1，不做任何事，等下次启动回填。
- **启动回填。** `BloomFilterInitializer` 实现 `SmartInitializingSingleton`，在所有单例创建之后、Tomcat 启动之前执行。key 不存在时：
  1. 删除上次可能残留的 `{key}:building`；
  2. `BF.RESERVE` 临时 key（Redis 不支持 `BF.*` 时启动失败并给出明确提示）；
  3. 用 JDBC 流式读取 `t_link.full_short_url`、`t_user.username`，每 1000 条一次 `BF.MADD`；
  4. 全部写完后 `RENAME` 成正式 key。
  
  如果直接写正式 key，回填中途退出会留下一个半满的过滤器，下次启动看到 key 存在就不再回填，没填进去的短链接会一直 404。
- `BloomFilterConfiguration`（原 `RBloomFilterConfiguration`）保留原来的 bean 名，`LinkServiceImpl`、`UserServiceImpl` 只改了类型。`LinkServiceImpl` 唯一键冲突时去掉了“先 contains 再 add”，`BF.ADD` 本身就是幂等的。

## 影响范围

- 新增：`common/bloom/RedisBloomFilter.kt`、`common/bloom/BloomFilterInitializer.kt`、`lua/bloom_filter.lua`、`RedisBloomFilterTest.kt`。
- 修改：`RBloomFilterConfiguration.kt` → `BloomFilterConfiguration.kt`，`RedisKeyConstant.kt` 新增两个 key，`LinkServiceImpl.kt`、`UserServiceImpl.kt` 及三个测试的 mock 类型。
- **部署要求：** Redis 必须支持 `BF.*`。Redis 8 官方镜像（包括 `redis:8.12.0-alpine`）自带 `bf` 模块，已用 `MODULE LIST` 确认。
- **升级步骤：**
  - 第一次启动新版本时自动回填，日志里有“布隆过滤器 ... 已从数据库回填 N 条”。
  - 多实例部署时先只启动一个实例：回填期间其他实例写进正式 key 的元素会被 `RENAME` 覆盖。
  - 确认新版本正常后，手动删除 Redisson 留下的四个旧 key，可以释放约 384 MB：`shortUriCreateCachePenetrationBloomFilter`、`userRegisterCachePenetrationBloomFilter`，以及它们对应的 `{...}:config`。
- Redisson 依赖仍然保留，分布式锁还在用。

## 测试

- `mvn test`：95 个通过，新增 `RedisBloomFilterTest` 4 个：
  - 过滤器存在时按结果返回；
  - 过滤器不存在（-1）时 `contains` 返回 true；
  - key 已存在时不回填；
  - 回填按“删临时 key → reserve → madd → rename”的顺序执行，且回填完成前不写正式 key。
- 端到端：新建库 `db_shortlink_java_e2e` 导入 `link-postgresql.sql`，Redis 用空的 DB 15，打包后在 8069 端口启动。
  - 启动：两个过滤器在 Tomcat 启动前创建完成，类型为 `MBbloom--`，容量 100 万，占约 1.9 MB。
  - 注册、创建：用户名和短链接写进过滤器；用户名存在性判断正确，重复注册被拒绝。
  - 跳转：删掉 Redis 跳转缓存后访问，302 到原始地址；访问统计消费入库。
  - 不存在的短码跳到 404，且没有写空值缓存，说明被过滤器直接拦下、没有查库。
  - 删掉短链接过滤器模拟丢失：
    - 已有链接仍然 302；
    - 新建链接不会自动建出空过滤器；
    - 不存在的短码退化为查库，并写入空值缓存。
  - 重启（事先放一个残留的 `:building` key）：
    - 短链接过滤器回填 3 条，与 16 张分片表总行数一致；
    - 临时 key 被清掉；
    - 已有短链接和用户名都能命中，跳转正常。
  - 测试后删除测试库、清空 Redis DB 15。

### 性能压测（2026-12-16）

只压布隆过滤器本身，不走 HTTP。原因：正常跳转在 Caffeine/Redis 缓存就命中了，不经过布隆过滤器；应用限流（跳转 1000/s、创建 500/s）也远低于布隆过滤器的上限，端到端压测测不出差别。

**环境**

- 独立的 `redis:8.12.0-alpine` 容器（端口 6380，限 4 核，关闭持久化），不碰开发用的 Redis。
- 客户端和线上一样走 Redisson：`StringRedisTemplate(RedissonConnectionFactory)`，连接池默认 64。
- 对比对象：
  - 旧版：`3625876` 的配置，`tryInit(100_000_000, 0.001)`；
  - 新版：`RedisBloomFilter`，初始容量 100 万，误判率 0.001。
- 两档数据量：10 万、500 万。每档用 1、32、256 线程，分别测查存在的元素、查不存在的元素、添加元素。
- 每项预热 3 秒后测 10 秒，重复 3 轮，交替两版的先后顺序，下表取中位数。
- 压测代码是临时的 JUnit 类，没有提交。

**每次调用的服务端命令**（`INFO commandstats`）：两版都只有一次网络往返（一次 `EVALSHA`）。

| | 脚本内执行的命令 |
|---|---|
| 旧版 contains | 10 × `GETBIT` + 2 × `HGET`（读 `{name}:config`） |
| 旧版 add | 10 × `SETBIT` + 2 × `HGET` |
| 新版 contains | `EXISTS` + `BF.EXISTS` |
| 新版 add | `EXISTS` + `BF.ADD` |

**吞吐（次/秒）**

| 数据量 / 场景 | 1 线程：旧 → 新 | 32 线程：旧 → 新 |
|---|---|---|
| 10 万 / 查存在 | 8.6k → 8.4k | 39.4k → 48.1k（+22%） |
| 10 万 / 查不存在 | 8.4k → 8.4k | 42.6k → 50.1k（+18%） |
| 10 万 / 添加 | 9.9k → 10.3k | 39.6k → 49.6k（+25%） |
| 500 万 / 查存在 | 7.9k → 8.2k | 39.2k → 47.5k（+21%） |
| 500 万 / 查不存在 | 7.7k → 8.2k | 38.8k → 48.0k（+24%） |
| 500 万 / 添加 | 7.9k → 8.2k | 35.9k → 47.1k（+31%） |

- 单线程两版延迟都约 115µs（p50），差别在噪声范围内，主要是网络和 Docker 端口转发的开销。
- 32 线程时 Redis 主线程接近跑满，吞吐取决于每次操作占用多少 Redis CPU。新版每次操作 20～34µs，旧版 23～49µs，少 15%～30%，所以吞吐高 18%～31%。
- 256 线程时延迟主要是客户端 64 个连接里的排队时间，不代表 Redis 本身，不作比较。

**内存、误判率、回填耗时**

| | 旧版 Redisson | 新版 RedisBloom |
|---|---|---|
| 10 万条内存 | 201 MB（固定） | 1.9 MB（1 层） |
| 500 万条内存 | 201 MB | 15.6 MB（3 层，总容量 700 万） |
| 约 880 万条内存 | 201 MB | 35.8 MB（4 层，总容量 1500 万） |
| 500 万条时实测误判率（20 万次探测） | 0% | 0.077%（153 次） |
| 漏判（1 万次抽查） | 0 | 0 |
| 写入 500 万条 | — | 8.1 秒（单线程，每批 1000 条 `BF.MADD`） |

- 旧版误判率接近 0，是因为它按 1 亿条分配，现在几乎是空的。新版 0.077%，在设定的 0.1% 以内。代价是每 1 万个不存在的短码，约有 8 个要继续查空值缓存和数据库，可以接受。
- 写入 500 万条要 8.1 秒，这只是 Redis 一侧的耗时，实际回填还要加上分片表全表扫描的时间。

**结论**

- 新版在服务端开销上占优：每次操作的 Redis CPU 少 15%～30%，高并发下吞吐高约 20%；当前规模下内存从 201 MB 降到几 MB 到几十 MB。
- 单个请求的延迟没有变化。布隆过滤器只在访问不存在的短码、创建短链接、注册时用到，而且被应用限流挡在上限以下，所以线上看不出跳转变快。
- 这些数据不写进 README 的简历描述。

**同时在真实 Redis 8 上验证了 `bloom_filter.lua`**

- 过滤器不存在时，`contains` 返回 true，`add` 不会建出 key；
- 重复 `reserve` 报错；
- 每批 1000 条和 7000 条的 `MADD` 都正常；
- 临时 key `RENAME` 成正式 key 以后，元素都能查到。

## 遗留问题

- C# 版（`feature/dotnet-port`）已同步这两点保护：写入用 `BF.INSERT ... NOCREATE`，回填先写临时 key 再 `RENAME`。用同一套布隆过滤器端到端脚本测试通过。
- 本机 Redis DB 0 里 Redisson 的四个旧 key 已删除，内存从 387.82 MB 降到 3.82 MB。之后如果在这个 Redis 上运行旧版代码（main 或 `refactor/java-cleanup`），Redisson 会重建空过滤器，已有短链接会全部 404。
- 回填用 JDBC 流式读取，对 ShardingSphere 是 16 个分片的全表扫描。C# 版回填同样规模的 15.8 万条只用了几秒（Java 版只在测试库的 3 条数据上跑过），数据量到千万级时要评估启动时间。压测里单线程 `BF.MADD` 写入 500 万条用了 8.1 秒，这只是 Redis 一侧的耗时，数据库扫描的耗时还没测。
- 内存优势只在当前规模成立。RedisBloom 写满一层就加一层，每层容量翻倍、误判率减半。按这个规则估算：约 6300 万条时总占用超过旧版的 201 MB，1 亿条时约 330 MB。数据量真到了这个级别，要改用更大的初始容量重新 `BF.RESERVE`。
