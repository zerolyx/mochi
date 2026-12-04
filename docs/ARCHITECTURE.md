# 架构说明

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/architecture-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="assets/architecture.svg">
  <img src="assets/architecture.svg" alt="Mochi 分层图：Compose 通过 ViewModel 使用账务规则与 Room 数据层" width="1280">
</picture>

数据怎么存、钱怎么算、写入走哪条路。改动数据层之前请先读完这篇。

## 1. 16 模块分层与依赖装配

Mochi 采用由 `build-logic` Convention Plugins 治理的 16 模块架构，使用 **Hilt + KSP** 完成跨模块依赖注入（已全面演进替代早期单体 `MochiViewModel` 与手工容器）：

| 模块 / 层 | 职责 | 依赖方向 |
| :--- | :--- | :--- |
| `:app` | 应用壳层、`MainActivity`、类型安全 `NavHost`、`AppShellViewModel`、应用锁与 WorkManager | 组合 `:feature:*` 与 `:core:*` |
| `:feature:*`（`home` / `entry` / `bills` / `stats` / `assets` / `import` / `manage`） | 各业务域 Compose 页面与独立 `@HiltViewModel` | 依赖 `:core:data`、`:core:ui`、`:core:designsystem`、`:core:navigation` |
| `:core:ui` / `:core:designsystem` / `:core:navigation` | 通用手账组件、双主题视觉令牌与路由定义 | 依赖 `:core:domain` 与 `:core:data`（仅 UI 契约） |
| `:core:data` | 拆分后的聚合仓储（`LedgerRepository`、`AccountRepository`、`EntryRepository`、`PlanningRepository`、`ImportRepository`、`HealthRepository`）、`MochiSessionState`、统计引擎、导入解析与加密备份 | 依赖 `:core:domain`、`:core:database`、`:core:datastore` |
| `:core:database` | Room 2.7.1 数据库、实体、DAO、`PagingSource` 与 `Migration`（schema v1–v7） | 依赖 `:core:domain` |
| `:core:datastore` | Jetpack DataStore 与 `LegacyPrefsMigrator` | 独立存储抽象 |
| `:core:domain` | 金额、账期模型、基础领域不变量 | **纯 Kotlin，不依赖 Android**，可 JVM 单测 |
| `:benchmark` | Macrobenchmark 与 Release Baseline / Startup Profile 生成 | 观测 `:app` |

`domain/` 与纯 Kotlin 规则不碰 Android `Context`，这是"口径能被测试锁死"的前提：所有核心财务规则都能用普通 JVM 单元测试毫秒级覆盖，不需要真机。

## 2. 数据对象

| 表 | 作用 | 关键字段 |
| :--- | :--- | :--- |
| `ledger` | 交易归属与统计范围 | `name`、`archived` |
| `account` | 资产 / 负债账户 | `type`、`subtype`、`openingBalanceMinor`、`openingDate` |
| `account_movement` | 账户资金流水 | `deltaMinor`、`kind`、`sourceEntryId` |
| `entry` | 账单交易 | `type`、`amountMinor`、`affectsAssets`、`source`、`importBatchId` |
| `category` | 两级分类 | `parentId`、`entryType`、`sortOrder`、`archived` |
| `tag` / `entry_tag` | 账本级标签 | `ledgerId`、多对多 |
| `import_batch` / `import_row` | 导入批次与逐行审计 | 原始行、规范化结果、状态、`undoStatus` |
| `budget_*` | 月预算与分类额度 | `yearMonth` |
| `recurring_*` | 周期规则与本期状态 | `frequency`、`dayOfMonth`、`periodKey` |
| `savings_*` | 储蓄目标与划拨 | 目标账户、真实转账 `entry` |
| `loan_*` | 借贷本金与还款 | 本金、利息、还款流水 |
| `reimbursement_*` | 报销申请与到账 | 原支出、已到账 |

金额全部 `Long` 分。数据库当前 schema v7，`core/database/schemas/` 保留 v1–v7 快照；未启用 destructive migration，结构变更必须写显式 `Migration` 并补迁移测试。

## 3. 账户余额

```
资产余额 = openingBalanceMinor + Σ movement.deltaMinor
           （只累计 occurredAt >= openingDate 的 movement）
负债余额（欠款）同样公式
净资产   = 资产合计 − 负债合计
```

方向矩阵（`AccountMath.delta`）：

| 操作 | 资产账户 | 负债账户 |
| :--- | :--- | :--- |
| 支出 / 借出 | −金额 | +金额（欠款增加） |
| 收入 / 借入 / 报销到账 / 退款 | +金额 | −金额（欠款减少） |
| 转账转出 | −金额 | +金额 |
| 转账转入 | +金额 | −金额（还款） |
| 余额盘点 | 差额 `adjustment` | 差额 `adjustment` |

余额盘点只写 `kind=adjustment` 的 movement，**不修改** `openingBalanceMinor`——期初是历史事实，不该被"调平"覆盖。

## 4. 交易写入流程

`EntryRepository.addEntry`（经由 `:core:data` `AccountingCore` 事务链路）：

1. 读取并校验主账户 / 对方账户。
2. `AccountingRules.validate`：金额 > 0、转账两端不同、收入只能进资产账户、转账必须影响资产。
3. 校验分类存在、未停用、方向匹配。
4. 退款上限：同一原支出的累计退款不得超过原金额。
5. 判定 `affectsAssets`：转账强制 `true`；`source=import` 强制 `false`；其余按用户是否选择了真实账户。
6. 插入 `entry`；若 `affectsAssets`，逐条插入 `account_movement`；插入标签关联。
7. 全过程在**同一个 Room 事务**内完成。

## 5. 导入与资产隔离

- `TableReader` 只负责把 CSV / XLSX 变成字符串矩阵（CSV 支持引号与逗号，UTF-8 / GB18030 回退）。
- `BillParser` 负责表头、时间、金额、方向、特殊类型、分类建议与重复提示；解析不出来也保留原始行。
- `ImportPlanner` 给每行定状态：`ready` / `pending` / `duplicate`，默认全部选中，不静默丢弃。
- `commitImport` 只写 `entry`、`import_batch`、`import_row`；因为 `source=import`，`affectsAssets=false`，`account_movement` 一定为空。**导入不改余额**是结构保证，不是提示语。
- 撤销批次删除该批 `entry`，写入 `import_row.undoStatus=undone`，保留原始状态与 `entryId` 供审计。

## 6. 统计口径

`StatsEngine` 输入当前窗口与上一窗口的交易：

- 支出 = 普通支出 − 本期已关联原支出的退款；未关联或关联往期的退款单列提示，不静默冲减本月。
- 收入 = 普通收入；退款、报销到账、借入**不算**收入。
- 转账、借入 / 借出本金、还款本金不计普通收支。
- 时间范围由 `StatsRange` 决定，分析视图只决定展示方式——两个维度互不干扰。
- 趋势按日 / 周 / 月聚合；分类最多 6 类 + 其他；商户按金额 / 次数 / 均价；日历区分"未记账"与"零支出"；时段只用 `timeKnown=true` 的记录。
- 图表中分类、商户、趋势、星期、时段的合计必须与 KPI 支出合计一致，`StatsEngineTest` 断言。

## 7. 备份与恢复

`MochiBackup`：

1. 导出：按固定表清单 `SELECT *`，值按 SQLite 类型写 JSON（BLOB 用 Base64），可选用密码加密（PBKDF2 + AES-GCM）。
2. 恢复：先校验 `schema`、`app=mochi`、核心表存在、`ledger` 非空与校验和；再在事务里删除并插入所有表。
3. 任一表写入失败即抛错，Room 事务回滚，旧账本保持不变。
4. 恢复是**替换整库**操作；留空密码导出的备份为明文，包含全部个人账务。

## 8. 页面与状态

- 四个主 tab：首页、统计、资产、我的；全部账单、详情、记账、导入与各管理页均由类型安全 Navigation Compose 路由驱动，各由独立 `@HiltViewModel` 管理状态。
- 全局会话状态（当前账本、账期月份、三态主题、应用锁、显示风格）由 `:core:data` 的 `MochiSessionState` 与 `:core:datastore` 持久化协调；旧版 `mochi_prefs` 会在启动时通过 `LegacyPrefsMigrator` 无损迁移。
- 统计的范围 / 视图 / 指标 / 图表类型保存在界面可恢复状态中，切 tab 返回后仍在。
- 主题三态持久化；日期与金额显示偏好通过 `DisplayStyle` 全局显示层生效。

## 9. 已知缺口

- 数据库层未声明 `ForeignKey`，完整性依赖事务、恢复后行数校验与只读数据体检（51 条关系不变量）。
- 少数固定格式（导入时间、账户开账日）不跟随日期 / 金额显示偏好。
