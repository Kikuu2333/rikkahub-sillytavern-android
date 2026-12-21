# HD-3B.3 · F06 Android 验收

## 来源与隔离

- 初始候选 `e7c7bf90f488ea5cd8867af6a606963a3850c6e2`，最终候选及复测业务树 `8f0ab58516a7509d483af9ff717755ad385515e8`（review/hd-3b）。保留 [3B.1 故障和 3B.2 修订](HD_3B.md) 与 [3B.0 调查](HD_3B_0.md)。
- test/hd-3b 从初始候选建立。自 test/hd-u3a 的 `d99068cdfe54ffcc3feda7f04c4e8c3e49701d23` 取回两个 Gradle 构建条件、工作流和 tools/hd-u3a 三个脚本。沿用 API 35 x86_64 KVM、Room/KSP、requery、libsqlite3x、libsimple 及 libhdguard。仅模拟器 Debug 构建切 ABI 并跳过没有 x86_64 版本的 pypdfium2。仅用新建 AVD 的合成数据和 127.0.0.1。未打用户安装包。
- 固定上游 `0833c318216e4c52def96d7cdd1acb7376bd6684`、正式 `41b3d137c94f299cc9adb3aeeecc606d7f81b586` 和调查 `a9ef2fd9225947afe8db5c9804dbac6f5d31085d` 保持不变。按 [U5](HD_U5.md) 的验收边界保留 F01–F05、P2 和 HD-U 的既有修订。未调整 HistoryStamp、回执、FTS、数据库版本、签名或官方安全机制。

## 运行记录

Job 链接包括各步骤原始日志。归档仅含测试结果和原生库清单，保留期由 Actions 管理。原工作流文件名仍为 hd-u3a.yml。

|测试提交及运行|arm64|模拟器|归档|
|---|---|---|---|
|[5bd343a3ffc7ce6d9e518cf633b3a15442064d98](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50773896025)|[156683063649](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50773896025/job/156683063649) 编译通过，完整 JVM 既有失败|[156683064061](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50773896025/job/156683064061) F06 4/4、HistoryIntegrityRoom 3/3、U3Integration 8/8|[Android 17426923345](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50773896025/artifacts/17426923345) · [JVM 17426870778](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50773896025/artifacts/17426870778)|
|[f1249255adeb455c9acd47f1a1c37ae454bba18c](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50776842445)|[156692998991](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50776842445/job/156692998991) 编译通过，定向 JVM 取 quickjs-kt-jvm 1.0.15 被 Maven Central 429 限流，未运行|[156692998236](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50776842445/job/156692998236) F06 8/11，Room 3/3 和 U3Integration 8/8|[Android 17427634160](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50776842445/artifacts/17427634160)|

首批对 e7c7bf90 执行 arm64 Debug 生产、仪器、单元测试 Kotlin 编译和一次全工程 JVM。1810 项中通过 1808、失败 1、跳过 1。对照 [HD-U3A.1](HD_U3A_1.md)，新增 8 个 DynamicPromptsTest，失败仍是 PromptInjectionTransformerTest 的外置世界书预算 U-R02，跳过仍为 DeepSeekImporterTest 的可选真实归档。保留非零退出。后两轮仅针对修订与新增、失败用例复测，完整 JVM 数字不外推到修订提交。

## 真实桥接及唯一业务修订

仪器入口为 [F06AndroidTest.kt](../app/src/androidTest/java/me/rerere/rikkahub/data/repository/F06AndroidTest.kt)。使用应用主 WebView（124.0.6367.219）、TavernRuntimeManager 和真正的 JavascriptInterface。通过生产安装函数绑定合成脚本 iframe，检查裸函数、TavernHelper、_bind 登记和拆帧后的拒写。Panel 测试为独立真实 WebView 直接调用其生产桥验证无法打开主文档及帧，未通过完整面板 UI 驱动。通过异步登记、覆盖、删除、true filter 随后能取回 new，验证 Boolean 接收回执。失败和超时监听均未提交部分结果。无监听、无登记连续十次返回空且无待处理请求。

首批失效帧样本执行 setExtensionPrompt 后拆掉同批另一帧。原生整批被拒，Store 仅保留原 x，但脚本仍读到 staged06，日志为 `rejected mirror=true`。这会向查询兼容表的脚本报告并不存在的登记。未观察到污染实际请求。

[8f0ab5851](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/8f0ab58516a7509d483af9ff717755ad385515e8) 在 InjectionDocument.before 的编辑结果确定后经 TavernRuntimeManager 回送请求 id 和提交布尔值。inject-shims.js 对暂存镜像最多保留 16 批，拒收、过期或解绑时舍弃，较新的即时操作优先。runtime.js 仅清理该入口管理的键，st-compat/script.js 转发时使用相同表。复测 `rejected mirror=false`，监听器内部不可读、成功后可读、切换后清空。镜像是异步兼容视图，未承诺与 Store 的所有直接修改或 once 清理同步。原生提交仍是权威证据。

同步、异步真假与异常、旧 gate 超时、下一轮、A→B 及 A→B→A 都在真实 JS 环境执行。同批有效结果 K0/K1 保留，未决函数没有重复启动，迟到操作未污染目标 Store。永久等待时拒绝编辑，完整页面 reload 后可重新登记。JS 期限与宿主期限未变。回调释放、交错、失败窗口取消另有 Node 和 Kotlin 断言，Android 未枚举 JS 私有回调表。

## 回环请求与联合差分

HTTP、SSE 各跑一对。生产 Koin 图提供 ChatService、ConversationRepository、SettingsStore 和 AppDatabase。每对复用同一组历史节点和分支 UUID，使用不同会话 id，前次核验后删除合成会话以释放主键。通过 triggerGeneration、GenerationLoop、生产输入转换器和 OpenAI Chat Completions 发送。回环 ServerSocket 按请求记录 JSON，回复固定 ANSWER06，不使用模型回显证明注入。

- 两种传输的 F05 投影计数均从 `[1,0,0,false]` 变为 `[1,1,1,true]`，依次为 Hook、AFTER_COMMANDS、filter 和是否看见 BOTH06。动态请求的 messages 序列化字符串位置分别为 PRE06 29、MAIN06 65、HIT06 90、CHAIN06 108、POST06 146、CMD06 225、ONLY06 294、BOTH06 338、NOTE06 382。位置仅用于本样本对照。普通宏得到 PLAYER、REPLY、Alice，scan-only 触发书项且本身未发送，递归激活，scanDepth=0 未命中。仅发送和双关关闭的标记均未误激活。联合差分中命令侧直接写生产 Store，另在生命周期组经实际 ChatVM、buildChatSlashHost 和 StSlashExecutor 运行 /inject。
- 四次请求各 1 次，历史两行原实体相等，节点及消息 UUID、JSON、两个 Swipe、选择 1/0、stat 及 revision 7 保留。每次都只有合法助手回复新增，最终 3 个节点、4 条 FTS，旧索引保留且新回复入索引。F04 的独立 page 收件箱顺序均为 generation_started → message_received → generation_ended。两次新建再关闭 AppDatabaseFactory 连接，复读所有原始行及 FTS 与提交后相等。应用主库连接仍在，未声称杀进程重启。设置变量表不变，写入次数 0 另由带计数的生产宏 JVM 探针验证。

## 最终复测与生命周期

最终受测测试提交 [fb861236966bb9bb8ef67ee389b342f4d1660eb7](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/fb861236966bb9bb8ef67ee389b342f4d1660eb7)，[Run 50778749939](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50778749939) 成功。业务仍为 8f0ab5851。其后仅追加本报告。

- [Android 156699410618](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50778749939/job/156699410618) Debug 双 APK、原生库检查及 F06 11/11 通过。[日志归档 17428813127](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50778749939/artifacts/17428813127)。同业务树上一轮 Room 及 U3Integration 合计 11/11，无需重复。
- [arm64 156699410179](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50778749939/job/156699410179) 生产和测试编译通过，DynamicPrompts、GenerationHooks、MacroEngine、AuthorsNoteTransformer、DataLossPrevention 79/79。[JUnit XML 17427289657](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50778749939/artifacts/17427289657)。全工程编译及调用点检查未发现旧 Store 或移除桥方法的遗留静态调用。
- 原生命令和 JS 可同名，实际发送各一次。网络首请求断开后共两次请求，filter 计数 1，快照内容相同。HTTP 400、停止待审批任务后认领结束。错误工具 id 既不恢复也不重发。有效 JS 在切换后不再发送，纯命令换文档后仍能恢复。审批间替换同名两种登记，续步仍使用旧文本，终态的新版本均保留。检查 pending 持有对象在终态清空。拒绝或超时的监听器不留半批。
- 第二轮的三处失败保留原日志。两条审批用例以 toText() 等于纯正文作为断言，而 UIMessage.toText 对非文本部件也插入分隔符。实际为换行加 ANSWER06。最终逐项验证正文、唯一已执行工具、call06、choice06、数据库消息身份和部件及变量，且回环第二请求含完整配对。
- **续写前缀重复仍存在**。第二轮首答和续写都用 ANSWER06，原测试预期两份却失败。复测改用不同的 EXTEND06，加无注入对照。两组都得到 `ANSWER06///ANSWER06EXTEND06`（斜线代表换行）。原助手 UUID 和原部件保持，新增标记仅一次，数据库与内存相同，但预填正文被再次拼入。两组完全相同，未见动态注入导致的额外变化。未证明所有 Provider 或旧版本均如此，单独保留，不计为续写正文完全正确。

## 本地复核、边界与建议

- 首批复用 3B.2 编译产物，独立 Kotlin 60、关联安全与 Provider 等 229、宏和作者注释 57 项通过。最终修订重新编译独立夹具，DynamicPromptsTest 8/8，F06 Node 13/13，F05 与 F06 ProviderProbe 各 15 组，Chromium MVU 通过。原 Node 117/118，保留 native-events.test.mjs:117 的历史源码检查失败。未更改世界书预算断言、Q01 或其他非本轮行为。
- 最终业务与测试提交执行 `git diff --exit-code 8f0ab585 fb861236 -- '*/src/main/**' '*/src/test/**' app/schemas`，无差异。报告前的分支差异只有工作流、模拟器 Gradle 条件、F06AndroidTest 和三项 U3A 工具。候选相对 e7c7bf90 没有 Gradle 或 schema 变化。git diff --check 通过。
- Android 已覆盖真实主机和合成脚本帧、作者注释、外置书、实际工具审批、普通和流式生成、重生成及续写对照。没有完整复跑真实导入预设、超限裁剪、多模态图片、杀进程后审批、独立 Panel UI、全部网络取消窗口。脚本帧为生产绑定函数安装的合成 iframe。冻结 UUID、allchatrange、动态宏后端写入次数及跨步骤展开次数由独立实际转换器对照提供，非 Android 内部计数。超时未结束时同 realm 保守拒写和动态变量宏只读限制继续适用。
- **建议独立审查通过后进入签名测试 Release 验证**，重点补齐上述设备边界及 R8 后的桥接保留。尚未批准正式合入。未运行极端性能、备份矩阵或用户真机测试，未构建 Release，未启动 F07–F10。
