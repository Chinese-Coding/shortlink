# UserContext 新增 requireUsername

## 背景

`UserContext.getUsername()` 返回 `String?`。这个可空类型是合理的：`UserContext` 是全局静态的 `ThreadLocal`，`UserTransmitFilter` 只覆盖 `/api/short-link/admin/*`，而且对 login、register、logout 等白名单路径不设置用户名。Stream 消费者、定时任务、AI 工具线程也都不经过 filter。编译器无法知道“某段代码只会在已登录请求里执行”。

问题在于调用方各写各的处理：

- `TokenServiceImpl`、`AiSessionServiceImpl` 抛 `NullPointerException("用户未登录")`，经全局异常处理后变成系统错误。
- `GroupServiceImpl`、`GroupOwnershipVerifierImpl`、`SuperAdminServiceImpl` 抛 `ClientException("用户未登录")`。
- `GroupServiceImpl` 的 update/delete/sort/list 直接把可空值传给 `.eq(GroupDO::username, ...)`，为 null 时静默查出空结果，不报错。

## 方案

- `UserContext` 新增 `requireUsername(): String`（`@JvmStatic`）：用户名为 null 或空白时抛 `ClientException(USER_TOKEN_FAIL)`（A000200 “用户身份验证失败”）。
- `getUsername(): String?` 保留，用于本来就要处理“无用户”的代码。
- 必须登录的业务代码统一改用 `requireUsername()`，返回值非空，错误码一致。
- `GroupServiceImpl.deleteGroup` 在方法开头取一次用户名，避免 catch 块里再次调用时抛异常、覆盖原始错误。

保留 `getUsername()` 的调用点及原因：

| 位置 | 原因 |
|---|---|
| `UserFlowRiskControlFilter`、`PermissionInterceptor` | 显式处理 null |
| `AiChatController` | SSE 流需要发送 error 事件，不能直接抛异常 |
| `StatsTools`、`InsightTools` | 保存和恢复之前的上下文 |
| `LinkServiceImpl.createLink` | 需要判断 public 匿名用户 |
| `UserServiceImpl.getByUsername`、`updateByUsername` | null 会进入“无权…”分支 |

## 影响范围

- `common/biz/user/UserContext.kt`
- `service/impl/TokenServiceImpl.kt`
- `service/impl/AiSessionServiceImpl.kt`
- `service/impl/GroupServiceImpl.kt`
- `service/impl/SuperAdminServiceImpl.kt`
- `common/biz/user/GroupOwnershipVerifierImpl.kt`

不涉及数据库或配置变更。

行为变化：

- 未登录访问 Token、AI 会话接口，原来是 NPE 导致的系统错误，现在返回客户端错误 A000200。
- 原来返回“用户未登录”的地方，现在返回“用户身份验证失败”。前端如果按文案判断需要同步修改。
- 分组的更新、删除、排序、列表在无用户名时直接报错，不再静默返回空结果或“分组不存在”。

## 测试

使用 sdkman 的 Java 25 执行：

```
mvn -Dtest='PermissionInterceptorTest,StatsToolsTest,GroupServiceImplTest,AiSessionServiceImplTest,TokenServiceImplTest,UserFlowRiskControlFilterTest,SuperAdminServiceImplTest,UserServiceImplTest,LinkServiceImplTest' test
```

结果：39 个测试全部通过。

## 遗留问题

- 没有为 `requireUsername()` 单独补单元测试，也没有启动应用用未登录请求验证返回体。
- `GroupOwnershipVerifierImpl` 里的 todo 提出用拦截器统一处理登录校验，本次未做。
