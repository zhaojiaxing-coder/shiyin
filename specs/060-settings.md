# 设置（Settings）

## 目的

把「外观」和「联网」两个会长期影响体验的开关交给用户，并让选择在冷启动后仍然生效。

## 需求

| ID | 需求 | 优先级 |
| --- | --- | --- |
| SPEC-SETTINGS-01 | 主题三态：跟随系统 / 浅色 / 深色 | P1 |
| SPEC-SETTINGS-02 | 动态取色开关（Android 12+ 生效，低版本自动忽略） | P2 |
| SPEC-SETTINGS-03 | 在线补全开关，关闭后不发任何网络请求 | P0 |

## 场景

### SPEC-SETTINGS-01 主题

```gherkin
GIVEN 主题为「跟随系统」
WHEN 系统切换到深色模式
THEN App 立即变深色，无需重启

GIVEN 主题为「深色」
WHEN 系统为浅色
THEN App 仍为深色

GIVEN 用户选择「浅色」后杀掉进程重进
THEN 仍为浅色
```

### SPEC-SETTINGS-02 动态取色

```gherkin
GIVEN 设备为 Android 12+ 且开关打开
WHEN 更换壁纸
THEN 主色随系统取色变化

GIVEN 设备为 Android 8.0（API 26）
WHEN 开关打开
THEN 使用品牌色，不崩溃
```

### SPEC-SETTINGS-03 离线开关

```gherkin
GIVEN 用户关闭「联网获取封面与歌词」
WHEN 播放任意歌曲
THEN 不产生任何网络请求
AND 歌词区展示"暂无歌词"，封面展示占位
```

## 边界

| 情况 | 行为 |
| --- | --- |
| DataStore 读盘 IO 异常 | 回落到默认值，不崩溃 |
| 写入失败 | 保持旧值，UI 不进入错误的"已开启"状态 |
| 多进程 | 本期单进程；如引入播放独立进程需改用 DataStore 多进程方案 |

## 验收

- 单测：`SettingsDataStoreTest`（Robolectric，读写往返）
- 手工：三种主题切换 + 杀进程重启 + 关闭联网后抓包
