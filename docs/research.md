# 调研：开源 Android 项目能借什么

> 调研时间：2026-11。所有结论均标注来源，未验证的数字不写。三个问题：架构怎么分层、工程怎么组织、产品怎么做。

## 0. 结论先行

| 维度 | 采纳的做法 | 来源 | 放弃的做法 |
| --- | --- | --- | --- |
| 分层 | `app / feature / core` 三层，feature 之间零依赖 | Now in Android | 按技术层分包（ui/data/net 各一个模块） |
| 构建 | Version Catalog + build-logic 约定插件 | Now in Android | 每个模块复制 30 行 android{} |
| 数据 | 单一真源 + 仓储屏蔽来源 | Now in Android（离线优先） | UI 直接查 MediaStore |
| 播放 | 播放器放 Service，UI 通过 MediaController 控制 | UAMP / Media3 官方文档 | 播放器放 ViewModel |
| 状态 | UiState 单向流动，事件上抛 | Now in Android / InnerTune | Composable 内直接改业务状态 |
| 产品 | 迷你播放条常驻 + 空态给行动 | UAMP / 主流音乐 App | 只在播放页控制播放 |
| 搜索 | 输入防抖 + 相关度排序 | 通用实践 | 每敲一个字全量查询 |

## 1. 起点：项目盘点结果

| 检查项 | 结果 |
| --- | --- |
| lark-cli 云盘/知识库检索「项目」 | 命中 20+ 条，全部为飞书模板中心示例（含虚构成员「周北北」「沈小茜」）与面试资料，无真实项目清单 |
| lark-cli 多维表格检索 | 唯一「项目」表为模板样例数据（5 条：提升用户体验/优化产品功能/完成用户拉新…），非个人项目 |
| 本地 Android 工程 | 仅 `im-sync/apps/android`：Kotlin + Compose，1254 行，3 个页面（登录/好友/聊天），绑定同仓库自建 IM 后端 |
| 是否改造它 | 否。领域是 IM 而非媒体；无独立运行能力（依赖 im-sync 服务端）；改造等于重写并破坏原仓库用途 |
| 结论 | 新建独立开源项目 |

## 2. Now in Android（Google 官方架构样板）

- 仓库：<https://github.com/android/nowinandroid>
- 结构：`app` / `feature:*` / `core:*` / `sync` / `benchmark` / `build-logic`；多个中文拆解文章给出的模块数为 22 个（另有文章称 60+，说明其仍在演进，具体数字以仓库为准）。
- 核心心智模型：`Repository/UseCase → Flow → ViewModel → UiState → Compose`，UI 只观察状态、只上抛事件。
- 数据层：离线优先，Room 作为单一真源，网络结果先落库再由 UI 观察。
- 构建：`build-logic` 里的 convention plugins + `libs.versions.toml`，模块 build 文件只保留本模块差异。

**借鉴到拾音**
1. 三层模块划分与「feature 不互相依赖」的硬边界（用约定插件固化，而不是靠自觉）。
2. 约定插件 + 版本目录——13 个模块的 `android{}` 配置只写一次。
3. UDF：所有 ViewModel 暴露 `StateFlow<UiState>`，Composable 不再持有可变业务状态。
4. 离线优先：本项目的「离线」不是缓存网络数据，而是**曲库本来就来自本机**，网络只做封面/歌词补强，失败即降级（比 NIA 更彻底）。

**不照搬**
- `sync` 模块与 WorkManager 同步：本地播放器没有远端真源，引入同步只会增加一致性负担。
- 60 个模块的粒度：对单人项目是负资产，本期 13 个模块（含 build-logic 共 14 个 Gradle 子项目）已达可维护与可理解的平衡点。

## 3. UAMP（官方音乐播放器示例）与 Media3

- 仓库：<https://github.com/android/uamp>
- 架构（DeepWiki 对源码的梳理）：MVVM，围绕 `MediaBrowserService` 组织。`MusicService : MediaBrowserServiceCompat` 负责 ExoPlayer/CastPlayer、MediaSessionCompat、通知、媒体目录（`JsonSource`/`BrowseTree`）；`MusicServiceConnection` 封装 `MediaBrowserCompat`，向 ViewModel 暴露 `isConnected`/`playbackState`/`nowPlaying` 与 `transportControls`；ViewModel 负责页面状态；Fragment 只做展示。
- 关键工程细节：`sessionToken` 必须在 `onGetRoot` 返回前设置，否则连接会静默失败；通知由 `PlayerNotificationManager` 统一管理；通过 `PackageValidator` 限制哪些客户端能连。
- Media3 官方文档（developer.android.com/media/media3）明确了新分工：`Player`（接口）/`ExoPlayer`（默认实现）/`MediaSession`（对外暴露播放并接收外部指令）/`MediaSessionService`（把会话与播放器放在独立于 Activity 的 Service 中）/`MediaController`（外部客户端控制器，实现 Player 接口，调用会转发给会话）。

**借鉴到拾音**
1. 播放器必须在 Service：`PlaybackService : MediaSessionService` + `ExoPlayer` + `MediaSession`。
2. 连接层单独一层：`PlaybackConnection` 把 `Player.Listener` 回调 + getter 轮询翻译成 `StateFlow<PlaybackSnapshot>`，ViewModel 不直接碰 Media3 类型。
3. 通知/锁屏/耳机拔出交给框架：`setAudioAttributes(..., handleAudioFocus = true)` 与 `setHandleAudioBecomingNoisy(true)`，不自己写 `ACTION_AUDIO_BECOMING_NOISY` 广播。
4. 「上一首」手感：播放超过 3 秒先回本曲开头（UAMP 同类实现的产品惯例）。

**不照搬**
- `MediaBrowserServiceCompat` + `MediaSessionCompat`（androidx.media 旧栈）：Media3 已是官方推荐路径，新项目没有兼容包袱。
- `BrowseTree` 媒体目录树：本地曲库直接查 MediaStore 更快，Android Auto 支持留作后续。

## 4. InnerTune / Metrolist（Compose 音乐客户端）

- 仓库：<https://github.com/z-huang/InnerTune>（GitHubAtlas 记录约 6.1k stars、Kotlin 82%）；Metrolist 为其活跃分支/衍生（GitHub 镜像记录约 14.5k stars、9 个 Gradle 模块）。
- 技术栈：Kotlin + Compose + Material 3 + Hilt + KSP；模块按「能力」拆：`app`、`innertube`（非官方 API 封装）、`betterlyrics`/`lrclib`/`kugou`（歌词源）、`discordrpc` 等。
- 产品面：后台播放、离线缓存、同步歌词、动态取色、Android Auto、本地化（Crowdin/Weblate）。

**借鉴到拾音**
1. **按能力拆模块而非按页面**：歌词源、封面源各自可替换——本项目的 `core:network` 只放两个最小接口，替换数据源不动 UI。
2. 动态取色（Material You）作为默认，同时保留品牌色回落。
3. 多歌词源的思想 → 本期只接 lrclib，但仓储接口 `LyricRepository` 预留了替换点。

**不照搬（且刻意相反）**
- 它们通过非官方接口访问 YouTube Music，属于灰色地带（README 自带免责声明）。拾音**只做本地播放**，在线部分仅限公开、无需授权的元数据接口，避免把学习项目做成侵权风险。

## 5. Gitee：JetpackMvvm（中文社区 MVVM 框架）

- 仓库：<https://gitee.com/jansonshen2016/JetpackMvvm>（另有 `hegaojian/JetpackMvvm` 系列镜像），Apache-2.0。
- 提供：`BaseActivity`/`BaseFragment`/`BaseViewModel` 基类、统一页面状态（加载中/空/错误/成功）、ViewBinding/DataBinding 支持、Retrofit + 协程封装、自动缓存、Glide/Gson/日志工具。

**借鉴到拾音**
1. 「统一页面状态」的产品价值：空态/错误态/加载态必须成体系，否则每个页面各写一套文案。→ `core:designsystem` 的 `EmptyState` / `ErrorState` / `LoadingState`。
2. 基类封装的教训：基类能省代码，但会把「页面」与「框架」耦合死。拾音只用**约定插件 + 组合式函数**达到同样效果，不引入继承层级。

**不照搬**
- `BaseActivity` 继承体系：Compose 时代页面是函数，继承基类没有收益，且阻碍测试。

## 6. 互联网产品设计：从这些项目里提炼的 5 条

| 原则 | 依据 | 在拾音中的落地 |
| --- | --- | --- |
| 播放必须"随手可控" | UAMP 把播放控制同时暴露给通知/锁屏/Auto；主流音乐 App 都有迷你条 | `MiniPlayer` 常驻三个主页面，点击进全屏 |
| 空态要给下一步 | JetpackMvvm 的统一状态页；NIA 的空态带操作 | 空曲库给"授予权限"，无歌词给"暂无歌词"而非空白 |
| 失败要局部化 | NIA 的离线优先：网络失败不影响已缓存内容 | 封面/歌词失败只降级该区域，列表与播放不受影响 |
| 首屏不要全屏 loading | 主流 App 用骨架/局部占位 | 曲库加载用 `LoadingState`，但底栏与迷你条始终可用 |
| 权限要先解释再申请 | Android 官方最佳实践；被永久拒绝后只能跳设置 | 文案说明"仅读取媒体文件，不上传"，永久拒绝跳系统设置 |

## 7. 参考链接

- Now in Android：<https://github.com/android/nowinandroid>
- 结构拆解（中文）：<https://juejin.cn/post/7649421430310535206>
- UAMP：<https://github.com/android/uamp>
- UAMP 架构梳理：<https://deepwiki.com/android/uamp/2-architecture>
- Media3 概览：<https://developer.android.com/media/media3>
- InnerTune：<https://github.com/z-huang/InnerTune>
- Metrolist：<https://github.com/MetrolistGroup/Metrolist>
- JetpackMvvm（Gitee）：<https://gitee.com/jansonshen2016/JetpackMvvm>
- lrclib API：<https://lrclib.net/docs>
- iTunes Search API：<https://performance-partners.apple.com/search-api>
