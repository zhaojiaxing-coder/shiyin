# 架构治理进度

## 2026-12-07 · 同步仓储时间源归一

- 复用 `core:common` 的 TimeSource 和 `DataModule.provideTimeSource`，不新建抽象。
- 迁移同步仓储三处墙上时间读取，生产计算仍是 epoch 毫秒除以 1000。
- 保留逻辑时钟、留存期限、OutboxDao、SessionStore、接口和 Room schema。
- 直接构造调用方仅新增契约测试；生产由既有 @Inject 构造和 Hilt provider 装配。
- 实现前写三条确定性断言；没有运行测试、生成追踪矩阵、构建 APK 或连接后端。
- 改动面：无依赖、配置、环境变量、权限、协议或迁移变化；构造器新增内部依赖。
- 只以静态检查交付，测试与构建状态为未验证。
- 独立静态复审未发现明确缺陷；复核了已有 Hilt 时间源绑定、构造调用方、MockK 依赖及规格 ID，不代表编译或测试通过。

决策见 `ADR-0001-sync-time-source.md`，动态验证及较大候选见 `TASKS.md`。
