# 在线补全：封面与歌词（Enrichment）

## 目的

本地文件常常没有封面、没有歌词。用最小代价补齐这两项，并且**默认可关闭**、关闭后完全离线。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-ENRICH-01 | 用「歌手+标题+秒级时长」生成稳定匹配键 | P0 |
| SPEC-ENRICH-02 | 歌词优先取有时间轴的版本，按时长容差选优 | P1 |
| SPEC-ENRICH-03 | 封面按时长/标题校验后取 600x600，并做内存缓存 | P1 |
| SPEC-ENRICH-04 | LRC 解析支持多时间戳、1~3 位小数、乱序、元信息标签 | P0 |
| SPEC-ENRICH-05 | 歌词缓存按 60 天保留期由 WorkManager 定期清理（电量不低时执行） | P2 |

## 数据源与合规

| 用途 | 接口 | 授权 | 说明 |
| --- | --- | --- | --- |
| 歌词 | `https://lrclib.net/api/search` | 开放、无需 Key | 只按元信息检索，不下载音频 |
| 封面 | `https://itunes.apple.com/search` | 公开检索接口 | 只取 artworkUrl，不下载音频 |

**明确不做**：不接入任何需要破解/绕过授权的音源；本 App 不提供在线播放。

## 场景

### SPEC-ENRICH-01 匹配键

```gherkin
GIVEN 歌曲 "  Bohemian Rhapsody " / "QUEEN" / 354000ms
WHEN 计算匹配键
THEN 结果为 "queen|bohemian rhapsody|354"

GIVEN 两个来源的同一首歌，时长分别为 269000ms 与 269800ms
WHEN 计算匹配键
THEN 两者相同（秒级取整吸收精度差异）
```

### SPEC-ENRICH-02 歌词选优

```gherkin
GIVEN 检索返回 3 条候选：A 有同步歌词但时长差 20s，B 有同步歌词且差 1s，C 只有纯文本且差 0s
WHEN 选择
THEN 选中 B

GIVEN 候选全部超出 4s 容差
WHEN 选择
THEN 仍返回时长最接近的一条，不直接失败
```

### SPEC-ENRICH-03 封面

```gherkin
GIVEN 检索返回首条 trackName 与本地标题不一致（翻唱）
WHEN 选择封面
THEN 不使用该结果，返回 null

GIVEN 命中且 artworkUrl100 = ".../100x100bb.jpg"
WHEN 返回给 UI
THEN 替换为 ".../600x600bb.jpg"

GIVEN 同一首歌在一个会话内被请求两次
THEN 第二次直接命中内存缓存，不发请求
```

### SPEC-ENRICH-04 LRC 解析

```gherkin
GIVEN "[00:12.34]第一句\n[01:05.00]第二句"
WHEN 解析
THEN 得到 [(12340, "第一句"), (65000, "第二句")]

GIVEN "[00:10.00][00:40.00]副歌"
THEN 展开为两行，文本相同、时间不同

GIVEN "[ti:歌名]\n[ar:歌手]\n\n[00:01.00]正文"
THEN 只得到一行 "正文"

GIVEN 乱序且重复的输入
THEN 结果按时间升序且去重

GIVEN "[00:01.5]"、"[00:01.50]"、"[00:01.500]"
THEN 三者时间均为 1500ms
```

## 边界

| 情况 | 行为 |
| --- | --- |
| 用户关闭「联网获取」 | 不发任何请求；已缓存的歌词仍可读 |
| 无网络 | 请求失败静默降级为"暂无歌词/无封面"，不弹错误 |
| 接口返回 5xx / 超时 | 同上；日志记录，不重试放大流量 |
| 歌词缓存超过 60 天 | 由 `LyricCacheWorker` 每日检查并删除；约束为「电量不低」 |

## 隐私

- 只发送 `track_name`、`artist_name`、`album_name`，不发送设备号、路径、账号。
- 请求走统一 OkHttpClient，`User-Agent: Shiyin/0.1`，无埋点。

## 验收

- 单测：`LrcParserTest`（7 例）、`SongTest`（2 例）
- 手工：断网播放有缓存歌词的歌 → 仍显示歌词；关闭开关后抓包确认零请求
- 手工：`adb shell dumpsys jobscheduler | grep shiyin` 可见 `lyric-cache-cleanup` 周期任务
