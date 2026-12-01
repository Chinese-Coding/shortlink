# 拆分 common.web 包到 filter 与 exception

## 背景

`common.web` 包里混放了 4 个 Servlet Filter 和 1 个全局异常处理器，职责不清。按类型拆开后，过滤器集中在 `common.filter`，异常处理器和异常类放在一起。

## 方案

使用 `git mv` 移动文件，Git 能识别为重命名，历史保留。只改包名和引用，不改任何逻辑。

| 类 | 原包 | 新包 |
|---|---|---|
| `ApiTokenAuthFilter` | `common.web` | `common.filter` |
| `RateLimitFilter` | `common.web` | `common.filter` |
| `UserFlowRiskControlFilter` | `common.web` | `common.filter` |
| `UserTransmitFilter` | `common.web` | `common.filter` |
| `GlobalExceptionHandler` | `common.web` | `common.convention.exception` |
| `RateLimitFilterTest`、`UserFlowRiskControlFilterTest` | `common.web`（test） | `common.filter`（test） |

`GlobalExceptionHandler` 放进已有的 `common.convention.exception`，与 `ClientException` 等异常类同包，因此删掉了它对这些类的 import。移动后 `common/web` 目录为空，已删除。

## 影响范围

- 源码：上表中的 5 个类和 2 个测试类，改了 `package` 声明。
- `common/config/UserConfiguration.kt`：3 条 import 改为 `common.filter`。
- 文档：
  - `notebook/intro/核心架构.md` 的类表。原有的 `FlowLimitFilter`、`AuthInterceptor` 在代码里不存在，一并改成 `UserFlowRiskControlFilter`、`UserTransmitFilter` / `ApiTokenAuthFilter`。
  - `REDIS.md` 中 `UserTransmitFilter` 的链接。
- 不涉及数据库变更和配置变更。组件扫描范围不变，过滤器的注册和顺序不变。

## 测试

使用 sdkman 的 Java 25 执行：

```
mvn -Dtest='RateLimitFilterTest,UserFlowRiskControlFilterTest,LinkServiceImplTest' test
```

结果：编译通过，3 个测试类通过。系统默认 Java 是 21，需要指定 `JAVA_HOME`。

## 遗留问题

- 没有启动应用验证过滤器链的实际注册顺序。注册逻辑没改，只改了 import，风险较低。
- `REDIS.md` 里其他链接仍指向旧的 `.java` 路径（如 `LinkServiceImpl.java`、`TokenServiceImpl.java`），本次未处理。
- `notebook/intro/ShortLink项目技术文档.md` 里没有写包名，未改动。
- 本次改动与“清理配置类中展开的 Lombok 方法”混在同一个工作区，提交时需要分开。
