# 曲库（Library）

## 目的

让用户在打开 App 的 1 秒内看到「我手机里有哪些歌」，并且这个列表会随系统媒体库变化自动更新。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-LIB-01 | 通过 MediaStore 读取本机音频，过滤掉时长 < 30s 的提示音/录音 | P0 |
| SPEC-LIB-02 | 媒体库变化时自动刷新，不要求用户手动下拉 | P0 |
| SPEC-LIB-03 | 列表头部展示歌曲数与总时长 | P1 |
| SPEC-LIB-04 | 支持按标题 / 歌手 / 最近添加排序 | P1 |
| SPEC-LIB-05 | 列表项展示标题、歌手·专辑、时长，并提供收藏入口 | P0 |

## 场景

### SPEC-LIB-01 曲库发现

```gherkin
GIVEN 用户已授予媒体读取权限，且设备中有 120 个音频文件（其中 8 个是 3 秒的提示音）
WHEN 打开曲库页
THEN 列表展示 112 首
AND 每首的时长均 ≥ 30 秒
```

### SPEC-LIB-02 权限授予后的恢复

```gherkin
GIVEN 曲库页因未授权显示「没有读取媒体的权限」
WHEN 用户去系统设置授予媒体权限并返回应用
THEN 曲库自动重新加载并显示内容，无需重启或手动刷新
```

**实现约束**：Flow 一旦因 `SecurityException` 终止就不会自己重连，必须由 UI 在授权状态变化时触发 `refresh()` 重新订阅。

### SPEC-LIB-02 曲库自动刷新

```gherkin
GIVEN 曲库页正在前台展示
WHEN 用户通过电脑向设备新增一个 mp3 文件
THEN 5 秒内列表出现该曲目，无需任何手动操作
```

**实现约束**：使用 `ContentObserver` 监听 `MediaStore.Audio.Media.EXTERNAL_CONTENT_URI`，通过 `callbackFlow` 转成 Flow，`awaitClose` 中反注册，避免泄漏。

### SPEC-LIB-03 头部汇总

```gherkin
GIVEN 曲库有 12 首、总时长 2,580,000ms
WHEN 渲染头部
THEN 展示 "12 首 · 43 分钟"
```

### SPEC-LIB-04 排序

```gherkin
GIVEN 曲库同时包含中文与英文标题
WHEN 选择「按标题」
THEN 使用大小写不敏感比较，中英文混排不出现大小写导致的错序
WHEN 选择「按歌手」
THEN 同一歌手的曲目按标题二次排序
WHEN 选择「最近添加」
THEN 按 DATE_ADDED 倒序
```

### SPEC-LIB-05 列表项

```gherkin
GIVEN 一首歌 "晴天 / 周杰伦 / 叶惠美 / 4:29"
WHEN 渲染列表项
THEN 主标题为歌名，副标题为 "周杰伦 · 叶惠美"，右侧显示 "4:29"
AND 右侧心形图标可切换收藏状态（见 SPEC-COLLECT-01）
```

## 边界与降级

| 情况 | 行为 |
| --- | --- |
| 未授权 | 展示授权引导态，**不**展示"曲库为空"（两者必须可区分，见 SPEC-PERM-01） |
| 曲库为空但已授权 | 展示空态，文案指向"把文件放进手机" |
| 单曲元数据缺失 | 标题回落"未知曲目"，歌手回落"未知艺术家" |
| 列表 > 2000 首 | 仍可用；后续引入 Paging（非本期） |

## 验收

- 单测：`LibraryViewModelTest`（排序、空态、权限态）
- 仪器测试：`LibraryScreenTest`（列表项文案与收藏点击）
- 手工：增删文件后列表自动变化
