# 数据层与服务端扩展（Data Layer）

## 目的

在「端侧 SQLite/Room 不动」的前提下，把服务端从单用户上传登记扩展为支持真实多用户的曲库与跨设备同步后端。
本规格只约束**设计决策与可运行骨架**，具体业务接口实现待 `docs/data-layer-design-2026-11-29.md` §11 开放问题确认后落地。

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

## 接口（设计，未实现）

见 `docs/data-layer-design-2026-11-29.md` §8。现有 `/api/auth/*`、`/api/tracks*` 保持兼容，新增同步与账号扩展接口。

## 数据处理

- 口令：服务端继续用 `Pbkdf2PasswordEncoder`；本地账号凭据导入时不迁明文，保留原散列参数；
- 令牌：JWT `sub=userId` 不变；找回密码 token 单独存 SHA-256 散列，不复用 JWT；
- 同步时序：客户端 `logical_ts` 单调递增，服务端以 `GREATEST(client_ts, server_seq)+1` 重新打戳，不信任设备时钟；
- 幂等：`UNIQUE(user_id, op_id)` 保证重复提交不产生新变更；
- 清理：验证码 T+1 天、重置 token T+7 天、变更日志按最小 `sync_cursors.last_seq` 裁剪且 T+30 天兜底。

## 当前状态

本轮交付 DDL、profile、compose、驱动依赖与设计文档；业务表尚无 JPA 实体/接口实现，
`spec_check.py` 的追踪矩阵会显示这些需求**未被测试守护**，属于如实披露，不以空测试冒充覆盖。
