# Mochi 文档

## 使用 Mochi

- [下载安装](INSTALL.md) · 预览包、SHA-256 校验与账本迁移
- [使用与数据说明](USAGE.md) · 记第一笔账、导入历史流水、导出和备份
- [界面图册](SCREENSHOTS.md) · 原尺寸浅色（柔光暖纸）与深色（深夜深墨）界面
- [功能与边界](FEATURES.md) · 已实现的能力、测试与已知限制

## 开发与协作

- [开发指南](DEVELOPMENT.md) · Android SDK、Gradle 构建、镜像选项、CI 与测试
- [架构说明](ARCHITECTURE.md) · 16 模块分层、数据结构、统计口径与写入过程
- [可复现构建](REPRODUCIBLE_BUILD.md) · F-Droid 无签名确定性构建与 SHA-256 校验
- [提交代码](../CONTRIBUTING.md) · 提交规范、财务测试与隐私要求
- [行为准则](../CODE_OF_CONDUCT.md) · 社区互动规范（Contributor Covenant v2.1）
- [安全报告](../SECURITY.md) · 私密报告入口和数据保护说明
- [变更记录](../CHANGELOG.md) · 版本变化
- [English README](../README.en.md) · 英文主页入口

## 账务约定

金额以整数分存储和累加。导入流水记到账本与统计，资金流水单独维护账户余额。转账、借贷本金和报销到账从普通收支中区分，符合统计范围的已关联退款会冲减支出。实现细节见[架构说明](ARCHITECTURE.md)。
