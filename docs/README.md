# 文档索引

按「你想了解什么」组织。根目录 [README](../README.md) 是项目总览，这里只做导航。

## 想先跑起来

- [项目总览与快速开始](../README.md#快速开始)
- [FAQ](../README.md#faq)
- [README 的 Roadmap 与边界](../README.md#roadmap)

## 想理解设计

- [架构](architecture.md)：分层、数据流、线程模型、错误策略、测试策略
- [设计决策（ADR）](adr/)：
  - [0001 模块化](adr/0001-modularization.md)
  - [0002 MediaStore 为唯一真源](adr/0002-mediastore-as-source-of-truth.md)
  - [0003 播放内核独立于 feature](adr/0003-playback-in-core-media.md)
  - [0004 在线补全的边界与降级](adr/0004-online-enrichment.md)
  - [0005 权限申请时机](adr/0005-permission-timing.md)
- [数据层设计（2026-11-29）](data-layer-design-2026-11-29.md)
- [服务端调研](research-server.md) · [备份调研](research-backup.md) · [开源项目调研](research.md)

## 想看规格与验证

- [SDD 规格目录](../specs/)：产品与 13 个能力域，需求编号 `SPEC-XXX-nn`
- [规格 ↔ 测试追踪矩阵](../specs/traceability.md)
- [验证记录](verification.md)：已实测项、待执行命令、手工验收矩阵
- [技术覆盖矩阵](tech-coverage.md)：Android 技术栈覆盖与未覆盖原因

## 想确认隐私与安全

- [隐私说明](privacy.md)：数据位置、联网边界、导出与删除路径
- [安全策略](../SECURITY.md)：漏洞报告渠道与安全边界

## 想参与

- [贡献指南](../CONTRIBUTING.md)：环境、模块结构、规格流程、硬约束、PR 流程
- [行为准则](../CONTRIBUTING.md#行为准则)
- [更新日志](../CHANGELOG.md)

## 给 AI / 检索工具

- [llms.txt](llms.txt)：项目摘要、核心概念、关键路径、文档索引
