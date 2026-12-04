# Mochi · 糯记 — 工程优化与架构升级蓝图（Phase 0 → Phase 6）

> 文档生成日期：2026-12-03 ｜ 定位：纯本地、零网络权限、可复现构建的开源个人记账软件

---

## 一、已对齐的架构决策总览

| 决策轴 | 方案 |
|---|---|
| **改造定位** | 彻底架构升级蓝图（面向开源长期演进，允许结构重组） |
| **项目属性** | 开源个人记账软件（纯本地、无 `INTERNET` 权限、零专有 SDK、F-Droid & GitHub Releases 友好） |
| **模块拓扑** | `build-logic` + `:core:*`（含纯 JVM `:core:domain`）+ 7 个 `:feature:*` + 薄 `:app` + `:benchmark` |
| **依赖注入** | **Hilt（基于 KSP）** + `hilt-navigation-compose` + `hilt-work` |
| **数据层与 Schema** | 升级 **Room Schema v7（100% 无损迁移）**：补 `@ForeignKey`、拆 `splitsJson`/`paymentsJson`、加 `FTS4`、模板/规则/记忆入库、偏好入 DataStore、保持旧备份全兼容 |
| **UI / 导航 / i18n** | Navigation Compose（Type-Safe Routes）+ 按特性拆 ViewModel/UDF + Compose 稳定性治理；`DomainError` 先行解耦，随模块迁移渐进抽离 `strings.xml`（中文默认 + `values-en`） |
| **安全边界** | **原生 Room + 强化应用锁闸门 + 自动备份默认加密**（不引入 SQLCipher `.so`，保持轻量与可复现构建） |
| **质量与验证** | 四层测试金字塔（纯 JVM / Robolectric 分层 / 核心 `androidTest` / Macrobenchmark & Baseline Profile）+ Detekt/Ktlint/CI + 安卓模拟器全链路回归 |
| **仓库卫生 & P0** | 洁净开源仓库（移出密钥与非源码二进制）+ 将 12-02 评估遗留 P0 编排为 **Phase 0 前置止错** |

---

## 二、目标多模块依赖拓扑

- `build-logic`：集中式 Gradle Convention Plugins（`mochi.jvm.library` / `mochi.android.library` / `mochi.android.compose` / `mochi.android.hilt` / `mochi.android.feature`）
- `:core:domain`（纯 JVM，0 `android.*` 依赖）：`Money`、账务规则、统计与分析引擎、解析器、`DomainError`、`CoroutineDispatchers`、`Clock`、`suspendRunCatching`
- `:core:database`：Room v7 实体、DAO、`MochiDatabase`、Schema 迁移、`entry_split`/`entry_payment`/`entry_fts`
- `:core:datastore`：Jetpack Preferences DataStore（偏好设置、应用锁与锁定计时）
- `:core:data`：分域 Repositories（`AccountingCore`、`LedgerRepository`、`AccountRepository`、`EntryRepository`、`StatsRepository`、`PlanningRepository`、`ImportRepository`、`BackupAndHealthRepository`、`AppLockGate`）
- `:core:designsystem`：Theme tokens、拆分的 `MochiGlyph`、Motion、Splash
- `:core:ui`：通用卡片/行/按钮/弹窗/错误态组件、`DomainError` UI 映射
- `:core:navigation`：Kotlin Serialization Type-Safe Routes
- `:core:testing`：Fake Repositories、`TestDispatchers`、`TestClock`、测试夹具
- `:feature:home` / `:feature:entry` / `:feature:bills` / `:feature:stats` / `:feature:assets` / `:feature:import` / `:feature:manage`：彼此完全隔离的特性模块
- `:app`：薄壳 `MainActivity`、`MochiApplication`、NavHost + 自适应导航栏、桌面小组件、WorkManager Workers
- `:benchmark`：Macrobenchmark 与 Baseline Profile 生成

---

## 三、分阶段实施路线图（Phase 0 → Phase 6）

### Phase 0：开源底座、构建卫生与遗留 P0 止错
1. 移出 `release-keystore/` 与 `keystore.properties`，`.gitignore` 排除非源码归档与缓存，统一 LF 与 `.editorconfig`/`LICENSE`/`CONTRIBUTING.md`/`SECURITY.md`，初始化干净 Git 基线。
2. 引入 `gradle/libs.versions.toml`；移除硬编码本机 JDK 路径与强制镜像源；删掉 0 使用的 `material-icons-extended`；增加 `dependenciesInfo` 关闭声明；解除 `.robolectric/` 硬绑定；用 JUnit `@Category` 隔离快速单测与截图测试；接入 Detekt 与 GitHub Actions CI。
3. 修复 12-02 评估遗留 P0：跨币种转账汇兑平衡腿（含回收站原子删除/恢复）、分期购买支出腿与自动扣款失败上报、应用锁 PIN ≥ 6 位与持久化失败退避锁定、自动本地备份默认加密。

### Phase 1：工程脚手架与 Core 基础设施下沉
- 搭建 `build-logic` 与 Hilt（KSP）+ `HiltWorkerFactory`；
- 抽离 `:core:domain`（含 `DomainError`、`CoroutineDispatchers`、`Clock`、`suspendRunCatching`）；
- 抽离 `:core:designsystem`（拆分 `MochiGlyph.kt`）、`:core:ui`（拆分 `Common.kt`、启用 `ErrorState`）、`:core:datastore`。

### Phase 2：数据层解耦、Room Schema v7 与 P1 查询治理
- 拆分 `MochiRepository.kt`（2,712 行）为高内聚分域 Repository；清理 48 处 `error("中文")` 与 `suspend` 内危险 `runCatching`；
- 升级 Room Schema v7（`entry_split`、`entry_payment`、`@ForeignKey`、`entry_fts`、模板/规则/记忆入库）+ `MIGRATION_6_7` + `LegacyPrefsMigrator`；
- 升级 `MochiBackup`（schema v2 拓扑导入导出 + 旧备份兼容）并解决 P1 查询性能（`observeRecent(5)`、Paging3、SQL `GROUP BY`、去 N+1、AA 分桶）。

### Phase 3：Type-Safe 导航与特性模块拆分（第一批）
- 引入 `:core:navigation`，瘦身 `MochiApp.kt`；
- 拆出 `:feature:home`、`:feature:entry`（解剖 3,618 行 `EntryScreen.kt`）、`:feature:bills`；
- 随模块迁移抽离 `strings.xml`（中文默认 + `values-en`）与 `@Immutable UiState`。

### Phase 4：特性模块拆分（第二批）& 消灭上帝 ViewModel
- 拆出 `:feature:stats`（拆分 2,644 行 `RichStatsCharts.kt`）、`:feature:assets`、`:feature:import`、`:feature:manage`；
- 删除 1,547 行 `MochiViewModel.kt` 与 `stopForTest()` / `resetDatabaseForTests()`；全库 `SharingStarted.Eagerly` 归零。

### Phase 5：Compose 稳定性、真机 `androidTest` 与性能基准
- Compose Compiler Stability Metrics 治理；
- 补齐核心金路径 `androidTest`（Room 迁移、记账闭环、加密备份恢复、小组件隐私锁）；
- 建立 `:benchmark` 与 Baseline Profile。

### Phase 6：开源发布就绪
- Detekt / Ktlint / Lint 归零 baseline 并设为 CI 强门禁；
- 验证 F-Droid 风格可复现 Release 构建与完善社区文档。
