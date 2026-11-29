# 贡献指南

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
| 新增需求必须带测试或登记到 `docs/verification.md` | 保证追踪矩阵不出现"幽灵需求" |

## 提交后立即推送

每次 `commit` 之后立刻 `git push`，不要在本机攒批。推送前先确认远端状态：

```bash
git ls-remote --heads origin   # 远端当前 HEAD
git push origin main
git status -sb                 # 期望输出 "## main...origin/main"（无 ahead）
```

推送失败（网络、冲突、凭据）必须当次解决或明确记录，不允许把「本地已提交」当成「已交付」。

## 提交信息

```
<type>(<scope>): <subject>

type: feat | fix | refactor | test | docs | build | chore
scope: library | search | profile | player | media | data | database | network | settings | build
```

例：`feat(player): 支持单曲循环时手动切歌`

## 分支

内容描述性命名，如 `player-lyric-sync`、`library-sort-options`。一个分支只做一件事。
