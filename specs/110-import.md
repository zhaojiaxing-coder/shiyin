# 音频导入（Import / 上传到本机媒体库）

## 目的

让登录用户把设备上的音频「上传」进拾音的曲库。本工程没有服务端，因此这里的「上传」=
**写入系统媒体库**（MediaStore），而不是网络传输；这样曲库仍然只有一个真源（ADR-0002），
ContentObserver 会立刻感知并刷新列表。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-IMPORT-01 | 通过 SAF 选择音频（`audio/*`），复制进 `Music/Shiyin` 并写入 MediaStore，完成后曲库自动出现该曲 | P1 |
| SPEC-IMPORT-02 | 导入前校验类型与大小：非音频、空文件、超过 100MB 直接拒绝；同名文件追加序号不覆盖；失败给出可读原因 | P1 |
| SPEC-IMPORT-03 | 准入控制：未登录不允许导入；Android 9 及以下缺写入权限时提示授权 | P2 |

## 场景

### SPEC-IMPORT-01 导入

```gherkin
GIVEN 已登录，设备上有一个 5MB 的 mp3
WHEN 我的 → 导入音频 → 选择该文件
THEN 提示「已导入：<文件名>」
AND 返回曲库可见该曲，可直接播放
```

### SPEC-IMPORT-02 校验与错误

```gherkin
GIVEN 用户选择了一个 txt 文件
WHEN 导入
THEN 提示「只支持音频文件」，媒体库不新增条目

GIVEN 文件大小为 0
THEN 提示「文件为空或无法读取大小」

GIVEN 文件 150MB
THEN 提示「文件超过 100MB」，不复制
```

### SPEC-IMPORT-03 权限与准入

```gherkin
GIVEN 未登录
WHEN 点击「导入音频」并选择文件
THEN 提示「请先登录后再导入音频」，不写入媒体库

GIVEN Android 9 设备且拒绝写入权限
THEN 提示「没有写入媒体库的权限」，不产生残留文件
```

## 边界与降级

| 情况 | 行为 |
| --- | --- |
| Android 10+ | 插入 `IS_PENDING=1` 的媒体条目，写完再置 0，避免扫到半截文件 |
| 写入中途异常 | 删除刚创建的媒体条目，不留空记录 |
| Android 9 及以下 | 写入公共 `Music/Shiyin` 目录后 `MediaScannerConnection.scanFile` 通知系统；需要 `WRITE_EXTERNAL_STORAGE`（清单 `maxSdkVersion=28`） |
| 同名文件 | 追加 ` (2)`、` (3)`… 不覆盖既有文件 |
| 用户取消选择 | 无操作、无提示 |

## 验收

- 单测：无（依赖真实 MediaStore，见下）
- 手工：Android 14 导入 mp3 → 曲库出现；选 txt → 被拒；未登录 → 被拦；Android 9 导入 → 授权后成功
- 已知限制：导入只做「复制」，不做转码/去重（同一文件重复导入会产生多个条目）
