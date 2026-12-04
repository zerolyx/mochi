<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/readme-cover-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/readme-cover-light.png">
  <img src="docs/assets/readme-cover-light.png" alt="Mochi · 糯记 — Android 本地个人账本" width="1280">
</picture>

<br/><br/>

**静奢手账风的 Android 本地记账应用 —— 零网络权限、整数分账务、支持微信与支付宝导入及可回查支出分析。**

<br/>

[![Android CI](https://img.shields.io/github/actions/workflow/status/zerolyx/mochi/ci.yml?branch=main&style=flat-square&label=CI&color=2B4C3F&labelColor=F0EDE5)](https://github.com/zerolyx/mochi/actions/workflows/ci.yml)
[![Preview Release](https://img.shields.io/github/v/release/zerolyx/mochi?include_prereleases&style=flat-square&label=%E9%A2%84%E8%A7%88%E7%89%88&color=4A7359&labelColor=F0EDE5)](https://github.com/zerolyx/mochi/releases/tag/v3.0.0-preview)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-4A7359?style=flat-square&labelColor=F0EDE5)](docs/INSTALL.md)
[![Kotlin & Compose](https://img.shields.io/badge/Kotlin_2.0-Jetpack_Compose-2B4C3F?style=flat-square&labelColor=F0EDE5)](docs/ARCHITECTURE.md)
[![Offline Only](https://img.shields.io/badge/%E7%BD%91%E7%BB%9C%E6%9D%83%E9%99%90-%E6%97%A0_(Offline)-767168?style=flat-square&labelColor=F0EDE5)](SECURITY.md)
[![License: MIT](https://img.shields.io/badge/License-MIT-767168?style=flat-square&labelColor=F0EDE5)](LICENSE)

<br/>

[下载预览版](https://github.com/zerolyx/mochi/releases/tag/v3.0.0-preview) ·
[核心体验](#从记一笔导旧账到可回查的支出复盘) ·
[双主题美学](#柔光暖纸与深夜深墨) ·
[财务铁律](#财务铁律与隐私边界) ·
[系统架构](#分层架构与测试基线) ·
[从源码构建](#下载安装与从源码运行) ·
[**English**](README.en.md)

</div>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## 为什么选择 Mochi

> **宁可少一个功能，不放过一个算错的口径。**

- **纯本地、零网络权限** — `AndroidManifest.xml` 不声明 `INTERNET` 权限，没有账号系统、没有云端同步、没有埋点 SDK；账本、导入文件与加密备份全部只停留在你的设备里。
- **严谨到分的数据边界** — 全链路以 `Long` 整数分存储与累加金额；第三方账单导入强制 `affectsAssets=false`，从结构上杜绝"导入旧账把微信/银行卡余额算乱"的常见痛点。
- **克制耐看的日常手账** — 自有暖纸（`#F6F4EE`）、松墨（`#2B4C3F`）、柔珊瑚（`#C96442`）色系搭配中文衬线数字字阶，支持跟随系统、柔光、深夜三态切换。

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## 从记一笔、导旧账到可回查的支出复盘

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/readme-workflow-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/readme-workflow-light.png">
  <img src="docs/assets/readme-workflow-light.png" alt="Mochi 核心流程：记一笔、导入账单与统计分析" width="1280">
</picture>

- **三秒记一笔** — 支出、收入与转账一屏切换，内置整数分键盘与加减算式；支持一级网格 + 二级纵向分类、最近账单套用、标签、小票附件、拆分付款与连记模式，也支持用一句话解析生成草稿再确认。
- **整理微信 / 支付宝历史账单** — 支持 CSV（UTF-8 / GB18030 自动回退）与 XLSX 原生解析，自动识别表头、交易方向与特殊类型（退款 / 转账 / 不计收支），高亮疑似重复行并支持逐行修改与整批审计撤销。
- **可回查的支出分析** — 八种时间范围（近 7/30/90 天、本月、上月、近半年、本年、自定义）× 五大分析维度（总览、趋势、分类、商户、日历热力图）；图表合计与流水明细严格相等，点击任意柱点、扇区或商户即可直接下钻到原始流水。

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## 柔光暖纸与深夜深墨

![Mochi 柔光暖纸与深夜深墨双主题对比](docs/assets/theme-showcase.png)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/palette-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/palette.svg">
  <img src="docs/assets/palette.svg" alt="Mochi 设计配色令牌" width="1280">
</picture>

> 以上界面均使用模拟账本生成。点击查看完整原尺寸[浅色与深色界面图册](docs/SCREENSHOTS.md)与[使用说明](docs/USAGE.md)。

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## 财务铁律与隐私边界

Mochi 的每一笔写入都在单个 Room 事务内完成，关键规则由 JVM 单元测试直接锁死：

- **整数分记账**：全链路使用 `Long` 存储分值，仅在展示层转为元，统计聚合绝不使用浮点累加。
- **导入与资产隔离**：`source=import` 写入强制 `affectsAssets=false`，`account_movement` 保持为空；导入账单不会篡改任何真实账户余额。
- **退款关联与上限**：退款必须关联原支出且累计退款不得超过原支出金额；只有符合当前统计范围的关联退款才会冲减本期净支出。
- **借贷、转账与报销净口径**：账户间转账、借入/借出本金、信用卡还款、报销到账均不计入普通收支；借贷利息与手续费单列为支出。
- **期初余额不可覆盖**：余额盘点只写入差额 `adjustment` 流水，绝不覆盖账户的 `openingBalanceMinor` 历史期初事实。
- **备份事务保护**：支持基于 `PBKDF2WithHmacSHA256` + `AES-GCM` 的加密导出；恢复前先校验校验和与核心表结构，任一步失败则整库事务回滚。

<details>
<summary>展开查看：核心模块能力速览（S01–S18）与账户方向矩阵</summary>

<br/>

**核心模块覆盖**

- **日常记账（S01–S04）**：首页月度概览与近 7 天柱图、一句话速记草稿、全部账单搜索/多维筛选/按日分组/多选批改/日历视图、交易详情编辑/复制/退款/报销/删除保护。
- **导入与导出（S05 / S16）**：微信/支付宝 CSV & XLSX 预览导入、批次撤销与审计记录、自定义账期 CSV 导出、整库 JSON 备份/恢复、只读数据体检与旧版 v2/v3 备份迁移。
- **统计与资产（S06–S07）**：趋势（面积/折线/柱状/收支对比）、分类（排行/环形/树图）、商户（金额/次数/均价）、日历热力与时段分布；净资产走势、账户间转账、余额盘点、信用卡账期与额度。
- **预算与计划（S08–S15 / S17–S18）**：多账本管理、两级分类整理、月预算与分类额度、固定开销周期与 WorkManager 通知提醒、储蓄目标真实划拨、借还款本息分离、报销跟踪、应用锁（PBKDF2）与三态主题。

**账户资金方向矩阵**

- **支出 / 借出**：资产账户余额减少（`-金额`），负债账户欠款增加（`+金额`）。
- **收入 / 借入 / 报销到账 / 退款**：资产账户余额增加（`+金额`），负债账户欠款减少（`-金额`）。
- **账户转账 / 还信用卡**：转出账户写负向/增欠款流水，转入账户写正向/减欠款流水；两者均不产生收支统计记录。

完整实现边界与已披露限制见 [功能与边界](docs/FEATURES.md)。

</details>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## 分层架构与测试基线

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/architecture-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/architecture.svg">
  <img src="docs/assets/architecture.svg" alt="Mochi 分层架构图" width="1280">
</picture>

- **16 模块整洁架构 + Hilt KSP 装配**：由 `build-logic` Convention Plugins 统一治理 16 个 Gradle 子工程，告别历史巨型单体与手工容器：
  - **`:core:domain`**：**纯 Kotlin 实现，零 Android 依赖**；承载 `Money`、账户方向矩阵、统计时间窗与纯领域规则，可在纯 JVM 下毫秒级验证。
  - **`:core:datastore` & `:core:database`**：Jetpack DataStore + `LegacyPrefsMigrator`（无损自动迁移旧偏好）；Room 2.7.1（schema v7，保留 `core/database/schemas/` v1–v7 快照与显式 `Migration`）及 Paging3 `PagingSource`。
  - **`:core:data`**：按聚合拆分为 `LedgerRepository`、`AccountRepository`、`EntryRepository`、`PlanningRepository`、`ImportRepository`、`HealthRepository` 与 `MochiSessionState`，统一管理事务与导入/备份规则。
  - **`:core:designsystem` / `:core:navigation` / `:core:ui`**：双主题令牌、类型安全 Navigation Compose 路由与可复用手账组件。
  - **7 个独立 `:feature:*` 模块（`home` / `entry` / `bills` / `stats` / `assets` / `import` / `manage`）+ `:app`**：按业务域隔离为独立 `@HiltViewModel` 与 Compose 页面，`:app` 仅保留 `@HiltAndroidApp` 宿主壳、`AppShellViewModel` 与桌面微件/通知调度。
  - **`:benchmark` & Compose 稳定性治理**：启用 Compose 稳定性配置文件（`config/compose/stability.conf`）与 Baseline Profile（`app/src/release/generated/baselineProfiles/`），优化冷启动与列表滑动帧率。

深入了解数据表、模块边界与写入事务链路，请参阅 [架构说明](docs/ARCHITECTURE.md)。

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## 下载安装与从源码运行

### 1. 安装调试预览版

前往 [v3.0.0-preview 发布页](https://github.com/zerolyx/mochi/releases/tag/v3.0.0-preview) 下载 `Mochi-v3.0.0-debug.apk`（支持 **Android 8.0 / API 26** 及以上），并结合同页 `SHA256SUMS.txt` 校验文件完整性。详细安装与跨版本数据迁移步骤见 [安装指南](docs/INSTALL.md)。

### 2. 从源码构建

准备 **JDK 17** 与 **Android SDK 35**，使用仓库内置 Gradle Wrapper 构建或运行完整单测：

```bash
# 构建 Debug APK
./gradlew :app:assembleDebug

# 全模块单元测试（纯 JVM + Robolectric）
./gradlew :core:domain:test testDebugUnitTest

# 代码静态检查（零基线 Detekt + Ktlint + Android Lint）
./gradlew detekt lintDebug

# Robolectric UI 截图测试
./gradlew :app:testDebugUnitTest -PonlyScreenshots=true

# 构建可复现的 Release 未签名 APK（详见 docs/REPRODUCIBLE_BUILD.md）
./gradlew :app:assembleRelease
```

> Windows 请使用 `.\gradlew.bat`。若身处中国大陆需要优先使用阿里云 Maven 镜像，可附加 `-PuseChinaMirrors=true`。详细环境、Baseline Profile 与签名配置请参阅 [开发指南](docs/DEVELOPMENT.md) 与 [可复现构建](docs/REPRODUCIBLE_BUILD.md)。

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/divider-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/divider-light.svg">
  <img src="docs/assets/divider-light.svg" alt="" width="1280">
</picture>

## 文档导航与开源协作

- **使用指南**：[下载安装](docs/INSTALL.md) · [使用与数据说明](docs/USAGE.md) · [界面图册](docs/SCREENSHOTS.md) · [功能与边界](docs/FEATURES.md)
- **研发文档**：[开发指南](docs/DEVELOPMENT.md) · [架构说明](docs/ARCHITECTURE.md) · [可复现构建](docs/REPRODUCIBLE_BUILD.md) · [文档总索引](docs/README.md) · [变更记录](CHANGELOG.md)
- **社区与安全**：[参与贡献](CONTRIBUTING.md) · [行为准则](CODE_OF_CONDUCT.md) · [安全策略](SECURITY.md)

### 开源许可

代码与文档采用 [MIT License](LICENSE) 开源协议。

内置字体 `core/designsystem/src/main/res/font/mochi_serif.otf` 为 **Noto Serif CJK SC** 子集，遵循独立的 [SIL Open Font License 1.1](app/src/main/assets/licenses/NotoSerifCJK-OFL.txt)，不在 MIT 协议覆盖范围内。

<div align="center">

<br/>

*Mochi · 糯记 — 慢一点，也记得住。*

</div>
