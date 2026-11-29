# 华语流行样本集（周杰伦 / 林俊杰 / 许嵩 / 张杰）

> 生成时间：见 `songs.json` 的 `generated_at`；由 `tools/fetch_cpop.py` 抓取，可复跑。
> **仅含元数据，不含音频文件**；音频不随本数据集分发。

## 1. 选取范围

| 维度 | 取值 |
| --- | --- |
| 艺人 | 周杰伦、林俊杰、许嵩、张杰（首批），每人最多 30 首，共 120 首 |
| 语言 / 类型 | 华语流行（国语为主；粤语随艺人多语作品） |
| 年代 | 2000–2026（以 MusicBrainz `first-release-date` 计） |
| 单位 | recording（单曲录音），非 release / release-group |
| 地域 | 台湾、新加坡、大陆（按艺人归属标注 `artist_region`） |

## 2. 筛选标准

| 规则 | 说明 |
| --- | --- |
| 时长 | 60–600 秒；过短（试听/片段）与过长（整场演出）剔除 |
| 类型 | 排除 `video=true` 的 MV 条目 |
| 版本 | **录音室优先**；现场/混音/伴奏（标题、消歧义、专辑名任一命中 `live/演唱会/remix/伴奏/纯音乐` 等）排在后面，仅在凑不满配额时补充，并写进 `version_type` |
| 署名 | 必须有 artist-credit，按 **artist MBID 去重**（周杰伦 / 周杰倫 视为同一人） |
| 去重 | ① 同一 MBID；② 同「规范化标题 + 主艺人」 |
| 配额 | 每位艺人上限 30；按匹配度、是否有发行日期、标题稳定排序 |

## 3. 信息来源

| 来源 | 用途 | 许可 | 访问策略 |
| --- | --- | --- | --- |
| [MusicBrainz WS/2](https://musicbrainz.org/doc/MusicBrainz_API) | 全部元数据与来源链接 | 核心数据 **CC0-1.0** | 1.5s/请求，自定义 User-Agent；503 时按 `Retry-After`/指数退避 |

**为什么不用国内平台**：网易云音乐、QQ 音乐、酷狗等接口需登录态与签名，其服务条款禁止抓取，且没有可用于再分发的授权通道；直接爬属合规风险。本数据集只使用允许自动化访问、许可明确、可长期复现的公开源。

**本机网络实测不可达**的备选源（记录在案）：Internet Archive（代理返回 502）、Openverse（502）、Wikimedia Commons API（超时）、ccMixter（可达，但无华语流行内容）。

## 4. 字段说明（`songs.json` / `songs.csv`）

| 字段 | 含义 |
| --- | --- |
| `id` | `mb:<MBID>`，全局唯一 |
| `title` / `artist` / `artist_credit` | 曲名、主艺人、完整署名 |
| `artist_mbid` | 艺人 MBID（用于跨源关联） |
| `artist_name_zh` / `artist_region` / `artist_era` | 中文名、地域、活跃年代（人工维护的查询表） |
| `duration_sec` | 时长（秒，四舍五入） |
| `first_release_date` | 首次发行日期（可能只到年/月） |
| `release_title` / `release_mbid` / `release_url` | 所属专辑及其链接 |
| `disambiguation` | MusicBrainz 消歧义说明（如 live 场次） |
| `version_type` | `studio` / `live` / `remix` / `instrumental` 等 |
| `isrc` | 有则填，无则空 |
| `source` / `source_url` | 恒为 `musicbrainz` + 对应 recording 页面链接 |
| `source_query` / `source_score` | 命中所用查询与该条匹配分（可复核召回逻辑） |
| `fetched_at` | 抓取时间（UTC） |
| `license` | `CC0-1.0 (MusicBrainz core data)` |

## 5. 可追溯性

1. 每条记录都能顺着 `source_url` 打开原始条目核对；
2. `raw/` 保存每个查询的**原始响应**（文件名 = 艺人 slug + 页码）；
3. `songs.json.request_log` 记录每次请求的查询语句、offset、返回条数、总匹配数、时间；
4. 复跑同一脚本可重新生成；差异来自源库更新与分页顺序，属预期。

## 6. 复跑与校验

```bash
python3 tools/fetch_cpop.py --out data/cpop --target 120   # 抓取 + 自动校验
python3 tools/fetch_cpop.py --out data/cpop --check        # 只校验现有文件
```

校验项：必填字段（id/title/artist/source_url/license/fetched_at）、ID 唯一、时长区间、来源链接形态、非空数据集。

## 7. 已知限制

| 限制 | 影响 |
| --- | --- |
| 3 首为 live/现场版（配额不足时补充） | 需要纯录音室集合时按 `version_type == "studio"` 过滤 |
| 4 首缺 `first_release_date` | 时间序列分析时需剔除或人工补 |
| 简繁混排（标题/署名沿用源库原文） | 下游做检索时建议先做简繁归一 |
| 120 条中有 1 组同名不同录音（MBID 不同） | 按 `id` 处理，不要只按标题去重 |
| 无音频 | 本数据集只用于元数据/目录/推荐逻辑，不用于播放 |
| MusicBrainz 非官方曲库 | 冷门曲目与最新单曲可能缺失；覆盖率随社区维护波动 |

## 8. 合规提示

- 元数据为 CC0，可自由使用；**专辑封面、歌词、音频不在本数据集内**，其版权归各自权利人。
- 不得把本数据集与任何未授权音源链接混用。
