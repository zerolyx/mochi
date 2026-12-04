<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/readme-cover-en-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/readme-cover-en-light.png">
  <img src="docs/assets/readme-cover-en-light.png" alt="Mochi — Local-First Personal Ledger for Android" width="1280">
</picture>

<br/><br/>

**A calm, tactile local-first personal ledger for Android — zero network permissions, integer-cent accounting, WeChat Pay & Alipay import, and fully auditable expense analytics.**

<br/>

[![Android CI](https://img.shields.io/github/actions/workflow/status/zerolyx/mochi/ci.yml?branch=main&style=flat-square&label=CI&color=2B4C3F&labelColor=F0EDE5)](https://github.com/zerolyx/mochi/actions/workflows/ci.yml)
[![Preview Release](https://img.shields.io/github/v/release/zerolyx/mochi?include_prereleases&style=flat-square&label=Release&color=4A7359&labelColor=F0EDE5)](https://github.com/zerolyx/mochi/releases/tag/v3.0.0-preview)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-4A7359?style=flat-square&labelColor=F0EDE5)](docs/INSTALL.md)
[![Kotlin & Compose](https://img.shields.io/badge/Kotlin_2.0-Jetpack_Compose-2B4C3F?style=flat-square&labelColor=F0EDE5)](docs/ARCHITECTURE.md)
[![Offline Only](https://img.shields.io/badge/Network-None_(Offline)-767168?style=flat-square&labelColor=F0EDE5)](SECURITY.md)
[![License: MIT](https://img.shields.io/badge/License-MIT-767168?style=flat-square&labelColor=F0EDE5)](LICENSE)

<br/>

[Download Preview](https://github.com/zerolyx/mochi/releases/tag/v3.0.0-preview) ·
[Workflow](#record-import--audit-every-transaction) ·
[Dual Themes](#warm-paper--deep-ink-themes) ·
[Invariants](#accounting-invariants--privacy) ·
[Architecture](#layered-architecture) ·
[Build from Source](#install--build-from-source) ·
[**简体中文**](README.md)

</div>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## Why Mochi

> **Better to omit a shortcut than compromise a single financial invariant.**

- **Strictly Local, Zero Network** — `AndroidManifest.xml` declares no `INTERNET` permission. No user accounts, no cloud sync, and no telemetry SDKs; ledgers, imported statements, and encrypted backups remain strictly on-device.
- **Cent-Accurate Financial Rules** — Every amount is stored and aggregated as `Long` integer minor units (cents). Statement imports enforce `affectsAssets=false`, structurally preventing imported history from corrupting real account balances.
- **Quiet Stationery Craft** — Built on a bespoke Warm Paper (`#F6F4EE`), Pine Ink (`#2B4C3F`), and Soft Coral (`#C96442`) design system with serif tabular numerals and seamless Light / Dark / System modes.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## Record, Import & Audit Every Transaction

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/readme-workflow-en-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/readme-workflow-en-light.png">
  <img src="docs/assets/readme-workflow-en-light.png" alt="Mochi workflow: entry, statement import, and traceable analytics" width="1280">
</picture>

- **Effortless Daily Entry** — Switch cleanly between Expense, Income, and Transfer with an integer-cent keypad, inline arithmetic (`18 + 9.90`), two-level Morandi categories, quick templates, tags, receipt attachments, split payments, and natural-language quick-draft parsing.
- **WeChat Pay & Alipay Import** — Native CSV (UTF-8 / GB18030 fallback) and XLSX parsing with automatic header detection, direction & special-type classification, duplicate alerts, inline editing, and full batch undo with audit trail.
- **Traceable Spending Analytics** — Eight time ranges (7/30/90 days, this month, last month, 6 months, year, custom) × five analytical lenses (overview, trends, categories, merchants, calendar heatmap). Chart totals strictly match ledger rows; tap any bar, slice, or merchant to drill directly down to source entries.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## Warm Paper & Deep Ink Themes

![Mochi Warm Paper light theme and Deep Ink dark theme showcase](docs/assets/theme-showcase.png)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/palette-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/palette.svg">
  <img src="docs/assets/palette.svg" alt="Mochi color palette tokens" width="1280">
</picture>

> Screenshots are rendered using synthetic ledger data. Explore full-resolution previews in the [Screenshot Gallery](docs/SCREENSHOTS.md) and [Usage Guide](docs/USAGE.md).

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## Accounting Invariants & Privacy

Every write executes inside an atomic Room database transaction, guarded by pure JVM unit tests:

- **Integer Minor Units Only**: Amounts are stored and summed as `Long` cents across the entire pipeline—no `Double` or `Float` arithmetic in financial aggregation.
- **Structural Import Isolation**: Imported rows (`source=import`) enforce `affectsAssets=false` and never generate `account_movement` records.
- **Refund Pairing & Cap**: Refunds must link to an original expense and cumulative refunds cannot exceed the original amount; only in-range paired refunds offset net spending.
- **Non-Income Cashflows**: Account transfers, loan principal (lending/borrowing), credit card repayments, and reimbursement payouts are excluded from ordinary income/expense totals; loan interest is tracked separately as an expense.
- **Immutable Opening Balances**: Balance reconciliation creates `adjustment` movements rather than overwriting historical `openingBalanceMinor`.
- **Transactional Backups**: Supports passphrase-encrypted JSON backups via `PBKDF2WithHmacSHA256` + `AES-GCM`. Restores validate checksums and required tables upfront and roll back atomically on failure.

<details>
<summary>Expand: Feature Coverage (S01–S18) & Account Movement Matrix</summary>

<br/>

- **Recording & Ledger (S01–S04)**: Home monthly hero & 7-day spark bars, quick sentence draft parser, full bill search / multi-filter / daily subtotals / batch edit / calendar view, and detail page with copy, refund, reimbursement, and delete protection.
- **Import & Export (S05 / S16)**: WeChat Pay & Alipay CSV/XLSX preview & batch undo, custom billing-cycle CSV export, full-DB JSON backup/restore, read-only integrity check, and legacy v2/v3 backup migration.
- **Analytics & Assets (S06–S07)**: Area/line/bar/comparison trends, ranked/donut/treemap category breakdowns, merchant rankings, calendar heatmap, net worth trendline, transfers, reconciliation, and credit card billing cycles.
- **Planning & Security (S08–S18)**: Multi-ledger management, two-tier category organization, monthly & category budgets, recurring rules with WorkManager notifications, savings goals, loans, reimbursements, PBKDF2 app lock, and 3-state theming.

See [Features & Boundaries](docs/FEATURES.md) for the complete matrix and disclosed limitations.

</details>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## Layered Architecture

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/architecture-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/architecture.svg">
  <img src="docs/assets/architecture.svg" alt="Mochi layered architecture" width="1280">
</picture>

- **16-Module Clean Architecture + Hilt (KSP)**: Governed by `build-logic` convention plugins across 16 Gradle subprojects, replacing the legacy monolith and manual container:
  - **`:core:domain`**: **Pure Kotlin with zero Android dependencies**—houses `Money`, `StatsRange`, financial primitives, and invariants for fast JVM verification.
  - **`:core:datastore` & `:core:database`**: Jetpack DataStore + `LegacyPrefsMigrator` (lossless migration from legacy preferences); Room 2.7.1 (schema v7, exported `core/database/schemas/` v1–v7 snapshots and explicit `Migration` paths) plus Paging3 `PagingSource`.
  - **`:core:data`**: Aggregate-split repositories (`LedgerRepository`, `AccountRepository`, `EntryRepository`, `PlanningRepository`, `ImportRepository`, `HealthRepository`) and `MochiSessionState` owning transactional writes, statement parsing/isolation, and encrypted backups.
  - **`:core:designsystem` / `:core:navigation` / `:core:ui`**: Warm Paper / Deep Ink theme tokens, type-safe Navigation Compose routes, and reusable stationery components.
  - **7 Scoped `:feature:*` Modules (`home` / `entry` / `bills` / `stats` / `assets` / `import` / `manage`) + `:app`**: Feature screens backed by scoped `@HiltViewModel`s; `:app` remains a thin shell with `AppShellViewModel`, app lock, WorkManager workers, and home widget.
  - **`:benchmark` & Compose Stability**: Compose compiler stability config (`config/compose/stability.conf`) and release Baseline / Startup Profiles (`app/src/release/generated/baselineProfiles/`).

Read the full specification in [Architecture Notes](docs/ARCHITECTURE.md).

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## Install & Build from Source

### 1. Install Preview APK

Download `Mochi-v3.0.0-debug.apk` (Android **8.0 / API 26+**) and verify its SHA-256 checksum against `SHA256SUMS.txt` on the [v3.0.0-preview Release](https://github.com/zerolyx/mochi/releases/tag/v3.0.0-preview) page. See [Install Guide](docs/INSTALL.md) for migration notes.

### 2. Build from Source

Requires **JDK 17** and **Android SDK 35**:

```bash
# Assemble Debug APK
./gradlew :app:assembleDebug

# Run all JVM & Robolectric Unit Tests across modules
./gradlew :core:domain:test testDebugUnitTest

# Run Detekt (zero baselines + Ktlint formatting) & Android Lint
./gradlew detekt lintDebug

# Run Robolectric Screenshot Tests
./gradlew :app:testDebugUnitTest -PonlyScreenshots=true

# Build reproducible unsigned Release APK (see docs/REPRODUCIBLE_BUILD.md)
./gradlew :app:assembleRelease
```

> On Windows, use `.\gradlew.bat`. Pass `-PuseChinaMirrors=true` if you need Aliyun Maven mirrors in mainland China. See [Development Guide](docs/DEVELOPMENT.md) and [Reproducible Builds](docs/REPRODUCIBLE_BUILD.md) for signing, Baseline Profiles, and verification steps.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## Documentation & Community

- **Docs (中文)**: [Documentation Index](docs/README.md) · [Install](docs/INSTALL.md) · [Usage](docs/USAGE.md) · [Screenshots](docs/SCREENSHOTS.md) · [Features](docs/FEATURES.md) · [Architecture](docs/ARCHITECTURE.md) · [Development](docs/DEVELOPMENT.md) · [Reproducible Builds](docs/REPRODUCIBLE_BUILD.md)
- **Community & Governance**: [Contributing](CONTRIBUTING.md) · [Code of Conduct](CODE_OF_CONDUCT.md) · [Security Policy](SECURITY.md) · [Changelog](CHANGELOG.md)

### License

Source code and documentation are licensed under the [MIT License](LICENSE).

The bundled `core/designsystem/src/main/res/font/mochi_serif.otf` subset of **Noto Serif CJK SC** is separately licensed under the [SIL Open Font License 1.1](app/src/main/assets/licenses/NotoSerifCJK-OFL.txt) and is not covered by the MIT License.

<div align="center">

<br/>

*Mochi · 糯记 — Slow down, and every penny stays clear.*

</div>
