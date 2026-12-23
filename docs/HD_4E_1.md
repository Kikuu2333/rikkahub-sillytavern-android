# HD-4E.1 · 脚本兼容及优化 Release 交接

## 候选与构建边界

- 基线 `a0ddccf5eb2965a560fac6e675bb1ec59572dd0e`。正式分支仍为 `1b214b1e2c05ecb26d0f7808e1125d62dc495af2`。
- 业务候选 `review/hd-4e-1` 固定源码和测试 SHA 为 `bd84052fd9996b09cd9476eafadc4ceab56fd453`。其后只提交本交接文档，交接 HEAD 见最终报告。
- 构建分支 `test/hd-4e-1-release`，构建 SHA 为 `c3bc79bc089f021e2269acea3500827f85f189a3`。仅在构建分支加入工作流、签名指纹、核验脚本和 Gradle 测试开关。GitHub 连接器没有手动 dispatch 操作，本次以限定仓库、分支、工作流路径及前一提交的单次 push 触发。没有启用日常自动签名。
- 当前工作区启动失败，改用 GitHub 连接器读写独立分支，Actions 执行测试和编译。未创建 PR，未合并正式分支。

## 脚本兼容

HD-4E 的卡脚本 iframe 可用 `eventOn(getButtonEvent(name), listener)`，没有直接提供已弃用的 `eventOnButton`。用旧源码加载新夹具，调用时报 `a.eventOnButton is not a function`。按 JS-Slash-Runner `49d19ce4d63118a8dc77de104063bc6ccd83ae05` 的旧接口契约，在 runtime.js 卡脚本预定义阶段，安装私有事件表后绑定当前脚本的 getButtonEvent 和 eventOn。裸全局、TavernHelper 顶层及其 _bind 别名一致，返回 undefined，不创建可见按钮。销毁沿用原有 dispose，点击仍走 HD-4E 代次和可见性守卫。

真机可将 [HD-4E 合成卡](../tools/st-runtime/hd4e/button-card.json) 副本里的 `eventOn(getButtonEvent('计数 +1'),` 改为 `eventOnButton('计数 +1',`，保留 replaceScriptButtons。聊天抽屉菜单 → 脚本按钮 → 计数 +1，F11 聊天 counter 应只加 1。重载、切换后复测，另保留原卡作现代 API 对照。

### MVU 所有者

- `initializeChat` 按 mvu_bundle_full、MVU-offline、MagVarUpdate 识别候选。先挂载并启动 2500 ms 发布等待，再分批挂载普通脚本，最后发 scripts_loaded。该日志不能用作等待起点，也不能证明已认领。
- `__rikkaInstallFrameApi` 将 Mvu 属性和 initializeGlobal 等别名接入 claimMvu。只接受当前代次、仍连接、允许发布的 frame，首个被接纳的对象或函数占有该次绑定。没有逐项验证第三方 API 的功能。直接写父窗口的来源无法可靠归属。
- 未发布、超时或发布失败时保留原有回退和有限恢复。失效实例、已拆除 frame 和旧代次不能通过受管接口重新认领。内置 bundle 有自己的 30000 ms 等待。生成前 300 ms 等待是另一条路径，未改动。

| 场景 | 受控时序结果 |
|---|---|
| A 仅加载完成，无 API | 卡 frame 被拆除，内置接管 |
| B 窗口内发布有效合成对象 | 来源 script，只有卡 frame，未见错误回退 |
| C 超时后迟到发布 | 迟到写入被拒，来源 bundle |
| D 两个载入阶段先后出现 | 合成事件只有当前所有者处理一次，未出现重复更新 |

对用户日志，缺少卡内实际发布方式、发布时间、frame 失效和提交记录，不能区分未发布、超时或发布后失效。未将两次加载成功提示解释为双活，未改动 MVU 生命周期。任意第三方独立监听、绕过宿主的父窗口写入及真实两个版本的组合仍需真机验证。

## 测试

[专项 Actions](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/51301611957) 使用与业务候选相同的运行时和测试。首次提取共用 bootstrap 时作用域引用错误导致 5 项失败，修正为宿主 window，未删除断言。

- `node --test tools/st-runtime/{chat-lifecycle,generation-hooks,message-data}.test.mjs` 108/108，零跳过。覆盖生成的 iframe 预定义、旧 API、同名隔离、现代 API、重载清理、旧代次拒绝、认领/失效/回退和 F05 钩子、消息页守卫。
- 使用 kotlinc 独立编译生产 RuntimeBinding.kt 与 RuntimeBindingTest.kt，JUnit 4.13.2 通过 3/3。
- 另在临时 V8 环境对照 HD-4E 和候选，沿用生成的 iframe、受控时钟和模拟 DOM，将合成更新接入生产 message-data.js 的 createMessageApi.updateVariablesWith，以记录桥代替设备存储。未发布、按时和迟到三组都仅收到一个 commitMessageRows 请求，选中 Swipe a、revision 4、HP 90 → 89，来源依次为 bundle、card、bundle。未验证真实 Room 落盘次数。
- 本轮未改 F10 楼层宏、变量执行、正则、生成等待或 Android 按钮入口。沿用 [HD-4E](HD_4E.md) 的 Chromium/Kotlin 回环、F07–F11 及 Node 全组已知失败记录，未重跑全矩阵。

## 优化 Release 实物

[下载 APK 归档](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/51301969406/artifacts/17650912843) · [构建日志](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/51301969406) · [核验报告和 mapping 归档](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/51301969406/artifacts/17651775318)。需登录 GitHub，预计 2027-03-23 UTC 到期。下载第一个 ZIP 后解压，安装文件为 app-release.apk。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| app-release.apk | 119104790 | `dafdd114012e1c350e7c7f44e9bb88904a66aa243ae8c0288f1c31ee7d80a460` |
| APK 的 ZIP | 119104934 | `9b529fcb9036ae90482cdc51b7ab5ed452420aa65defc256f5d2a76bb93b60fd` |

APK 摘要来自签名后实物，ZIP 摘要已对照上传日志和 Actions Artifact API。工作区不可用，未再下载到本地复算。设备安装前按文件类型分别校验。

[独立工作流](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/c3bc79bc089f021e2269acea3500827f85f189a3/.github/workflows/hd-4e-1.yml) 使用当前 3.4.0 的 JDK 21、Python 3.12、仓库 NDK/CMake、Node 22 及 pnpm 11 锁文件。先独立构建 Web UI，再执行 `:app:assembleRelease -Phd4e1Release=true -x :web:buildWebUi -Prikkahub.enableFirebase=false`。Gradle 成功，用时 18 分 51 秒。仅用固定测试 Secret 在 Gradle 结束后签名。未修改正式签名因子校验、libhdguard 或插件安全机制。

- 来源检查通过，业务与构建的 app/src/main 树均为 `a03fa2c768d0635c9f0806e4a2ec0587cd7b0fbf`，各模块生产代码和 schema 一致。About 资源含来源和构建 SHA。构建前 git diff --check 通过。
- aapt 和 manifest 核验通过，华灯 MVU，debuggable=false，arm64-v8a，minSdk 26，targetSdk 37。apksigner 单一签名，v2、v3 通过。7 个 authority 与 HD-P2G 完全一致，全带测试包名前缀。没有 sharedUserId 或默认存储模式变化。
- R8 minifyReleaseWithR8 实际运行，mapping.txt 274631036 字节。baseline.prof 19734 字节、baseline.profm 914 字节，格式检查通过。不能据此推断设备上的 ART 编译状态或流畅度。
- Room v34，identityHash `22de108f89f9fcd4880cc27f032991cf`。迁移目录、数据库定义和 schema 与 HD-P2G 无差异。两包的 DB、变量路径、settings、插件设置、LoginVault 和 AndroidKeyStore 标记通过。libhdguard 导出、Chaquopy 瘦身及 APK CRC 检查通过。
- Web UI 373 项、st-runtime 430 项、webui 4 项与工作树逐字节一致，APK 中的 runtime.js 包含 eventOnButton、私有监听绑定和代次派发。DEX 核查覆盖聊天和世界书、消息读写及事件、F05 实际调用边、注入、变量桥、正则及历史转换类、会话/消息/原生正则序列化器、Swipe 与 MVU 字段、F11 搜索高亮及脚本按钮派发标记。静态检查不能替代真机运行。

## 安装与数据保全

三个测试包均为 `me.rerere.rikkahub.huadeng.debug`。正式版包名无 .debug 后缀，保留正式版。

| 产物 | 版本 | 证书 |
|---|---|---|
| [HD-P2G Release](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50472136874/artifacts/17303534844) | 3.3.2 (254) | 固定个人测试证书 |
| [HD-4E Debug](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/51227008175) | 3.4.0 (256) | Android Debug，`6f6457e8af33f87aa3ac67d5c171fb28349aa1c79802ce983ae47479455f8e69` |
| HD-4E.1 优化 Release | 3.4.0 (256) | 固定个人测试证书 |

固定个人测试证书 SHA-256 为 `6247e10e1094084090c4b7f8cd5285cfc3815d602cae9b18266fc6543d113774`。HD-P2G 实物 SHA-256 为 `513e205e9c6ba4f4ceb49efb613d70ff4979a1c48b12ee33e118f6226b489d06`，本次重新下载原归档并核验。HD-4E Debug 信息复核自原构建产物日志。

1. 先确认设备上实际安装的测试包。需要时用 `adb shell pm path me.rerere.rikkahub.huadeng.debug` 找到 base.apk，按设备返回路径用 adb pull 复制 APK，再用 `apksigner verify --print-certs` 对比证书。仅复制 APK 不包含聊天数据。
2. 固定签名 HD-P2G 254 → 本次 256 满足同包、同签、版本递增的静态条件。先做应用内备份并复制到应用外，核实备份可读，再尝试正常更新。提示降级、卸载或清数据即停。旧的降级提示缺少当时安装版本和系统错误码，不能据此认定具体原因。
3. 当前若是 HD-4E Debug 256，同版本号仍有证书冲突，不能直接覆盖，也不能靠提高版本号解决。同包名无法在同一 Android 用户内并装两者。优先保留现有安装，用另一台设备验收。保留原始备份、单独导出的卡、预设、世界书和附件，并将关键变量用 F11 复制留档。先在隔离设备验证恢复后的设置、分支聊天、Swipe、全局/聊天/脚本变量、附件、插件及登录状态。不能承诺备份包含每个私有文件或 AndroidKeyStore 密钥。无法验证恢复时保留旧安装。是否迁移由用户决定。
4. Room 结构相同不保证全部数据可逆。与 HD-P2G 比较，PreferencesStore、DataSourceModule、TavernVariableStore 有差异，构建分别固定两端 blob。变量存储可读旧结构和 v1，当前写入 v2。不要用降级 APK 作为回滚方案。固定测试签名不保证正式版 v2 加密插件可用。

## 真机顺序

先对比冷启动、聊天滚动、抽屉和页面切换的全局流畅度。若恢复正常，停止 PERF-01 调查。若仍严重卡顿，记录机型、Android/WebView、测试包与数据量，再依据帧时间和主线程耗时决定是否专项调查。之后按 HD-4E 验收单继续，尤其记录同代次的卡内发布、mvu_ready 来源、单次更新前后的 revision。

PERF-02 继续观察成对诊断日志、浮窗数量增长、缓存恢复 ownerMatch=false。另登记第三方脚本 Unexpected token '*'、高风险正则跳过及切换期间迟到调用。未归因为全局性能问题，未关闭正则保护，未调整缓存和调度。
