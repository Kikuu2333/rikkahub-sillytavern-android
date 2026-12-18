# HD-P1A 独立 Release 性能对照

仅限 Kikuu2333/rikkahub-sillytavern-android 的手动测试。HD-G2 和 HD-G3D 已收尾。保留既有功能结论及整页、第三方卡、取消等例外。本阶段没有 F05–F10 或 HD-3A 改动。

| 组 | 业务基线 | 分支与已注册 workflow | 包名（共同前缀 me.rerere.rikkahub.huadeng） |
|---|---|---|---|
| MVU | 243d5c708ec894932943b8d8c82ad94c25d46560 | test/mvu-release · mvu-debug.yml | .debug · 华灯 MVU |
| Baseline | dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158 | test/mvu-baseline-release · mvu-baseline.yml | .baseline · 华灯 Baseline Release |

## 构建与证据

- 用 workflow_dispatch 选表内对应分支和 HD-P1A。核对事件 SHA、祖先、允许变化的文件和 app/src/main 树。生产路径、hdguard.c 和插件算法保持原样。仅专用分支、手动事件、专用参数、唯一目标 :app:assembleRelease 同时成立且无官方口令时允许独立测试。官方构建仍校验原签名派生因子。独立证书可能无法使用官方加密插件。
- 延续 Debug 的 Temurin 21、Python 3.12、Node 22、pnpm 11 冻结安装、Android 37.0 / 36.1 和 Build Tools 36.0.0、项目 NDK/CMake、Gradle 依赖缓存和单 worker。先构建独立 Web UI，跳过重复 Web 任务。Firebase 开关关闭。Release 使用原优化和保留规则，不新增 keep。禁用任务输出缓存以取得本次 R8 证据。两个组均为 3.3.2 (254)，SDK 26–37，arm64-v8a。
- 测试 Release 的资源覆盖仅改名称和设置 → 关于 → 版本文案。业务 SHA、实际构建 SHA 和 UTC 开始时间也见 source.log。先构建无签名 APK，再由单独签名步骤解码和检查 MVU_DEBUG_KEYSTORE_BASE64，退出即清理。唯一证书 SHA-256 为 6247e10e1094084090c4b7f8cd5285cfc3815d602cae9b18266fc6543d113774。只上传验证成功的 APK。日志含签名方案、包信息、资源比对、裁剪、R8 mapping 与优化后 DEX 检查。
- 上游 baselineprofile 模块要求连接设备。CI 复用仓库 profile 文本和依赖输入，不运行设备采集。区分文本输入、构建日志中 profile 任务、APK 内 assets/dexopt/baseline.prof 和 .profm、安装后的 ART 编译状态。打包成功不能证明已应用或具体规则覆盖率。DEX 检查也不能代替 WebView 调用、Room 实际写入或 JNI 加载。

## HD-P1A 覆盖安装修订

本版取代先前并装方案。个人版后续沿用 .debug 和同一项目证书，正式升级时版本代码保持单调，本次与 Debug 同为 254。旧 .mvu 和 .baseline.release 是不同沙箱，不能用本次 APK 继承其中数据。原 Debug 分支、产物均保留。默认下载原 Debug 校验已记录的 SHA-256 和签名，再比较最终清单、Provider 及 DEX 数据标识。归档过期后可显式取消 compare_debug，此时没有旧 APK 验证证据。

同一 Android 用户下正常更新保留 UID、应用私有目录、外部专属目录和 Keystore 命名空间。两组分别与原 Debug 的生产目录及 schemas 一致。rikka_hub 为 Room v34，identityHash 为 22de108f89f9fcd4880cc27f032991cf，无版本迁移。settings、plugin_settings、st_runtime/vars.json 和浏览器 browser_login_vault 的 AES-GCM 别名 rikkahub_browser_login 没有按构建类型改名。未发现按 DEBUG 分流存储的实现。不可调试会限制 run-as。静态检查不能证明已有密文一定可读或 WebView 会话不会失效。

先保存原 Debug APK 和可用备份。按下面流程记录两组 Debug，等待保存并退出，再分别在原用户安装对应 Release，确认系统显示更新。若提示卸载或删除数据，取消并保留错误。关于页核对新 SHA，先核对原角色、设置、历史聊天、附件、已保存登录及变量，再测试。必要时同包同证同版本覆盖回对应 Debug，不能撤销期间的数据写入。不要套用于未来更高数据库版本，项目存在降级破坏性重建路径。

## HD-P1B 最小真机复核

1. 已有 Baseline Debug（.baseline，67b7c791）和 MVU Debug（.debug，87cc20f1）各与同源 Release 比较，再横比两个 Release。社区包仅旁观。用同机、同 WebView 版本、同设置与 COMPAT、同实验卡和聊天副本。保留原数据。记录首次启动、缓存、温度及省电模式。预热一次，随后强停再启动计冷启，回桌面再开记热启。
2. 每组记冷启到可点、开卡到就绪时间。普通和长聊天各连续滑三屏，切 A→B→A，打开同一复杂 HTML 卡，切两次已有 Swipe。记顺滑 / 偶顿 / 明显卡 / 无响应。同组复用原数据，不重新导入。更新后首次启动单列，再同样预热并复测。缓存、ART 重编译与先后顺序会影响结果。
3. 两个 Release 都看普通消息、卡片交互、存档重开，与各自 Debug 比。MVU 组用已验实验卡查第 0 楼初值和 Schema，做一次有效的 +1 回复，确认自动更新一次、切 Swipe 不串值、强停重开已保存会话仍读到原值。记录异常楼层。Baseline 仅记原行为，不要求具备 F01–F04。
4. 可选，在相同窗口前后执行 `adb shell dumpsys gfxinfo <包名> reset`、`adb shell dumpsys gfxinfo <包名> framestats` 和 `adb shell dumpsys meminfo <包名>`。比较总帧、慢帧比例、PSS 和可用的 WebViews 计数。停留同样时间再采一次。仅在复现时看 TavernRuntime 的 aux registered/unregistered 与 boot 日志，区分其他辅助视图、池键、实例和渲染进程。避免分享原始聊天、令牌和整份日志。

## 调查记录

- PERF-01 的两组 Debug 真机卡顿及社区包流畅为用户报告。社区构建来源未知。debuggable 会影响 ART 调试支持、JIT 和 AOT 策略，实际编译程度依系统、启动历史和后台优化而变。Release 的 R8 优化、Compose 调用开销与 profile 可能影响热路径，尚无同机测量。Debug 另带 ui-tooling / ui-test-manifest。RikkaHubApp.trace 尝试主线程写文件，Koin androidLogger 及 ai/util/RequestLog 的请求体生成受 DEBUG 控制。WebChatSurface 的调试显式开启，不因 Release 自动消失。hdguard 共用 -O2 和 CMake，构建变体的调试信息、NDEBUG 和剥离需看实际日志，不能假设原生代码是瓶颈。
- PERF-02 静态定位以 MVU 源码为准。st-runtime/runtime.js 的 mountCard → mountScriptIframe 会按 id 拆旧重挂，teardownScriptIframe 和整轮清理另有退出路径。检查同一 chat、代次、frame、脚本 id 与 scripts_loaded，区分切换、重挂和同代重复回调。HtmlWebViewBlock 建 Panel 后通过 TavernRuntimeManager.registerAuxWebView 登记弱键，onRelease 可能先 parkContainer。PanelWebViewPool 活跃键上限 16，DetachedPanelWebViewCache 缓存上限 2，淘汰及 PanelMountState 释放时注销和 destroy。两种统计可能重叠。增长本身不足以证明泄漏或重复监听。appendLog 仍异步写应用专属 tavern-runtime.log。可短时用 adb logcat --pid=<PID> -s TavernRuntime:D 过滤，勿长期开启额外事件日志。没有调整生命周期、脚本、节流或日志。

本地已验证 243d5c708ec894932943b8d8c82ad94c25d46560 的 Node 24.22.3 全量 110/110（node --test --test-isolation=none tools/st-runtime/*.test.mjs）。JDK 21、Kotlin 2.4.21 与序列化插件、JUnit 4.13.2 的 RuntimeBindingTest、TavernMessageDataTest、TavernEventsTest 共 50/50，外围 Android Context、Uri、设置及模型使用隔离夹具。两对 app/src/main 与各自 Debug 一致。实际运行证据以对应 HEAD 的 Actions 日志为准。

### 首轮执行与验证器修订

[MVU 50207758601](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50207758601) 与 [Baseline 50207764570](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50207764570) 均完成 minifyReleaseWithR8、compileReleaseArtProfile、签名与静态资源比对，但 verify.py 第 96 行误要求所有 requirements 归档非空，均未交付。单 ABI 下两组的 common 均移除 4512 项、保留 6562 项，arm64-v8a 归档均移除 0 项、保留 0 项。改为仅在裁剪记录一致时接受空 ABI ZIP，继续校验 CRC、通用归档条数、numpy / pandas 与裁剪结果。归档正反夹具 5/5。DEX 检查追加插件小程序与 Mermaid 桥。未改构建参数、优化规则或 APK 业务实现。

两组 Release 的已提交 Baseline 和 Startup 文本各 59428 行，内容相同，main 的 baseline-prof.txt 为空。Debug 对照 Run 49982519023 / 49539264041 均为相同测试证书，v2 开、v3 关。Release 使用 v2 + v3。此签名方案差异、Python 依赖在线解析、构建时间、包名、存储沙箱、历史使用和系统编译状态应一并记录。
