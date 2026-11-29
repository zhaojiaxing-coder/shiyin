# 架构说明

## 1. 分层与模块

```
                       ┌──────────────────────────┐
                       │           :app           │  导航 / 主题 / 权限 / 装配
                       └────────────┬─────────────┘
        ┌───────────────┬───────────┼───────────┬───────────────┐
        │               │           │           │               │
 :feature:library  :feature:search  │  :feature:profile  :feature:player  :feature:about  :feature:auth
        │               │           │           │               │
        └───────────────┴───────────┼───────────┴───────────────┘
                                    │
                             ┌──────┴───────┐
                             │  :core:data  │  仓储实现 + 用例
                             └──┬───┬───┬───┘
                    ┌───────────┘   │   └────────────┐
              :core:database  :core:network    :core:datastore
                    │               │                │
                    └───────────────┴────────────────┘
                                    │
                    :core:model (JVM)   :core:common (JVM)
                                    │
                              :core:media   (Media3 播放内核)
                                    │
                              :core:designsystem (Compose 主题与通用组件)
```

> 依赖方向只有一个：**上层依赖下层，feature 之间零依赖**。跨 feature 跳转由 `:app` 用 lambda 串联。

**服务端**：仓库内另有 `server/`（Spring Boot 3.5 + JWT + H2），与 Android 构建完全隔离；
客户端通过 `AuthBackend` 在设备内账号与远端账号之间切换，默认 `LOCAL`。

**账号与导入**：`:feature:auth` 与 `:feature:profile` 的账号区各自注入 `:core:data` 的 `AuthRepository`，
互不引用；默认是**设备内账号**（Room `users` 表 + DataStore 会话指针），切到服务器时改由 `server/` 校验，详见 `specs/100-account.md`。
音频导入走 MediaStore 两阶段写入，曲库仍只有 MediaStore 一个真源（`specs/110-import.md`）。

| 模块 | 类型 | 职责 | 不允许出现的东西 |
| --- | --- | --- | --- |
| `:app` | application | 导航、主题、权限门、DI 装配 | 业务规则 |
| `:feature:*` | library | Screen + ViewModel + UiState | 直接访问 Room/Retrofit/Media3 |
| `:core:data` | library | 仓储实现、用例、DTO↔领域映射 | Android UI 类型 |
| `:core:media` | library | MediaSessionService、连接层、快照 | 页面状态 |
| `:core:database` | library | Room 实体/DAO/数据库/Hilt 模块 | 业务判断 |
| `:core:network` | library | Retrofit 接口、DTO、网络模块 | 领域模型 |
| `:core:datastore` | library | 偏好设置读写 | 业务逻辑 |
| `:core:designsystem` | library | 主题、色彩、通用状态组件 | 领域模型依赖 |
| `:core:model` | JVM | 纯 Kotlin 领域模型 | 任何 Android 依赖 |
| `:core:testing` | JVM | 共享测试规则（`MainDispatcherRule`） | 被生产代码依赖（仅 testImplementation 引入） |
| `:core:common` | JVM | 调度器/时间源抽象、格式化、LRC 解析 | 任何 Android 依赖 |

**为什么 model 与 common 是 JVM 模块**：它们的单测不需要 Robolectric，秒级运行；同时也从编译期禁止了「在领域模型里塞 Uri/Context」的坏习惯。

## 2. 单向数据流

以「点击列表里的一首歌」为例：

```
用户点击
  → LibraryScreen 调 viewModel.onSongClick(song)
  → LibraryViewModel 取当前排序列表，调 BuildQueueUseCase 得到 (songs, startIndex)
  → PlaybackConnection.playQueue()  →  MediaController.setMediaItems + prepare + play
  → PlaybackService 内的 ExoPlayer 真正播放

状态回流
  ExoPlayer 状态变化 → Player.Listener → PlaybackConnection.publish()
  → MutableStateFlow<PlaybackSnapshot> → 各 ViewModel combine → UiState
  → Compose 重组（只重组读取了该状态的区块）
```

要点：
- UI **从不**主动查询播放状态，只订阅。
- 进度用 500ms 轮询而不是逐帧回调：Media3 没有高频进度回调，逐帧 `currentPosition` 反而更贵。
- 拖动进度条期间用本地 `dragValue` 覆盖轮询值，否则手指未松就被 ticker 抢回。

## 3. 线程模型

| 工作 | 调度器 | 说明 |
| --- | --- | --- |
| Compose 重组 / 状态写入 | Main | 单线程，避免竞态 |
| MediaStore 查询、Room 读写、网络 | `AppDispatchers.io` | 通过接口注入，测试可替换为 TestDispatcher |
| LRC 解析、搜索排序 | 调用方线程（通常 io/default） | 纯 CPU、数据量小（< 5000 首） |
| ExoPlayer 内部 | 由 Media3 管理 | 主线程创建与访问 Controller |

`Dispatchers.Main` 不可在 JVM 单测中使用——这正是 `AppDispatchers` 存在的理由。

## 4. 错误处理策略

| 层 | 做法 |
| --- | --- |
| 网络 | `apiCall {}` 统一包装：取消透传、异常分类，不向上抛 `IOException` |
| 仓储 | `kotlin.Result` 或 `Flow` 抛异常（仅曲库），由 ViewModel 决定降级 |
| ViewModel | 映射为 `ErrorKind`（PERMISSION/NETWORK/NOT_FOUND/PARSE/UNKNOWN），产出 `Failed` 状态 |
| UI | 只认 `ErrorKind`，不读 exception message；权限态与空态视觉可区分 |
| 播放 | `onPlayerError` 写入 `snapshot.errorMessage`，不弹全屏错误 |

**反模式（本项目明确禁止）**：在仓储里 `catch { emptyList() }`。它会让「没权限」「没文件」「查询失败」在 UI 上完全一样，用户无从判断。

## 5. 关键决策

| 编号 | 决策 | 文档 |
| --- | --- | --- |
| ADR-0001 | 多模块 + 约定插件，而非单模块 | `docs/adr/0001-modularization.md` |
| ADR-0002 | MediaStore 作为曲库唯一真源，不复制进 Room | `docs/adr/0002-mediastore-as-source-of-truth.md` |
| ADR-0003 | 播放内核独立为 `:core:media`，不放 feature | `docs/adr/0003-playback-in-core-media.md` |
| ADR-0004 | 在线补全只用公开接口，默认可关闭 | `docs/adr/0004-online-enrichment.md` |
| ADR-0005 | 权限首启一次性申请，而非时机化申请 | `docs/adr/0005-permission-timing.md` |

## 6. 测试策略

| 层 | 手段 | 覆盖对象 |
| --- | --- | --- |
| 纯逻辑 | JUnit4 + Truth | LRC 解析、格式化、匹配键、搜索排序、建队、循环模式映射、歌词选优 |
| DAO | Robolectric + 内存 Room | 歌单顺序/去重/级联、历史 upsert、收藏原子切换 |
| ViewModel | 协程测试（TestDispatcher）+ 假仓储 | 曲库空态/权限态/排序、搜索防抖与无结果 |
| 配置 | Robolectric `@Config(sdk=...)` | 不同 API 级别下的权限选择、DataStore 往返 |
| UI | Compose UI Test | 曲库页列表项文案、收藏回调、权限态文案 |
| 规格 | `tools/spec_check.py` | 规格↔测试双向引用是否完整 |

测试只写「会失败的行为」：不为 getter、不为框架本身写测试。当前 41 条规格中 36 条有自动化守护，其余 5 条（后台播放、控制手势、队列跳转、冷启动恢复、WorkManager 周期任务）依赖 `docs/verification.md` 的手工矩阵——不把「无法自动化的部分」伪装成已覆盖。

## 7. 已知限制

| 限制 | 影响 | 缓解 |
| --- | --- | --- |
| 未在真机/模拟器运行 | UI 细节、通知样式、权限弹窗未经实机验证 | `docs/verification.md` 给出可复现的手工矩阵 |
| 无 UI 测试落地 | 文案与交互回归靠人工 | 规格里已写好 Gherkin，后续可直接转 Compose 测试 |
| 曲库全量加载 | > 2000 首时首屏可能变慢 | 后续引入 Paging 3（tasks.md 已登记） |
| 无迁移测试 | schema 变更风险 | 已导出 schema，首次迁移时补 MigrationTestHelper |
| UI 测试仅覆盖曲库页 | 其余页面文案/交互回归靠人工 | 播放页与「我的」页按 `docs/verification.md` §3 走查 |
| 「新建并加入」非事务 | 中途失败会留下空歌单 | 用户可见并可删除；已作为已知降级写入 `specs/040-collection.md` |
