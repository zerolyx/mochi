# 截图索引

以下均为 Robolectric 原生图形渲染，使用合成数据，不是真机证据：

| 文件 | 页面 | 覆盖 |
|---|---|---|
| `docs/screenshots/00_home.png` | 首页 | 月度支出、收入/结余、快速记账、最近流水、分类图标、顶部新增 |
| `docs/screenshots/01_stats_overview.png` | 统计总览 | 近 30 天、四 KPI、分析视图、趋势图、选中点 |
| `docs/screenshots/02_assets.png` | 资产 | 净资产、资产/负债账户、余额 |
| `docs/screenshots/03_entry.png` | 记一笔 | 类型、分类网格、日期快捷、金额键盘、连记/算式 |

生成命令：

```bash
./gradlew :app:testDebugUnitTest --tests "com.mochi.ledger.ui.MochiScreenshotTest"
```

截图测试实际写入 `app/build/screenshots/`，归档副本在 `docs/screenshots/`；当前源码变更后需重新生成。
