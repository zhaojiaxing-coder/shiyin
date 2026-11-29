# 规格追踪矩阵（自动生成）

> 由 `python3 tools/spec_check.py --write` 生成，请勿手工编辑。

| 需求 ID | 规格文件 | 需求 | 覆盖测试 |
| --- | --- | --- | --- |
| SPEC-ABOUT-01 | `080-about.md` | 关于页展示本机统计（曲目 / 收藏 / 歌单），统计卡为 XML 布局经 `AndroidView` 嵌入 | `feature/about/src/test/kotlin/com/shiyin/feature/about/StatsCardLayoutTest.kt` |
| SPEC-ABOUT-02 | `080-about.md` | 许可清单页为 XML + ViewBinding + RecyclerView，数据来自 `assets/licenses.json`，页内嵌 ComposeView | `app/src/androidTest/kotlin/com/shiyin/player/LicensesActivityTest.kt`<br>`feature/about/src/test/kotlin/com/shiyin/feature/about/LicenseRepositoryTest.kt` |
| SPEC-ACCOUNT-01 | `100-account.md` | 注册/登录表单校验：用户名 3–20 位（中文/字母/数字/下划线）、密码 8–64 位且含 ASCII 字母与数字、两次密码一致 | `core/data/src/test/kotlin/com/shiyin/core/data/auth/AuthRepositoryTest.kt`<br>`core/data/src/test/kotlin/com/shiyin/core/data/auth/AuthValidatorTest.kt` |
| SPEC-ACCOUNT-02 | `100-account.md` | 口令以 PBKDF2-HMAC-SHA256（10 万次迭代 + 16 字节随机盐）存储，任何界面与数据库都不出现明文 | `core/data/src/test/kotlin/com/shiyin/core/data/auth/AuthRepositoryTest.kt`<br>`core/data/src/test/kotlin/com/shiyin/core/data/auth/PasswordHasherTest.kt` |
| SPEC-ACCOUNT-03 | `100-account.md` | 登录失败统一提示「用户名或密码错误」，不区分用户是否存在；重复用户名提示已被占用 | `core/data/src/test/kotlin/com/shiyin/core/data/auth/AuthRepositoryTest.kt` |
| SPEC-ACCOUNT-04 | `100-account.md` | 会话持久化：登录后重启应用仍保持登录，退出登录清除会话 | `core/data/src/test/kotlin/com/shiyin/core/data/auth/AuthRepositoryTest.kt` |
| SPEC-BACKUP-01 | `090-backup.md` | 通过 SAF 把收藏与歌单导出为单个 JSON 文件（`application/json`，不需要存储权限） | `core/data/src/test/kotlin/com/shiyin/core/data/backup/BackupCodecTest.kt` |
| SPEC-BACKUP-02 | `090-backup.md` | 导入前完整校验：空内容、结构损坏、版本不支持、空歌单名一律拒绝，且不产生部分写入 | `core/data/src/test/kotlin/com/shiyin/core/data/backup/BackupCodecTest.kt` |
| SPEC-BACKUP-03 | `090-backup.md` | 恢复时的冲突处理：重名歌单追加「（导入）」，重复歌曲去重，已存在的收藏不重复切换 | `core/data/src/test/kotlin/com/shiyin/core/data/backup/BackupNamingTest.kt` |
| SPEC-COLLECT-01 | `040-collection.md` | 收藏可一键切换，重复点击不会产生脏数据 | `core/database/src/test/kotlin/com/shiyin/core/database/FavoriteDaoTest.kt` |
| SPEC-COLLECT-02 | `040-collection.md` | 歌单追加歌曲按插入顺序递增 position，同一首不重复入表 | `core/database/src/test/kotlin/com/shiyin/core/database/PlaylistDaoTest.kt` |
| SPEC-COLLECT-03 | `040-collection.md` | 歌单列表展示歌曲数；删除歌单级联删除关联 | `core/database/src/test/kotlin/com/shiyin/core/database/PlaylistDaoTest.kt` |
| SPEC-COLLECT-04 | `040-collection.md` | 播放历史按最近播放倒序，同一首只保留一行并累计次数 | `core/database/src/test/kotlin/com/shiyin/core/database/HistoryDaoTest.kt` |
| SPEC-COLLECT-05 | `040-collection.md` | 可从曲库/搜索把歌曲加入已有歌单，或新建歌单并加入 | `app/src/test/kotlin/com/shiyin/player/playlist/AddToPlaylistViewModelTest.kt` |
| SPEC-COLLECT-06 | `040-collection.md` | 歌单可重命名，名称校验与创建一致（去空白、非空、≤40 字） | `core/data/src/test/kotlin/com/shiyin/core/data/collection/CollectionRepositoryTest.kt` |
| SPEC-COLLECT-07 | `040-collection.md` | 收藏与最近播放支持「查看全部」，顺序与来源一致（收藏时间 / 播放时间倒序） | `feature/profile/src/test/kotlin/com/shiyin/feature/profile/SongListViewModelTest.kt` |
| SPEC-DATA-01 | `130-data-layer.md` | 服务端采用 PostgreSQL 16，本地由 docker compose 起库；H2 仅保留给 JVM 测试 | — |
| SPEC-DATA-02 | `130-data-layer.md` | 基线 DDL 兼容现有 `users`/`tracks` 列，`ddl-auto=validate` 可通过；新能力落在独立表 | — |
| SPEC-DATA-03 | `130-data-layer.md` | 曲库模型覆盖元数据、歌词原文、封面元数据；封面/音频二进制落盘，DB 存路径与摘要 | `server/src/test/kotlin/com/shiyin/server/DataLayerIntegrationTest.kt` |
| SPEC-DATA-04 | `130-data-layer.md` | 跨设备同步采用变更日志 + 幂等键 + 拉取游标；收藏/歌单歌曲用 OR-Set（add-wins），歌单名用 LWW，播放次数用累加计数，删除用 tombstone | `core/datastore/src/test/kotlin/com/shiyin/core/datastore/SessionStoreTest.kt`<br>`server/src/test/kotlin/com/shiyin/server/DataLayerIntegrationTest.kt` |
| SPEC-DATA-05 | `130-data-layer.md` | 账号合并：邮箱/手机号作为登录标识，散列存储；找回密码 token 一次性、15 分钟过期；请求与重置均防账号枚举 | `server/src/test/kotlin/com/shiyin/server/DataLayerIntegrationTest.kt` |
| SPEC-DATA-06 | `130-data-layer.md` | 所有跨用户表以 `user_id` 起头做复合主键/索引，用户注销级联清理 | `server/src/test/kotlin/com/shiyin/server/DataLayerIntegrationTest.kt` |
| SPEC-DATA-07 | `130-data-layer.md` | 设计规模：10 万注册用户、500 万曲目、日上传 1 万、日同步变更 60 万；索引按此取值，分区只在超阈值后启用 | — |
| SPEC-DATA-08 | `130-data-layer.md` | 邮箱/手机号验证码、标识验证、统一 identifier 登录与一次性找回密码 token；重置后设备内口令失效 | `server/src/test/kotlin/com/shiyin/server/DataLayerIntegrationTest.kt` |
| SPEC-DATA-09 | `130-data-layer.md` | 设备登记与同步 push/pull/status 接口；op_id 幂等、服务端重新打戳、按类型合并、游标可回放 | `server/src/test/kotlin/com/shiyin/server/DataLayerIntegrationTest.kt` |
| SPEC-DATA-10 | `130-data-layer.md` | 曲库元数据/歌词/封面读写接口；二进制落盘、DB 存路径与摘要、严格按 userId 隔离 | `server/src/test/kotlin/com/shiyin/server/DataLayerIntegrationTest.kt` |
| SPEC-DATA-11 | `130-data-layer.md` | 端侧仅新增 `sync_outbox` 一张 Room 表（v2→v3 手写迁移）+ DataStore device_id/同步游标 | `core/datastore/src/test/kotlin/com/shiyin/core/datastore/SessionStoreTest.kt` |
| SPEC-ENRICH-01 | `050-enrichment.md` | 用「歌手+标题+秒级时长」生成稳定匹配键 | `core/model/src/test/kotlin/com/shiyin/core/model/SongTest.kt` |
| SPEC-ENRICH-02 | `050-enrichment.md` | 歌词优先取有时间轴的版本，按时长容差选优 | `core/data/src/test/kotlin/com/shiyin/core/data/lyric/LyricRepositoryTest.kt` |
| SPEC-ENRICH-03 | `050-enrichment.md` | 封面按时长/标题校验后取 600x600，并做内存缓存 | `core/data/src/test/kotlin/com/shiyin/core/data/artwork/ArtworkRepositoryTest.kt` |
| SPEC-ENRICH-04 | `050-enrichment.md` | LRC 解析支持多时间戳、1~3 位小数、乱序、元信息标签 | `core/common/src/test/kotlin/com/shiyin/core/common/LrcParserTest.kt` |
| SPEC-ENRICH-05 | `050-enrichment.md` | 歌词缓存按 60 天保留期由 WorkManager 定期清理（电量不低时执行） | — |
| SPEC-IMPORT-01 | `110-import.md` | 通过 SAF 选择音频（`audio/*`），复制进 `Music/Shiyin` 并写入 MediaStore，完成后曲库自动出现该曲 | — |
| SPEC-IMPORT-02 | `110-import.md` | 导入前校验类型与大小：非音频、空文件、超过 100MB 直接拒绝；同名文件追加序号不覆盖；失败给出可读原因 | `core/data/src/test/kotlin/com/shiyin/core/data/importer/ImportValidatorTest.kt` |
| SPEC-IMPORT-03 | `110-import.md` | 准入控制：未登录不允许导入；Android 9 及以下缺写入权限时提示授权 | — |
| SPEC-LIB-01 | `010-library.md` | 通过 MediaStore 读取本机音频，过滤掉时长 < 30s 的提示音/录音 | `feature/library/src/test/kotlin/com/shiyin/feature/library/LibraryViewModelTest.kt` |
| SPEC-LIB-02 | `010-library.md` | 媒体库变化时自动刷新，不要求用户手动下拉 | `feature/library/src/androidTest/kotlin/com/shiyin/feature/library/LibraryScreenTest.kt`<br>`feature/library/src/test/kotlin/com/shiyin/feature/library/LibraryViewModelTest.kt` |
| SPEC-LIB-03 | `010-library.md` | 列表头部展示歌曲数与总时长 | `core/common/src/test/kotlin/com/shiyin/core/common/FormattersTest.kt` |
| SPEC-LIB-04 | `010-library.md` | 支持按标题 / 歌手 / 最近添加排序 | `feature/library/src/test/kotlin/com/shiyin/feature/library/LibraryViewModelTest.kt` |
| SPEC-LIB-05 | `010-library.md` | 列表项展示标题、歌手·专辑、时长，并提供收藏入口 | `feature/library/src/androidTest/kotlin/com/shiyin/feature/library/LibraryScreenTest.kt` |
| SPEC-PERM-01 | `070-permissions.md` | Android 13+ 使用 `READ_MEDIA_AUDIO`，12 及以下使用 `READ_EXTERNAL_STORAGE` | `app/src/test/kotlin/com/shiyin/player/permission/MediaPermissionsTest.kt` |
| SPEC-PERM-02 | `070-permissions.md` | 播放通知需要 `POST_NOTIFICATIONS`（13+），未授权时播放仍可用 | `app/src/test/kotlin/com/shiyin/player/permission/MediaPermissionsTest.kt` |
| SPEC-PERM-03 | `070-permissions.md` | 永久拒绝后引导至系统设置，而不是反复弹窗 | `app/src/test/kotlin/com/shiyin/player/permission/MediaPermissionsTest.kt` |
| SPEC-PLAYER-01 | `020-player.md` | 队列以点击项为起点，顺序沿用当前列表顺序 | `core/data/src/test/kotlin/com/shiyin/core/data/usecase/BuildQueueUseCaseTest.kt` |
| SPEC-PLAYER-02 | `020-player.md` | 时长展示为 `m:ss`，超过 1 小时为 `h:mm:ss` | `core/common/src/test/kotlin/com/shiyin/core/common/FormattersTest.kt` |
| SPEC-PLAYER-03 | `020-player.md` | 后台播放，通知与锁屏可控制；耳机拔出自动暂停 | — |
| SPEC-PLAYER-04 | `020-player.md` | 播放/暂停、上一首/下一首、进度拖拽 | — |
| SPEC-PLAYER-05 | `020-player.md` | 循环三态（关/列表/单曲）与随机播放 | `core/media/src/test/kotlin/com/shiyin/core/media/PlaybackSnapshotTest.kt` |
| SPEC-PLAYER-06 | `020-player.md` | 迷你播放条在所有主页面常驻 | `core/media/src/test/kotlin/com/shiyin/core/media/PlaybackSnapshotTest.kt` |
| SPEC-PLAYER-07 | `020-player.md` | 播放页展示同步歌词并高亮当前行 | `core/common/src/test/kotlin/com/shiyin/core/common/LrcParserTest.kt` |
| SPEC-PLAYER-08 | `020-player.md` | 播放队列可查看，并可跳转到任意位置 | — |
| SPEC-PLAYER-09 | `020-player.md` | 冷启动恢复上次播放的歌曲（暂停态，不自动出声） | — |
| SPEC-SEARCH-01 | `030-search.md` | 输入即搜，300ms 防抖 | `feature/search/src/test/kotlin/com/shiyin/feature/search/SearchViewModelTest.kt` |
| SPEC-SEARCH-02 | `030-search.md` | 结果按相关度排序：标题前缀 > 标题包含 > 歌手 > 专辑 | `core/data/src/test/kotlin/com/shiyin/core/data/usecase/SearchSongsUseCaseTest.kt` |
| SPEC-SEARCH-03 | `030-search.md` | 多关键词为「与」语义；拉丁字母大小写不敏感 | `core/data/src/test/kotlin/com/shiyin/core/data/usecase/SearchSongsUseCaseTest.kt`<br>`feature/search/src/test/kotlin/com/shiyin/feature/search/SearchViewModelTest.kt` |
| SPEC-SEARCH-04 | `030-search.md` | 搜索历史持久化：去空白、置顶、大小写去重、最多 6 条、可清空 | `core/datastore/src/test/kotlin/com/shiyin/core/datastore/SearchHistoryStoreTest.kt`<br>`feature/search/src/test/kotlin/com/shiyin/feature/search/SearchViewModelTest.kt` |
| SPEC-SERVER-01 | `120-server.md` | `POST /api/auth/register`、`POST /api/auth/login` 返回 JWT；`GET /api/auth/me` 凭 Bearer token 返回当前用户 | `server/src/test/kotlin/com/shiyin/server/ApiIntegrationTest.kt` |
| SPEC-SERVER-02 | `120-server.md` | 校验与错误码：用户名 3–20 位中文/字母/数字/下划线、密码 8–64 位含字母数字；重复用户名 409、密码错 401（不区分用户是否存在） | `server/src/test/kotlin/com/shiyin/server/ApiIntegrationTest.kt`<br>`server/src/test/kotlin/com/shiyin/server/web/AuthControllerTest.kt` |
| SPEC-SERVER-03 | `120-server.md` | 鉴权与上传：无 token 访问受保护接口 401；`POST /api/tracks` 仅接受 `audio/*`、≤20MB，非音频 415 | `server/src/test/kotlin/com/shiyin/server/ApiIntegrationTest.kt` |
| SPEC-SERVER-04 | `120-server.md` | 客户端账号来源可切换（LOCAL ↔ REMOTE），切换时清除两个来源的会话并要求重新登录；REMOTE 模式下展示「上传到服务器」入口 | `core/datastore/src/test/kotlin/com/shiyin/core/datastore/SessionStoreTest.kt`<br>`feature/profile/src/test/kotlin/com/shiyin/feature/profile/AccountViewModelTest.kt` |
| SPEC-SERVER-05 | `120-server.md` | 上传的文件可按 id 下载，且仅本人可访问（越权返回 403） | `server/src/test/kotlin/com/shiyin/server/ApiIntegrationTest.kt` |
| SPEC-SETTINGS-01 | `060-settings.md` | 主题三态：跟随系统 / 浅色 / 深色 | `core/datastore/src/test/kotlin/com/shiyin/core/datastore/SettingsDataStoreTest.kt` |
| SPEC-SETTINGS-02 | `060-settings.md` | 动态取色开关（Android 12+ 生效，低版本自动忽略） | `core/datastore/src/test/kotlin/com/shiyin/core/datastore/SettingsDataStoreTest.kt` |
| SPEC-SETTINGS-03 | `060-settings.md` | 在线补全开关，关闭后不发任何网络请求 | `core/datastore/src/test/kotlin/com/shiyin/core/datastore/SettingsDataStoreTest.kt` |
