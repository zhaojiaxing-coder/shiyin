# Android 技术栈覆盖盘点

> 目的：回答「这个项目还缺哪些 Android 常用内容」。逐项标注**已覆盖 / 本轮新增 / 未覆盖**，未覆盖的写清原因与触发条件，避免用「以后再说」搪塞。

## 1. 结论

- 主链路（数据 → 播放 → 界面 → 构建）已形成闭环；
- 已补齐 11 项工程高频内容：XML/View 体系、ViewBinding、RecyclerView、经典 Activity、Compose↔View 双向互操作、WorkManager、SplashScreen、SAF 文件读写、JSON 格式版本化、Espresso、assets 读取；
- 仍有 6 项未做，其中 3 项属于「需要真机/性能基线才能验证」，2 项属于「引入后维护成本高于收益」，1 项是明确的工程债（字符串未资源化）。

## 2. 覆盖矩阵

| 领域 | 技术点 | 状态 | 位置 |
| --- | --- | --- | --- |
| 界面 | Jetpack Compose、Material 3、主题与动态取色 | 已有 | `core/designsystem`、`feature/*` |
| 界面 | **XML 布局 + ViewBinding + RecyclerView + 经典 Activity** | **本轮新增** | `feature/about`（`activity_licenses.xml`、`LicenseAdapter`、`LicensesActivity`） |
| 界面 | **Compose ↔ View 双向互操作** | **本轮新增** | `AboutScreen`（`AndroidView`）、`activity_licenses.xml`（`ComposeView`） |
| 界面 | 深色主题、`values-night` | 已有 / 本轮补 XML 侧 | `app/res`、`feature/about/res` |
| 组件与生命周期 | Activity、Service（`MediaSessionService`）、`Application`、`lifecycleScope` | 已有 | `app`、`core/media`、`feature/about` |
| 组件与生命周期 | **SplashScreen API** | **本轮新增** | `app/res/values/themes.xml`、`MainActivity` |
| 导航 | Navigation Compose + 类型安全路由 | 已有 | `app/navigation` |
| 权限 | 运行时权限、按 SDK 分支、永久拒绝引导 | 已有 | `app/permission` |
| 网络 | Retrofit + OkHttp + kotlinx.serialization + 超时与 UA | 已有 | `core/network` |
| 服务端 | **Spring Boot 3.5 + Spring Security(JWT) + JPA + H2** | **本轮新增** | `server/` |
| 服务端 | **multipart 上传（大小/类型校验 + 落盘脱敏）** | **本轮新增** | `server/…/TrackController.kt` |
| 联调 | **可切换账号来源（LOCAL/REMOTE）+ Retrofit Bearer 客户端** | **本轮新增** | `core/data/auth/RemoteAuth.kt` |
| 本地存储 | Room（实体/DAO/事务/Flow 查询） | 已有 | `core/database` |
| 本地存储 | DataStore Preferences（设置 + 搜索历史 JSON） | 已有 | `core/datastore` |
| 本地存储 | **assets 读取 + JSON 解析** | 本轮新增 | `feature/about/LicenseRepository` |
| 本地存储 | SAF 导出/导入（CreateDocument / OpenDocument）+ 流式读写与大小上限 | 已有 | `core/data/backup`、`feature/profile` |
| 本地存储 | **Room 迁移 v1→v2（手写 Migration + 唯一索引）** | **本轮新增** | `core/database/Migrations.kt` |
| 安全 | **口令散列（PBKDF2-HMAC-SHA256 + 随机盐 + 常量时间比较）** | **本轮新增** | `core/data/auth/PasswordHasher.kt` |
| 安全 | **设备内账号 + 会话持久化 + 准入控制** | **本轮新增** | `core/data/auth`、`core/datastore/SessionStore.kt` |
| 文件 | **写入 MediaStore（IS_PENDING 两阶段提交 + 同名去重）** | **本轮新增** | `core/data/importer/ImportRepository.kt` |
| 兼容性 | **文件格式版本化（schemaVersion 校验 + 未知字段容忍）** | **本轮新增** | `core/data/backup/BackupCodec` |
| 异步 | Coroutines / Flow / 防抖 / 并发拉取 | 已有 | `core/common`、`feature/*` |
| 异步 | **WorkManager（周期任务 + 约束 + 唯一任务）** | **本轮新增** | `core/data/lyric/LyricCacheWorker`、`ShiyinApplication` |
| 后台媒体 | ExoPlayer、MediaSession、前台服务类型、通知控制 | 已有 | `core/media` |
| 架构 | 多模块 + 约定插件 + MVVM + UDF + Hilt | 已有 | 全仓 |
| 测试 | JUnit/Truth、Robolectric（DAO/布局/配置）、协程测试、Compose UI Test、MockK | 已有 | 各模块 `src/test`、`src/androidTest` |
| 测试 | **Espresso + ActivityScenario（View 体系）** | **本轮新增** | `app/src/androidTest` |
| 构建发布 | 版本目录、R8、签名配置、App Bundle、CI | 已有 | `gradle/`、`build-logic`、`.github/workflows` |
| 可观测性 | 结构化日志（OkHttp BASIC） | 部分 | `core/network` |

## 3. 未覆盖项与原因

| 项 | 为什么没做 | 何时该做 |
| --- | --- | --- |
| **Paging 3** | 当前曲库全量加载在 500 首量级可用；引入 Paging 会同时改造 MediaStore 查询、Repository、ViewModel、列表 UI 四处，收益要在 >2000 首才显现 | 出现「首屏卡顿」实测数据后 |
| **Room 迁移（v1→v2）+ MigrationTestHelper** | 目前 schema 仍是 v1，没有迁移可测；为演示而造一次迁移等于给真实用户增加一次无意义升级 | 第一次真的要加字段时，同批补迁移测试 |
| **Baseline Profile / Macrobenchmark** | 需要真机 + profileable 构建，本环境未编译，写了也无法验证 | 发布前做启动耗时优化时 |
| **Glance 桌面小组件** | 需要单独进程模型与 `glance-appwidget` 依赖，属于新功能而非现有能力补全 | 有「桌面查看正在播放」需求时 |
| **Compose Multiplatform / KMP** | 会引入第二套构建与资源体系，与本项目「单体 Android」目标冲突 | 明确要复用 UI 到 iOS/桌面时 |
| **Firebase / 崩溃上报 / 埋点** | 涉及第三方账号与隐私声明，且与「不登录、不上传」的产品原则冲突 | 明确要发布到应用市场时，需先改隐私政策 |
| **字符串资源化（i18n）** | 现状是 Compose 内硬编码中文，只给 XML 页做了 `strings.xml`；全面资源化是纯体力活 | 需要多语言时；这是**已知工程债**，不是「已覆盖」 |

## 4. 如果继续做，建议顺序

1. **字符串资源化**（1–2 小时，纯收益：解锁多语言、减少 lint 告警）
2. **Paging 3**（半天，需要真实大曲库样本验证）
3. **Baseline Profile**（需要真机，收益是可量化的启动指标）
4. Room 迁移：等到确实要加字段时，与 `MigrationTestHelper` 一起做
