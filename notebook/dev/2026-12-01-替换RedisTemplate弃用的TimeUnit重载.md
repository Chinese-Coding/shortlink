# 替换 RedisTemplate 弃用的 TimeUnit 重载

## 背景

编译时出现警告：`expire(key, timeout, TimeUnit)` 和 `opsForValue().set(key, value, timeout, TimeUnit)` 在 Spring Data Redis 4.2.0 中已弃用（Deprecated in Java）。项目里 `GroupServiceImpl`、`GroupOwnershipVerifierImpl` 已经使用了新写法 `Expiration.from(...)`。

## 方案

把 `(timeout, TimeUnit)` 两个参数换成 `Expiration.from(timeout, TimeUnit)`，数值和单位不变，与已有写法保持一致。`ValueOperations` 还提供 `set(K, V, Duration)`，这里没有采用，目的是保持统一。

## 影响范围

共 12 处调用（`expire` 6 处，`set` 6 处）：

- `common/filter/UserTransmitFilter.kt`：`expire` 3 处
- `service/impl/UserServiceImpl.kt`：`expire` 3 处，`set` 2 处
- `service/impl/LinkServiceImpl.kt`：`set` 3 处
- `service/impl/TokenServiceImpl.kt`：`set` 1 处

不涉及数据库变更和配置变更，过期时间的数值和单位不变。

## 测试

在基于 HEAD 的干净工作树里只套用本次改动，使用 sdkman 的 Java 25 执行 `mvn test`，结果 `BUILD SUCCESS`。编译警告里 Redis 相关的弃用提示消失。没有连接真实 Redis 验证过期时间。

## 遗留问题

- `mcp/ShortLinkMcpServer.kt` 里 `McpSchema.CallToolResult` 构造函数的 3 处弃用警告未处理，与 Redis 无关。
- 工作区里还有其他未提交的格式化和代码检查改动，不属于本次提交。
