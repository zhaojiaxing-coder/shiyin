# 贡献指南

感谢你愿意参与拾音。这个仓库同时是一份可读的 Android 工程样板，所以除了功能正确，也看重「改动能否被讲清楚、被验证」。

## 环境要求

- JDK 17
- Android SDK Platform 35
- Gradle 8.11.1（wrapper 自带，无需单独安装）
- Python 3.10+（仅 `tools/spec_check.py` 需要）

```bash
git clone https://github.com/zhaojiaxing-coder/shiyin.git
cd shiyin
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties   # 或设置 ANDROID_HOME
```

## 模块结构

```text
app              导航 · 主题 · 权限 · DI 装配
feature:*        library / search / profile / player / about / auth
core:*           model / common / database / network / datastore / data / media / designsystem / testing
server           可选的 Spring Boot 服务端（JWT + PBKDF2 + H2）
build-logic      Gradle 约定插件
specs            SDD 规格（产品 + 13 个能力域）
tools            spec_check.py：规格 ↔ 测试双向追踪
```

依赖方向固定为 `app → feature:* → core:*`。feature 之间不互相依赖，跨页跳转由 `:app` 的导航层串联。

## 先改规格，再改代码

1. 在 `specs/` 找到对应能力域，新增或修改需求行，拿到 `SPEC-XXX-nn` 编号；
2. 在「场景」里用 GIVEN/WHEN/THEN 写清可验证的行为；
3. 写实现，并在测试上方加 `// Spec: SPEC-XXX-nn`；
4. 本地跑：

```bash
python3 tools/spec_check.py     # 必须 0 未定义引用
./gradlew testDebugUnitTest lintDebug
```

## 硬约束

| 约束 | 原因 |
| --- | --- |
| feature 之间不得互相依赖 | 保证可并行开发与增量编译；跨页跳转放 `:app` |
| feature 不得直接依赖 `core:database` / `core:network` | 数据访问必须经过 `core:data` 的仓储 |
| 领域模型不得出现 Android 类型 | `core:model` 是 JVM 模块，编译期即拦截 |
| 不得在仓储里 `catch { emptyList() }` | 会吞掉权限/错误，UI 无法区分 |
| 播放逻辑不得写进 ViewModel | 后台播放与系统控制只认 MediaSessionService |
| 新增需求必须带测试或登记到 `docs/verification.md` | 保证追踪矩阵不出现「幽灵需求」 |
| release 构建不得允许明文 HTTP | 明文只在 `app/src/debug/AndroidManifest.xml` 放开 |

## 提交信息

```
<type>(<scope>): <subject>

type: feat | fix | refactor | test | docs | build | chore
scope: library | search | profile | player | media | data | database | network | settings | build
```

例：`feat(player): 支持单曲循环时手动切歌`

## 分支与 PR

- 分支名描述内容，如 `player-lyric-sync`、`library-sort-options`；一个分支只做一件事。
- 提 PR 前请确认：
  1. `python3 tools/spec_check.py` 通过；
  2. `./gradlew testDebugUnitTest lintDebug` 通过；
  3. 新增/修改的行为有测试或已登记手工验证矩阵；
  4. PR 描述写清「改了什么、为什么、怎么验证」，并关联对应 issue。
- PR 模板会自动提示以上检查项。

## 提交后立即推送

每次 `commit` 之后立刻 `git push`，不要在本机攒批。推送前先确认远端状态：

```bash
git ls-remote --heads origin   # 远端当前 HEAD
git push origin main
git status -sb                 # 期望输出 "## main...origin/main"（无 ahead）
```

推送失败（网络、冲突、凭据）必须当次解决或明确记录，不允许把「本地已提交」当成「已交付」。

## 行为准则

讨论保持就事论事；不欢迎任何形式的骚扰、人身攻击或歧视性言论。安全问题的报告方式见 [`SECURITY.md`](SECURITY.md)。
