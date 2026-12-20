# HD-U3B 签名测试 Release

[下载 APK 归档](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50609568891/artifacts/17359463983) · [Run 50609568891](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50609568891) · [Job 156162619084](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50609568891/job/156162619084) · [日志及 R8 归档 17360150795](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50609568891/artifacts/17360150795)

一次手动调度成功。仅供 HD-U4 真机验收，静态升级检查通过，尚未安装。GitHub 下载需要仓库访问权限，归档预计 2027-03-20 UTC 到期。

|项目|核验值|
|---|---|
|业务候选|bc5efce019042d1b7ae75f9d6960871dc55af860|
|前次受测业务 / Android CI|9427f347c253e43354898dd9abffd5b21d2bedc6 / d99068cdfe54ffcc3feda7f04c4e8c3e49701d23|
|实际构建|[d425dec8e9589ba45d2019044c72efef05adac79](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/d425dec8e9589ba45d2019044c72efef05adac79)|
|关于页资源|HD-U3B Release，业务和构建完整 SHA，2026-12-20T09:48:54Z|
|应用|华灯 MVU 3.4.0（256），me.rerere.rikkahub.huadeng.debug，minSdk 26，targetSdk 37，arm64-v8a，debuggable=false|
|解压后 app-release.apk|118961257 字节，SHA-256 `4af3a83d1ec3a2f82e360a341493cf35cbb546a5f45aab0059d7d94644227525`|
|APK 归档 17359463983|113940323 字节，SHA-256 `5372f633006e48be5aa1f65966e722198f03427736aaf8c211e100d05b45cda4`|
|日志 ZIP SHA-256|`2ed0b29165f6deff70d1724d0ce7145be5c7654b73d24fa2efd16fc54bd4c13c`|
|新旧签名|apksigner v2/v3 通过，均单签名，证书 SHA-256 `6247e10e1094084090c4b7f8cd5285cfc3815d602cae9b18266fc6543d113774`|

## 来源与产物

从业务候选直接建立 test/hd-u3b-release，前次受测业务至候选仅追加 U3A.1 报告。构建仅变更手动工作流、专用 Gradle 入口、证书固定和检查脚本。CI 核验全生产树及 schema，app/src/main 树为 51966419ffbe9a59221d9dd709d6cfcbf82969e5。额外显示资源由 release 源集生成。沿用候选原样的官方因子校验和原生代码，测试任务生成未签名包，随后独立使用 MVU_DEBUG_KEYSTORE_BASE64 固定证书签名。未使用模拟器构建配置。直接获取产物重定向遇到 403，改由 GitHub 连接器下载成功，两份 ZIP 摘要与 Actions 一致，另复算解压 APK 摘要、CRC、关于页、DEX 标记和新旧原生库。

- Gradle 12 分 56 秒成功。minifyReleaseWithR8、optimizeReleaseResources、packageRelease 已执行。mapping.txt 273508320 字节，resources.txt 930148 字节。baseline.prof 19768 字节，baseline.profm 905 字节，头部校验通过。
- pnpm 完整构建，static 373、st-runtime 428、webui 4 个文件分别逐字节相符。27 个 arm64 JNI 库，包括 libsqlite3x.so、libsimple.so、libhdguard.so。单 ABI 的 Chaquopy common 包含 6562 项，含 numpy、pandas、pypdfium2 和 libpdfium.so，ABI 分包为空与原瘦身报告一致。
- F01–F05 的 MVU bundle、事件、变量、消息数据、请求兼容及生成 Hook 资源通过。优化 DEX 验证 TavernJsBridge 80 个公开 JS 方法及面板等桥接、Room 实现、消息序列化和 GenerationLoop.generateInternal 调用 runGenerationHooks。P2B/D/F 视口、几何和调度标记存在。
- R8 映射可追踪 HistoryStamp 构造、add、finish、HistoryScan、HistoryProof.requireSource、updateNativeEdit 和 StaleHistory。DEX 中复核不完整历史和旧来源拒写文案。静态检查不能证明运行时提交顺序，行为证据沿用 [U3A.1](HD_U3A_1.md) 的 37/37 仪器回归。

## 从 HD-P2G 升级的边界

CI 下载并验证[实际旧包 17303534844](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50472136874/artifacts/17303534844)，提交 e28703e22c86be7f36246a697d570edfc064399b，3.3.2（254），118805464 字节，SHA-256 `513e205e9c6ba4f4ceb49efb613d70ff4979a1c48b12ee33e118f6226b489d06`。

- 包名相同，均无 sharedUserId。七个 authority 后缀均为 .androidx-startup、.documents、.fileprovider、.firebaseinitprovider、.floatingx.app.init、.jlatexmathinitprovider、.mlkitinitprovider。两份 APK Manifest 的 RikkaHubApp、六个启动别名、进程与任务属性、直接启动和设备保护存储、备份及提取规则引用一致。
- Room 仍为 v34，identityHash `22de108f89f9fcd4880cc27f032991cf`。schema、SQLiteConfiguration、PreferencesStore、LoginVault、PluginRepository 和 TavernVariableStore 源码无变化。双包均有 rikka_hub、settings、plugin_settings、st_runtime/vars.json、rikkahub_browser_login、browser_login_vault、AndroidKeyStore 标记。DataSourceModule 增加可选 HTTP/1.1，插件加载增加 NovelAI 分支。hdguard 二进制 SHA-256 均为 `898bb6e9433c773f0177e1c00c98d28b1592267f500e368df55bef8e92edad1a`。测试签名不赋予官方受保护插件能力。
- **254→256 不保证可直接降级。** 安装前保留独立完整备份，避免卸载清数据。HD-U4 仍应验证覆盖、重启、登录密钥、附件、插件、Swipe、变量、并发保存、复杂面板及真实 arm64 内存和性能。保留世界书预算既有失败、可选归档跳过及极端长历史编辑延迟。未重跑全量性能矩阵和 JVM 对照。未批准正式迁移或公开发布。
