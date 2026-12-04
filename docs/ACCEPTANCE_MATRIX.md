# V3.0 Android 验收矩阵（v3 重建工程）

日期：2026-11-02，R1 更新 2026-11-04，优化版更新 2026-11-08。状态基于当前工作区源码、92 项本地自动化测试、Robolectric 截图与单台小米 23127PN0CC 真机抽检（debug 包）；release 安装被 MIUI 拒绝，平板与 TalkBack 全链路仍未覆盖。R1 详见 `audit/R1_Rectification_Report.md`。

| # | 验收项 | 状态 | 证据 / 边界 |
|---|---|---|---|
| S01 | 首页月度概览、月份切换、账本切换、快速一句话记账、最近流水、分类结构、空态 | ✅ | `HomeScreen.kt`；`MochiAppSmokeTest.homeAndStatsTabsRenderWithSeededLedger` |
| S02 | 全部账单：搜索、类型/分类/账户/金额筛选、按日分组、每日小计、多选、批量改分类/删除、分批加载 | ✅ | `BillsScreen.kt`；`MochiRepositoryTest` 账户/退款用例；无设备滚动性能测量 |
| S03 | 记一笔：类型→金额→事项→保存一屏、整数分键盘、算式、分类底部纵向二级、账户影响提示、日期快捷、标签、连续记账、未保存返回确认 | ✅ | `EntryScreen.kt`；`AmountExpression` 测试；`03_entry.png`、`03b_entry_category.png` |
| S04 | 交易详情：字段、来源、资产影响、关联退款/报销、编辑/复制/删除保护 | ✅ | `DetailScreen.kt`；退款上限由 `MochiRepositoryTest.refundCannotExceedOriginalAndReturnsMoney` 覆盖 |
| S05 | 导入：CSV/XLSX、表头识别、方向/特殊类型、待确认、疑似重复、行内编辑、批量、结果、撤销、账户映射；**只写账本、不改资产** | ✅ | `TableReader.kt`、`BillParser.kt`、`ImportPlanner.kt`、`ImportScreen.kt`；`ImportParserTest`、`MochiRepositoryTest`（含 `importedSpecialTypesNeverTouchAssets`、`undoImportOnlyRemovesLedgerRowsAndNeverAssets`） |
| S06 | 统计范围 × 分析视图分离、默认近 30 天、八范围、一主三辅 KPI、趋势首屏可见、分类/商户/日历、下钻 | ✅ | `StatsRange.kt`、`StatsEngine.kt`、`StatsScreen.kt`、`StatsCharts.kt`、`BillDrillScreen.kt`；`StatsRangeTest`、`StatsEngineTest`、`01_stats_overview.png` |
| S07 | 资产：净资产、资产/负债分组、账户详情、转账、余额盘点、归档保护 | ✅ | `AssetsScreen.kt`；`MochiRepositoryTest` 信用卡/转账/盘点/归档用例 |
| S08 | 我的：账本、分类、标签、预算、固定开销、储蓄、借贷、报销、导入、导出、备份、体检、偏好 | ✅ | `MeScreen.kt` + `ui/manage/*` |
| S09 | 分类管理：纵向一级/二级、增改停用、同级上下移、停用恢复 | ✅ | `CategoriesScreen.kt`；重复名称由 Repository 校验 |
| S10 | 账本管理：新建/切换/改名/归档/恢复；最后活跃账本保护 | ✅ | `LedgersScreen.kt`；`MochiRepositoryTest.lastLedgerCannotBeArchived` |
| S11 | 预算：月总预算、分类额度、已用/剩余/超支 | ✅ | `BudgetScreen.kt`；`StatsEngineTest.budgetProgressIsComputedFromNetExpense` |
| S12 | 固定开销：月/周/年、开始/结束日期、提醒窗口、本期记入/跳过、暂停、幂等、系统通知 | 🟡 | `RecurringScreen.kt`、`RecurringSchedule.kt`、`RecurringReminderWorker.kt`；`MochiRepositoryTest.budgetAndRecurringAreIdempotent`、`RecurringReminderPlannerTest`。系统通知已在小米真机验证到达/点击；每日检查不是精确闹钟 |
| S13 | 储蓄目标：目标、进度、暂停/完成/归档、真实转账划拨 | ✅ | `SavingsScreen.kt`；`MochiRepositoryTest.savingsAllocationIsARealTransfer` |
| S14 | 借还款：借出/借入、部分还本、利息单列、结清 | ✅ | `LoanScreen.kt`；`MochiRepositoryTest.loanPrincipalMovesAccountButNotIncome` |
| S15 | 报销：原支出保留、部分到账、到账不计普通收入、取消保护 | ✅ | `ReimbursementScreen.kt`；`MochiRepositoryTest.reimbursementReceiptIsNotIncome` |
| S16 | 数据：CSV 导出（含标签/流水 ID/时间精度）、整库 JSON 备份/恢复、校验和、设置与模板、自动备份、只读体检 | ✅ | `CsvExporter.kt`、`MochiBackup.kt`、`LocalBackupWorker.kt`、`BackupScreen.kt`、`HealthScreen.kt`；`MochiBackupTest`、`CsvExporterTest` |
| S17 | 设置：跟随系统/柔光/深夜、日期/金额显示、默认账本、隐私、关于 | 🟡 | `SettingsScreen.kt`；主题持久化；日期/金额偏好覆盖主流水与统计标签，少数自定义格式仍固定 |
| S18 | 速记：一句话文字解析 → 草稿 → 确认表单；截图 OCR/语音 | 🟡 | `OcrScreen.kt`、`QuickEntryParser.kt`；`QuickEntryParserTest`。OCR/语音未接入，界面明确说明，不做假按钮 |

## V3.0 统计专项

| 项 | 状态 | 证据 |
|---|---|---|
| 八种范围（近7/30/90、本月、上月、近半年、本年、自定义） | ✅ | `StatsRangeType.entries`；`StatsRangeTest` |
| 自定义首尾包含、结束早于开始被阻止 | ✅ | `StatsRange.window` 抛错；`StatsRangeTest.customRangeIncludesBothEndsAndRejectsReversedDates` |
| 范围变化同步 KPI/趋势/分类/商户/日历 | ✅ | `StatsScreen` 以 `range` 为 key 重新加载；`StatsEngineTest` 合计一致性 |
| 范围与视图两组独立控件 | ✅ | 头部范围胶囊 + 分析视图胶囊分离 |
| 主 KPI + 收入/结余/日均轻量行 + 上期对比 | ✅ | `KpiBlock`、`StatsEngine`；上期为 0 显示“上期无数据” |
| 趋势：支出/收入/结余 × 面积/折线/柱状/收支对比 | ✅ | `TrendChart`；`StatsEngineTest.bucketsCategoriesAndMerchantsSumToKpi` |
| 分类：默认排行条形（前 5 类 + 其他）；环形/树图可切换；点击下钻 | ✅ | `CategoryCard`、`CategorySummary`；`BillDrillScreen` |
| 商户：金额/次数/均价排序 + 下钻 | ✅ | `MerchantCard`；`StatsEngineTest` |
| 日历热力 + 选中日 + 星期/时段 | ✅ | `CalendarHeatmap`、`WeekdayBars`、`HourBars`；缺少时间提示 |
| 图表合计 = 明细合计 | ✅ | `StatsEngineTest` 断言支出/收入等于趋势、分类、商户、星期、时段合计 |
| 转账/借贷本金/报销到账不计收支 | ✅ | `StatsEngineTest.cashflowExcludesTransfersLoansAndReimbursements` |
| 退款只冲减本期关联原支出 | ✅ | `StatsEngineTest.previousPeriodRefundDoesNotSilentlyReduceCurrentMonth` |
| 空数据不画假趋势 | ✅ | `StatsScreen` 空态；`StatsEngineTest.emptyRangeDoesNotFabricateData` |
| 下钻继承日期与筛选 | ✅ | `BillDrillScreen` 继承 range + category/merchant/account/source/type |

## 导入专项

| 项 | 状态 | 证据 |
|---|---|---|
| 文件选择、12 MiB 上限、文件名 | ✅ | `ImportScreen` SAF；`TableReader` |
| CSV 引号/逗号、UTF-8/GB18030 回退 | ✅ | `TableReader.decodeText`、`parseCsv`；`ImportParserTest` |
| XLSX sharedStrings/inlineStr/数字单元格 | ✅ | `TableReader.readXlsx`；`ImportParserTest.xlsxSharedStringsAndNumericCellsAreRead` |
| 微信/支付宝表头与平台识别 | ✅ | `BillParser.detectPlatform` |
| 方向/特殊类型/金额符号/待确认 | ✅ | `BillParser.classifyType`；`ImportParserTest` |
| 默认保留/预选、重复提示、不静默删除 | ✅ | `ImportPlanner`；`ImportParserTest.plannerKeepsUnknownAndDuplicateRowsVisible` |
| 行内编辑类型/分类、批量未识别设方向 | ✅ | `ImportScreen.PreviewStage` |
| 固定底栏“可导入/待确认/资产不变” | ✅ | `PreviewStage` 底栏 |
| 提交只写账单、不写 movement | ✅ | `commitImport` 传 `affectsAssets=false`；`MochiRepositoryTest.importCommitWritesBillsOnlyAndUndoRemovesThem` |
| 结果计数、批次撤销、撤销保留审计 | ✅ | `ImportCommitResult`、`undoImport`、`ImportRowEntity.undoStatus` |
| 官方真实文件变体 | ⚪ | 没有官方脱敏样本，只用合成样本 |
| 10k 行真机性能 | 🟡 | 临时 10,178 行 debug 库抽检：冷启动 684–703 ms；账单滚动 772 帧、janky 2 帧（0.26%）、99th 40 ms；账单首屏 200 条 + 加载更多；统计页可加载但未做逐页基准 |

## 数据与安全

| 项 | 状态 | 证据 |
|---|---|---|
| 金额整数分 | ✅ | `Money`；`MoneyAndAccountingTest` |
| 写操作事务化 | ✅ | `MochiRepository` 全部 `withTransaction`；无 destructive migration |
| 导入/资产隔离 | ✅ | `insertEntryLocked` 对 `source=import` 强制 `affectsAssets=false` |
| 退款上限 | ✅ | `validateRefundGuard`；仓储测试 |
| 账户开账日边界 | ✅ | `AccountDao` 余额/净资产按 `openingDate` 过滤 |
| 备份恢复损坏保护 | ✅ | `MochiBackup.restore` 先校验再事务；`MochiBackupTest.invalidBackupDoesNotClearCurrentData` |
| 无 INTERNET 权限 | ✅ | `AndroidManifest.xml` 未声明 |
| 真机设备 SQL / 真机交互 | 🟡 | 小米 23127PN0CC 完成导入 8 行→预览→确认→结果→撤销；DB `entry=8→0`、`account_movement=0`、`affectsAssets=0`、仅日期 `timeKnown=0`；另完成 debug 包冷启动、200% 字体、10k 行滚动抽检；平板/TalkBack 全链路未测 |
| 系统通知提醒 | ✅ | WorkManager 每日检查 + `POST_NOTIFICATIONS` 渠道 + 点击直达；Robolectric 单测通过；小米真机已验证通知到达、点击进入固定开销页；仍非精确闹钟 |
| OCR / 离线语音 | ⚪ | 未接入，界面明确说明 |
| Release 签名 | ✅ | 2026-11-08 重建 `deliverables/Mochi-v3.0.0-release.apk`；证书 SHA-256 `b6756b66...1e6fa8`；MIUI 安装被拒，未做 release 真机功能验收 |

## 自动化清单

- 92 个 JVM/Robolectric 测试：`MoneyAndAccountingTest`、`StatsRangeTest`、`StatsEngineTest`、`QuickEntryParserTest`、`MochiRepositoryTest`、`ImportParserTest`、`MochiBackupTest`、`CsvExporterTest`、通知测试。
- Compose 冒烟：`MochiAppSmokeTest`（首页 → 统计 → 财务）。
- 截图：`MochiScreenshotTest` 输出 `app/build/screenshots/00_home.png`、`01_stats_overview.png`、`02_assets.png`、`03_entry.png`、`07_recurring.png`；模拟器财务页 `09_finance_emulator.png`。
- 命令：`./gradlew :app:testDebugUnitTest :app:assembleDebug`；截图加 `--tests "com.mochi.ledger.ui.MochiScreenshotTest"`。
