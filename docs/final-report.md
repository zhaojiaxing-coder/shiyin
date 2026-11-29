# 最终交付说明（拾音 / Shiyin）

> 本文是四个阶段工作的汇总入口：**做了什么、为什么这么做、代码在哪、怎么验证、还差什么**。
> 细节分别落在 `docs/research.md`（调研）、`docs/architecture.md`（架构）、`docs/verification.md`（验证）、`specs/`（规格）、`docs/adr/`（决策）。

## 1. 一页结论

| 问题 | 结论 |
| --- | --- |
| 有没有现成 Android 项目可改造 | 没有。lark-cli 检索到的「项目」全部是飞书模板示例；本地唯一 Android 工程是 IM 演示客户端，不适合改造（见 §2） |
| 最终做了什么 | 新建独立开源项目 **拾音**：本地优先的音乐播放器，Kotlin + Compose + MVVM + 多模块 + SDD |
| 代码规模 | 17 个 Gradle 子项目（含 `:server`）+ `build-logic`；143 个 Kotlin 文件；约 14326 行 |
| 规格与测试 | 64 条规格（Gherkin），54 条有自动化守护，141 个用例（136 JVM/Robolectric/Spring + 5 仪器/UI） |
| 状态 | 代码与文档完成；已推送至 Gitee 公开仓库 `have-a-cup-of-java11/shiyin`；**编译/测试未执行成功**（Gradle wrapper 分发下载被本机网络拒绝），静态检查已实测 |

## 2. 项目盘点与决策

| 检查项 | 证据 | 判定 |
| --- | --- | --- |
| lark-cli 云盘/知识库检索「项目」 | 20+ 条命中，均为飞书模板中心示例（成员「周北北」「沈小茜」为虚构）与面试资料 | 无真实项目清单 |
| lark-cli 多维表格「项目」表 | 5 条记录：提升用户体验 / 优化产品功能 / 完成用户拉新… 属模板样例数据 | 非个人项目 |
| 本地 Android 工程 | 仅 `im-sync/apps/android`：Kotlin + Compose，1254 行，登录/好友/聊天 3 页，绑定同仓库自建 IM 服务端 | **不改造** |

不改造的三条理由：领域是 IM 而非媒体；无独立运行能力（依赖自建服务端）；改造等于重写并破坏原仓库用途。

## 3. 调研依据（做了什么、放弃了什么）

| 来源 | 采纳 | 放弃（及原因） |
| --- | --- | --- |
| [Now in Android](https://github.com/android/nowinandroid) | 三层模块划分、feature 零依赖、UDF、约定插件 + 版本目录、单一真源 | `sync` 模块与 60+ 模块粒度（本地播放器无远端真源） |
| [UAMP](https://github.com/android/uamp) + [Media3 文档](https://developer.android.com/media/media3) | 播放器放 `MediaSessionService`、连接层单独一层、`sessionToken` 时序、上一首 3 秒回本曲开头 | 已过时的 `MediaBrowserServiceCompat/MediaSessionCompat` 栈、BrowseTree |
| [InnerTune](https://github.com/z-huang/InnerTune) / [Metrolist](https://github.com/MetrolistGroup/Metrolist) | 按能力拆模块（歌词源可替换）、Material You 动态取色 | 非官方音源（README 自带免责声明，本项目不碰） |
| [JetpackMvvm（Gitee）](https://gitee.com/jansonshen2016/JetpackMvvm) | 空/错/载状态成体系 | `BaseActivity` 继承体系（Compose 时代阻碍测试） |

产品侧提炼并落地 5 条：迷你播放条常驻、空态给行动、失败局部化、首屏不全屏 loading、权限先解释再申请。

## 4. 最终方案

**定位**：把手机里已有的音乐放好、放顺、放得下去的本地播放器。不登录、不上传、不聚合版权音源；联网仅用于补封面与歌词，可一键关闭。

```
app ──> feature:*（零横向依赖）──> core:*（单向）
```

| 模块 | 职责 | 关键约束 |
| --- | --- | --- |
| `:app` | 导航（类型安全路由）、主题、权限、跨页能力装配（加入歌单弹层） | 不写业务规则 |
| `:feature:library / search / profile / player` | Screen + ViewModel + UiState | 不直接碰 Room/Retrofit/Media3 |
| `:core:data` | 仓储实现、用例、DTO↔领域映射 | 错误不吞成空列表 |
| `:core:media` | `MediaSessionService` + `PlaybackConnection` + 快照/队列 | 不含页面状态 |
| `:core:database / network / datastore` | Room / Retrofit / DataStore | — |
| `:core:designsystem` | 主题与空/错/载组件 | 不依赖领域模型 |
| `:core:model / common` | 纯 Kotlin 模型、LRC 解析、格式化、调度器抽象 | JVM 模块，编译期禁止 Android 类型 |
| `:core:testing` | 共享 `MainDispatcherRule` | 仅 testImplementation |

## 5. 关键实现

| # | 实现 | 位置 | 为什么这样做 |
| --- | --- | --- | --- |
| 1 | 播放内核在 `MediaSessionService`，UI 经 `MediaController` 控制 | `core/media/PlaybackService.kt` | 后台播放与系统控制只认 MediaSession；ViewModel 会随 Activity 消失 |
| 2 | `PlaybackConnection` 把回调+轮询翻译成 `StateFlow<PlaybackSnapshot>`，队列单独一条流 | `core/media/PlaybackConnection.kt` | 进度 500ms 变一次，合成一条流会反复重建队列列表 |
| 3 | 曲库以 MediaStore 为唯一真源，`ContentObserver`→`callbackFlow` 自刷新 | `core/data/song/SongRepository.kt` | 复制进 Room 要维护两套一致性，本地播放器没有收益（ADR-0002） |
| 4 | 收藏切换在 DAO `@Transaction` 内读-改-写 | `core/database/dao/FavoriteDao.kt` | 仓库层"先查再写"会在连点时产生竞态 |
| 5 | 歌单复合主键 + `MAX(position)+1` 同事务；`IGNORE` 而非 `REPLACE` | `core/database/dao/PlaylistDao.kt` | `REPLACE` 会把重复加入的歌顶到队尾 |
| 6 | 歌词选优：容差内同步优先，容差外取全局最接近 | `core/data/lyric/LyricRepository.kt` | 「同步但错歌」比「没有歌词」更糟 |
| 7 | 在线补全默认开启、可关闭；关闭后零请求 | `core/data/settings`、`ArtworkRepository` | 离线可用优先，且只用公开接口（ADR-0004） |
| 8 | 权限按 SDK 分支，永久拒绝跳系统设置 | `app/…/permission/MediaPermissions.kt` | 13+ 用 `READ_MEDIA_AUDIO`，用错会「已授权仍读不到歌」 |
| 9 | Compose ↔ XML 双向互操作 | `feature/about` | 主流程 Compose；统计卡用 `AndroidView` 挂 XML，许可页用 `ComposeView` 反向嵌入 |
| 10 | 歌词缓存清理交给 WorkManager | `core/data/lyric/LyricCacheWorker` | 进程被杀后仍能被系统调度；`@EntryPoint` 取依赖，不引入 HiltWorkerFactory |

## 6. SDD 落地

```
specs/*.md（35 条 SPEC + Gherkin）──> 实现 ──(// Spec: SPEC-XXX-nn)──> 测试
        ▲                                                        │
        └──────── tools/spec_check.py 双向校验 ◄─────────────────┘
```

- 引用不存在的需求 ID → 脚本退出码 1（防止「测试写了个假规格号」）；
- 追踪矩阵由脚本生成：`specs/traceability.md`；
- 当前 46/53 有自动化守护，剩余 7 条为系统行为（后台播放、控制手势、队列跳转、冷启动恢复、WorkManager 周期任务、导入成功路径、导入权限），在 `docs/verification.md` §3 以 ▲ 标注，**不伪装为已覆盖**。

## 7. 项目结构

```
shiyin/
├── app/                    导航·主题·权限·加入歌单弹层
├── core/
│   ├── model/              Song / Lyric / Playlist / RepeatMode（JVM）
│   ├── common/             调度器·时间源·LRC 解析·格式化·错误分类（JVM）
│   ├── testing/            MainDispatcherRule（JVM）
│   ├── database/           Room：收藏 / 歌单 / 历史 / 歌词缓存
│   ├── network/            Retrofit：lrclib（歌词）、iTunes（封面）
│   ├── datastore/          设置 + 搜索历史（同一 preferences 文件）
│   ├── data/               仓储实现 · 用例 · 映射
│   ├── media/              MediaSessionService · 连接层 · 快照/队列
│   └── designsystem/       主题 · 色彩 · 空/错/载组件
├── feature/                library · search · profile · player · about
├── build-logic/            5 个约定插件
├── specs/                  产品 + 7 个能力域 + 任务拆解 + 追踪矩阵
├── docs/                   调研 · 架构 · 验证 · 5 份 ADR · 本文
└── tools/spec_check.py     规格↔测试双向校验
```

## 8. 验证清单（摘要，完整版见 `docs/verification.md`）

**已实测（不需要构建）**：依赖制品 15 个 POM 全 200；仓库连通 0.25/0.75s；JDK 17 + SDK 35 就绪；规格追踪 64 定义 / 54 引用 / 0 未定义；feature 无横向依赖、不直连 database/network；用例 141 个；DDL 结构自检 17 表 / 16 索引；模块 17 个（含 `:server`）；`git diff --check` 无空白错误。

**未执行**：`assembleDebug`、`testDebugUnitTest`、`lintDebug`、`connectedDebugAndroidTest`、真机启动。因此本仓库**不声称构建通过**。

**手工矩阵**：20 条，覆盖权限三态、后台/锁屏、拔耳机、队列跳转、冷启动恢复、三主题、断网零请求、加入歌单、歌单重命名、查看全部、搜索历史持久化等。

## 9. 已知限制

| 限制 | 影响 | 后续 |
| --- | --- | --- |
| 未编译/未运行 | 首次构建可能暴露版本或 API 细节问题 | 构建结果以 `verification.md` §2 输出为准 |
| UI 测试仅覆盖曲库页 | 其余页面文案回归靠人工 | 按 `LibraryScreenTest` 写法逐页补 |
| 曲库全量加载 | >2000 首首屏变慢 | 引入 Paging 3 |
| 无迁移测试 | schema 变更风险 | 已导出 schema，首次迁移补 MigrationTestHelper |
| 权限首启集中申请 | 通知权限拒绝率偏高 | 改时机化申请（ADR-0005 已登记） |

## 10. 交付物与提交

| 提交 | 内容 |
| --- | --- |
| `6eae04c` | 工程骨架、13 模块、规格、调研、文档 |
| `e5927d1` | 加入歌单、最近播放、歌词缓存淘汰、规格测试 |
| `7d48430` | 队列查看与跳转、冷启动恢复、失败提示、歌单重命名 |
| `b06cec4` | 查看全部、搜索历史持久化、抽出 `:core:testing` |
| `88c7330` `9acf645` `a1a33df` | 架构表补全、一页交付、远端与推送状态 |
| `2f4bd41` | `:feature:about`（XML/View + 双向互操作）、WorkManager 清理、启动闪屏、技术栈盘点 |

**获取代码**：

```bash
git clone https://gitee.com/have-a-cup-of-java11/shiyin.git
# 或离线：git clone shiyin.bundle shiyin
```

**远端配置**（已生效）：

```bash
git remote -v
# origin  https://gitee.com/have-a-cup-of-java11/shiyin.git (fetch/push)
git push -u origin main
```

仓库为 **public**（MIT 许可）。如需调整可见性，可在 Gitee 仓库设置里修改。
