## 这个 PR 做了什么

<!-- 一句话说明意图 -->

## 改动的类型

- [ ] 新功能
- [ ] 缺陷修复
- [ ] 重构（不改变行为）
- [ ] 文档 / 截图
- [ ] 构建与依赖

## 与财务口径的关系

<!-- 是否触及金额、账户余额、统计、导入隔离、备份结构？如果触及，说明改前 / 改后 -->

## 怎么验证

<!-- 测试命令、手工步骤、截图前后对比 -->

- [ ] `./gradlew detekt` 通过（零 Detekt baseline，包含 `detekt-formatting`）
- [ ] `./gradlew :core:domain:test testDebugUnitTest lintDebug` 通过
- [ ] 涉及 UI 改动时已通过 `./gradlew :app:testDebugUnitTest -PonlyScreenshots=true`
- [ ] GitHub Actions `Android CI` 检查通过
- [ ] 新增或修改的财务逻辑有对应测试
- [ ] 数据库结构变更附 Migration 与 `core/database/schemas` 快照
- [ ] 没有提交签名、口令、真实账单或本机路径

## 已知遗留

<!-- 这次没做但不该忘的部分，没有就写"无" -->
