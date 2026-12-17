# Redis 数据与过期规则

本文记录项目代码定义的 Redis 键及其保留规则。表中的 TTL 是应用设置的期限，运行中的键会随时间变化，部分默认值也可以通过部署配置覆盖。

## 短链接访问统计

| Redis 键 | 保存内容 | 保留规则 |
| --- | --- | --- |
| `short-link:stats-stream` | 短链访问事件。Redis 同时为消费者组维护待确认列表（PEL） | Stream 没有固定 TTL，每 5 分钟执行一次裁剪。存在 Pending 时，保留最老的 Pending 消息及其后的消息。没有 Pending 时，保留最近 3,000 条已投递消息作为缓冲，以及尚未投递的消息。 |
| `short-link:stats:uv:*`、`short-link:stats:uip:*` | 单条短链的每日 UV、UIP HyperLogLog，以及对应日期槽位的活跃短链集合 | 键首次写入时设置 **24 小时** TTL，后续访问不会续期。 |
| `short-link:stats:hll-delta:*` | 每条消息的 UV、UIP 增量，供数据库写入失败后重试复用 | 数据库事务提交后主动删除，**7 天**是兜底期限。 |
| `short-link:idempotent:*` | 消息的消费状态 | 处理中 **2 分钟**，已完成 **4 分钟**。 |
| `short-link:stats-stream:recover-cursor` | Pending 恢复任务下一轮扫描的起点 | 无 TTL，每轮按 Redis 返回的游标推进。 |

正常消费时，消息被投递后进入 PEL，收到 `ACK` 后移出 PEL。恢复任务每 30 秒巡检一次，用 `XAUTOCLAIM` 重新认领已空闲至少 2 分钟的消息。这个门槛决定什么时候可以重试。消息正文按 Stream 的裁剪规则保留，已入库的访问明细和历史统计保存在 PostgreSQL。

相关实现见 [统计写入](src/main/java/dev/haotangyuan/shortlink/mq/consumer/LinkStatsSaver.java)、[HLL 增量脚本](src/main/resources/lua/hll_count_add_delta.lua)、[幂等标记](src/main/java/dev/haotangyuan/shortlink/mq/idempotent/MessageQueueIdempotentHandler.kt)、[Pending 恢复](src/main/java/dev/haotangyuan/shortlink/mq/task/PendingMessageRecoveryTask.java)、[Stream 清理任务](src/main/java/dev/haotangyuan/shortlink/mq/task/StreamCleanupTask.kt)和[裁剪脚本](src/main/resources/lua/stream_trim_minid.lua)。

## 跳转缓存与其他业务数据

| Redis 键或结构 | 保存内容 | 保留规则 |
| --- | --- | --- |
| `short-link:goto:*` | 短链到目标 URL 的映射 | 有有效期的短链按剩余有效时间设置，永久短链的缓存约 **30 天**。 |
| `short-link:is-null:goto_*` | 查过但找不到或已过期的短链，避免重复查库 | **30 分钟**。 |
| `short-link:session:*`、`short-link:login:*`、`short-link:user-gids:*` | 登录会话、用户登录令牌索引、用户分组索引 | 默认 **30 分钟**，可用 `SHORTLINK_SESSION_TTL` 配置。管理员会话验证成功时会刷新这些已有键的 TTL。 |
| `short-link:api-token-h:*` | API 令牌哈希到用户名的映射 | 有期限的令牌按剩余有效时间设置。永久令牌映射无 TTL，吊销时主动删除。 |
| `short-link:user-flow-risk-control:*` | 用户请求限流滑动窗口内的访问时间 | 默认 **5 秒**，每次限流检查时刷新。 |
| `short-link:allocation:global` | 短码全局号段分配进度 | 无 TTL。 |
| `userRegisterCachePenetrationBloomFilter`、`shortUriCreateCachePenetrationBloomFilter` | 用于判断用户名或短链是否可能存在的布隆过滤器 | 无应用设置的 TTL。程序启动时初始化或复用过滤器。 |

相关实现见 [键名定义](src/main/java/dev/haotangyuan/shortlink/common/constant/RedisKeyConstant.kt)、[跳转缓存](src/main/java/dev/haotangyuan/shortlink/service/impl/LinkServiceImpl.java)、[登录续期](src/main/java/dev/haotangyuan/shortlink/common/filter/UserTransmitFilter.kt)、[API 令牌](src/main/java/dev/haotangyuan/shortlink/service/impl/TokenServiceImpl.java)、[限流脚本](src/main/resources/lua/user_flow_risk_control.lua)、[短码分配](src/main/java/dev/haotangyuan/shortlink/toolkit/ShortCodeUtil.kt)、[布隆过滤器配置](src/main/java/dev/haotangyuan/shortlink/common/config/RBloomFilterConfiguration.kt)和[默认配置](src/main/resources/application.yaml)。
