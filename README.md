# 拾音 · Shiyin

<p align="center">
  <b>把手机里已有的音乐放好、放顺、放得下去。</b><br/>
  <sub>本地优先（local-first）的 Android 音乐播放器 · 不登录 · 不上传 · 不聚合版权音源</sub>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-35-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 35">
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Compose">
  <img src="https://img.shields.io/badge/Media3-1.5.1-3DDC84?style=flat-square" alt="Media3">
  <img src="https://img.shields.io/github/actions/workflow/status/zhaojiaxing-coder/shiyin/ci.yml?style=flat-square&label=CI" alt="CI">
  <img src="https://img.shields.io/github/stars/zhaojiaxing-coder/shiyin?style=flat-square&label=Stars" alt="GitHub Stars">
  <img src="https://img.shields.io/badge/license-MIT-2F74C0?style=flat-square" alt="MIT">
</p>

> 仓库：<https://github.com/zhaojiaxing-coder/shiyin>

## What is Shiyin

Shiyin（拾音）是一个**本地优先（local-first）**的 Android 音乐播放器：曲库、播放、收藏、歌单与备份全部在设备内完成，默认不登录、不上传。它以系统 MediaStore 为曲库唯一真源，用 Media3 管理后台播放，以多模块 + 规格驱动开发（SDD）组织代码，并保留一条 Compose ↔ View 互操作链路。

它适合两类人：想读一个现代 Android 工程样板的人，和只想在手机上安静听本地音乐的人。

## 目录

- [What is Shiyin](#what-is-shiyin)
- [为什么本地优先](#为什么本地优先)
- [与同类播放器对比](#与同类播放器对比)
- [核心能力](#核心能力)
- [架构](#架构)
- [规格驱动开发（SDD）](#规格驱动开发sdd)
- [快速开始](#快速开始)
- [技术栈](#技术栈)
- [设计决策](#设计决策)
- [FAQ](#faq)
- [Roadmap](#roadmap)
- [边界](#边界)
- [License](#license)

拾音不是一个"要什么有什么"的播放器。它只回答一个问题：**当音乐本来就在你手机里时，播放器应该多做一步什么、少做一步什么。**

曲库的唯一真源是系统的 MediaStore（Android 媒体库）；播放、歌单、收藏、搜索、备份都在设备内完成。联网只用于两件可关闭的事：补封面与歌词。

---

## 为什么本地优先

这不是一句口号，而是四条可验证的取舍，以及它们各自的代价：

| 取舍 | 依据 | 代价 |
| --- | --- | --- |
| **数据本来就在设备上** | 把曲库复制到云端只增加一致性维护成本（扫描、删除、改名、多端冲突），不增加任何播放能力 | 没有跨设备同步 |
| **离线是硬约束** | 地铁、电梯、飞机上网络不可靠；播放依赖联网，产品就在最需要它的时候失效 | 没有在线曲库与推荐 |
| **隐私成本为零** | 不登录、不上传，就不需要账号体系、隐私政策与数据合规链路 | 没有社交与云歌单 |
| **可验证性** | 所有状态都在本机：测试、排障、复现都不需要外部环境 | 多端场景需要额外设计 |

需要完整同步时，"本地优先"应让位于"同步优先"。推翻条件与开放问题写在 [`docs/adr/0002-mediastore-as-source-of-truth.md`](docs/adr/0002-mediastore-as-source-of-truth.md) 与 [`docs/data-layer-design-2026-11-29.md`](docs/data-layer-design-2026-11-29.md)；`server/` 与 `core/data/sync` 已提供可选的同步骨架（账号合并、outbox、push/pull、合并式冲突处理），但端侧 UI 尚未接入。

## 与同类播放器对比

| 维度 | 主流在线音乐 App | 通用本地播放器 | 拾音 |
| --- | --- | --- | --- |
| 登录 / 账号 | 必须 | 通常不需要 | 默认不需要，可选服务端账号 |
| 曲库来源 | 云端曲库 | 本机媒体库 | 本机媒体库（唯一真源） |
| 联网依赖 | 播放依赖网络 | 补封面 / 歌词需联网 | 仅补封面 / 歌词，可关闭 |
| 上传 / 隐私 | 上传听歌行为 | 视实现而定 | 不上传音频、曲库或听歌记录 |
| 代码组织 | 闭源 | 多为单模块 | 多模块 + SDD + 规格追踪 |
| 脱离网络可用性 | 低 | 高 | 高（联网能力可完全关闭） |

这不是「谁更好」的排名，而是适用场景不同：需要海量曲库与推荐时选在线 App；需要把已有本地音乐放好、放顺且不联网时，拾音是一个可读、可改的选项。

---

## 核心能力

**曲库与播放**
- MediaStore 自动发现曲目，媒体库变化 5 秒内自刷新，支持标题 / 歌手 / 最近添加排序。
- Media3 ExoPlayer + `MediaSessionService`：后台播放、通知与锁屏控制、耳机拔出自动暂停。
- 队列语义明确：点击即从该曲开始，顺序沿用当前列表；可查看队列并跳转；冷启动恢复上次歌曲（暂停态）。
- 循环三态（关 / 列表 / 单曲）、随机播放、进度拖拽。

**组织与查找**
- 收藏与歌单用 Room 持久化：歌单去重、顺序稳定、级联删除；曲库与搜索可一键加入歌单。
- 最近播放按时间倒序，同一首只留一行并累计次数。
- 本地即时搜索：300 ms 防抖，相关度按"标题前缀 > 标题 > 歌手 > 专辑"排序。
- 搜索历史最近 6 条持久化到 DataStore，杀进程后仍在。

**在线补全（可关闭）**
- 歌词来自 lrclib：LRC 解析、当前行高亮，命中缓存后离线可用。
- 封面来自 iTunes 公开检索：600×600，内存缓存。
- WorkManager 周期任务清理歌词缓存，带约束执行。

**账号与数据**
- 默认设备内账号：Room + PBKDF2-HMAC-SHA256（随机盐、常量时间比较），不依赖任何服务端。
- 可切换到 Spring Boot 服务端账号（JWT），开关在「我的 → 账号」；本地链路不受影响。
- 收藏与歌单可导出为 JSON（SAF，无需存储权限）；导入前完整校验，重名歌单自动改名。
- 登录后把本地音频导入系统媒体库（MediaStore `IS_PENDING` 两阶段提交 + 同名去重，Android 10+ 免存储权限）。

**刻意保留的双链路**
- 主流程用 Compose；「关于」页保留完整的 XML / View 链路（ViewBinding、RecyclerView、经典 Activity、Espresso），并通过 `AndroidView` 与 `ComposeView` 演示 Compose ↔ View 双向互操作。
- 这不是历史包袱，而是可验证的技术覆盖，清单见 [`docs/tech-coverage.md`](docs/tech-coverage.md)。

---

## 架构

```text
app                      导航 · 主题 · 权限 · DI 装配
├── feature:*
│   ├── library          曲库
│   ├── search           搜索
│   ├── profile          我的 · 歌单详情 · 收藏 / 最近全部
│   ├── player           全屏播放器 · 迷你播放条
│   ├── about            关于 · 开源许可（XML + ViewBinding）
│   └── auth             登录 / 注册
├── core:*
│   ├── model            纯 Kotlin 领域模型（JVM）
│   ├── common           调度器 / 时间源抽象 · 格式化 · LRC 解析
│   ├── database         Room：收藏、歌单、历史、歌词缓存
│   ├── network          Retrofit：lrclib、iTunes
│   ├── datastore        DataStore：主题、动态取色、联网开关
│   ├── data             仓储实现 · 用例 · DTO ↔ 领域映射
│   ├── media            MediaSessionService · PlaybackConnection
│   ├── designsystem     主题、色彩、空 / 错 / 载状态组件
│   └── testing          共享测试规则
├── server               Spring Boot 服务端（可选，JWT + PBKDF2 + H2）
├── build-logic          5 个 Gradle 约定插件
├── specs                SDD 规格（产品 + 13 个能力域）
└── tools                spec_check.py：规格 ↔ 测试双向追踪
```

**依赖方向**：`app → feature:* → core:*`；feature 之间零依赖，跨页跳转由 `app` 的导航层串联。

```text
Compose UI ──(事件)──> ViewModel ──> UseCase ──> Repository ──> MediaStore / Room / DataStore / Retrofit
     ▲                    │
     └──(StateFlow<UiState>)┘
                              └──> PlaybackConnection ──> MediaController ──> MediaSessionService ──> ExoPlayer
```

- **单向数据流**：UI 只渲染 `UiState`、只上抛事件；业务状态不在 Composable 里修改。
- **单一真源**：曲库 = MediaStore，用户数据 = Room，偏好 = DataStore。
- **播放内核独立**：`core:media` 对全 App 提供播放能力，避免 feature 互相依赖。
- **可测性优先**：调度器、时间源、网络、存储全部接口化注入。

---

## 规格驱动开发（SDD）

```text
specs/*.md ──(需求 ID + GIVEN/WHEN/THEN)──> 实现 ──(// Spec: SPEC-XXX-nn)──> 测试
     ▲                                                                     │
     └────────────── tools/spec_check.py 双向校验 ◄────────────────────────┘
```

- **64 条需求**，编号 `SPEC-{LIB,PLAYER,SEARCH,COLLECT,ENRICH,SETTINGS,PERM,ABOUT,BACKUP,ACCOUNT,IMPORT,SERVER,DATA}-nn`；
- **54 条有自动化守护**，共 **141 个用例**（136 个 JVM / Robolectric / Spring + 5 个仪器 / UI）；其余 10 条列在 [`docs/verification.md`](docs/verification.md) 的手工矩阵；
- 测试引用的规格 ID 不存在时，`tools/spec_check.py` 直接失败，防止"假的规格号"；
- 追踪矩阵由脚本生成：[`specs/traceability.md`](specs/traceability.md)。

CI 在每次 push / PR 时执行 `spec_check → lintDebug → testDebugUnitTest → assembleDebug`，并单独构建 `server/`（见 [`.github/workflows/ci.yml`](.github/workflows/ci.yml)）。

---

## 快速开始

要求：JDK 17、Android SDK Platform 35、Gradle 8.11.1（wrapper 自带）。

```bash
git clone https://github.com/zhaojiaxing-coder/shiyin.git
cd shiyin
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties   # 或用 ANDROID_HOME

./gradlew :app:assembleDebug        # 产物 app/build/outputs/apk/debug/
./gradlew testDebugUnitTest         # JVM + Robolectric 单测
./gradlew lintDebug
python3 tools/spec_check.py         # 规格 ↔ 测试追踪
```

服务端（可选）：

```bash
./gradlew :server:bootRun           # 默认 H2，见 server/README 或 docs/research-server.md
```

客户端连本地服务端时，模拟器用 `http://10.0.2.2:8080/`，真机用电脑局域网 IP。明文 HTTP 只在 **debug 构建**允许（`app/src/debug/AndroidManifest.xml`），release 默认只允许 HTTPS。

---

## 技术栈

| 层次 | 技术 |
| --- | --- |
| 语言 / UI | Kotlin 2.0.21、Jetpack Compose（BOM 2024.12.01）、Material 3、XML/View + ViewBinding |
| 架构 | MVVM + UDF、多模块、Hilt 2.52（KSP）、Navigation Compose |
| 播放 | Media3 1.5.1（ExoPlayer + MediaSessionService） |
| 存储 | Room 2.6.1、DataStore 1.1.1、MediaStore、SAF |
| 网络 | Retrofit 2.11 + kotlinx.serialization + OkHttp、Coil 2.7 |
| 后台 / 兼容 | WorkManager、SplashScreen API、Material You 动态取色（Android 12+） |
| 测试 | JUnit4、Truth、Turbine、MockK、Robolectric、Espresso |
| 构建 | AGP 8.7.3、Gradle 8.11.1、Gradle 约定插件、版本目录 |

---

## 设计决策

| ADR | 结论 |
| --- | --- |
| [`0001-modularization.md`](docs/adr/0001-modularization.md) | 模块如何切、依赖方向如何约束 |
| [`0002-mediastore-as-source-of-truth.md`](docs/adr/0002-mediastore-as-source-of-truth.md) | MediaStore 为唯一真源，以及推翻条件 |
| [`0003-playback-in-core-media.md`](docs/adr/0003-playback-in-core-media.md) | 播放内核为什么独立于 feature |
| [`0004-online-enrichment.md`](docs/adr/0004-online-enrichment.md) | 封面 / 歌词补全的边界与降级 |
| [`0005-permission-timing.md`](docs/adr/0005-permission-timing.md) | 权限申请时机与已知缺陷 |

更完整的调研、架构与验证记录：

| 文档 | 内容 |
| --- | --- |
| [`docs/final-report.md`](docs/final-report.md) | 一页交付：结论、方案、结构、关键实现、验证、限制 |
| [`docs/research.md`](docs/research.md) | 开源项目调研（NIA / UAMP / InnerTune / JetpackMvvm）与放弃项理由 |
| [`docs/architecture.md`](docs/architecture.md) | 分层、数据流、线程模型、错误策略、测试策略 |
| [`docs/verification.md`](docs/verification.md) | 已实测项、待执行命令、手工验收矩阵、风险登记 |
| [`docs/tech-coverage.md`](docs/tech-coverage.md) | Android 技术栈覆盖矩阵与未覆盖原因 |
| [`docs/privacy.md`](docs/privacy.md) | 数据位置、联网边界、导出与删除路径 |
| [`docs/README.md`](docs/README.md) | 完整文档索引（按「想了解什么」组织） |

---

## FAQ

**为什么不做云同步？**
默认场景是「音乐本来就在这台手机上」。把曲库复制到云端只增加一致性维护成本（扫描、删除、改名、多端冲突），不增加播放能力。数据层与可选 `server/` 已提供同步骨架，需要时可以接入，但默认链路不依赖它。

**歌词和封面必须联网吗？**
不必须。两项都在设置里可关；关掉后播放、歌单、收藏、搜索完全离线。已缓存的歌词在离线时仍可用。

**Android 13 上为什么要申请通知权限？**
后台播放依赖 `MediaSessionService` 的通知与锁屏控制。拒绝通知权限只影响控制入口，不影响播放本身；权限申请时机的已知取舍见 [ADR-0005](docs/adr/0005-permission-timing.md)。

**服务端是必需的吗？**
不是。默认使用设备内账号（Room + PBKDF2），不依赖任何服务端。服务端模式是可选项，开启后本地链路仍然可用。

**曲库很大时怎么办？**
当前全量加载，超过 2000 首建议引入 Paging 3，已列入 [Roadmap](#roadmap)。

**为什么同时保留 Compose 和 XML/View？**
「关于」页刻意保留 XML / ViewBinding / RecyclerView / Espresso 链路，并演示 `AndroidView` 与 `ComposeView` 的双向互操作。这不是历史包袱，而是可验证的技术覆盖，清单见 [`docs/tech-coverage.md`](docs/tech-coverage.md)。

**数据会备份到哪里？**
收藏与歌单可手动导出为 JSON（SAF，由你选择位置）；服务端登录令牌被排除在系统云备份与换机迁移之外。详见 [`SECURITY.md`](SECURITY.md)。

**支持哪些音频格式？**
依赖系统 `MediaStore` 与 Media3 的解码能力；应用本身不内置解码器，也不改变系统对格式的支持范围。

## Roadmap

- [ ] 引入 Paging 3，支持 2000 首以上的曲库分页加载
- [ ] 通知权限时机化申请，减少首启打断（ADR-0005）
- [ ] 播放页与「我的」页的 UI 自动化测试
- [ ] 端侧接入可选的跨设备同步（数据层与 `server/` 已有骨架）
- [ ] 更细的播放失败分类与可重试提示
- [ ] 曲库排序与筛选的更多维度

---

## 边界

- 曲库为全量加载，超过 2000 首时需要引入 Paging 3。
- 权限首启集中申请，通知权限的时机化申请仍待改进（见 ADR-0005）。
- UI 自动化仅覆盖曲库页；播放页与「我的」页依赖手工矩阵。
- 不提供在线音源、不绕过版权、不做推荐与社交。
- 首次构建结果以 [`docs/verification.md`](docs/verification.md) 与 CI 实际输出为准。

---

## License

[MIT](LICENSE)
