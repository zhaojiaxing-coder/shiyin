# 拾音 · Shiyin

一个**本地优先**的 Android 音乐播放器，也是一份可以照着读的现代 Android 工程样板：Kotlin + Jetpack Compose + MVVM + 多模块 + SDD。

> 仓库：<https://gitee.com/have-a-cup-of-java11/shiyin>
>
> 不登录、不上传、不聚合版权音源。曲库来自你自己的手机，联网只用于补封面与歌词，且可以完全关掉。

---

## 功能

| 能力 | 说明 |
| --- | --- |
| 曲库 | MediaStore 自动发现，媒体库变化 5 秒内自刷新；支持标题/歌手/最近添加排序 |
| 播放 | Media3 ExoPlayer + MediaSessionService；后台播放、通知与锁屏控制、耳机拔出自动暂停 |
| 队列 | 点击即从该曲开始，顺序沿用当前列表；可查看队列并跳转；冷启动恢复上次歌曲（暂停态） |
| 播放控制 | 循环三态（关/列表/单曲）、随机播放、进度拖拽 |
| 收藏 / 歌单 | Room 持久化，歌单去重、顺序稳定、级联删除；曲库与搜索可一键「加入歌单」 |
| 最近播放 | 按最近播放时间倒序，同一首只留一行并累计次数；收藏与最近均可「查看全部」 |
| 搜索历史 | 最近 6 条持久化到 DataStore，杀进程后仍在；空值忽略、重复置顶 |
| 搜索 | 本地即时搜索，300ms 防抖，标题前缀 > 标题 > 歌手 > 专辑的相关度排序 |
| 歌词 | LRC 解析 + 当前行高亮；来自 lrclib，命中缓存后离线可用 |
| 封面 | iTunes 公开检索，600×600，内存缓存 |
| 主题 | 三态主题 + Material You 动态取色（Android 12+） |

## 快速开始

```bash
git clone <repo-url> shiyin && cd shiyin
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties   # 或用 ANDROID_HOME

./gradlew :app:assembleDebug        # 产物 app/build/outputs/apk/debug/
./gradlew testDebugUnitTest         # JVM + Robolectric 单测
./gradlew lintDebug
python3 tools/spec_check.py         # 规格↔测试追踪
```

要求：JDK 17、Android SDK Platform 35、Gradle 8.11.1（wrapper 自带）。

## 模块结构

```
app/                    导航 · 主题 · 权限 · DI 装配
core/
  model/                纯 Kotlin 领域模型（JVM）
  common/               调度器/时间源抽象 · 格式化 · LRC 解析（JVM）
  database/             Room：收藏、歌单、历史、歌词缓存
  network/              Retrofit：lrclib（歌词）、iTunes（封面）
  datastore/            DataStore：主题、动态取色、联网开关
  data/                 仓储实现 · 用例 · DTO↔领域映射
  media/                MediaSessionService · PlaybackConnection · 快照
  designsystem/         主题、色彩、空/错/载状态组件
  testing/              共享测试规则（MainDispatcherRule）
feature/
  library/              曲库
  search/               搜索
  profile/              我的 · 歌单详情
  player/               全屏播放器 · 迷你播放条
build-logic/            5 个约定插件（application/library/feature/hilt/jvm）
specs/                  SDD 规格（产品 + 7 个能力域）
docs/                   调研 · 架构 · 验证清单 · 5 份 ADR
tools/spec_check.py     规格↔测试双向追踪校验
```

**依赖方向**：`app → feature:* → core:*`，feature 之间零依赖，跨页跳转由 `app` 的导航层串联。

## 架构一览

```
Compose UI ──(事件)──> ViewModel ──> UseCase ──> Repository ──> MediaStore / Room / DataStore / Retrofit
     ▲                    │
     └──(StateFlow<UiState>)┘
                              └──> PlaybackConnection ──> MediaController ──> MediaSessionService ──> ExoPlayer
```

- **单向数据流**：UI 只渲染 `UiState`、只上抛事件；不在 Composable 里改业务状态。
- **单一真源**：曲库=MediaStore，用户数据=Room，偏好=DataStore（见 ADR-0002）。
- **播放内核独立**：`core:media` 对全 App 提供播放能力，避免 feature 互相依赖（见 ADR-0003）。
- **可测性优先**：调度器、时间源、网络、存储全部接口化注入。

## SDD：规格先行

```
specs/*.md  ──(需求 ID + GIVEN/WHEN/THEN)──> 实现  ──(// Spec: SPEC-XXX-nn)──> 测试
     ▲                                                                          │
     └──────────────── tools/spec_check.py 双向校验 ◄──────────────────────────┘
```

- 35 条需求，编号 `SPEC-{LIB,PLAYER,SEARCH,COLLECT,ENRICH,SETTINGS,PERM}-nn`；
- 31 条已有测试守护（75 个 JVM 用例 + 3 个 Compose UI 用例），其余 4 条为纯系统级行为，列在 `docs/verification.md` 的手工矩阵；
- 任一测试引用了不存在的需求 ID → 校验脚本直接失败（防止"测试写了个假的规格号"）；
- 追踪矩阵由脚本生成：`specs/traceability.md`。

## 学习地图：九个核心主题在代码里的位置

| 主题 | 看哪里 |
| --- | --- |
| 界面（声明式 UI） | `feature/*/…Screen.kt`：Composable、状态提升、`LazyColumn`、Material 3 |
| 组件与生命周期 | `core/media/PlaybackService.kt`（Service 生命周期）、`MainActivity`（Activity）、`ShiyinApp` 的 `LaunchedEffect` |
| 权限 | `app/…/permission/MediaPermissions.kt` + `ShiyinApp` 的 launcher + `LibraryScreen` 的拒绝态 |
| 网络 | `core/network/*`（Retrofit + kotlinx.serialization + OkHttp 拦截器）、`core/data/lyric`（选优与缓存） |
| 本地存储 | `core/database/*`（Room 实体/DAO/事务/Flow 查询）、`core/datastore/*`（DataStore） |
| 异步 | `core/common/AppDispatchers.kt`、`PlaybackConnection` 的 `callbackFlow`/轮询、`SearchViewModel` 的 `debounce` |
| 架构分层 | `docs/architecture.md` + `build-logic` 的依赖注入约定 + 各模块 `build.gradle.kts` |
| 测试 | `core/common/src/test`（纯函数）、`core/database/src/test`（Robolectric DAO）、`core/data/src/test`（用例） |
| 构建与发布 | `gradle/libs.versions.toml`、`build-logic/convention`、`app/build.gradle.kts`（R8/签名）、`.github/workflows/ci.yml` |

## 技术栈

Kotlin 2.0.21 · Compose BOM 2024.12.01 · Material 3 · AGP 8.7.3 / Gradle 8.11.1 · Hilt 2.52（KSP）· Room 2.6.1 · DataStore 1.1.1 · Media3 1.5.1 · Retrofit 2.11 + kotlinx.serialization · Coil 2.7 · JUnit4/Truth/Turbine/MockK/Robolectric

## 文档

| 文档 | 内容 |
| --- | --- |
| `docs/final-report.md` | **一页交付**：结论、方案、结构、关键实现、验证、限制 |
| `docs/research.md` | 开源项目调研（NIA / UAMP / InnerTune / JetpackMvvm）与可借鉴点、放弃项的理由 |
| `docs/architecture.md` | 分层、数据流、线程模型、错误策略、测试策略 |
| `docs/verification.md` | 已实测项、待执行命令、手工验收矩阵、风险登记 |
| `docs/adr/` | 5 份架构决策记录 |
| `specs/` | 产品与能力规格、任务拆解 |

## 已知限制

- 本次交付**未执行编译与运行**，首次构建结果以 `docs/verification.md` §2 的实际输出为准。
- 曲库为全量加载，> 2000 首时需引入 Paging 3。
- 权限首启集中申请，通知权限的时机化申请待改进（ADR-0005 已登记缺陷）。
- UI 自动化仅覆盖曲库页（`LibraryScreenTest`）；播放页与「我的」页依赖手工矩阵。

## License

MIT，见 [LICENSE](LICENSE)。
