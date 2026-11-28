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

## 边界

| 情况 | 行为 |
| --- | --- |
| 歌单名为空/仅空格 | 拒绝创建，提示"歌单名不能为空" |
| 歌单名超过 40 字 | 拒绝，输入框显示计数与错误态 |
| 收藏的歌曲文件被删除 | 收藏记录保留（id 仍有效），列表侧过滤掉无法解析的项 |
| 数据库升级 | 当前 version=1；后续变更必须提供 Migration 并导出 schema diff |

## 验收

- 单测：`PlaylistDaoTest`（4 例）、`HistoryDaoTest`（3 例）
- 手工：建歌单 → 加歌 → 删歌单 → 收藏页无残留
