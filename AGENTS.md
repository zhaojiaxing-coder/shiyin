# 拾音 · Agent 工作入口

Android 本地优先音乐播放器：Kotlin + Compose + 多模块 MVVM。`:server` 是独立 JVM
Spring Boot 服务，不是 Ktor；模块清单以 `settings.gradle.kts` 为准。

## 开始前

先读 `CONTRIBUTING.md`，按其中的规格、模块边界与提交推送约定工作。这里只放任务导航，
不重复维护需求数量和测试数量。交付涉及规格的变更时，区分追踪矩阵已关联的用例和本次实际验证的行为。

## 命令（仓库根）

JDK 17；Android 任务另需已配置的 Android SDK。构建插件版本见
`gradle/libs.versions.toml`，本机 SDK 路径在未跟踪的 `local.properties`。

```bash
python3 tools/spec_check.py                 # 规格与测试引用校验，不改文件
./gradlew lintDebug testDebugUnitTest assembleDebug   # Android CI 检查与构建
./gradlew :server:test :server:jar           # 与 CI 一致，测试并构建普通 JAR
python3 tools/check_schema.py               # PostgreSQL DDL 静态校验，不连库
```

这些是待执行命令，不代表已通过；选择对应改动面的命令，不用 Android 构建代替服务端验证。
CI 的执行入口在 `.github/workflows/ci.yml`；`tools/spec_check.py --write` 会重写
`specs/traceability.md`，只在更新追踪矩阵时使用并检查生成 diff。

## 按任务读文档

| 任务 | 先读 | 实现位置 |
| --- | --- | --- |
| 新增行为或改需求 | `CONTRIBUTING.md`、`specs/000-product.md` 和对应能力的规格 | 对应 feature / core / server 模块 |
| 页面、导航、权限 | `docs/architecture.md`、`specs/070-permissions.md` | `feature/`、`app/` |
| 后台播放、系统控制 | `docs/adr/0003-playback-in-core-media.md`、`specs/020-player.md` | `core/media/` |
| 媒体索引、仓储、本地库 | `docs/adr/0002-mediastore-as-source-of-truth.md`、`specs/130-data-layer.md` | `core/data/`、`core/database/` |
| 账号、服务端、同步 | `specs/100-account.md`、`specs/120-server.md` | `server/`、`core/network/`、`core/data/` |
| 备份导入导出 | `specs/090-backup.md`、`docs/research-backup.md` | `core/data/`、`feature/profile/` |
| 验收与未覆盖项 | `docs/verification.md`、`specs/traceability.md` | 对应测试或手工矩阵 |

只读与本次任务相关的分支。需求先在 `specs/` 定义，再由测试上的 `// Spec: SPEC-XXX-nn`
关联；引用存在不等于行为已验收，仍需对应测试结果或 `docs/verification.md` 的手工记录。

架构治理或时间源变更：先读 `docs/governance/PROGRESS.md` 与 `docs/governance/TASKS.md`，再按需读对应 ADR；未运行的测试与构建状态保留为未验证。

## 改动边界

- feature 的跨页装配由 `:app` 负责；领域模型放 `core:model`，不带 Android 类型。
- 数据访问经 `core:data` 仓储，播放逻辑经 `core:media` 的后台服务；完整硬约束见 `CONTRIBUTING.md`。
- 改本地数据库或服务端 schema 前，先核对现有迁移与兼容策略，再同步相关规格和验证项；不把真实用户库当测试夹具。
- `local.properties`、签名文件、Token、用户媒体和备份文件留在本机，不纳入提交。
