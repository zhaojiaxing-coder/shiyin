# 播放（Playback）

## 目的

把「点一首歌」变成「从这首开始，按你看到的顺序听下去」，并且在锁屏、通知、蓝牙耳机上都可控。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-PLAYER-01 | 队列以点击项为起点，顺序沿用当前列表顺序 | P0 |
| SPEC-PLAYER-02 | 时长展示为 `m:ss`，超过 1 小时为 `h:mm:ss` | P1 |
| SPEC-PLAYER-03 | 后台播放，通知与锁屏可控制；耳机拔出自动暂停 | P0 |
| SPEC-PLAYER-04 | 播放/暂停、上一首/下一首、进度拖拽 | P0 |
| SPEC-PLAYER-05 | 循环三态（关/列表/单曲）与随机播放 | P1 |
| SPEC-PLAYER-06 | 迷你播放条在所有主页面常驻 | P0 |
| SPEC-PLAYER-07 | 播放页展示同步歌词并高亮当前行 | P2 |
| SPEC-PLAYER-08 | 播放队列可查看，并可跳转到任意位置 | P1 |
| SPEC-PLAYER-09 | 冷启动恢复上次播放的歌曲（暂停态，不自动出声） | P2 |

## 场景

### SPEC-PLAYER-01 队列构建

```gherkin
GIVEN 曲库按标题排序为 [A, B, C]
WHEN 用户点击 B
THEN 队列为 [A, B, C]，从下标 1 开始播放
AND 用户按「下一首」听到 C，再按「上一首」回到 B
```

```gherkin
GIVEN 列表在点击与建队之间被刷新，点击的歌曲已不存在
WHEN 构建队列
THEN 从第 0 首开始播放，不抛异常
```

### SPEC-PLAYER-02 时长格式

| 输入 | 输出 |
| --- | --- |
| 0 / 负数 | `0:00` |
| 187000 | `3:07` |
| 3599000 | `59:59` |
| 3723000 | `1:02:03` |

### SPEC-PLAYER-03 后台与系统集成

```gherkin
GIVEN 正在播放
WHEN 用户按 Home 键回到桌面
THEN 音频继续播放，通知栏展示封面位、标题、播放/暂停、上一首/下一首
AND 锁屏可控制播放

GIVEN 正在通过耳机播放
WHEN 拔出耳机
THEN 播放暂停（不自动外放）
```

**实现约束**
- 播放器必须位于 `MediaSessionService`，不得放在 ViewModel/Activity。
- 音频焦点与 becoming-noisy 交给 `ExoPlayer` 的 `setAudioAttributes(..., handleAudioFocus=true)` 与 `setHandleAudioBecomingNoisy(true)` 处理，不自写广播。
- 前台服务类型声明 `mediaPlayback`（Android 14 强制）。

### SPEC-PLAYER-04 控制

```gherkin
GIVEN 正在播放且当前进度 10s
WHEN 用户把进度条拖到 120s 并松手
THEN 从 120s 继续播放，拖动过程中进度不被 500ms 轮询覆盖

GIVEN 当前进度 10s
WHEN 用户点「上一首」
THEN 回到上一首（不是回到本曲开头）
GIVEN 当前进度 10s 且已是第一首
WHEN 用户点「上一首」
THEN 停在本曲开头
```

### SPEC-PLAYER-05 循环与随机

```gherkin
GIVEN 循环模式为「关」
WHEN 用户连续点击循环按钮
THEN 依次切换为 列表循环 → 单曲循环 → 关
AND 单曲循环时「下一首」仍可切歌（手动操作优先于循环模式）
```

### SPEC-PLAYER-06 迷你播放条

```gherkin
GIVEN 已有在播歌曲
WHEN 用户在曲库/搜索/我的之间切换
THEN 底部始终有一条迷你播放条，展示标题、歌手、播放/暂停、下一首
AND 点击非按钮区域进入全屏播放器
GIVEN 没有在播歌曲
THEN 迷你播放条不占位
```

### SPEC-PLAYER-07 歌词高亮

```gherkin
GIVEN 歌词时间轴为 [10s, 20s, 30s]
WHEN 播放到 29.9s
THEN 高亮第二行
WHEN 播放到 5s（尚未到第一句）
THEN 不高亮任何行
AND 查找复杂度为 O(log n)，不得每次全表扫描
```

## 边界

| 情况 | 行为 |
| --- | --- |
| 文件被删除后仍在队列 | 该曲目播放失败，跳到下一首，不崩溃；播放页给出一次性提示 |
| 来电/其他 App 抢占焦点 | 自动暂停，恢复后不自动续播（遵循系统焦点策略） |
| 用户从最近任务划掉 App | 正在播则继续；已暂停则停止服务 |

## 场景（队列与恢复）

### SPEC-PLAYER-08 队列

```gherkin
GIVEN 队列为 [A, B, C]，正在播放 B
WHEN 打开队列
THEN 展示 3 项，B 标记为当前项
WHEN 点击 C
THEN 立即从 C 开始播放，弹层关闭，当前项标记移到 C

GIVEN 没有在播歌曲
WHEN 进入播放页
THEN 队列入口不可点击
```

**实现约束**：队列与进度分成两条 Flow（`queue` / `snapshot`），否则 500ms 的进度刷新会反复重建队列列表。

### SPEC-PLAYER-09 恢复上次播放

```gherkin
GIVEN 上次播放到歌曲 42，进程已结束
WHEN 冷启动 App
THEN 播放页显示 42 的标题与歌手，进度 0，处于暂停态
AND 不自动出声

GIVEN MediaSessionService 仍存活且已有队列
WHEN 回到 App
THEN 不覆盖现有队列与进度
```

## 验收

- 单测：`BuildQueueUseCaseTest`、`FormattersTest`、`LrcParserTest.indexAt`、`PlaybackSnapshotTest`
- 手工：锁屏控制、耳机拔出、通知按钮、拖拽进度、队列跳转、杀进程后恢复
