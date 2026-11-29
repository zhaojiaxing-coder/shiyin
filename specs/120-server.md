# 服务端（Server）

## 目的

提供远端账号与音频上传能力。**默认不启用**：客户端账号来源默认 `LOCAL`（设备内账号），
只有切到 `REMOTE` 才会走这里；服务端不可用时不影响本地播放与本地账号。

技术栈：Spring Boot 3.5 + Spring Web/Security/Data JPA + H2（文件模式）+ JWT（jjwt 0.12）+ PBKDF2。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-SERVER-01 | `POST /api/auth/register`、`POST /api/auth/login` 返回 JWT；`GET /api/auth/me` 凭 Bearer token 返回当前用户 | P1 |
| SPEC-SERVER-02 | 校验与错误码：用户名 3–20 位中文/字母/数字/下划线、密码 8–64 位含字母数字；重复用户名 409、密码错 401（不区分用户是否存在） | P1 |
| SPEC-SERVER-03 | 鉴权与上传：无 token 访问受保护接口 401；`POST /api/tracks` 仅接受 `audio/*`、≤20MB，非音频 415 | P1 |
| SPEC-SERVER-04 | 客户端账号来源可切换（LOCAL ↔ REMOTE），切换后需重新登录；REMOTE 模式下展示「上传到服务器」入口 | P2 |
| SPEC-SERVER-05 | 上传的文件可按 id 下载，且仅本人可访问（越权返回 403） | P2 |

## 接口

| 方法 | 路径 | 鉴权 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | 否 | body `{username,password}` → `201 {token,user}`；409 `username_taken` |
| POST | `/api/auth/login` | 否 | body `{username,password}` → `200 {token,user}`；401 `credentials_invalid` |
| GET | `/api/auth/me` | Bearer | → `{id,username}` |
| POST | `/api/tracks` | Bearer | multipart `file` + `title` → `201 {id,title,sizeBytes,createdAt}` |
| GET | `/api/tracks` | Bearer | 当前用户的上传列表 |
| GET | `/api/tracks/{id}/file` | Bearer | 下载自己的上传文件；非本人 403 |
| GET | `/health` | 否 | `{status,users,tracks}` |

错误统一为 `{code,message}`：`invalid_request` / `username_taken` / `credentials_invalid` / `unsupported_media` / `payload_too_large` / `storage_unavailable` / `internal_error`。

## 数据处理

- 口令：`Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8()`，盐与迭代次数编码在同一列，库里无明文；
- JWT：HS256，`sub=userId`，默认 24h 过期，密钥只从 `SHIYIN_JWT_SECRET` 读取；
- 上传：落盘名 `"{userId}-{uuid}-{脱敏原名}"`，防路径穿越与同名覆盖；DB 只存文件名不存路径；
- 数据库：H2 文件模式（`./data/shiyin`），换 PostgreSQL 只需改 `spring.datasource` 与驱动。

## 配置与运行

```bash
cd server
SHIYIN_JWT_SECRET="至少32字节的随机串" ./gradlew :server:bootRun   # 默认 8080
```

| 环境变量 | 默认 | 说明 |
| --- | --- | --- |
| `PORT` | 8080 | 监听端口 |
| `SHIYIN_JWT_SECRET` | dev 占位值 | **生产必改**，≥32 字节 |
| `SHIYIN_DB` | `./data/shiyin` | H2 文件路径 |
| `SHIYIN_UPLOADS` | `./data/uploads` | 上传目录 |

客户端：模拟器用 `http://10.0.2.2:8080/`；真机改局域网 IP（`BackendStore.DEFAULT_BASE_URL`）。

## 边界与降级

| 情况 | 行为 |
| --- | --- |
| 服务端不可达 | 客户端返回「操作失败，请稍后重试」；本地功能不受影响 |
| token 过期/伪造 | 一律 401，不区分原因 |
| 上传超大文件 | Spring multipart 上限 20MB，超限 413 `payload_too_large` |
| 目录不存在 | 自动创建；失败返回 500 `storage_unavailable` |
| 并发注册同一用户名 | 数据库唯一约束兜底 → 409 |

## 验收

- 集成测试（SpringBootTest + TestRestTemplate + H2 内存）：`ApiIntegrationTest` 8 例（注册/me、重复注册、弱密码、密码错、无 token、非音频上传、上传成功、下载回读）
- 手工：`curl` 注册 → 登录 → `me` → 上传 mp3 → `GET /api/tracks` 可见
