# 开发指南

> 相关：[架构说明](ARCHITECTURE.md) · [功能清单](FEATURES.md) · [文档索引](README.md)

## 环境与运行

1. 安装 **JDK 17**，并通过 `JAVA_HOME` 或 Android Studio 的 Gradle JDK 设置选择它。
2. 安装 **Android SDK Platform 35** 和 Platform-Tools。Android Studio 可自动生成本地 SDK 配置，也可设置 `ANDROID_HOME`。
3. 在仓库根目录运行 Gradle Wrapper。初次构建需要联网下载依赖。

**macOS / Linux：**

```bash
./gradlew :app:assembleDebug
./gradlew :core:domain:test testDebugUnitTest
./gradlew detekt lintDebug
./gradlew :app:testDebugUnitTest -PonlyScreenshots=true
./gradlew :app:assembleRelease
```

**Windows (PowerShell)：**

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :core:domain:test testDebugUnitTest
.\gradlew.bat detekt lintDebug
.\gradlew.bat :app:testDebugUnitTest -PonlyScreenshots=true
.\gradlew.bat :app:assembleRelease
```

**可选网络镜像**：默认使用 Google 与 Maven Central 官方源（适配 GitHub Actions CI 及全球开发者）。若身处中国大陆需优先走阿里云 Maven 镜像，可为任意命令附加：

```bash
./gradlew :app:testDebugUnitTest -PuseChinaMirrors=true
```

调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`，对应应用标识为 `com.mochi.ledger.v3.debug`。可复现无签名 Release 构建说明见 [REPRODUCIBLE_BUILD.md](REPRODUCIBLE_BUILD.md)；正式发布签名由维护者在本机配置，签名文件与口令始终留在本机。

## 持续集成（CI）

仓库已接入 GitHub Actions：

- **Android CI（`.github/workflows/ci.yml`）**：在推送到 `main` 或发起 Pull Request 时校验仓库零 Detekt 基线，运行全模块 `detekt`（含 `detekt-formatting` Ktlint 规则）、全模块单元测试、截图测试（`-PonlyScreenshots=true`）、`lintDebug`、`:app:assembleDebug`、`:app:compileDebugAndroidTestKotlin`、`:benchmark:assembleBenchmarkRelease` 与可复现 `:app:assembleRelease`，并验证合并清单零 `INTERNET` 权限、`allowBackup="false"`、内含 `assets/dexopt/baseline.prof` 且不含 `META-INF/version-control-info.textproto`。
- **自动发布（`.github/workflows/release.yml`）**：推送 `v*` 标签时运行静态检查与全模块核心测试，构建预览安装包、生成 `SHA256SUMS.txt` 并创建 GitHub Release。

## 目录结构

| 路径 | 内容 |
| --- | --- |
| `build-logic/` | Gradle Convention Plugins 统一构建配置 |
| `config/` | `detekt/detekt.yml`（零基线 + warningsAsErrors）与 `compose/stability.conf` |
| `core/` | `domain`、`navigation`、`designsystem`、`datastore`、`database`（Room schema v1–v7）、`data`、`ui` |
| `feature/` | 7 个独立特性模块：`home`、`entry`、`bills`、`stats`、`assets`、`import`、`manage` |
| `app/` | 应用宿主壳、`AppShellViewModel`、WorkManager Worker、桌面微件、`androidTest` 与 Baseline Profile |
| `benchmark/` | Macrobenchmark 与 Baseline / Startup Profile 生成模块 |
| `docs/` | 设计资产、开发与架构文档、可复现构建指南与模拟数据截图 |

默认测试使用代码里的模拟数据。依赖外部账单或未随仓库提供的表格样本的用例，在样本缺失时跳过。带真实账单的测试仅供本机验证，提交前请清理样本与输出。

## 第三方字体

`core/designsystem/src/main/res/font/mochi_serif.otf` 为 Noto Serif CJK SC 字体子集。许可证随 APK 打包，也可在仓库中查看 [SIL OFL 1.1](../app/src/main/assets/licenses/NotoSerifCJK-OFL.txt)。
