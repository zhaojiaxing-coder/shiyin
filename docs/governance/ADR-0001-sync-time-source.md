# ADR-0001：同步仓储复用既有 TimeSource

- 日期：2026-12-07
- 状态：本批实现；测试和构建未执行
- 范围：`core/data/.../sync/RemoteSyncRepository.kt`

## 架构地图与权威来源

`RemoteSyncRepository → TimeSource ← DataModule.provideTimeSource`。
同一 DataModule 已向历史、收藏、备份、歌词等仓储提供系统时钟；同步仓储原有三处直接
`System.currentTimeMillis()`，绕过已有 seam，无法以相同方式控制入队、确认和清理时间。

同步状态所有权保持原状：OutboxDao 持有待提交行，SessionStore 持有设备与已确认游标，
服务端重打 logical_ts 并处理合并；本批不改变表、游标推进或网络请求。

## 决策与不变量

构造注入已有 TimeSource，迁移三处读取并删除旧的直接系统时钟调用。
不新增 Clock 接口、默认参数、适配器或新的 Hilt provider。

- 入队 updatedAtSec 仍为当前毫秒除以 1000。
- markSynced 仍在 push 返回后读取当前时间，保持秒级单位。
- pruneSynced 仍为当前秒减 retentionSec，默认七天不变。
- logicalTs 继续由游标与 outbox 最大值计算，与墙上时间无关。

## 方案取舍与 Deletion Test

拒绝另建 SyncClock：TimeSource 与生产 adapter 已存在，同义新接口只会制造第二套标准。
如果后续同步需要单调时间或服务端校时时间，而不再是 epoch 毫秒，才重新评估专用 seam。

保留 TimeSource：移除它会将真实时钟依赖重新扩散到所有仓储及其测试，降低 locality。
生产仍由 DataModule 的系统时钟提供时间，不在测试中替换全局系统时间。

## 守卫与验证边界

实现前写三条公开方法契约测试：入队时间与逻辑时钟独立、应答后读取时间、清理边界。
使用现有 MockK/协程测试依赖，所有网络和 DAO 均 mock；关联既有 SPEC-DATA-11，未新增需求 ID。
数值断言来自既有秒级存储行为和本决策的注入契约，不是实现后反推快照。

本批未运行测试、规格追踪脚本或 Gradle；Hilt 绑定和构造调用方仅静态核对，不能声称构建通过。
