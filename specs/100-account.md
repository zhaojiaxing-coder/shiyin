# 账号体系（Account）

## 目的

区分同一台设备上的多个使用者，并提供导入音频的准入控制。

**边界先说清**：本工程没有服务端，账号是**设备内账号**——用户名与口令散列只存在本机 Room，
不上传、不做跨设备同步。将来接入远端时，`AuthRepository` 接口不变，替换实现即可；
届时口令校验必须移到服务端（TLS + 服务端散列），客户端只保存短期令牌。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-ACCOUNT-01 | 注册/登录表单校验：用户名 3–20 位（中文/字母/数字/下划线）、密码 8–64 位且含 ASCII 字母与数字、两次密码一致 | P1 |
| SPEC-ACCOUNT-02 | 口令以 PBKDF2-HMAC-SHA256（10 万次迭代 + 16 字节随机盐）存储，任何界面与数据库都不出现明文 | P1 |
| SPEC-ACCOUNT-03 | 登录失败统一提示「用户名或密码错误」，不区分用户是否存在；重复用户名提示已被占用 | P1 |
| SPEC-ACCOUNT-04 | 会话持久化：登录后重启应用仍保持登录，退出登录清除会话 | P2 |

## 场景

### SPEC-ACCOUNT-01 表单校验

```gherkin
GIVEN 用户在注册页
WHEN 用户名填「ab」并提交
THEN 用户名输入框下方提示「用户名至少 3 个字符」，不发起注册

WHEN 密码填「abcdefgh」
THEN 提示「密码需要包含数字」

WHEN 两次密码不一致
THEN 提示「两次输入的密码不一致」
```

### SPEC-ACCOUNT-02 口令存储

```gherkin
GIVEN 用户注册口令「abcd1234」
WHEN 查询 users 表
THEN password_hash 不等于明文，且长度与 Base64 编码的 32 字节摘要一致
AND salt 为 16 字节随机值的 Base64
AND 同一口令在不同账号下的 hash 不同（盐不同）
```

### SPEC-ACCOUNT-03 登录

```gherkin
GIVEN 已注册用户「alice」
WHEN 用「ALICE」+ 正确密码登录
THEN 登录成功（用户名大小写不敏感）

WHEN 密码错误，或该用户不存在
THEN 两种情况提示完全相同：「用户名或密码错误」
```

### SPEC-ACCOUNT-04 会话

```gherkin
GIVEN 已登录
WHEN 杀掉进程后重新打开「我的」
THEN 仍显示用户名与「退出登录」

WHEN 点击退出登录
THEN 会话清除，回到「登录 / 注册」
AND 收藏、歌单、历史不受影响
```

## 边界与降级

| 情况 | 行为 |
| --- | --- |
| 用户名重复 | 依赖 `users.username` 唯一索引，异常映射为「已被占用」，不做先查后插 |
| 数据库从 v1 升级 | `MIGRATION_1_2` 建表 + 唯一索引，保留原有收藏/歌单/历史 |
| 忘记密码 | 本期不提供找回；文档与界面都明示只能清数据重注册 |
| 未登录时导入音频 | 被 `AccountViewModel` 拦下并提示先登录（权限控制不放在 UI 按钮的 enabled 上） |
| 口令散列耗时 | 10 万次迭代约 50–150ms，放在 IO 线程，不阻塞主线程 |

## 验收

- 单测（JVM / Robolectric）：`AuthValidatorTest`（5 例）、`PasswordHasherTest`（5 例）、`AuthRepositoryTest`（6 例）
- 手工：注册 → 杀进程 → 仍登录 → 退出 → 用旧密码重新登录；数据库里确认无明文
