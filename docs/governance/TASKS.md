# 架构治理任务池

## 本批已实现，待动态验证

- [x] 将 RemoteSyncRepository 的三处系统时钟读取统一到已有 TimeSource。
- [x] 实现前写入队、应答和清理边界的确定性契约断言。
- [ ] 允许测试后执行 `./gradlew :core:data:testDebugUnitTest` 与 Android 构建，检查 Hilt 装配。
- [ ] 允许执行检查后运行 `python3 tools/spec_check.py`；本批不运行，也不改生成矩阵来伪造验收。

## 需要独立方案与验证的较大候选

- [ ] 服务端 TrackController / CatalogController 的应用编排下沉：有上传、真实文件写入、事务及用户归属约束，
  必须先保留现有 HTTP/错误码基线再做完整调用方迁移；本轮不测试，不做大搬迁。
- [ ] 客户端同步 UI 接线：SPEC-DATA-11 的仓储仍是独立骨架，UI 接入涉及本地字段语义与应用后 ackPull，
  属于产品行为，不为架构统一擅自接入或推进游标。

## 明确保留

- `/api/tracks*` 与 metadata/lyrics/cover 是现行兼容接口及不同职责，不因共享曲目 ID 就合并或删除。
- 不替换框架、不升级依赖、不重写现有数据库或本机数据。
