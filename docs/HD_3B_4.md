# HD-3B.4 · F06 签名测试 Release

仅供独立产物审查与后续真机验收。没有合入正式分支。

## 来源与隔离

- 从 [业务候选 8f0ab58516a7509d483af9ff717755ad385515e8](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/8f0ab58516a7509d483af9ff717755ad385515e8) 直接建立 test/hd-3b-release。正式分支仍为 41b3d137c94f299cc9adb3aeeecc606d7f81b586。
- [Android 验收记录](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/4b6056934fba11ce12ad42610a461b6d62dcbd18/docs/HD_3B_3.md) 对应 [Run 50778749939](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50778749939)。fb861236966bb9bb8ef67ee389b342f4d1660eb7 至候选的各模块 src/main、src/test 和 app/schemas 无差异。构建提交至候选的生产树和 schema 无差异，app/src/main 树为 964df03c5c7c42eccfa058d8354805cdbb4753b1。
- 复用 [HD-U3B](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/9f0bfc7023de6e8c5929f873e2018c6f0576ec07/docs/HD_U3B.md) 工作流和校验器。仅专用手动 assembleRelease 任务使用版本号 257、.debug 后缀与生成的应用名及关于页资源。Gradle 生成未签名优化包，随后使用 MVU_DEBUG_KEYSTORE_BASE64 和固定证书签名。普通构建版本号仍为 256。未引入模拟器 ABI 或 Python 裁剪配置，官方签名因子、原生安全校验不变，测试签名不授予官方插件权限。

## 产物

[APK 归档 17443659228](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50812748080/artifacts/17443659228) · [Run 50812748080](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50812748080) · [Job 156814796374](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50812748080/job/156814796374) · [验证日志及 R8 归档 17443534553](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50812748080/artifacts/17443534553)

一次调度成功。下载需 GitHub 仓库访问权限，归档预计于 2027-03-21 UTC 到期。实际构建提交 [4692a218bdc4f6fe406a0538f88741387490cf9c](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/4692a218bdc4f6fe406a0538f88741387490cf9c)。关于页资源含 HD-3B.4 Release、完整业务及构建 SHA、2026-12-21T13:37:08Z。

|对象|大小（字节）|SHA-256|
|---|---:|---|
|解压后 app-release.apk|118989929|d25a0c0f2247c67ed016432ec85b29a2f8e39d029c72756b09eb508339ccff5b|
|APK ZIP|113966940|a96c2a14dc82f7412d8be71ba5c1a711e151c30e0ad1ff4bb300329e7e8163b3|
|日志 ZIP|20673321|b5b60c32d8824a733926d05cea475ad99aa31051a1939b7fe8e332f7e9dc50f2|
|[HD-U3B 旧 APK](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50609568891/artifacts/17359463983)|118961257|4af3a83d1ec3a2f82e360a341493cf35cbb546a5f45aab0059d7d94644227525|

### 静态升级核验通过

- CI 实取旧包并核验来源、长度、摘要与签名。复下载新产物和日志，ZIP 摘要与 Actions 元数据一致，双包 APK 的 CRC、长度和摘要复核通过。新旧均为华灯 MVU，me.rerere.rikkahub.huadeng.debug，3.4.0 的 256 → 257，arm64-v8a，minSdk 26、targetSdk 37、debuggable=false。apksigner v2/v3 均通过，单签名，证书 SHA-256 均为 6247e10e1094084090c4b7f8cd5285cfc3815d602cae9b18266fc6543d113774。
- 两包七项 Provider authority、sharedUserId、直接启动及存储属性相同。旧构建 d425dec8 至本次构建的 Manifest、res/xml 备份规则、LoginVault、PreferencesStore、SQLiteConfiguration、TavernVariableStore、PluginRepository、Room schema 一致。双包 DEX 均有 v34 identityHash 22de108f89f9fcd4880cc27f032991cf、rikka_hub、st_runtime/vars.json、设置、插件、浏览器保管库和 AndroidKeyStore 标记。预期可直接覆盖，不卸载、不清数据。尚未在用户设备安装，不保证降回 256。
- 两包 lib/ 下 27 项 SHA-256 逐一相同，含 libsqlite3x.so、libsimple.so、libhdguard.so。hdguard 摘要 898bb6e9433c773f0177e1c00c98d28b1592267f500e368df55bef8e92edad1a，JNI 和 hdKdfFactor 定义保留。Python 含 pypdfium2、libpdfium、numpy、pandas。

### 优化与桥接

build.log 显示 Release 编译成功（14m20s）。R8 mapping 273800838 字节，资源优化检查通过，baseline.prof / profm 分别 19736 / 907 字节。apk-verification.log 记录 Web UI 构建输出 373 项、st-runtime 428 项、webui 4 项逐字节一致。下载后再次比对后两组，覆盖 runtime.js、shims/inject-shims.js、st-compat/script.js、generation-hooks.js 和 MVU bundle。

从当前源码重新提取桥方法，并检查 DEX 公开方法体及运行时 JavascriptInterface 注解。TavernJsBridge 实有 82 个，另有插件 5、Mermaid 1、面板 7、网页卡 12。下表 S 表示 java.lang.String，Z 为原生 Boolean，V 为 void。

|方法|参数|返回|
|---|---|---|
|openInjectionFrame|S|S|
|detachInjectionFrame|S,S|V|
|editInjections|S,S|Z|
|injectionListeners|S,Z|V|
|readInjection|S,S|S|
|completeInjection|S,S,S|Z|

将 mapping 含内联位置的记录与 DEX 可执行方法对照。下载后沿 dex.py 的指令边界另查 invoke。DynamicPrompts、InjectionDocument、InjectedPromptStore、PendingInjections 各有 13、13、2、5 个定义方法，部分逻辑已内联。GenerationHooks 构造 InjectionDocument，关闭时调用 abort/detach。GenerationLoop.generateInternal 调用 checkOwner、validate 及原 F05 runGenerationHooks（pc 4093），重试 attempt 再调 validate。PromptInjectionTransformer.transform 调用 renderOnce 和 getScan，PlaceholderTransformer.transform 调用 insert。ChatService.handleMessageComplete 调用 park/take，stopGeneration 调用 clear。F05 五个桥方法、投影类、Room 实现和序列化器保留。HistoryStamp、HistoryScan、requireSource、updateNativeEdit、StaleHistory 映射及 P2B/P2D/P2F 标记通过。静态证据不替代优化包运行时验证。

## 独立合成卡

[下载 B4.zip](../build-tools/hd-p1/B4.zip)（SHA-256 为 219574bd62035a42a87db94524e38b36c8d8edb17b50dedac2b75eb3eebf7542）。卡与说明在构建后单独提供，未打入 APK。

1. 解压并导入 B4.json。仅在该卡启用「双轮探针」和唯一随卡世界书条目「扫描回执」。导入条目默认关闭。保持世界书扫描深度大于零。
2. 新会话等脚本就绪，发送“第一轮，请只答好”。在实际提示词系统注入段核对 B4_ALIVE、B4_ONCE、B4_PASS、B4_EVENT、B4_BOOK 各一次，role 与 speaker 已展开。B4_DENY 与仅扫描关键词 LIME6839 均不发送。
3. 同会话不中断发送“第二轮，请只答好”。新增注入只保留 B4_ALIVE。保存两轮提示词截图，最后一次性导出运行时日志，查 [B4CARD] ready、event staged 及两个 filter 结果。若中途再次 ready，脚本有重新登记的可能，不能据此判断 once。忽略历史内模型复述的标记。真实生成可能计费。

已从归档读取卡内脚本，以候选 EventEmitter、event-shims.js、inject-shims.js 和模拟桥执行。初始五条含四条 once，唯一扫描项 position=none，事件窗口仅暂存一条 B4_EVENT，两个异步过滤只放行 b4-pass，监听器已移除。此项只验证 JS 行为，卡导入、书命中与真机请求仍待验。

## 限制

- 继承 [F06 边界](HD_3B.md)。动态变量宏只读，未结束的超时 filter 在同一 JS realm 内保守拒绝动态编辑，直到实际结束或文档重建。斜杠闭包、后台、独立 Panel、quiet、genraw 等入口不在本次支持范围。
- U-R02 外置世界书预算、Q01 未开始会话提前持久化、Q02 续写预填正文重复均保留。Q02 有无 F06 的对照一致，尚未确定历史引入版本。另保留 PERF-02 按钮残留、缓存高度回调所有者失效、超长 HTML 滚动、eventOnButton、第三方脚本及正则兼容问题。
- HD-3B.3 的真实导入预设、超限裁剪、多模态图片、杀进程后审批、独立 Panel UI 和全部网络取消窗口尚未完整覆盖。此前脚本帧为生产绑定的合成 iframe。宏冻结键、楼层、写入次数和跨步骤展开次数由独立转换器测试提供。沿用已审查 Android 证据，未重跑完整 JVM、仪器或性能矩阵。实际 arm64 覆盖安装、数据保留、进程重启与优化后设备运行仍待验。
