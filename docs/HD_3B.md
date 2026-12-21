# HD-3B.1 · F06 动态提示词注入候选

本轮在 `review/hd-3b` 提交，待独立源码审查。F01–F05、HD-P2、HD-U 的验收边界不变。未修改正式分支、Room、FTS、签名、安全校验或构建配置。未启动 F07–F10，Q01 和 U-R02 继续保留。

|基线|提交|
|---|---|
|正式分支 fix/mvu-compat|41b3d137c94f299cc9adb3aeeecc606d7f81b586|
|调查分支 review/hd-3b-0，也是本轮父提交|a9ef2fd9225947afe8db5c9804dbac6f5d31085d|
|华灯 3.4.0|0833c318216e4c52def96d7cdd1acb7376bd6684|
|SillyTavern|7e8663cd9c184a550b37238218bdd32c6efc68e9|
|JS-Slash-Runner|49d19ce4d63118a8dc77de104063bc6ccd83ae05|
|生产实现|7a7425f690dc3d0be67721607e1e9561820692e3|

参考文件、行号及原失败证据见 [HD-3B.0](HD_3B_0.md)。原 `run.py` 针对调查提交的源码布局，复核旧结果请在该提交独立运行。新探针没有改写旧断言。

## 从登记到终态

以下 Kotlin 路径相对于 `app/src/main/java/me/rerere/rikkahub/`，JS 相对于 `app/src/main/assets/st-runtime/`。

1. `runtime.js`、`shims/inject-shims.js` 在主运行时 openTavernEvents 后绑定主窗口和脚本 iframe 的函数，含 TavernHelper 别名。每个文档令牌下再分 frame，pagehide、脚本拆卸、运行时取消时注销。`data/st/runtime/TavernRuntimeManager.kt` 用现有主 WebView、TavernInbox、文档 key、RuntimeBinding 对象身份守卫桥方法。独立 Panel 没有主机令牌，不代用活动会话。切换 A→B→A 或同会话重建时旧 JS 登记不迁移。
2. `data/st/runtime/InjectedPromptStore.kt` 用会话、来源、原始 id 区分记录。JS 以 id 排序，命令以 script_inject_ 加 id 排序，碰撞仍分源。覆盖递增 Long 版本，句柄按所属帧及随机 token 删除，显式删除按当前 id，销毁只删自己仍拥有的登记。命令保留到显式移除、消费或进程结束。没有共享的空会话。
3. `data/st/script/StSlashExecutor.kt`、`ui/pages/chat/ChatSlashHost.kt`、`ChatPage.kt` 通过聊天 VM 处理原生命令。/inject 默认位置由 chat 改为 after，默认深度 4，返回 id，缺省 id 随机生成。支持 before、after、chat、none，ephemeral 或 once，空正文删除。list、flushinject、flushinjects 只访问命令项。非法深度、角色、位置和未实现的 filter 闭包明确报错。未新增 /uninject。旧 JS triggerSlash 共用的全局 runner 缺少文档凭据，拒绝通过该入口读写动态项。JS 请用绑定的 injectPrompts/uninjectPrompts。
4. `service/ChatService.kt` 在前台命令处理和必要校验后，经原 F04 start 通知进入快照阶段。普通、重新生成及续写启用。快照入口也接受 swipe 类型。静默、扮演、genraw、后台主动消息及其余独立生成路径不自动继承。没有专门的预览调用，dryRun 不认领。未就绪期间不等待宿主启动，不回放漏掉的事件。没有匹配宿主时只可能使用目标会话自身的原生命令。
5. `data/st/runtime/GenerationHooks.kt` 持有同代的 `InjectionDocument.kt`。已就绪且有监听时，单独发送 GENERATION_AFTER_COMMANDS(type, {}, false)，按事件表顺序等待返回的 Promise，期间登记、覆盖、删除暂存成批，原生核验请求和帧后才应用。监听抛错、超时、失效或同步桥不能安全回调时取消该次窗口，不接受半批结果。窗口未完成前不认领 once。F04 通知和 [F05 三阶段](HD_3A.md) 均未充当窗口回执。
6. `data/st/runtime/DynamicPrompts.kt` 在 Store 短锁中取有序候选并独占预留 once，此处为启动边界。登记时不执行 filter。每个带 filter 的版本按帧、token、id、十进制版本串送往所属回调，一次并行批量求值，只有严格 true 通过。回传还要命中未过期的单次请求 UUID 及原文档、聊天和助手。缺失、抛错、超时均排除，保留已完成的有效结果。JS 批次等待上限 1 秒，原生每次交换 1.5 秒。无监听和无 filter 时均无需相应桥往返。等待过程不占用会话或 Store 监视器。
7. `data/ai/GenerationLoop.kt` 和 `data/ai/transformers/Transformer.kt` 传递同一操作、主提示 UUID、裁剪后聊天 UUID。每步、Hook 之前及每次取发送请求时重验有效性。已失效的动态结果会终止请求，避免仅移除文字却保留误激活的书项。已交给网络层的请求无法撤回。
8. 重试与工具多步复用该对象。`service/ConversationSession.kt` 暂存审批暂停的操作。恢复校验助手行 UUID、工具 id、名称、输入及宿主，不重开登记窗口。找不到对应暂停对象时不认领新一批注入。进程重启不恢复内存快照。成功、失败、取消均在 finally/use 中结束，过滤为假的 once 也消耗。终态删除比较原始记录身份，不会误删新版本。新操作替代、停止、会话清理及绑定文档关闭会结束持有的快照。不同操作无法同时认领同一 once。

## 世界书和发送副本

|位置|should_scan|独立关键词段|新增请求行|
|---|---|---|---|
|none|false|无|无|
|none|true|有|无|
|in_chat 或 chat|false|无|有|
|in_chat 或 chat|true|有|有|

- `data/ai/transformers/PromptInjectionTransformer.kt` 在 collectInjections 构造匹配文本时，仅深度大于零才加入独立段。与固定 ST WorldInfoBuffer.get 的深度 0 提前返回对齐。递归和最小激活每次重新构造上下文，不把动态段追加回历史或递归缓冲。向量输入、真实消息计数、delay 不扩充。发送行在扫描后生成，空静态集合也能插入。
- 有动态扫描时绕开并淘汰该会话旧的跨操作冻结结果，首次求得的书项及锚点只放在当前操作，包含空集合。重生成重新计算，工具步骤直接复用，不每步重掷。继续用原末条用户 UUID 去重 tick，不清理合法 sticky/cooldown。下一次无扫描从静态路径恢复。未改分组、概率、OUTLET、递归或预算算法。U-R02 原失败及对照保留。scan-only 自身不作为请求行，可能激活更多外置书条目并增加 Token 费用。
- 发送内容独立标记为 synthetic。before/after 按主提示消息 UUID 两侧插入，主提示缺席时用角色卡前的空锚点。聊天深度 0 在聊天尾部，1 在末条之前，合法整数 0–10000，超长夹至首个合法聊天位置。只按裁剪后聊天行定位，不按示例、前缀或新插入行计数。避免分隔用户与工具调用及调用和结果，续写按本机预填助手消息作为聊天尾部。相同深度最终为 assistant、user、system，同角色按键序换行合并。
- 仅输入转换器使用这些行。保留原 UIMessage、图片、工具参数及调用结果。生成输出、分支变量、数据库、消息事件均不通过动态行写入。F05 仍在输入转换后、XML 转义前工作。无插件时动态行可见，有插件来源时所有新 UUID 继续按 protectedIds 遮蔽。未开放额外来源字段，未改 F05 监听器、重写校验或失败回退。Provider 自身的防空回复开关仍能改变最终 HTTP 角色。

## 参考差异和边界

- 不复刻 ST 异步 Array.filter 的 Promise 恒真问题，也不按全局结束事件清空同名新登记。命令未写入 chat_metadata。仅支持布尔或 Promise 布尔 filter，过滤期间不支持用注入 API 修改登记。
- 事件参数仅传生成类型、空选项及 false。只等待监听器返回的工作。未返回的定时任务、第三方直接改写宿主对象、任意脚本副作用不属于可回滚登记。JS 同一 realm 串行保护窗口，重入被拒绝。一直不返回的监听器会让原生等待超时，此后该 JS 环境拒绝重叠窗口，需监听结束或重建文档。不能安全地将旧异步续体归给新会话。
- 本机按已有主提示块和聊天 UUID 组装，不模拟 ST 所有绝对预设组、各 Provider 的消息合并或非 OpenAI 续写分支。扫描取登记正文，未新增宏展开或模板解释器。保留现有占位符转换和 synthetic 跳过模板的边界。JSR、ST 的全部扩展入口未纳入本轮。

## 可复核证据

测试提交 `99756fe8250dd8c4bdf82308ae33c9d71a9da35f`。新增 [动态项测试目录](../tools/st-runtime/f06) 中的 injections.test.mjs、positive.py、positive.kt.in、positive.cjs.in、listener.js.in，以及 app/src/test 的 DynamicPromptsTest.kt。f05/compile.sh 仅补入新生产依赖。复用 HD-3A 的 Node 24、JDK 21、Kotlin 2.4.21、Chromium、Playwright、JDBC 依赖及回环 HTTP 端点，未调用模型 API。

### 原故障与新结果

HD-3B.0 的旧 HTTP 和 SSE 均只有对照词命中，动态词在扫描和发包时均为零。固定 ST、JSR 的 reference.mjs 再次得到 far、past、U06、both、A06、new、last、slash 的公共顺序。新探针以不同前缀区分世界书内容和动态原文，复用同样的相对聊天边界。

|合成登记|关键词激活|实际请求中的动态正文|
|---|---|---|
|no，none 且不扫描|否|无|
|scan，none 且扫描|WI06hitscan|无|
|send，异步替换为 KEY06new，仅发送|否|user，深度 1，一次|
|both，异步 true，扫描且发送|WI06hitboth 及递归 CHAIN06|assistant，深度 2，一次|
|命令同名 send|WI06hitslash|system，深度 0，一次，受 Provider 角色转换影响|
|deny，异步 false|否|无|
|旧 handle、gone 删除、scanDepth=0 条目|无旧值、无 ZERO06|无 KEY06old、KEY06gone|

实际 `/chat/completions` 请求体按下标核对。主提示含命中书项，hooked 是原 user 经 F05 的结果。输入含图片和私有 mvuData。两次请求均检查数目、角色、先后、图片、模型和采样参数、原始 UUID、未泄露私有变量及占位符移除。

|HTTP 条件|消息下标从 0 开始|
|---|---|
|非流式，启用防空回复|0 PRE06，1 assistant Understood.，2 主提示，3 POST06，4 far，5 past，6 U06，7 both，8 A06，9 new，10 hooked，11 slash。所有 system 原位转 user|
|SSE，关闭防空回复|0 PRE06，1 主提示，2 POST06，3 far，4 past，5 U06，6 both，7 A06，8 new，9 hooked，10 slash。四个前缀及 slash 保持 system|

两种条件的差异来自防空回复设置，不能推导为流式本身改变角色。插件开启时 F05 看不到 KEY06 或 WI06hit，发包没有遮蔽替代词。plain 关闭插件时投影能看见 KEY06slash 和 WI06hitscan，仍看不到 KEY06scan。探针还复核：

- 同一用户 UUID 下，先无扫描，再新增 apple、覆盖 berry、消费一次后回到无扫描。静态缓存未遮住新匹配，过期条目消失，合法黏性项保留且同轮计数未再次减少。OUTLET 单独发布。最小激活扩大历史窗口，递归扫描每份上下文至多含一份动态段，静态结果为空也能装配。
- 流式和非流重试分别为 1 次 Hook、3 次 Provider 调用。工具循环和审批恢复各 2 次 Hook、2 次 Provider 调用，后一步不重新扫描匹配。主动中止 0 次 Provider 调用。每个启用动态项的场景只跑一次 AFTER_COMMANDS 和一次异步 true 回调。工具调用 id、参数、配对结果不变，返回历史无动态行。开发中发现深度 1 可能隔开 user 与工具调用，调整边界后两类工具场景均通过。
- 额外时间是单次本地观测。独立 JVM 预热后，空路径 1,000 次启动共 6.09 ms，单条无 filter 命令启动和关闭 1,000 次共 14.78 ms，两组 JS 往返均为 0。末次 Chromium 探针的 8 次窗口加过滤耗时 46.76–66.92 ms，含 12 ms 监听延时、10 ms 异步过滤及跨进程转发。并行运行其他测试时曾达到 431.98 ms。不能据此外推 Android 延迟或尾分位数。

### 回归清单

|套件|结果及边界|
|---|---|
|原 Node 全量|117/118。唯一失败仍是 native-events.test.mjs 第 117 行旧保存源码断言，仍查找 insertConversation 和旧版 updateConversation。保留原断言，本轮未改保存路径|
|新增 Node|6/6。辅助帧、旧句柄、登记时不求值、异步真假、抛错、失联与超时、迟到窗口、同版本变化、跨运行时全局别名|
|独立 Kotlin|原 60 与新增 7 合跑 67/67。含同名跨来源、A→B→A、并发 12 次竞争、未启动释放、伪造 token、迟到回调、窗口取消、工具归属、极端深度、同角色排序与原对象身份|
|U2 JVM|DataLossPrevention 4/4，CustomThought 和 Provider 等 190/190，恢复与会话 21/21，注册表 14/14|
|文件 SQLite|database.py 通过。17 类异常拒写、同长度变更、跨连接、FTS 回滚、旧快照、后台提交、并发分支及重开 67 行 134 分支。restore.py 通过 34 本地及 5 上游布局，拒绝 10 类不兼容输入|
|Chromium|原 F05 ProviderProbe 15 组通过，F06 正向扩展 15 组通过，其中 8 组启用动态登记。另跑 mvu-browser.cjs 通过，含重生成、B15 旧写入拒绝及 P02 事件回执|
|Git|相对于调查提交 git diff --check 通过。HD-3B.0 原始夹具及预算测试均未改写|

复跑时在仓库根使用已备妥的 F05_LIB、可写临时 F05_OUT，以及两个固定版本的 ST_DIR、JSR_DIR。无依赖缓存时先用 f05/fetch.sh。Node 全量有上述既有失败，其他命令单独执行。

```bash
export MVU_TEST_CP="$F05_OUT:$F05_LIB/*"
bash tools/st-runtime/f05/compile.sh
node tools/st-runtime/f06/reference.mjs "$ST_DIR" "$JSR_DIR"
node --test tools/st-runtime/f06/injections.test.mjs
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore me.rerere.rikkahub.data.st.runtime.DynamicPromptsTest
python3 tools/st-runtime/f06/positive.py
node tools/st-runtime/mvu-browser.cjs --f05
node tools/st-runtime/mvu-browser.cjs
bash tools/st-runtime/u2/test.sh
python3 tools/st-runtime/u2/database.py
python3 tools/st-runtime/u2/restore.py
node --test --test-isolation=none tools/st-runtime/*.test.mjs
```

## 证据边界及下一次 Android 验证

positive.py 临时抽取当前斜杠分支、聊天宿主方法、世界书实际匹配和组装函数，以及冻结读写和 tick 决策。扫描只插入上下文采样，固定离线助手、外置书、配置和指纹，省略向量服务与 Android 事件传输。浏览器运行实际运行时 JS，通过测试桥把主帧别名映射为 JVM 文档的 UUID。独立编译真实 Store、GenerationHooks、GenerationLoop、快照、请求转换及 Provider。由夹具驱动 start、park、take、close，不包含完整 ChatService、ChatPage、Android WebView 或 Koin。JDBC 安全回归与动态请求夹具分别执行，未做一次真实端到端 Room 差分。没有构建 APK 或调度 CI。

独立审查后建议使用合成卡和回环 Provider 集中验证以下项目。

1. 编译真实 Android 调用点并检查 R8 后桥方法。主文档、同源辅助帧、独立 Panel、未就绪、重建、A→B→A、旧帧卸载。验证 bind、监听发布、拒绝无凭据入口及无同步桥重入。
2. 输入框命令后正常发送，在 AFTER_COMMANDS 异步新增和撤销。复测失败、超时、取消、迟到、同 id 覆盖和无监听直通。对照世界书匹配、F05、HTTP/SSE 和 Provider 角色设置。
3. 实际预设、示例、历史裁剪、续写预填、重生成、多工具审批及暂停时切换会话、停止或杀进程。确认同轮没有重复推进计数，未恢复旧文档的 once。
4. 使用相同原始历史的有无动态项对照，比较落库节点、分支 UUID、Swipe、变量、FTS 及 F04 回执顺序，只允许正常生成自身的变化。重启后确认无动态行残留。复核慢脚本与大型扫描成本，另行处置世界书预算。
