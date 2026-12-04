# Mochi V3（麻薯记账）

离线优先的 Android 个人记账与家庭财务分析应用，基于 Kotlin、Jetpack Compose、Room、Hilt 与 Paging3 构建，不申请 `INTERNET` 权限，全部账本与附件数据均保留在本地设备。

## 核心特性与工程架构

- **完全离线与可验证隐私**：Manifest 不声明 `android.permission.INTERNET`、`android:allowBackup="false"`，支持带校验和的明文 JSON 与 `PBKDF2WithHmacSHA256` + `AES/GCM/NoPadding` 认证加密备份、外部 SAF 目录自动备份以及 `PBKDF2` 应用锁 PIN。
- **16 模块分层架构（含 `build-logic` 约定插件）**：
  - `:app`：导航宿主（`AppShellViewModel`）、桌面小组件、WorkManager 固定开销/信用卡提醒、应用锁与主题入口。
  - `:core:domain`（纯 JVM）：金额与精度模型（`Money`）、统计时间窗（`StatsRange`）、通用结果与状态契约。
  - `:core:navigation`：类型安全路由（`MochiRoute`）与顶层标签页定义。
  - `:core:designsystem`：配色、字体字阶、矢量图标库（`MochiGlyph`）与动效令牌（`MochiMotion`）。
  - `:core:datastore`：DataStore 偏好与持久化设置。
  - `:core:database`：Room 2.7.1（Schema v7）、DAO、FTS5 检索表与 v1→v7 迁移校验。
  - `:core:data`：分域仓储（`LedgerRepository`、`AccountRepository`、`EntryRepository`、`PlanningRepository`、`ImportRepository`、`HealthRepository`）、对账/记账不变量（`AccountingRules`）、财务分析（`StatsEngine`、`FinancialAnalytics`）、账单导入规划与分类（`TableReader`、`BillParser`、`BillCategoryClassifier`、`ImportPlanner`）及加密备份引擎（`MochiBackup`、`LegacyBackupImporter`）。
  - `:core:ui`：跨特性共享组件（卡片、按钮、输入框、列表行、状态页、弹窗与小票查看器）。
  - `:feature:home`、`:feature:entry`、`:feature:bills`（集成 Paging3）、`:feature:stats`、`:feature:assets`、`:feature:import`、`:feature:manage`：按业务特性拆分的 UI 与 Hilt `@HiltViewModel`。
  - `:benchmark`：Macrobenchmark 冷启动/帧耗时测试与 Baseline Profile 生成模块。
- **质量与性能基线**：
  - `config/compose/stability.conf` + Compose 编译器稳定性度量，配合 `:benchmark` 生成的 release `baseline-prof.txt` / `startup-prof.txt`。
  - 全仓零 Detekt baseline，开启 `warningsAsErrors: true` 与 `detekt-formatting`（Ktlint），App 模块启用 `lint { abortOnError = true; checkReleaseBuilds = true }`。
  - F-Droid 友好与可复现 Release 构建（关闭 `dependenciesInfo` 与 `vcsInfo`）。

## 快速构建与验证

环境要求：JDK 17（Temurin 17）、Android SDK `compileSdk 35` / `buildToolsVersion 35.0.0`、`minSdk 26`。

```bash
# 1. 静态分析与格式化检查（Detekt + Ktlint）
./gradlew detekt

# 2. Android Lint（Debug）
./gradlew lintDebug

# 3. 全模块单元测试（JVM + Robolectric）
./gradlew :core:domain:test testDebugUnitTest

# 4. Robolectric 截图回归测试
./gradlew :app:testDebugUnitTest -PonlyScreenshots=true

# 5. 构建 Debug 与 R8 压缩的无签名 Release APK
./gradlew :app:assembleDebug :app:assembleRelease :benchmark:assembleBenchmarkRelease

# 6. 设备端 Instrumented / Macrobenchmark 测试（需连接真机或 API 35 模拟器）
./gradlew :app:connectedDebugAndroidTest
```

更多细节请参阅：
- 贡献指南与质量门禁：[CONTRIBUTING.md](CONTRIBUTING.md)
- 更新记录：[CHANGELOG.md](CHANGELOG.md)
- 可复现构建与 F-Droid 校验指南：[docs/REPRODUCIBLE_BUILD.md](docs/REPRODUCIBLE_BUILD.md)
- 安全策略与本地密钥规范：[SECURITY.md](SECURITY.md)
