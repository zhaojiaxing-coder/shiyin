# 调研：服务端选型与认证方案

> 目标：给「注册 / 登录 / 上传」补一个真正跑在服务器上的后端，同时不让安卓端离线能力退化。
> 调研时间：2026-11-29。

## 1. 现状（调研发现）

| 项 | 结论 |
| --- | --- |
| 客户端 | Android-only：Kotlin + Compose，`AuthRepository` / `ImportRepository` 已是接口，本地实现已上线 |
| 已有数据层 | Room v2（`users` 表）+ DataStore 会话；无任何网络认证代码 |
| 网络层 | Retrofit + OkHttp + kotlinx.serialization 已具备，可直接复用 |
| 结论 | 客户端只需替换 `AuthRepository` 实现；服务端是全新模块，与 Android 构建隔离 |

## 2. 候选方案

| 方案 | 优点 | 代价 | 结论 |
| --- | --- | --- | --- |
| **Spring Boot 3 + JPA + H2** | 生态最熟、Spring Security 现成、JPA 免手写 SQL、H2 免装数据库 | 启动慢（~2s）、内存占用高于 Ktor | **采用**（与 campus-errand 技术栈一致） |
| Ktor 3 | 轻、Kotlin 原生、启动快 | 认证/校验/错误处理都要手写；团队不熟 | 放弃（已评估，用户明确要求 Spring Boot） |
| Node/Express | 起步快 | 与现有 Kotlin 生态割裂，类型安全弱 | 放弃 |
| Supabase/Firebase | 零后端代码 | 依赖第三方账号与网络；数据出境；离线策略不可控 | 放弃 |

## 3. 关键设计取舍

| 问题 | 选择 | 理由 |
| --- | --- | --- |
| 认证 | **JWT（HS256，24h）**，无状态 | 客户端只需存一个 token；服务端不用 session 存储 |
| 口令 | **PBKDF2（Spring Security 5.8 参数集）** | 与客户端 PBKDF2 同族；盐与迭代次数编码在同一列，避免自造格式 |
| 数据库 | **H2 文件模式**，JPA `ddl-auto=update` | 克隆即跑；换 PostgreSQL 只改 URL 与驱动 |
| 上传 | multipart，≤20MB，落盘名 `userId-uuid-脱敏名` | 防路径穿越/同名覆盖；DB 只存文件名 |
| 错误 | 统一 `{code,message}` + `@RestControllerAdvice` | 客户端按 code 分支，不匹配文案 |
| 鉴权失败 | 统一 401，不区分「无 token / 过期 / 伪造」 | 减少信息泄露 |
| 客户端切换 | `AuthBackend = LOCAL / REMOTE`，默认 LOCAL | 不装服务端也能完整使用；切回本地数据不丢 |

## 4. 风险

| 风险 | 缓解 |
| --- | --- |
| 默认 JWT 密钥是开发占位值 | `SHIYIN_JWT_SECRET` 环境变量覆盖；README 与 spec 均标注「生产必改」 |
| 单文件 H2 并发写有限 | 单实例部署可接受；扩容前换 PostgreSQL |
| 上传目录磁盘占满 | 20MB 上限 + 目录可配；后续加配额与清理任务 |
| 明文 HTTP | 本地/局域网调试可用；上线必须挂 HTTPS 反代 |
| 版权 | 上传接口只存用户自己的文件；对外运营需内容审核与投诉通道（本期不做） |
