# 搜索（Search）

## 目的

在几百到几千首的本地曲库里，用最少的输入找到目标歌曲。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-SEARCH-01 | 输入即搜，300ms 防抖 | P0 |
| SPEC-SEARCH-02 | 结果按相关度排序：标题前缀 > 标题包含 > 歌手 > 专辑 | P1 |
| SPEC-SEARCH-03 | 多关键词为「与」语义；拉丁字母大小写不敏感 | P1 |
| SPEC-SEARCH-04 | 搜索历史持久化：去空白、置顶、大小写去重、最多 6 条、可清空 | P2 |

## 场景

### SPEC-SEARCH-01 防抖

```gherkin
GIVEN 用户在 1 秒内连续输入 "qing"、"qingt"、"qingti"
WHEN 停止输入 300ms
THEN 只执行一次过滤与一次列表刷新
AND 输入框内容实时更新，不等防抖
```

**实现约束**：输入框绑 `queryInput`（未防抖），结果绑 `uiState`（防抖后）。两者混用会导致打字回退。

### SPEC-SEARCH-02 相关度

```gherkin
GIVEN 曲库含 "晴天"、"晴天雨天"、"Lemon"
WHEN 搜索 "晴天"
THEN 结果顺序为 ["晴天", "晴天雨天"]（前缀命中优先）

GIVEN 搜索 "周杰伦"
WHEN 只有 "晴天 / 周杰伦" 命中歌手字段
THEN 返回 ["晴天"]
```

### SPEC-SEARCH-03 多词与大小写

```gherkin
GIVEN 曲库含 "晴天 / 张三"
WHEN 搜索 "晴天 张三"
THEN 返回该曲（两个词都命中）

GIVEN 搜索 "lemon"
WHEN 曲库标题为 "Lemon"
THEN 命中

WHEN 搜索 "   "
THEN 返回空结果，不返回全量列表
```

## 边界

| 情况 | 行为 |
| --- | --- |
| 空查询 | 展示「最近搜索」或搜索引导，不展示全量曲库 |
| 无结果 | 明确告知"没有找到 X"，并给出改写建议 |
| 未授权 | 搜索为空，不报错（搜索依赖曲库，曲库不可用时降级为空） |
| 超过 20 个关键词 | 仍按「与」处理，不限制（本地计算，成本可忽略） |
| 历史存储损坏 | 反序列化失败时退化为空列表，不让搜索页崩溃 |

## 场景（历史持久化）

### SPEC-SEARCH-04 搜索历史

```gherkin
GIVEN 用户依次搜索「晴天」「Lemon」
WHEN 回到搜索页初始态
THEN 「最近搜索」顺序为 [Lemon, 晴天]

WHEN 再次搜索「晴天」
THEN 「晴天」置顶且不产生重复项

WHEN 累计搜索 8 个不同关键词
THEN 只保留最近 6 条，最早的被淘汰

WHEN 杀掉进程后重新进入搜索页
THEN 历史仍然存在（存于 DataStore，而非内存）

WHEN 输入仅空白并提交
THEN 不写入历史
```

## 验收

- 单测：`SearchSongsUseCaseTest`（6 例）、`SearchViewModelTest`（4 例）、`SearchHistoryStoreTest`（5 例）
- 手工：输入中文/英文/混合词，观察无卡顿；杀进程后历史仍在
