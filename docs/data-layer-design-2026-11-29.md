# 拾音数据层与服务端调整设计（2026-11-29）

> 基线：用户已确认「端侧 SQLite/Room 不动、服务端改 PostgreSQL、不做版本化迁移、先支持本地部署、
> 收藏/歌单/播放历史跨设备同步且冲突按合并处理、账号合并并支持邮箱/手机号/找回密码、
> tracks 扩展为含元数据/歌词/封面的曲库模型、按真实多用户场景设计」。
>
> 交付状态：**设计 + 可运行骨架 + 已落地的实体/接口**。DDL、profile、compose、JPA 实体与仓储、
> 账号/同步/曲库控制器和客户端 outbox/Retrofit 声明均已实现；剩余工作是把同步结果应用到端侧 UI 与现有 6 张表。
>
> 与最初骨架的两处结构微调：`sync_changes.payload` 用 `VARCHAR(8192)` 存 JSON 文本（当前查询不依赖 JSONB 运算符，
> 跨库 `ddl-auto=validate` 更稳）；`sync_playlists` 增加 `name_updated_at`/`position_updated_at` 支撑字段级 LWW。

## 1. 规模假设及其对结构的影响

按「真实多用户」而非单人毕设取值，**所有数字为设计容量，不是当前实测**：

| 指标 | 取值 | 对表结构与索引的直接影响 |
| --- | --- | --- |
| 注册用户 | 100,000 | `users.username` 唯一；`user_identities(kind, value_hash)` 唯一，邮箱/手机号登录走索引点查，不扫全表 |
| 月活设备 | 20,000 | `devices(user_id, device_id)` 唯一；`sync_cursors` 每设备一行，拉取按主键点查 |
| 曲目总量 | 5,000,000 | `track_metadata.match_key` 普通索引（同一首可有多个上传，故不唯一）；`(artist, album)` 复合索引支撑曲库浏览 |
| 日上传量 | 10,000 首（峰值约 0.2 首/秒，单首 ≤20MB ≈ 50GB/天） | `tracks(user_id, created_at DESC)` 支撑「我的上传」分页；`content_hash` 部分唯一索引做秒传去重；文件外置，DB 只存路径与摘要 |
| 日同步变更 | 600,000 条（2 万 DAU × 30 次操作） | `sync_changes(user_id, seq)` 让增量拉取是索引范围扫描；`(user_id, entity, entity_key, seq DESC)` 支撑按实体回放到最新状态 |
| 单用户收藏/歌单项 | 约 150 条 | 合并结果表用复合主键即可，不再加二级索引 |
| 分区触发线 | `sync_changes` > 5000 万行、`tracks` > 1000 万行 | 前者按月 range 分区，后者按 `user_id` hash 分区；本地规模下不预先分区，避免过早复杂化 |

**取舍说明**：`users`、`tracks` 的既有列保持原名与类型，只**追加**列和索引。这样当前 JPA 实体在
`ddl-auto=validate` 下仍能启动，不会因新模型阻断现有功能。新能力全部落在独立表，逐步接入。

## 2. 实体关系（ER）

```
users ──1:N──> user_identities        （邮箱/手机号登录标识，散列存储）
users ──1:N──> user_password_history  （口令变更历史，防重用）
users ──1:N──> password_reset_tokens  （找回密码，一次性 token）
users ──1:N──> verification_codes     （验证码，按 target_hash+purpose 索引）

users ──1:N──> devices                （跨设备同步的设备登记）
users ──1:N──> sync_changes           （变更日志/事件流，seq = 拉取游标）
users ──1:N──> sync_cursors           （每设备已确认 seq）

users ──1:N──> tracks                 （上传文件登记）
tracks ──1:1──> track_metadata        （歌手/专辑/时长/首版日期/MBID）
tracks ──1:N──> track_lyrics          （LRC 原文，有/无时间轴双版本）
tracks ──1:1──> track_covers          （封面文件元数据，二进制落盘）

sync_changes ──物化──> sync_favorites / sync_playlists / sync_playlist_songs / sync_play_history
```

## 3. 表清单

| 分组 | 表 | 用途 | 主键 |
| --- | --- | --- | --- |
| 账号 | `users` | 统一身份（本地与服务器账号合并后的主体） | `id` |
| 账号 | `local_credentials` | 升级时导入的设备内 PBKDF2 参数（不迁明文） | `id`，`UK(user_id)` |
| 账号 | `user_identities` | 邮箱/手机号登录标识与验证状态 | `id`，`UK(kind,value_hash)` |
| 账号 | `user_password_history` | 口令散列历史 | `id` |
| 账号 | `password_reset_tokens` | 找回密码 token（仅散列） | `id`，`UK(token_hash)` |
| 账号 | `verification_codes` | 注册/绑定/重置验证码 | `id` |
| 曲库 | `tracks` | 上传文件登记（保留旧列） | `id` |
| 曲库 | `track_metadata` | 曲目元数据 | `id`，`UK(track_id)` |
| 曲库 | `track_lyrics` | 歌词原文 | `id`，`UK(track_id,lang,has_sync)` |
| 曲库 | `track_covers` | 封面文件元数据 | `id`，`UK(track_id)` |
| 同步 | `devices` | 设备登记 | `id`，`UK(user_id,device_id)` |
| 同步 | `sync_changes` | 变更事件流 | `seq`（递增游标），`UK(user_id,op_id)` |
| 同步 | `sync_favorites` | 收藏合并结果（OR-Set） | `(user_id,song_key,tag)` |
| 同步 | `sync_playlists` | 歌单合并结果（LWW + tombstone） | `(user_id,playlist_id)` |
| 同步 | `sync_playlist_songs` | 歌单内歌曲（OR-Set + 分数序） | `(user_id,playlist_id,song_key,tag)` |
| 同步 | `sync_play_history` | 播放历史（计数器 + max 时间） | `(user_id,song_key)` |
| 同步 | `sync_cursors` | 每设备拉取游标 | `(user_id,device_id)` |

字段级定义以 `schema-postgresql.sql` 为准（DDL 即单一事实源）；下表给出关键字段的约束意图：

| 表 | 关键字段 | 约束/类型 | 意图 |
| --- | --- | --- | --- |
| `user_identities` | `value_hash` | `VARCHAR(64) UNIQUE(kind,value_hash)` | 邮箱/手机号做 HMAC-SHA256 后存散列，库里不留可枚举明文；`value_hint` 只用于展示 |
| `password_reset_tokens` | `token_hash`,`expires_at`,`used_at` | 唯一 + 15 分钟过期 + 一次性 | 符合 OWASP Forgot Password Cheat Sheet：随机、够长、散列存储、单次、过期 |
| `tracks` | `content_hash` | 部分唯一索引（非 null） | 同一用户重复上传同内容可秒传；避免空值占用唯一键 |
| `track_metadata` | `match_key` | 普通索引 | 与端侧 `Song.matchKey`（歌手+标题+秒级时长）对齐，跨设备用稳定键而非 MediaStore id |
| `track_lyrics` | `raw_lrc`,`has_sync` | 唯一 `(track_id,lang,has_sync)` | 原文入库，解析规则升级无需迁移；有/无时间轴各留一份 |
| `track_covers` | `rel_path`,`sha256` | 相对路径 + 摘要 | 二进制落盘，避免 bytea 撑大库与备份（PG 社区共识） |
| `sync_changes` | `op_id`,`seq`,`payload` | `UNIQUE(user_id,op_id)` + 递增 seq + JSON 文本 | 幂等 + 拉取游标 + 灵活载荷 |
| 各合并结果表 | `updated_at`,`removed_at`/`deleted_at` | tombstone | 删除以标记传播，避免离线设备重复拉回已删项 |

## 4. 索引与约束清单

| 表 | 索引 | 支撑查询 |
| --- | --- | --- |
| `users` | `ux_users_username ON lower(username)` | 大小写不敏感登录 |
| `user_identities` | `UK(kind,value_hash)`、`ix_user_identities_user` | 邮箱/手机号登录、查某用户全部标识 |
| `tracks` | `ix_tracks_user_created(user_id,created_at DESC)`、`ux_tracks_content(user_id,content_hash) WHERE NOT NULL` | 我的上传分页、秒传去重 |
| `track_metadata` | `ix_track_meta_match(match_key)`、`ix_track_meta_artist(artist,album)` | 跨设备匹配、曲库浏览 |
| `track_lyrics` | `ix_lyrics_track(track_id,has_sync DESC)` | 优先取有时间轴歌词 |
| `sync_changes` | `ix_sync_pull(user_id,seq)`、`ix_sync_entity(user_id,entity,entity_key,seq DESC)` | 增量拉取、按实体回放 |
| `sync_favorites` | `ix_favorites_user(user_id,song_key) WHERE removed_at IS NULL` | 未删除收藏列表 |
| `sync_playlists` | `ix_playlists_user(user_id,position) WHERE deleted_at IS NULL` | 有效歌单排序 |
| `sync_playlist_songs` | `ix_playlist_songs_rank(user_id,playlist_id,rank) WHERE removed_at IS NULL` | 按分数索引排序，避免重排 |
| `sync_play_history` | `ix_history_recent(user_id,last_played_at DESC)` | 最近播放 |

**约束**：所有跨用户数据以 `user_id` 起头做复合主键/索引，天然满足多租户隔离；
`ON DELETE CASCADE` 保证用户注销时子表随主表清理；`CHECK` 限制枚举值，防止脏状态入库。

## 5. 数据生命周期

| 数据 | 生成 | 保留 | 清理方式 |
| --- | --- | --- | --- |
| 验证码 | 请求发送 | 5 分钟有效 | 过期即不可消费；T+1 天物理删除 |
| 找回密码 token | 请求重置 | 15 分钟有效、一次性 | `used_at` 标记；T+7 天物理删除 |
| 变更日志 `sync_changes` | 每次同步提交 | 直到所有设备 `last_seq ≥ seq` | 按 `sync_cursors` 最小 seq 裁剪；T+30 天兜底删除 |
| 合并结果 tombstone | 删除操作 | 30 天 | 到期物理删除；期间对新设备仍推送删除 |
| 上传音频 | 上传成功 | 账号存续期 | 先标记删除，30 天后同时删库记录与落盘文件 |
| 歌词/封面缓存 | 首次抓取 | 账号存续期 | 随 `tracks` 级联；URL 变更时重抓 |
| 口令历史 | 改密 | 永久（仅散列） | 不清理，用于防重用校验 |
| 设备登记 | 首次同步 | 90 天未活跃 | 清理后设备需重新登记并全量拉取 |

## 6. 扩展方案（分阶段）

1. **阶段 1（当前，本地）**：单机 Postgres 16 + MailHog，DDL 一次性建表，`ddl-auto=validate`。
2. **阶段 2（数据量上来）**：`sync_changes` 按月 range 分区（游标查询只扫当前分区）；`tracks` 按 `user_id` hash 分区；合并结果表按 `user_id` 分区。
3. **阶段 3（存储解耦）**：音频与封面迁到 MinIO/S3，DB 只留对象 key；`track_covers` 的 `rel_path` 语义改为对象键，接口不变。
4. **阶段 4（曲库共享）**：把 `track_metadata` 的 catalog 部分拆成全局 `catalog_tracks`，用户上传与官方曲库按 `match_key` 关联，支持跨用户搜同一首歌。
5. **阶段 5（多副本）**：`sync_changes.seq` 改用逻辑时钟/HLC，支持多写副本；当前单机 seq 已够用，不提前引入。

## 7. 跨设备同步冲突处理规则

用户要求「合并」。合并不是简单的「谁后写谁赢」，按数据类型分别定义，且**不信任客户端时钟**：

**公共因果序**：每个操作带 `op_id = UUID`（幂等）、`device_id`、`logical_ts`。
`logical_ts = max(本地已知服务端 seq, outbox 上次 ts) + 1`，离线时单调递增；服务端落库后以
`sync_changes.seq` 作为最终逻辑时钟（全局 IDENTITY，天然大于客户端时钟），冲突裁决不再依赖设备墙上时间。
`logical_ts` 仍随请求上报，供删除方声明 `observedSeq`，实现 add-wins。

| 数据类型 | 合并语义 | 并发冲突结果 | 原因 |
| --- | --- | --- | --- |
| 收藏 | OR-Set（add-wins） | 一台加、一台删 → **保留**（add 胜） | 用户主动添加意图更强；删除只移除「删除方所见」的 tag |
| 歌单名/位置 | 字段级 LWW 寄存器 | 分别比较 `name_updated_at`/`position_updated_at`，取较大者 | 避免整单覆盖丢失其他字段 |
| 歌单内歌曲 | OR-Set + 分数索引 `rank` | 成员并集；`rank` 相同时按 `device_id` 定序 | 不用整数 position，避免并发插入导致整单重排 |
| 播放次数 | Grow-only counter（增量 delta） | 各设备增量累加，按 `op_id` 去重 | 离线多次播放不丢失；重复提交不重复计数 |
| 最近播放时间 | Max register | 取 `max(last_played_at)` | 时间只能前进，回拨无效 |
| 删除 | Tombstone（30 天） | 删除标记按 `logical_ts` 传播，期间 add 可复活 | 兼顾离线设备与数据最终回收 |

**拉取协议**：客户端带 `since=last_seq` → 服务端返回 `seq > since` 的变更批次 + `next_seq`；
客户端应用后更新 `sync_cursors`。重复提交同一 `op_id` 返回 200 且携带原结果，不产生新变更。

**可调整点**：add-wins 与 LWW 都是「有损合并」——并发改名会丢掉其中一个名字。若要无损，
需改 CRDT text（如 RGA）并增加端侧承载，与「端侧不动」冲突，故当前选简单可预测语义，并把冲突证据留在 `sync_changes.payload`。

## 8. 接口设计（新增/调整）

| 方法 | 路径 | 鉴权 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | 否 | body `{username,password,email?,phone?}`；邮箱/手机号需后续验证码确认 |
| POST | `/api/auth/login` | 否 | body `{identifier,password}`，identifier 可为用户名/邮箱/手机号；统一 401 `credentials_invalid` |
| POST | `/api/auth/verify-code/send` | 否 | body `{target,purpose}`；同目标 60 秒限流，统一响应防账号枚举 |
| POST | `/api/auth/password-reset/request` | 否 | body `{target}`；无论账号是否存在都返回同一 202，防枚举 |
| POST | `/api/auth/password-reset/confirm` | 否 | body `{token,newPassword}`；token 一次性、15 分钟过期 |
| POST | `/api/devices/register` | Bearer | body `{deviceId,platform}`；登记同步设备 |
| POST | `/api/sync/push` | Bearer | body `{deviceId,changes:[{opId,logicalTs,entity,entityKey,op,payload,updatedAt}]}`；幂等返回每条形结果 |
| GET | `/api/sync/pull` | Bearer | query `since=&limit=`；返回 `{changes,nextSeq,hasMore}` |
| GET | `/api/sync/status` | Bearer | 返回 `serverSeq`、`perDeviceCursors`，用于判断是否需要全量重建 |
| GET | `/api/tracks` | Bearer | 保留现有接口，行为不变 |
| POST | `/api/tracks` | Bearer | 保留，追加 `contentHash`/`mimeType` 落库 |
| GET | `/api/tracks/{id}/metadata` | Bearer | 读曲目元数据 |
| PUT | `/api/tracks/{id}/metadata` | Bearer | 写元数据（仅本人） |
| GET/PUT | `/api/tracks/{id}/lyrics` | Bearer | 歌词原文，`lang`/`hasSync` 查询参数 |
| GET/PUT | `/api/tracks/{id}/cover` | Bearer | 封面上传（落盘 + 写元数据）/下载（仅本人） |

错误码沿用 `{code,message}`，新增 `invalid_code` / `code_expired` / `too_many_attempts` /
`token_expired` / `invalid_identifier`；鉴权与越权仍用 `credentials_invalid` / `forbidden`。

**账号合并的边界**：服务端建立统一的 `users` + `user_identities`；`POST /api/auth/local-import`
在验证当前服务器口令后，把设备内 PBKDF2 参数写入 `local_credentials`（不迁移明文、不覆盖 `password_hash`）。
登录时先校验服务器口令，失败再用导入参数校验设备内口令；找回密码成功后删除 `local_credentials`，
避免旧口令绕过重置。端侧只新增 outbox 表与 DataStore 字段，现有 6 张表不动。

## 9. 部署配置要点

| 项 | 做法 |
| --- | --- |
| 启动 | `docker compose up -d` → Postgres 16 + MailHog；Postgres 首次启动自动执行 `schema-postgresql.sql` |
| 应用 | `./gradlew :server:bootRun --args='--spring.profiles.active=postgres'`，`SHIYIN_JWT_SECRET` 必填 ≥32 字节 |
| 数据源 | `SHIYIN_DB_URL/USER/PASSWORD` 可覆盖；`ddl-auto=validate`，`sql.init.mode=never`（DDL 由容器执行） |
| 邮件 | MailHog SMTP `localhost:1025`，Web 收件箱 `http://localhost:8025`；`SHIYIN_MAIL_*` 可覆盖 |
| 存储 | 上传目录 `SHIYIN_UPLOADS`（默认 `./data/uploads`）需挂卷持久化，与 DB 一起备份 |
| 备份 | `pg_dump` 逻辑备份 + 上传目录文件快照；恢复时先库后文件，按 `tracks.file_name` 对齐 |
| 测试 | JVM 测试继续用 H2（`application.yml` 默认 profile），不依赖 Docker，避免把 CI 绑到外部服务 |
| 安全 | 本地 HTTP 仅限回环地址；公网部署必须改 HTTPS 并收紧 Android `usesCleartextTraffic` |

## 10. 风险与可调整点

| 风险 | 影响 | 缓解/可调整 |
| --- | --- | --- |
| 端侧「不动」边界放宽 | 新增 outbox 表后仍有端侧 schema 变更成本 | 只加一张表、手写 v2→v3 迁移；现有 6 表零改动，同步结果写回尚未接入 |
| `song_key` 依赖 `match_key` | 同一首歌不同版本（现场/翻唱）可能被误并 | 在 `match_key` 后追加时长分桶；误并可通过客户端手动拆开（待评估） |
| 本地账号 PBKDF2 散列迁移 | 端侧实现可能用不同迭代次数/盐编码，导入后登录失败 | 导入时解析参数并保留原算法标识；失败则走邮箱重设，不要求明文 |
| LWW 有损合并 | 并发改名/改序丢一方编辑 | 冲突证据留 `payload`，UI 可提示「已在其他设备修改」；无损需 CRDT（与端侧不动冲突） |
| `sync_changes` 无限增长 | 拉取变慢、存储膨胀 | 按 `sync_cursors` 裁剪 + 30 天兜底；达到 5000 万行按月分区 |
| 封面/歌词外链失效 | 图片或歌词缺失 | 存 `sha256` 与 `source_url`，失败时按 `match_key` 重抓；不把外链当唯一真源 |
| 不做版本化迁移 | 后续改列只能手工 patch DDL | 每轮变更在 `db/` 追加编号 SQL 文件并写清先后顺序（非自动执行），由部署清单人工确认 |

## 11. 开放问题：按推荐默认值的结论

用户已授权「按你建议的来」。本轮采用的默认值如下，代码中按此实现：

| # | 结论 | 对实现的影响 |
| --- | --- | --- |
| 1 | 端侧允许**只新增一张** `sync_outbox` Room 表 + DataStore `device_id`/同步游标；现有 6 表不动 | v2→v3 手写迁移；端侧只做入队/推送/拉取，不写回现有表 |
| 2 | 本地账号**升级为**服务器账号，绑定邮箱并验证后可用邮箱登录；设备内 PBKDF2 参数导入 `local_credentials` | 未验证标识不能登录；重置密码后导入口令失效 |
| 3 | 规模数字按 10 万 / 500 万 / 1 万 / 60 万执行 | 先建索引不分区；超过阈值再按 §6 扩展 |
| 4 | `match_key = 歌手\|标题\|时长秒`；MusicBrainz ID 只作可选外链 | 不把 MBID 当主键；同一首歌多版本可共存 |
| 5 | 本地只用 MailHog 验证邮件链路；短信服务未选型，手机号验证码暂只在服务端入库不投递 | 生产需补 SMTP/短信配置后再开放手机号登录 |
| 6 | 音频**不**全量跨设备同步；只同步元数据/收藏/歌单/历史，音频按需下载 | `GET /api/tracks/{id}/file` 保留为按需下载入口 |
| 7 | 冲突证据留在 `sync_changes.payload`，本轮不做冲突 UI | 后续可基于 payload 做提示，无需改表 |
| 8 | 注销时按外键级联物理删除全部用户数据；暂不做数据导出接口 | `ON DELETE CASCADE` 已覆盖；合规导出列为后续需求 |

**仍需后续确认（不阻塞本轮代码）**：生产短信服务商与计费、冲突提示的具体交互、是否要求 GDPR 数据导出、
以及同步结果写回端侧 6 张表时「服务端胜出还是本地未提交操作胜出」的 UI 语义。
