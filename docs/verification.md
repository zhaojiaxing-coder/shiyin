# 验证清单

> **执行范围声明**：本轮复审已实测静态检查与规格追踪；**编译/测试未能执行**——本机 Gradle wrapper 下载 `gradle-8.11.1-bin.zip` 被网络拒绝（`Connection refused`），系统 Gradle 9.7.1 又因离线缺少 `kotlin-dsl` 插件不可用。构建与运行项仍列在 §2，需在有网络的环境执行。

## 1. 已实测（可直接复核）

| # | 检查 | 命令 | 实测结果 |
| --- | --- | --- | --- |
| 1 | 工具链就绪 | `java -version`；`ls ~/Library/Android/sdk/platforms` | JDK 17.0.20.1；platform `android-35`，build-tools `34.0.0/35.0.0` |
| 2 | 依赖制品可取（15 个 POM） | `curl -o /dev/null -w "%{http_code}" <pom-url>` | 全部 `200`（含 AGP 8.7.3、Kotlin 2.0.21、KSP 2.0.21-1.0.28、Compose BOM 2024.12.01、Media3 1.5.1、Room 2.6.1、Hilt 2.52、Retrofit 2.11.0、Turbine 1.2.0、Robolectric 4.14.1） |
| 3 | Maven 仓库连通 | `curl https://dl.google.com/...`；`curl https://repo1.maven.org/...` | `200`，耗时 0.25s / 0.75s |
| 4 | 规格↔测试双向追踪 | `python3 tools/spec_check.py` | 定义 64 条、被引用 54 条、**未定义引用 0 条**；退出码 0 |
| 5 | feature 无横向依赖 | `grep -rn 'project(":feature' feature/*/build.gradle.kts` | 无命中 |
| 6 | feature 不直连 database/network | `grep -rn 'core:database\|core:network\|retrofit2' feature/*/build.gradle.kts` | 无命中 |
| 7 | 代码规模 | `find . -name "*.kt" \| xargs wc -l` | 143 个 Kotlin 文件（不含 build-logic），全仓 14326 行 |
| 8 | 模块数 | `grep -c '^include' settings.gradle.kts` | 17 个 Gradle 子项目 + `build-logic`（含独立的 `:server`） |
| 9 | 用例数 | `grep -rE --include='*Test.kt' '@Test[[:space:]]*$' . \| wc -l` | 141 个：136 个 JVM/Robolectric/Spring + 5 个仪器/UI |
| 10 | 补丁格式 | `git diff --check` | 无空白错误；退出码 0 |
| 11 | Gradle 构建 | `./gradlew --version` | **失败**：下载 `gradle-8.11.1-bin.zip` 被网络拒绝（`Connection refused`）；系统 Gradle 9.7.1 离线缺少 `kotlin-dsl` 插件 |

> 规格追踪覆盖：54/64 有自动化守护；其余 10 条中，7 条为系统级行为（后台播放、控制手势、队列跳转、冷启动恢复、WorkManager 周期任务、导入成功路径、导入权限），
> 3 条为配置/容量设计项（`SPEC-DATA-01/02/07`，由 `tools/check_schema.py` 做结构自检但不算测试守护）。`SPEC-DATA-03~06/08~11` 已有接口级回归测试。

| 12 | 数据层 DDL 结构 | `python3 tools/check_schema.py` | 17 张表 / 16 个索引 / 35 条语句；外键目标、索引列、括号与分号、BEGIN/COMMIT 全通过，退出码 0 |

> 数据层骨架自检（本轮实测）：`tools/spec_check.py` 输出 64 定义 / 54 引用 / 0 未定义；`tools/check_schema.py` 输出 17 表 / 16 索引。
> 本机 Docker daemon 未启动（`docker info` 报 socket 不存在），本机也无 psql / 数据库解析器，
> 故 DDL 的**实际执行**与 profile 启动未能验证；按 §2.4 在有 Docker 的环境复核。

## 2. 待执行（本机第一次跑，按此顺序）

```bash
cd /Users/zhao/shiyin

# 2.1 语法与资源：先确保能编译
./gradlew :app:assembleDebug --stacktrace
#    期望：BUILD SUCCESSFUL，产物 app/build/outputs/apk/debug/app-debug.apk

# 2.2 本地单元测试（JVM + Robolectric；与 2.3 的服务端测试合计 136 例）
./gradlew testDebugUnitTest
#    期望：全绿；本轮新增 SessionStore device_id/游标重置回归用例，前轮还有中文密码与切换清会话用例

# 2.2b UI / 仪器测试（需模拟器或真机，共 5 例）
./gradlew :feature:library:connectedDebugAndroidTest :app:connectedDebugAndroidTest
#    期望：LibraryScreenTest 3 例（Compose）+ LicensesActivityTest 2 例（Espresso）通过

# 2.3 服务端（可选，独立进程；先跑测试再启动）
./gradlew :server:test
#    期望：全绿；DataLayerIntegrationTest 覆盖账号验证/重置、op_id 幂等、
#          add-wins 删除、播放计数累加、跨用户隔离、元数据/歌词/封面读写
SHIYIN_JWT_SECRET="至少32字节随机串" ./gradlew :server:bootRun
curl -s localhost:8080/health          # 期望 {"status":"ok","users":0,"tracks":0}
# 冒烟：注册 → 登录 → me → 上传 → 列表
curl -s -X POST localhost:8080/api/auth/register -H 'Content-Type: application/json' \
  -d '{"username":"alice","password":"abcd1234"}'
#  期望 201 且返回 token

# 2.4 数据层骨架：本地 PostgreSQL（需 Docker daemon）
docker compose up -d
docker compose exec -T postgres pg_isready -U shiyin -d shiyin   # 期望 accepting connections
#  首次启动会自动执行 server/src/main/resources/db/schema-postgresql.sql（17 表 / 16 索引）
SHIYIN_JWT_SECRET="至少32字节随机串" ./gradlew :server:bootRun --args='--spring.profiles.active=postgres'
curl -s localhost:8080/health          # 期望 {"status":"ok","users":0,"tracks":0}
#  期望：ddl-auto=validate 通过（DDL 已建表）；MailHog 收件箱 http://localhost:8025
#  接口冒烟（token 取自注册/登录响应）：
TOKEN=...
curl -s -X POST localhost:8080/api/devices/register -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"deviceId":"smoke-device","platform":"ANDROID"}'
curl -s -X POST localhost:8080/api/sync/push -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"deviceId":"smoke-device","changes":[{"opId":"smoke-1","logicalTs":1,"entity":"FAVORITE","entityKey":"song-A","op":"UPSERT","payload":{"songKey":"song-A"}}]}'
#  期望：results[0].duplicate=false；再次提交同一 body 时 duplicate=true
curl -s "localhost:8080/api/sync/pull?deviceId=smoke-device&since=0&limit=50" -H "Authorization: Bearer $TOKEN"

# 2.5 静态检查
./gradlew lintDebug
#    期望：无 Error；Warning 需逐条确认（重点看 NewApi、MissingPermission）

# 2.6 规格追踪（CI 口径，未覆盖即失败）
python3 tools/spec_check.py --strict
#    期望：当前会因 10 条未覆盖而退出 1 —— 这是有意的诚实阈值，
#    待 §3 的手工项与 3 条配置/容量设计项有守护后再收紧

# 2.7 发布包（需先在根目录创建 keystore.properties）
./gradlew :app:bundleRelease
#    期望：app/build/outputs/bundle/release/app-release.aab；R8 生效
```

**首次构建注意**
- 首次会下载 Gradle 8.11.1 与全部依赖（约数百 MB），耗时取决于网络；
- `local.properties` 已写入本机 SDK 路径且被 `.gitignore` 排除，换机需重建；
- 若 JDK 不是 17，`jvmToolchain(17)` 会尝试自动发现或下载工具链。

## 3. 手工验收矩阵（UI / 系统级）

> 标 ▲ 的 7 条是**尚无自动化守护**、必须人工确认的；另有 3 条配置/容量设计项（`SPEC-DATA-01/02/07`）
> 通过 `tools/check_schema.py` 做结构自检但不计入测试守护；其余行虽已有单测，UI 表现仍需肉眼走查。

| SPEC | 步骤 | 期望 |
| --- | --- | --- |
| SPEC-LIB-01 | 手机放入 3 个 mp3（其中 1 个 5 秒） | 曲库只显示 2 首 |
| SPEC-LIB-02 | 前台停留时用 adb push 新增 mp3 | 5 秒内自动出现，无需刷新 |
| SPEC-LIB-04 | 依次切换三种排序 | 顺序正确；中英文混排无大小写错序 |
| SPEC-LIB-05 | 观察任意列表项 | "歌名 / 歌手 · 专辑 / 时长"，心形可切换 |
| ▲ SPEC-PLAYER-03 | 播放中按 Home；再插拔耳机；再看锁屏 | 后台继续；拔耳机暂停；锁屏可控 |
| ▲ SPEC-PLAYER-04 | 拖拽进度到 2:00 松手；在 10s 处点上一首 | 从 2:00 续播；回到上一首（非本曲开头） |
| SPEC-PLAYER-06 | 在三个主页面间切换 | 迷你条常驻且显示当前曲目；无播放时不占位 |
| ▲ SPEC-PLAYER-08 | 播放中点右上角队列，跳到第 3 首 | 当前项高亮；跳转后立即从该首开始，弹层关闭 |
| ▲ SPEC-PLAYER-09 | 播放一首后杀进程再冷启动 | 播放页显示该曲、进度 0、暂停态且不出声 |
| SPEC-COLLECT-04 | 连播三首后进入「我的」 | 「最近播放」按时间倒序，重复播放不重复占行 |
| SPEC-COLLECT-05 | 曲库点「⋮」→ 加入歌单；再试「新建并加入」 | 弹层列出歌单与歌曲数；新建后歌曲立即在歌单内 |
| SPEC-COLLECT-06 | 点歌单的编辑图标，改名并清空再试 | 改名生效并去空白；空名无法保存 |
| SPEC-COLLECT-07 | 收藏 >5 首后点「查看全部」；最近播放同理 | 顺序与来源一致；删除的歌曲不出现空行 |
| SPEC-ENRICH-03 | 播放冷门歌（iTunes 无结果） | 显示占位封面，不崩溃、不重试轰炸 |
| SPEC-SETTINGS-01 | 三态切换 + 杀进程重进 | 立即生效且持久化 |
| SPEC-SETTINGS-02 | API 26 设备打开动态取色 | 使用品牌色，不崩溃 |
| SPEC-SETTINGS-03 | 关闭联网开关后播放 | 抓包零请求；封面占位、歌词"暂无" |
| SPEC-SEARCH-04 | 搜索两次后杀掉进程再进入搜索页 | 「最近搜索」顺序保留，重复关键词置顶不重复 |
| SPEC-PLAYER-04 | 队列中放一个已删除文件的曲目并播放 | 播放页出现一次「无法播放该文件」，随后自动跳到下一首 |
| SPEC-COLLECT-04 | 不点播放，连续冷启动 3 次 | 「最近播放」顺序与播放次数均不变 |
| SPEC-BACKUP-01 | 我的 → 导出备份 → 选保存位置 | 生成 JSON；提示「收藏 X · 歌单 Y · 歌曲 Z」与实际一致 |
| SPEC-BACKUP-03 | 导出后新建同名歌单，再导入 | 出现「（导入）」副本，原歌单内容不变；重复歌曲不重复入表 |
| SPEC-ACCOUNT-01 | 注册页输入「ab」、无数字密码、两次不一致 | 三处行内提示各自出现，不发起注册 |
| ▲ SPEC-SERVER-04 | 我的 → 账号 → 切换到「服务器」并注册；再切回本机 | 每次切换后都回到「登录 / 注册」，两个来源的会话都被清除；重新登录后分别显示各自用户名，数据不丢 |
| SPEC-ACCOUNT-04 | 登录后杀进程重进「我的」；再点退出 | 仍显示用户名；退出后回到「登录 / 注册」，收藏歌单仍在 |
| ▲ SPEC-IMPORT-01 | 登录后导入一个 mp3 | 提示「已导入：<文件名>」，返回曲库可见并可播放 |
| ▲ SPEC-IMPORT-02 | 选 txt 与 150MB 文件 | 分别提示「只支持音频文件」「超过 100MB」，媒体库无新增 |
| ▲ SPEC-IMPORT-03 | 未登录点「导入音频」并选文件 | 提示「请先登录后再导入音频」，不写入媒体库 |
| SPEC-ABOUT-01 | 打开「我的 → 关于拾音」 | 统计卡三个数字与曲库/收藏/歌单一致；卡片由 XML 渲染 |
| SPEC-ABOUT-02 | 点「开源许可」 | 标题、ComposeView 头部、RecyclerView 同时可见；返回正常 |
| ▲ SPEC-ENRICH-05 | 启动后 `adb shell dumpsys jobscheduler \| grep shiyin` | 存在 `lyric-cache-cleanup` 周期任务，约束为「电量不低」 |
| SPEC-PERM-01 | Android 14 首次进入，允许媒体 | 曲库 2 秒内出内容 |
| SPEC-PERM-02 | 拒绝通知权限后播放 | 音频正常，无通知，不反复弹窗 |
| SPEC-PERM-03 | 勾选"不再询问"后点"去授权" | 跳系统设置；返回后曲库自动刷新 |

## 4. 风险登记

| 风险 | 概率 | 影响 | 处置 |
| --- | --- | --- | --- |
| 首次编译出现 Compose/AGP 版本不匹配 | 中 | 需调版本号 | 版本组合均取自已验证制品；优先看 `build-logic` 报错行 |
| Hilt + KSP 在 13 模块下的处理时间偏长 | 中 | 增量构建变慢 | 仅 feature/app 应用 Hilt，JVM 模块不引入 |
| 媒体库在不同厂商 ROM 上行为差异 | 中 | 曲库缺失/重复 | 以 MediaStore 为准，不做二次去重；收集机型反馈 |
| 无真机验证导致 UI 细节问题 | 高 | 观感/交互瑕疵 | §3 矩阵逐条走查；优先修权限与播放路径 |
| UI 自动化只覆盖曲库页 | 高 | 播放页/我的页文案回归 | 规格已写 Gherkin，可按 `LibraryScreenTest` 的写法逐页补 |
| 签名配置缺失时 release 不可安装 | 低 | 无法分发 | 构建脚本已做存在性判断，缺失时产出 unsigned 包 |

## 5. 复核结论

- 静态层面：模块边界、规格追踪、依赖可达性、工具链四项均通过实测。
- 动态层面：**未验证**。任何"已跑通/全绿"的说法在本次交付中都不成立，首次构建结果以 §2 的实际输出为准。
