# 数据层与服务端扩展（Data Layer）

## 目的

在「端侧现有 6 张 Room 表不动」的前提下，把服务端从单用户上传登记扩展为支持真实多用户的曲库与跨设备同步后端。
开放问题已按推荐默认值确认：允许端侧新增一张 outbox 表与 DataStore `device_id`；本地账号升级为服务器账号并绑定验证邮箱；
歌曲用带时长分桶的 `match_key`；只同步元数据/歌单/历史，音频按需下载；冲突证据留在 payload。
本轮已落地实体、接口与合并逻辑，UI 接入仍待后续。

数据库：PostgreSQL 16（本地环境）；无 Flyway/Liquibase，DDL 为一次性脚本 `db/schema-postgresql.sql`，
由容器首次启动执行，应用以 `ddl-auto=validate` 启动。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-DATA-01 | 服务端采用 PostgreSQL 16，本地由 docker compose 起库；H2 仅保留给 JVM 测试 | P1 |
| SPEC-DATA-02 | 基线 DDL 兼容现有 `users`/`tracks` 列，`ddl-auto=validate` 可通过；新能力落在独立表 | P1 |
| SPEC-DATA-03 | 曲库模型覆盖元数据、歌词原文、封面元数据；封面/音频二进制落盘，DB 存路径与摘要 | P2 |
| SPEC-DATA-04 | 跨设备同步采用变更日志 + 幂等键 + 拉取游标；收藏/歌单歌曲用 OR-Set（add-wins），歌单名用 LWW，播放次数用累加计数，删除用 tombstone | P1 |
| SPEC-DATA-05 | 账号合并：邮箱/手机号作为登录标识，散列存储；找回密码 token 一次性、15 分钟过期；请求与重置均防账号枚举 | P1 |
| SPEC-DATA-06 | 所有跨用户表以 `user_id` 起头做复合主键/索引，用户注销级联清理 | P1 |
| SPEC-DATA-07 | 设计规模：10 万注册用户、500 万曲目、日上传 1 万、日同步变更 60 万；索引按此取值，分区只在超阈值后启用 | P2 |
| SPEC-DATA-08 | 邮箱/手机号验证码、标识验证、统一 identifier 登录与一次性找回密码 token；重置后设备内口令失效 | P1 |
| SPEC-DATA-09 | 设备登记与同步 push/pull/status 接口；op_id 幂等、服务端重新打戳、按类型合并、游标可回放 | P1 |
| SPEC-DATA-10 | 曲库元数据/歌词/封面读写接口；二进制落盘、DB 存路径与摘要、严格按 userId 隔离 | P2 |
| SPEC-DATA-11 | 端侧仅新增 `sync_outbox` 一张 Room 表（v2→v3 手写迁移）+ DataStore device_id/同步游标 | P1 |

## 接口（已实现，UI 待接入）

见 `docs/data-layer-design-2026-11-29.md` §8。现有 `/api/auth/*`、`/api/tracks*` 保持兼容，新增同步与账号扩展接口。
错误码追加 `invalid_identifier` / `identifier_taken` / `invalid_code` / `code_expired` / `too_many_attempts` / `token_expired` / `duplicate_track`。

## 数据处理

- 口令：服务端继续用 `Pbkdf2PasswordEncoder`；本地账号凭据导入时不迁明文，保留原散列参数；
- 令牌：JWT `sub=userId` 不变；找回密码 token 单独存 SHA-256 散列，不复用 JWT；
- 同步时序：客户端 `logical_ts` 单调递增，服务端以 `GREATEST(client_ts, server_seq)+1` 重新打戳，不信任设备时钟；
- 幂等：`UNIQUE(user_id, op_id)` 保证重复提交不产生新变更；
- 清理：验证码 T+1 天、重置 token T+7 天、变更日志按最小 `sync_cursors.last_seq` 裁剪且 T+30 天兜底。

## 当前状态

DDL、profile、compose、JPA 实体/仓储、控制器与合并服务均已落地；客户端新增 outbox 表、DataStore 字段、
Retrofit 接口与最小同步仓库。`SPEC-DATA-01/02/07` 属于配置/规模设计项，仍无自动化守护（`tools/check_schema.py`
只做结构自检），在验证文档如实披露；其余新增规格有接口级回归测试。
