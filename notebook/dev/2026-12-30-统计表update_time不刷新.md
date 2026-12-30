# 统计表 update_time 不刷新

## 背景

6 张统计表用手写的 `INSERT ... ON CONFLICT ... DO UPDATE SET` 累加计数，冲突分支没有更新 `update_time`。自动填充管不到手写 SQL。

## 方案

在 6 个 Mapper 的冲突分支里加 `update_time = NOW()`。

## 影响范围

`dao/mapper/Link{Access,Browser,Device,Locale,Network,Os}StatsMapper.kt`，无数据库结构和配置变更。

## 测试

- `mvn clean package`：116 个测试通过。
- 本地访问两次短链接：access、browser、device、network、os 表各 1 行，`update_time` 晚于 `create_time`。
- locale 表出现 2 行（见遗留问题）。用非空 `adcode` 在事务中直接执行同样的语句后回滚：合并为 1 行，`update_time` 刷新。

## 遗留问题

- `t_link_locale_stats` 的唯一约束包含 `adcode`。代码里只有高德客户端给 `adcode` 赋值，默认的 `local` 解析下 `adcode` 为 `NULL`。`NULL` 互不相等，所以每次访问都插入新行。本地库现有的地区记录 `adcode` 全部为 `NULL`。已在后续提交中修复，见 `2026-12-30-地区统计重复插入.md`。历史重复行未合并。
