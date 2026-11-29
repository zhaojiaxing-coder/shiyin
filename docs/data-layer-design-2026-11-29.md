# 拾音数据层与服务端调整设计（2026-11-29）

> 基线：用户已确认「端侧 SQLite/Room 不动、服务端改 PostgreSQL、不做版本化迁移、先支持本地部署、
> 收藏/歌单/播放历史跨设备同步且冲突按合并处理、账号合并并支持邮箱/手机号/找回密码、
> tracks 扩展为含元数据/歌词/封面的曲库模型、按真实多用户场景设计」。
>
> 本轮产出的是**设计 + 可运行骨架**：`server/src/main/resources/db/schema-postgresql.sql`（一次性 DDL）、
> `server/src/main/resources/application-postgres.yml`（profile）、`docker-compose.yml`（本地 Postgres + MailHog）、
> 驱动依赖。业务实体/接口实现需待 §9 开放问题确认后再落，避免把未定语义写死在代码里。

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
| `sync_changes` | `op_id`,`seq`,`payload` | `UNIQUE(user_id,op_id)` + 递增 seq + JSONB | 幂等 + 拉取游标 + 灵活载荷 |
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
`logical_ts = max(本地已知服务端 seq, 本地上次 ts) + 1`，离线时单调递增；服务端接收时以
`GREATEST(client_ts, 当前全局 seq) + 1` 重新打戳，保证全局单调。冲突裁决用 `(logical_ts, device_id)` 字典序，设备 id 只做确定性打破平局，不承担业务优先级。

| 数据类型 | 合并语义 | 并发冲突结果 | 原因 |
| --- | --- | --- | --- |
| 收藏 | OR-Set（add-wins） | 一台加、一台删 → **保留**（add 胜） | 用户主动添加意图更强；删除只移除「删除方所见」的 tag |
| 歌单名/位置 | LWW 寄存器 | 取 `(logical_ts,device_id)` 较大者 | 字段级合并，避免整单覆盖丢失其他字段 |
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

**账号合并的边界**：服务端先建立统一的 `users` + `user_identities` 与「本地账号凭据导入」接口
（把设备内 PBKDF2 散列写入 `password_hash`，不迁移明文，不要求用户改密）。端侧 Room 表结构不动，
凭据导出/绑定流程如何落地见 §9 开放问题 2。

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
| 端侧不动但同步需要元数据 | `device_id`/`op_id`/tombstone 无处落盘，无法做到「合并」级同步 | 见 §9 开放问题 1；最小方案是端侧新增一张同步元数据表，不改动现有 6 表 |
| `song_key` 依赖 `match_key` | 同一首歌不同版本（现场/翻唱）可能被误并 | 在 `match_key` 后追加时长分桶；误并可通过客户端手动拆开（待评估） |
| 本地账号 PBKDF2 散列迁移 | 端侧实现可能用不同迭代次数/盐编码，导入后登录失败 | 导入时解析参数并保留原算法标识；失败则走邮箱重设，不要求明文 |
| LWW 有损合并 | 并发改名/改序丢一方编辑 | 冲突证据留 `payload`，UI 可提示「已在其他设备修改」；无损需 CRDT（与端侧不动冲突） |
| `sync_changes` 无限增长 | 拉取变慢、存储膨胀 | 按 `sync_cursors` 裁剪 + 30 天兜底；达到 5000 万行按月分区 |
| 封面/歌词外链失效 | 图片或歌词缺失 | 存 `sha256` 与 `source_url`，失败时按 `match_key` 重抓；不把外链当唯一真源 |
| 不做版本化迁移 | 后续改列只能手工 patch DDL | 每轮变更在 `db/` 追加编号 SQL 文件并写清先后顺序（非自动执行），由部署清单人工确认 |

## 11. 仍需确认的开放问题

1. **端侧「不动」的边界**：是否允许新增一张 Room 同步元数据表（`device_id`、`op_id`、`logical_ts`、待提交队列）和 DataStore 的 device_id？
   若连这张表也不允许，跨设备「合并」无法落地，只能退化为「全量覆盖 + 最后写入赢」，会丢离线变更。
2. **账号合并语义**：本地账号与服务器账号是「同一个人两套凭据」还是「本地账号升级为服务器账号」？
   邮箱/手机号是否必须验证才能登录？旧本地账号无邮箱时如何找回？
3. **规模数字确认**：10 万注册 / 500 万曲目 / 日上传 1 万 / 日同步 60 万是否认可？若实际低一个数量级，可去掉分区设计、简化合并结果表。
4. **歌曲稳定键**：跨设备用 `match_key`（歌手+标题+时长）关联，是否接受？是否需要引入 MusicBrainz ID 作为主键？
5. **找回密码渠道**：本地 MailHog 只验证流程，生产用哪家 SMTP/短信服务？短信是否计费、是否要求手机号验证？
6. **音频是否跨设备同步**：20MB × 500 万首全量同步不现实，是否只同步元数据/收藏/歌单，音频按需从服务器下载？
7. **冲突可观测性**：是否需要「冲突记录」界面/接口？若需要，`sync_changes.payload` 要保留双方旧值，体积会增大。
8. **注销与合规**：账号删除后口令历史、变更日志、合并结果是否一并物理删除？是否需要导出用户数据接口（GDPR 类要求）？
