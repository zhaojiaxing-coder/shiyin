# Changelog

本项目遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/) 与[语义化版本](https://semver.org/lang/zh-CN/)。

## [Unreleased]

### Added

- 可选的 Spring Boot 服务端账号（JWT + PBKDF2）与客户端账号来源切换。
- PostgreSQL 多用户数据层与跨设备同步骨架（outbox、push/pull、合并式冲突处理）。
- 设备内注册登录与音频导入（Room v2 迁移、MediaStore 两阶段写入）。
- 收藏 / 歌单的 SAF JSON 导出与导入（版本化、重名歌单自动改名）。
- 搜索历史持久化、最近播放「查看全部」、队列查看与跳转、歌单重命名。
- XML/View 技术覆盖页与 Compose ↔ View 双向互操作示例。
- WorkManager 歌词缓存清理、启动闪屏。

### Fixed

- 播放错误提示被清空、冷启动恢复竞态与历史污染。
- 导入半写与授权后停留错误态。
- 跨模块依赖阻断、上传落盘与下载鉴权、令牌清理。
- 服务端与客户端复审发现的 17 项缺陷。

### Changed

- 统一同步仓储时间源并补充契约守卫。
- 区分「规格追踪」与「实际验证」两套口径。

## [0.1.0] - 2026-11-29

### Added

- 初始版本：Kotlin + Jetpack Compose + MVVM + 多模块 + 规格驱动开发（SDD）。
- MediaStore 曲库发现与 5 秒内自刷新，标题 / 歌手 / 最近添加排序。
- Media3 ExoPlayer + MediaSessionService 后台播放、通知与锁屏控制、耳机拔出暂停。
- 收藏、歌单、最近播放、本地搜索（300 ms 防抖与相关度排序）。
- 歌词（lrclib）与封面（iTunes）在线补全，可关闭，命中缓存后离线可用。
- 设备内账号、主题三态与 Material You 动态取色。
- 64 条 SDD 规格、141 个测试用例与规格 ↔ 测试双向追踪脚本。
