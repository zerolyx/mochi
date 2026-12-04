# Contributing to Mochi V3

感谢关注与贡献！请在提交 PR 前确保遵守项目的离线隐私约束与工程质量门禁。

## 代码结构与约定

- **多模块边界**：特性 UI 与 `@HiltViewModel` 应放在对应的 `:feature:*` 模块，领域纯逻辑放在 `:core:domain` 或 `:core:data`，数据库实体/DAO 与迁移放在 `:core:database`，避免将业务逻辑写回 `:app` 壳层。
- **Convention Plugins**：新模块优先使用 `build-logic/convention` 中的 `mochi.jvm.library`、`mochi.android.library`、`mochi.android.compose`、`mochi.android.hilt`、`mochi.android.feature`。
- **零网络权限红线**：严禁向 Manifest、依赖或任何模块引入 `android.permission.INTERNET` 或远程遥测 SDK；`android:allowBackup="false"` 不可放宽。
- **财务不变量**：导入交易仅写入 `entry`、`import_batch`、`import_row`（`affectsAssets = false`），不得直接修改 `account_movement` 资产流水；涉及账户资金变化须经 `AccountingRules` 统一校验。

## 必须通过的质量门禁

1. **零 Detekt 基线与 Ktlint 格式化**
   ```bash
   ./gradlew detekt
   ```
   仓库严禁重新引入 `*detekt-baseline*` 文件；`config/detekt/detekt.yml` 已启用 `warningsAsErrors: true` 与 `detekt-formatting`。

2. **全模块单元测试与 Lint**
   ```bash
   ./gradlew :core:domain:test testDebugUnitTest lintDebug
   ```

3. **Robolectric 截图测试**（修改 UI、主题、图标或排版时必填）
   ```bash
   ./gradlew :app:testDebugUnitTest -PonlyScreenshots=true
   ```

4. **Instrumented 测试与 R8 Release 验证**（修改数据库迁移、记账/备份核心链路或混淆规则时推荐运行）
   ```bash
   ./gradlew :app:compileDebugAndroidTestKotlin :app:assembleRelease :benchmark:assembleBenchmarkRelease
   # 连接模拟器或真机后执行：
   ./gradlew :app:connectedDebugAndroidTest
   ```

5. **Database Schema 修改**
   若修改 `core/database` 中的 `@Entity` 或 `MochiDatabase` 版本号，请导出并提交对应的 `core/database/schemas/<version>.json`，同步补充 `MochiMigrations` 与迁移测试。

## 提交与文档同步

- 请勿提交本机 `keystore.properties`、`*.jks`/`*.keystore` 或 `Mochi-secrets` 外部目录内容。
- 如变更影响了 Release 构建参数、权限清单或公共工具链版本，请同步更新 [docs/REPRODUCIBLE_BUILD.md](docs/REPRODUCIBLE_BUILD.md) 与 [CHANGELOG.md](CHANGELOG.md)。
