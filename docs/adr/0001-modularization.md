# ADR-0001：多模块 + 约定插件

- 状态：已采纳
- 日期：2026-11-28

## 背景

项目要覆盖「架构分层」这一学习目标，同时得让 13 个模块的构建配置不至于失控。单模块写法在功能变多后会出现两类问题：UI 与数据互相引用、任一改动触发全量编译。

## 决策

采用 `app / feature:* / core:*` 三层拆分（共 13 个模块），并用 `build-logic` 中的 5 个 convention plugin 固化公共配置：

| 插件 ID | 作用 |
| --- | --- |
| `shiyin.android.application` | app 模块：applicationId、签名、R8、Compose |
| `shiyin.android.library` | Android 库公共基线（compileSdk/minSdk/JDK/单测） |
| `shiyin.android.feature` | feature 模块：Compose + Hilt + 统一依赖（core 五件套、navigation、coil） |
| `shiyin.android.hilt` | KSP + Hilt |
| `shiyin.jvm.library` | 纯 JVM 模块（model/common） |

## 取舍

**收益**
- 模块 build 文件平均 < 20 行，只保留差异；
- 编译隔离：改 `:feature:search` 不重编 `:feature:library`；
- 依赖边界成为**编译期约束**：feature 想用 Room 必须先加依赖，评审可一眼看到。

**代价**
- build-logic 有学习成本，第一次构建需要额外编译 includeBuild；
- 模块过多会导致导航与 DI 装配成本上升（故 feature 只拆 4 个，不为每个页面建模块）。

## 备选方案

| 方案 | 为何不选 |
| --- | --- |
| 单模块分包 | 无法强制边界，UI 迟早直接调 DAO |
| 按技术层拆（ui/data/domain） | 任何功能改动都要跨 3 个模块，且无法按需编译 |
| 每个页面一个 feature 模块 | 单人项目过度设计，导航样板代码膨胀 |
