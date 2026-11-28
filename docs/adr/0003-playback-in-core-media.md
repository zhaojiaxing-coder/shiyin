# ADR-0003：播放内核独立为 `:core:media`

- 状态：已采纳
- 日期：2026-11-28

## 背景

播放能力天然跨页面：曲库点击要播、搜索点击要播、歌单要播、迷你条与全屏播放器都要读状态。把它放在任一 feature 里都会导致 feature 互相依赖。

## 决策

新建 `:core:media`：`PlaybackService`（MediaSessionService + ExoPlayer + MediaSession）、`PlaybackConnection`（Controller 封装 + 快照）、`PlaybackSnapshot`、`PlayerModule`（SessionToken）。

`:core:media` 依赖 `:core:data`（用于写播放历史、读设置），但 `:core:data` 不反向依赖它。

## 理由

- 边界清晰：这是「系统级媒体能力」，不是某个页面的功能；
- 依赖单向：`feature:* → core:media → core:data`，无环；
- 可替换：未来换 Media3 版本或加 Cast，只改这一处。

## 代价

- `core:media` 同时承担「Service 生命周期」与「状态翻译」，类职责略重。用两个类切分（Service 只管播放器与会话；Connection 只管翻译与副作用），避免上帝对象。
- 历史写入发生在 Connection 的 `onMediaItemTransition`，属于「播放副作用」，与 UI 无关，可接受。

## 备选方案

| 方案 | 为何不选 |
| --- | --- |
| 放 `:feature:player` | 曲库/搜索/歌单都要依赖 player，违背 feature 零依赖 |
| 放 `:core:data` | 数据层被迫引入 Media3 与 Service 生命周期，单测变重 |
| 放 `:app` | 无法被 feature 复用，且 app 会变成巨型模块 |
