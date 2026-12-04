# Changelog

All notable engineering and user-facing changes to Mochi V3 will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [3.0.0] - Engineering Modernization & Open-Source Release Readiness

### Added
- **Multi-module Clean Architecture**: Split monolithic `:app` into 16 Gradle subprojects (`:app`, `:core:domain`, `:core:navigation`, `:core:designsystem`, `:core:datastore`, `:core:database`, `:core:data`, `:core:ui`, `:feature:home`, `:feature:entry`, `:feature:bills`, `:feature:stats`, `:feature:assets`, `:feature:import`, `:feature:manage`, `:benchmark`) governed by `build-logic` convention plugins.
- **Hilt Dependency Injection & Scoped ViewModels**: Replaced manual container & monolithic `MochiViewModel` with `AppShellViewModel` and feature-scoped `@HiltViewModel`s, plus Hilt Worker support.
- **Performance & Benchmarking**:
  - Added `:benchmark` Macrobenchmark module and generated release Baseline Profile / Startup Profile (`app/src/release/generated/baselineProfiles/`).
  - Configured Compose Compiler stability configuration (`config/compose/stability.conf`) and metrics reporting (`34 -> 1` unstable classes, `0` non-skippable composables).
  - Added Room `PagingSource` + Paging3 integration for scalable bill history scrolling.
- **Instrumented Golden-Path Tests**: Added `RoomMigrationInstrumentedTest`, `EntryFlowInstrumentedTest`, `EncryptedBackupInstrumentedTest`, and `WidgetPrivacyLockInstrumentedTest` under `app/src/androidTest`.
- **Code Quality & Open-Source Documentation**: Enabled Ktlint formatting checks via `detekt-formatting`, enforced `lint { abortOnError = true; checkReleaseBuilds = true }` on `:app`, preserved bilingual flagship README & visual assets (`README.md`, `README.en.md`, `docs/assets/*`, `CODE_OF_CONDUCT.md`), added `CHANGELOG.md`, and documented reproducible builds in `docs/REPRODUCIBLE_BUILD.md`.
- **ViewModel Test Contract Integration (PR #11)**: Ported and expanded constructor-injected ViewModel behavioral tests contributed by `@chinokoyuki` in PR #11 (`AppShellViewModelTest`, `MochiSessionStatePersistenceTest`, `HomeViewModelTest`, `EntryViewModelTest`) onto the Hilt + `:core:datastore` + scoped ViewModel architecture.

### Changed
- **Database Schema v7 & Split Repositories**: Migrated database layer into `:core:database` (Room 2.7.1, schema v7) and split domain persistence into cohesive repositories (`LedgerRepository`, `AccountRepository`, `EntryRepository`, `PlanningRepository`, `ImportRepository`, `HealthRepository`).
- **Release Packaging Hardening**: Disabled `dependenciesInfo` and `vcsInfo` in `:app` release builds for deterministic F-Droid-style unsigned builds; hardened `.github/workflows/ci.yml` to check zero baselines, multi-module lint, tests, release build, `baseline.prof`, zero `INTERNET` permission, and `allowBackup="false"`.

### Removed
- Eliminated both `app/detekt-baseline.xml` and `core/data/detekt-baseline.xml` by refactoring legacy complexity hotspots, enabling `warningsAsErrors: true` globally across all 16 modules.
- Removed deprecated test hooks (`stopForTest()`, `resetDatabaseForTests()`) and monolithic UI files superseded by feature modules.
