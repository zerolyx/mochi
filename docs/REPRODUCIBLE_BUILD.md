# Reproducible Build & Verification Guide

本指南说明如何在干净环境中构建并校验 Mochi V3 的 F-Droid 风格无签名 Release APK。

## 固定构建环境

当前仓库在 [`gradle/libs.versions.toml`](../gradle/libs.versions.toml)、[`gradle/wrapper/gradle-wrapper.properties`](../gradle/wrapper/gradle-wrapper.properties) 与 [`app/build.gradle.kts`](../app/build.gradle.kts) 中锁定如下工具链与构建配置：

- **JDK**：Temurin 17（`JavaVersion.VERSION_17`，Kotlin JVM target `17`）
- **Gradle**：`8.9`
- **Android Gradle Plugin**：`8.7.3`
- **Kotlin**：`2.0.21`（KSP `2.0.21-1.0.28`）
- **Android SDK**：`compileSdk 35`、`targetSdk 35`、`minSdk 26`、`buildToolsVersion "35.0.0"`
- **确定性与隐私构建开关**（位于 [`app/build.gradle.kts`](../app/build.gradle.kts)）：
  - `dependenciesInfo { includeInApk = false; includeInBundle = false }`：移除加密的 Play 依赖元数据块。
  - `vcsInfo { include = false }`：不在 release APK 中写入 `META-INF/version-control-info.textproto`。
  - `isMinifyEnabled = true`、`isShrinkResources = true`、`baselineProfile.dexLayoutOptimization = true`。

## 构建无签名 Release APK

确保根目录不存在 `keystore.properties`，且未设置 `MOCHI_KEYSTORE_PROPERTIES` 环境变量，在干净工作区运行：

```bash
./gradlew :app:clean :app:assembleRelease --no-build-cache --no-daemon
```

> 如需使用国内镜像加速依赖下载，可附加 `-PuseChinaMirrors=true`。

产物路径：`app/build/outputs/apk/release/app-release-unsigned.apk`

## 校验构建产物与隐私声明

1. **校验字节级可复现性**：
   连续执行两次 `./gradlew :app:clean :app:assembleRelease --no-build-cache --no-daemon` 并比对 `sha256sum app/build/outputs/apk/release/app-release-unsigned.apk`，两次哈希值应完全一致（在同源码状态无签名条件下已实测一致：`5a44eeea7b046a13388ef1127c37e958463d1deed8cb8681fe5211b6ac364ef2`）。

2. **校验 Merged Manifest 隐私条款**：
   ```bash
   MANIFEST="app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml"
   ! grep -q "android.permission.INTERNET" "$MANIFEST"
   grep -q 'android:allowBackup="false"' "$MANIFEST"
   ```

3. **校验 Baseline Profile 与元数据**：
   ```bash
   APK="app/build/outputs/apk/release/app-release-unsigned.apk"
   unzip -l "$APK" | grep -q "assets/dexopt/baseline.prof"
   unzip -l "$APK" | grep -q "assets/dexopt/baseline.profm"
   ! unzip -l "$APK" | grep -q "version-control-info.textproto"
   ```
