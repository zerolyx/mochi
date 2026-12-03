# Contributing to Mochi (糯记)

Thank you for your interest in contributing to Mochi, a local-first, privacy-focused personal ledger for Android.

## Prerequisites

- **JDK 17** (Kotlin / Android Gradle Plugin toolchain)
- **Android SDK** (compileSdk 35, build-tools 35.0.0)
- No proprietary services, Google Play Services, or network permissions are required.

## Building & Testing

```bash
# Build debug APK
./gradlew :app:assembleDebug

# Run fast unit tests (excludes Robolectric screenshot tests)
./gradlew :app:testDebugUnitTest

# Run screenshot tests only
./gradlew :app:testDebugUnitTest -PonlyScreenshots=true

# Run all unit tests including screenshots
./gradlew :app:testDebugUnitTest -PincludeScreenshots=true

# Static analysis & Android Lint
./gradlew :app:detekt :app:lintDebug
```

If you are in mainland China and want to prioritize Aliyun Maven mirrors:

```bash
./gradlew :app:testDebugUnitTest -PuseChinaMirrors=true
```

## Release Signing

Never commit `keystore.properties` or `*.jks` files. For release builds, point `MOCHI_KEYSTORE_PROPERTIES` to a properties file outside the repository or keep a gitignored `keystore.properties` at the repository root.

## Core Financial Invariants

1. **Integer minor units only**: Monetary amounts are stored as `Long` cents (`minor`), never floating point.
2. **Double-entry / balance consistency**: Account balances equal `openingBalanceMinor + sum(account_movement)` on or after `openingDate`.
3. **Pure local boundary**: Do not add `INTERNET` permissions, analytics SDKs, or telemetry.
4. **Explicit migrations**: Room schema changes require explicit `Migration` implementations and schema JSON exports.
5. **Code quality**: Keep formatting consistent with `.editorconfig`, ensure `:app:detekt` and unit tests pass before opening a PR.
