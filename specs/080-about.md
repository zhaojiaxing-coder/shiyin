# 关于与许可（About）

## 目的

说明本机数据口径、开源许可与技术栈。它同时承担一个工程职责：**在 Compose 项目里保留一条完整的 View 体系链路**（XML 布局、ViewBinding、RecyclerView、经典 Activity），并演示双向互操作。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-ABOUT-01 | 关于页展示本机统计（曲目 / 收藏 / 歌单），统计卡为 XML 布局经 `AndroidView` 嵌入 | P1 |
| SPEC-ABOUT-02 | 许可清单页为 XML + ViewBinding + RecyclerView，数据来自 `assets/licenses.json`，页内嵌 ComposeView | P2 |

## 场景

### SPEC-ABOUT-01 统计卡

```gherkin
GIVEN 本机有 128 首曲目、收藏 16 首、3 个歌单
WHEN 打开「我的 → 关于拾音」
THEN 统计卡显示 128 / 16 / 3
AND 该卡片由 view_stats_card.xml 渲染，而非 Compose 组件

GIVEN 未授予媒体权限
WHEN 打开关于页
THEN 曲目数显示 0，页面其余内容正常可用（不整页报错）
```

### SPEC-ABOUT-02 许可页

```gherkin
GIVEN 用户点击「开源许可」
WHEN 页面打开
THEN 标题、ComposeView 头部与 RecyclerView 列表同时可见
AND 列表项来自 assets/licenses.json，每项含名称与许可说明

GIVEN assets 文件缺失或 JSON 损坏
WHEN 打开许可页
THEN 列表为空，页面不崩溃
```

## 实现约束

- 互操作方向必须成对出现：Compose → View（`AndroidView` + `inflate`）与 View → Compose（XML 里的 `ComposeView`）。
- XML 页使用独立主题 `Theme.Shiyin.Xml`（含 `values-night`），不复用 Compose 主题。
- 许可数据放 assets 而不是硬编码：清单随依赖变化，改资源即可。

## 边界与降级

| 情况 | 行为 |
| --- | --- |
| assets 缺失/JSON 损坏 | 列表为空，不崩溃 |
| 统计读取失败（未授权） | 三个数字为 0，其余内容可用 |
| 深色模式 | `values-night` 提供深色 XML 主题 |
| 返回 | 系统返回键与标题栏返回一致 |

## 验收

- 单测（JVM/Robolectric）：`StatsCardLayoutTest`（2 例，校验 Compose 侧依赖的 view id）、`LicenseRepositoryTest`（2 例，解析与顺序稳定）
- 仪器测试：`LicensesActivityTest`（2 例，Espresso 校验标题、列表与 ComposeView 可见）
