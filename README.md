# Mochi · 糯记 — V3.0 Android 原生实现（从 0 重建）

这是 `D:\Download\Mochi\v3\MochiAndroid` 的独立 Android 工程，按 V3.0 任务书 S01–S18 从零实现。2026-11-15 起工作区只保留本工程；历史 v1/v2.2 工程与旧备份已清理。

- 包名：`com.mochi.ledger.v3`（路线 B，新包名；debug 为 `com.mochi.ledger.v3.debug`）
- 版本：`3.0.0` / versionCode 1
- 技术栈：Kotlin 2.0.21 + Jetpack Compose（BOM 2024.12.01）+ Room 2.7.1 + KSP
- 最低系统：Android 8.0（API 26），target/compile SDK 35
- 无网络权限、无云同步、无分析 SDK
- 旧 `com.mochi.ledger` 保持安装作为回滚点；旧数据通过「备份与恢复 → 从旧版 Mochi 导入」读取 v2/v3 备份（schema 6/12）

## 构建与测试

```bash
export JAVA_HOME=C:/Users/zerolyx/.jdks/temurin-17.0.20.1
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleRelease   # 需要 keystore.properties；密钥说明见 deliverables/BUILD_INFO_RELEASE.md
# 视觉截图（Robolectric 原生图形）
./gradlew :app:testDebugUnitTest --tests "com.mochi.ledger.ui.MochiScreenshotTest"
```

产物：
- 构建产物：`app/build/outputs/apk/debug/app-debug.apk`、`app/build/outputs/apk/release/app-release.apk`
- 交付副本：`deliverables/Mochi-v3.0.0-release.apk`（已签名；SHA-256 见 `deliverables/SHA256SUMS.txt`）
- debug 副本 `deliverables/Mochi-v3.0.0-debug.apk` 与当前优化版同步更新

## 当前交付范围

| 任务书 | 实现 | 状态 |
|---|---|---|
| S01 首页 | 月度支出 Hero、收入/结余、快速一句话记账、最近流水、分类结构、固定开销提醒 | ✅ |
| S02 全部账单 | 月份切换、搜索、类型/分类/账户/金额筛选、按日分组、多选批量、分批加载 | ✅ |
| S03 记一笔 | 支出/收入/转账、整数分输入、算式、一级网格+二级纵向、账户影响提示、日期快捷、标签、连续记账 | ✅ |
| S04 交易详情 | 金额/分类/账户/来源/资产影响/关联、编辑、复制、退款、报销、删除保护 | ✅ |
| S05 导入 | CSV/XLSX、微信/支付宝识别、方向分类、行内编辑、批量、重复提示、结果页、批次撤销 | ✅ |
| S06 统计 | 八范围 × 五视图、KPI、趋势四形态、分类三形态、商户三维、日历、下钻 | ✅ |
| S07 资产 | 净资产、资产/负债分组、账户详情、转账、余额盘点、归档保护 | ✅ |
| S08 我的 | 账本、分类、标签、预算、固定开销、储蓄、借贷、报销、导入、备份、体检、偏好 | ✅ |
| S09 分类管理 | 一级/二级纵向展开、增改停用、同级上下移、停用恢复 | ✅ |
| S10 账本管理 | 新建、切换、改名、归档、恢复；最后活跃账本保护 | ✅ |
| S11 预算 | 月总预算、分类额度、已用/剩余/超支、按分类汇总 | ✅ |
| S12 固定开销 | 月/周/年规则、开始/结束日期、提前提醒窗口、本期记入/跳过、暂停、幂等 | ✅ |
| S13 储蓄目标 | 目标、进度、暂停/完成/归档、真实转账划拨 | ✅ |
| S14 借还款 | 借出/借入、部分还本、利息单列支出、结清 | ✅ |
| S15 报销 | 原支出保留、部分到账、到账不计普通收入、取消保护 | ✅ |
| S16 数据 | CSV 导出、整库 JSON 备份/恢复（校验+事务回滚）、只读数据体检 | ✅ |
| S17 设置 | 跟随系统/柔光/深夜、日期/金额显示、默认账本、隐私、关于 | ✅ |
| S18 速记 | 一句话文字解析 → 草稿 → 确认表单；截图 OCR/语音未接入，界面明确说明 | 🟡 |

## 财务不变量（代码级）

1. 金额只存整数分（`Long`），显示才转元；统计不使用浮点累加。
2. 账户余额 = 期初 + 开账日之后的 `account_movement`；资产支出为负，信用卡消费欠款为正。
3. 转账只写两条 movement，不计收入/支出；信用卡还款同时减少资产和负债。
4. 导入账单只写 `entry` / `import_batch` / `import_row`，`source=import` 时 `affectsAssets=false`，永不写 movement。
5. 退款必须关联原支出，累计退款不得超过原金额；报销到账不是普通收入。
6. 借入/借出本金不是收入/支出；利息/手续费单独作为支出。
7. 统计只读流水；转账、借还本金、报销到账不计普通收支；退款只冲减本期已关联原支出。
8. 时间范围与分析视图是两个独立维度；默认近 30 天；自定义首尾包含。
9. 备份恢复先完整校验，再在事务中替换；失败回滚并保留旧账本。

## 代码结构

```
app/src/main/java/com/mochi/ledger/
├── data/                 Room 实体、DAO、Repository、导入解析、备份、CSV
│   ├── bill/             TableReader（CSV/XLSX）、BillParser、ImportPlanner
│   └── backup/           MochiBackup（整库 JSON）
├── domain/               Money、AccountingRules、StatsRange、StatsEngine、
│                         QuickEntryParser、AmountExpression、RecurringSchedule
├── ui/
│   ├── components/       主题组件、通用行/卡/按钮/弹窗
│   ├── home/             S01
│   ├── bills/            S02 + 统计下钻
│   ├── entry/            S03
│   ├── detail/           S04
│   ├── import/           S05
│   ├── stats/            S06 + 图表 Canvas
│   ├── assets/           S07
│   ├── me/               S08 + 路由
│   └── manage/           S09–S18
└── ui/theme/             暖纸/松墨绿/柔珊瑚、衬线字阶
```

## 测试与证据

- 129 个单元/契约/UI/性能测试（2 个真实账单用例需 MOCHI_REAL_BILL，默认跳过）：金额、账户方向、转账、退款上限、统计口径、范围边界、导入解析/特殊交易、备份加密与缺表拒绝、旧 v2 备份导入、Room 仓储、v1→v5 全 schema 迁移、首页直达路由、CSV 精度、通知与数据库筛选、应用锁摘要、首页最近流水窗口、关系不变量、设置页重复 key 回归。
- Compose Robolectric 冒烟测试：首页 → 统计 → 财务 → 导入/账本管理直达与返回。
- 真实微信账单验证（本地 gated）：2179 行全部解析，1701 条普通账单导入、0 失败、478 条待处理，账户余额不变；脱敏 fixture 见 `app/src/test/resources/sanitized_wechat_bill.xlsx`。
- Robolectric 截图：`app/build/screenshots/00_home.png`、`01_stats_overview.png`、`02_assets.png`、`03_entry.png`、`07_recurring.png`；模拟器财务页 `09_finance_emulator.png`；开屏浅色/深色 `09_splash.png`、`09_splash_dark.png`。
- 详细对照见 [`docs/ACCEPTANCE_MATRIX.md`](docs/ACCEPTANCE_MATRIX.md)，数据流见 [`docs/IMPLEMENTATION_NOTES.md`](docs/IMPLEMENTATION_NOTES.md)。

## 2026-11-12 全量优化

- 按 `docs/product-handbook-2026-11-11/` 的 48 项任务与三条目标交互完成落地，Room schema 升至 v5。
- 新增：本地草稿、模板管理、记账记忆、回收站、附件、拆分、多账户付款、多币种、信用卡账期、分期计划、跨月搜索、批量修正、金额遮罩/应用锁、应用外备份、桌面快捷方式与小组件。
- 完整记录与验证边界见 [`audit/FULL_OPTIMIZATION_2026-11-12.md`](audit/FULL_OPTIMIZATION_2026-11-12.md)。

## 2026-11-14 深度优化

- 首页最近流水改为数据库 `LIMIT 5` 的 Flow（`EntryDao.observeRecent`），不再观察整本账后 `take(5)`；50K 流水下首页查询从全表降为索引窗口。
- 应用锁摘要升级为 PBKDF2-HMAC-SHA256（120,000 次、16B 随机盐），兼容并自动升级旧 SHA-256 摘要；后台停留 ≥30s 回前台自动重锁，短切不打断；关闭后重新开启会立即锁定，堵住“关一次再开永久放行”的旁路。
- 宽屏（≥600dp）改为左侧固定 NavigationRail + 840dp 正文限宽；手机仍用底栏，副页面不被底栏打断。
- 数据体检的关系不变量从 11 条扩到 51 条只读 SQL（跨账本、缺父级、缺批次、分期/附件/操作日志等），仍只报告不静默删除；迁移测试覆盖 v1→v5 全 schema。
- 修复设置页两个 `item(key="privacy")` 导致的真实崩溃（`IllegalArgumentException: Key "privacy" was already used`），并加 Compose 回归测试。
- 完整记录与验证边界见 [`audit/DEEP_OPTIMIZATION_2026-11-14.md`](audit/DEEP_OPTIMIZATION_2026-11-14.md)。

## 已知限制（必须披露）

- 已在单台小米 23127PN0CC（Android 16）真机用 debug 包抽检：冷启动约 684–703 ms；200% 字体首页/财务页可滚动；TalkBack 可读取趋势图摘要；固定开销通知可到达并点击直达；10k 行账单滚动 janky 2/772（0.26%）。截图仍以 Robolectric 合成数据为主，不代表全部真机手感。
- 已在 Android 15 / API 35 x86_64 模拟器抽检：记一笔默认现金、保存 20 元早餐后首页/统计/财务联动；财务页透支提示正确。模拟器软件 GPU 冷启动约 10.2 s，仅作功能冒烟，不作性能基准。
- 没有官方脱敏微信/支付宝导出文件；解析覆盖合成样本与常见列名，格式变体仍需真实样本验证。
- 固定开销提醒使用 WorkManager 每日检查 + 系统通知，不是精确闹钟；系统省电策略可能延后。
- 截图 OCR、离线语音未接入；界面没有假按钮。
- 备份支持密码加密（PBKDF2 + AES-GCM）；留空仍可导出明文，界面有明确风险提示。明文备份带校验和；自动本地备份每 24h 保留最近 3 份。
- 旧版 v2/v3 备份导入（schema 6/12）已用合成 fixture 测试；尚未用真实 0.2.0/2.2.0 备份验证。
- 旧固定开销中 daily / intervalCount>1 / counterAccountId 规则会导入为暂停状态并给出警告，不静默改期。
- 账单“加载更多”是数据库窗口扩量，不是 Paging3；50K 流水性能待优化。
- V3 表未声明 ForeignKey，仍依赖事务与恢复后行数校验；数据体检新增 51 条关系不变量只读检查与测试，但数据库层没有直接外键约束。
- 日期/金额显示偏好通过全局显示层生效，少数自定义格式（导入时间、账户开账日）仍用固定格式。
- 宽屏已从单列升级为侧栏 + 840dp 正文限宽；仍没有任务书设想的双栏主从（列表与详情同屏）布局。
- Release 已配置签名并产出 APK；密钥已移入 `release-keystore/`（被 `.gitignore` 忽略），仍须立即备份（见 `deliverables/BUILD_INFO_RELEASE.md`）。真机安装 release 包被 MIUI 拒绝（`INSTALL_FAILED_USER_RESTRICTED`），因此 release 仅做签名/哈希校验，功能验收在 debug 包完成；真实备份恢复、平板/TalkBack 全链路仍未验证。
