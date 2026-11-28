# 权限（Permissions）

## 目的

用最小权限面完成曲库读取，并在被拒绝时给出**可恢复**的路径，而不是死循环弹窗。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-PERM-01 | Android 13+ 使用 `READ_MEDIA_AUDIO`，12 及以下使用 `READ_EXTERNAL_STORAGE` | P0 |
| SPEC-PERM-02 | 播放通知需要 `POST_NOTIFICATIONS`（13+），未授权时播放仍可用 | P1 |
| SPEC-PERM-03 | 永久拒绝后引导至系统设置，而不是反复弹窗 | P0 |

## 权限清单

| 权限 | 用途 | 拒绝后的影响 |
| --- | --- | --- |
| `READ_MEDIA_AUDIO` (33+) / `READ_EXTERNAL_STORAGE` (≤32) | 读取本机音频建立曲库 | 曲库不可用，搜索不可用；设置/歌单仍可进入 |
| `POST_NOTIFICATIONS` (33+) | 播放控制通知 | 通知不显示，锁屏/蓝牙控制仍可用 |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | 后台播放 | 系统在 Android 14 上会直接拒绝启动前台服务 |
| `WAKE_LOCK` | 息屏继续播放 | 可能被系统挂起 |

## 场景

### SPEC-PERM-01 首次进入

```gherkin
GIVEN 用户首次安装，Android 14
WHEN 进入 App
THEN 弹出系统权限对话框，请求 READ_MEDIA_AUDIO 与 POST_NOTIFICATIONS
WHEN 用户允许媒体权限
THEN 曲库在 2 秒内出现内容

WHEN 用户拒绝媒体权限
THEN 曲库页展示"没有读取媒体的权限"引导态，并说明用途
AND 底部导航仍可切换到「我的」
```

### SPEC-PERM-02 通知权限被拒

```gherkin
GIVEN 已授予媒体权限但拒绝通知权限
WHEN 播放歌曲
THEN 音频正常播放
AND 通知栏无播放卡片（不崩溃、不反复请求）
```

### SPEC-PERM-03 永久拒绝

```gherkin
GIVEN 用户勾选「不再询问」并拒绝
WHEN 点击"去授权"
THEN 跳转到本应用的系统设置页
WHEN 用户在设置中开启权限并返回
THEN 曲库自动刷新，无需重启
```

## 实现约束

- 权限判断集中在 `MediaPermissions`，禁止在 UI 里散落 `checkSelfPermission` 字符串。
- 只在「首次进入」自动申请一次；后续一律由用户主动点击触发。
- 拒绝态必须与「空曲库」在文案与图标上可区分（见 SPEC-LIB-02 的边界表）。

## 验收

- 手工矩阵：API 26 / 33 / 34 各跑一次「允许 / 首次拒绝 / 永久拒绝」
- 抓取 `adb shell dumpsys package com.shiyin.player | grep permission` 核对授权状态
