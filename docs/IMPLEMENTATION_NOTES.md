# 实现说明：数据流、财务口径与关键边界

## 1. 数据对象

| 表 | 作用 | 关键字段 |
|---|---|---|
| `ledger` | 交易归属与统计范围 | `name`、`archived` |
| `account` | 资产/负债账户 | `type`、`subtype`、`openingBalanceMinor`、`openingDate` |
| `account_movement` | 账户资金流水 | `deltaMinor`、`kind`、`sourceEntryId` |
| `entry` | 账单交易 | `type`、`amountMinor`、`affectsAssets`、`source`、`importBatchId` |
| `category` | 两级分类 | `parentId`、`entryType`、`sortOrder`、`archived` |
| `tag` / `entry_tag` | 账本级标签 | `ledgerId`、多对多 |
| `import_batch` / `import_row` | 导入批次与逐行审计 | 原始行、规范化结果、状态、`undoStatus` |
| `budget_*` | 月预算与分类额度 | `yearMonth` |
| `recurring_*` | 周期规则与本期状态 | `frequency`、`dayOfMonth`、`periodKey` |
| `savings_*` | 储蓄目标与划拨 | 目标账户、真实转账 entry |
| `loan_*` | 借贷本金与还款 | 本金、利息、还款流水 |
| `reimbursement_*` | 报销申请与到账 | 原支出、已到账 |

金额全部 `Long` 分。数据库版本 3，未启用 destructive migration；后续 schema 变化必须显式迁移。

## 2. 账户余额

```
资产余额 = openingBalanceMinor + Σ movement.deltaMinor
           （只累计 occurredAt >= openingDate 的 movement）
负债余额（欠款）同样公式。
净资产 = 资产合计 − 负债合计
```

方向矩阵（`AccountMath.delta`）：

| 操作 | 资产账户 | 负债账户 |
|---|---|---|
| 支出 / 借出 | −金额 | +金额（欠款增加） |
| 收入 / 借入 / 报销到账 / 退款 | +金额 | −金额（欠款减少） |
| 转账转出 | −金额 | +金额 |
| 转账转入 | +金额 | −金额（还款） |
| 余额盘点 | 差额 adjustment | 差额 adjustment |

余额盘点只写 `kind=adjustment` 的 movement，不修改 `openingBalanceMinor`。

## 3. 交易写入流程

`MochiRepository.insertEntryLocked`：

1. 读取并校验主账户/对方账户。
2. `AccountingRules.validate`：金额 > 0、转账两端不同、收入只能进资产账户、转账必须影响资产。
3. 校验分类存在、未停用、方向匹配。
4. 退款上限：同原支出累计退款不得超过原金额。
5. 判断 `affectsAssets`：
   - 转账强制 true；
   - `source=import` 强制 false；
   - 其他：用户选了真实账户才 true。
6. 插入 `entry`；若 affectsAssets，再逐条插入 `account_movement`；插入标签关联。
7. 全部在一个 Room 事务内。

## 4. 导入与资产隔离

- `TableReader` 只负责把 CSV/XLSX 变成字符串矩阵。
- `BillParser` 负责表头、时间、金额、方向、特殊类型、分类建议、重复提示；解析不出来也保留行。
- `ImportPlanner` 给每行定状态：`ready` / `pending` / `duplicate`，默认全部选中。
- `commitImport` 只写 `entry`、`import_batch`、`import_row`，调用 `insertEntryLocked` 时 `source=import`，因此 `affectsAssets=false`，`account_movement` 一定为空。
- 撤销批次删除该批 `entry`，写入 `import_row.undoStatus=undone`，保留原始状态和 entryId 供审计。

## 5. 统计口径

`StatsEngine` 输入窗口内的交易与上一窗口交易：

- 支出 = 普通支出 − 本期已关联原支出的退款；未关联/关联往期的退款单列提示，不静默冲减。
- 收入 = 普通收入；退款、报销到账、借入不算收入。
- 转账、借入/借出本金、还款本金不计普通收支。
- 时间范围由 `StatsRange` 决定；分析视图只决定展示方式。
- 趋势按日/周/月聚合；分类最多 6 类 + 其他；商户按金额/次数/均价；日历区分未记账和零支出；时段只用 `timeKnown=true` 的记录。
- 图表的分类/商户/趋势/星期/时段合计与 KPI 支出合计一致，`StatsEngineTest` 断言。

## 6. 备份恢复

`MochiBackup`：

1. 导出：按固定表清单 `SELECT *`，值按 SQLite 类型写入 JSON（BLOB 用 Base64）。
2. 恢复：先校验 `schema=1`、`app=mochi`、核心表存在、`ledger` 非空；再在事务里删除并插入所有表。
3. 任一表写入失败抛错，Room 事务回滚，旧账本保持不变。
4. 备份未加密，包含个人账务；恢复会替换整库。

## 7. 页面与状态

- 四个主 tab：首页、统计、资产、我的；全部账单、详情、记账、导入、各管理页为全屏二级页。
- 返回：`MochiApp` 用 `BackHandler` 关闭当前二级页；管理页内部路由也有返回。
- 月度状态在 `MochiViewModel.month`；账本选择持久化到 `SharedPreferences`。
- 统计范围/视图/指标/图表类型保存在 `StatsScreen` 的 `rememberSaveable`；切换 tab 后页面重建但选择仍在（Compose 状态按调用点保存）。
- 主题三态持久化；日期/金额显示偏好通过 `DisplayStyle` 全局显示层生效。

## 8. 已知缺口

- 真机/模拟器、系统字号、平板双栏、系统通知、OCR/语音、官方账单样本、签名发布均未完成。
- 日期/金额偏好对少数固定格式（导入时间、账户开账日）不生效。
- 备份未加密。
