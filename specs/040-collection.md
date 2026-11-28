# 收藏、歌单与历史（Collection）

## 目的

让用户对曲库产生「自己的组织方式」，并且这些数据永不上传。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-COLLECT-01 | 收藏可一键切换，重复点击不会产生脏数据 | P0 |
| SPEC-COLLECT-02 | 歌单追加歌曲按插入顺序递增 position，同一首不重复入表 | P0 |
| SPEC-COLLECT-03 | 歌单列表展示歌曲数；删除歌单级联删除关联 | P1 |
| SPEC-COLLECT-04 | 播放历史按最近播放倒序，同一首只保留一行并累计次数 | P2 |
| SPEC-COLLECT-05 | 可从曲库/搜索把歌曲加入已有歌单，或新建歌单并加入 | P0 |
| SPEC-COLLECT-06 | 歌单可重命名，名称校验与创建一致（去空白、非空、≤40 字） | P1 |
| SPEC-COLLECT-07 | 收藏与最近播放支持「查看全部」，顺序与来源一致（收藏时间 / 播放时间倒序） | P1 |

## 场景

### SPEC-COLLECT-01 收藏切换

```gherkin
GIVEN 某曲未被收藏
WHEN 用户点击心形
THEN 立即变为已收藏，并在「我的收藏」出现

GIVEN 用户快速连点两次
WHEN 两次点击都在写入完成前发生
THEN 最终状态与点击次数一致（奇数=收藏，偶数=未收藏），不出现两条记录
```

**实现约束**：读-改-写必须在 DAO 的 `@Transaction` 内完成，仓库层不得"先查再写"。

### SPEC-COLLECT-02 歌单顺序

```gherkin
GIVEN 新建歌单「深夜」
WHEN 依次加入歌曲 11、22、33
THEN 歌单内顺序为 [11, 22, 33]

WHEN 再次加入 11
THEN 仍只有一行 11，且位置不变（不产生重复）
```

**实现约束**：复合主键 `(playlistId, songId)` 保证去重；`position` 取 `MAX(position)+1` 且与插入同一事务。

### SPEC-COLLECT-03 聚合与级联

```gherkin
GIVEN 歌单 A 有 2 首、歌单 B 有 1 首
WHEN 展示歌单列表
THEN A 显示 "2 首"，B 显示 "1 首"

WHEN 删除歌单 A
THEN A 的关联记录全部消失，B 不受影响
```

### SPEC-COLLECT-04 播放历史

```gherkin
GIVEN 歌曲 7 从未播放
WHEN 播放 7 两次（时间 100s、200s）
THEN 历史中只有一行，播放次数为 2，最近播放时间为 200s

GIVEN 历史中有 1、2、3，最近播放时间分别为 100、300、200
WHEN 读取最近列表
THEN 顺序为 [2, 3, 1]
```

### SPEC-COLLECT-05 加入歌单

```gherkin
GIVEN 用户已有歌单「深夜」
WHEN 在曲库点某首歌右侧「⋮」并选择「加入歌单」
THEN 底部弹层列出所有歌单及其歌曲数
WHEN 点击「深夜」
THEN 该曲出现在「深夜」末尾，弹层关闭并提示已加入

GIVEN 用户还没有任何歌单
WHEN 打开「加入歌单」
THEN 提示先新建，并可直接在弹层内输入名称
WHEN 输入「通勤」并确认
THEN 歌单被创建，且该曲已放入其中（不再需要二次操作）
```

**实现约束**
- 入口在 `:feature:library` 与 `:feature:search`，但弹层与 ViewModel 放在 `:app`：feature 之间不允许互相依赖，跨页面能力由 app 层装配（见 ADR-0001 / ADR-0003）。
- 「新建并加入」是两次仓储调用，中间失败会留下空歌单；这是可接受的降级（用户可见并可删除），不做跨仓储事务。

### SPEC-COLLECT-06 重命名歌单

```gherkin
GIVEN 歌单「深夜」
WHEN 在「我的」页点击该歌单的编辑图标并输入「  通勤  」
THEN 歌单名变为「通勤」（首尾空白被去除）

WHEN 输入为空或仅空格
THEN 拒绝保存，名称保持不变
WHEN 输入超过 40 字
THEN 保存按钮不可用，显示字数计数
```

**实现约束**：名称校验只写在 `DefaultCollectionRepository`（创建与重命名共用同一套 `require`），DAO 不做二次判断，避免两处规则漂移。

### SPEC-COLLECT-07 查看全部

```gherkin
GIVEN 收藏了 8 首，最近播放 10 首
WHEN 在「我的」页点收藏区的「查看全部」
THEN 进入独立页面，按收藏时间倒序展示 8 首
AND 「最近播放」页按播放时间倒序展示

GIVEN 收藏中包含一首已被删除的歌曲 id
WHEN 打开收藏全部
THEN 该条被过滤，不出现空白行

GIVEN 列表数量 ≤ 5
THEN 不显示「查看全部」入口（避免空跳转）
```

## 边界

| 情况 | 行为 |
| --- | --- |
| 歌单名为空/仅空格 | 拒绝创建，提示"歌单名不能为空" |
| 歌单名超过 40 字 | 拒绝，输入框显示计数与错误态 |
| 歌曲已在目标歌单中 | 静默忽略（复合主键去重），position 不变 |
| 收藏的歌曲文件被删除 | 收藏记录保留（id 仍有效），列表侧过滤掉无法解析的项 |
| 数据库升级 | 当前 version=1；后续变更必须提供 Migration 并导出 schema diff |

## 验收

- 单测：`PlaylistDaoTest`（4 例）、`HistoryDaoTest`（3 例）、`FavoriteDaoTest`（3 例）、`CollectionRepositoryTest`（4 例）、`AddToPlaylistViewModelTest`（3 例）
- 仪器测试：`LibraryScreenTest`（列表项文案与收藏回调）
- 手工：建歌单 → 从曲库加入 → 重命名 → 歌单详情可播 → 删歌单 → 收藏页无残留
