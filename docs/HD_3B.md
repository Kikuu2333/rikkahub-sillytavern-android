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

## HD-3B.2 独立审查修订

在 `review/hd-3b` 的 `8c845a30f5fcf446aa05b0fb32d2016755f8015b` 上追加。上文保留 HD-3B.1 当时的行为与证据。以下内容更新窗口归属、发送行插入时点和快照对文档的依赖。正式分支、调查分支和三个固定参考版本沿用页首记录。候选等待独立审查。

### P01 迟到 filter

`tools/st-runtime/f06/late.test.mjs` 使用真实 shim、受控计时器和 Promise gate。先让 A 的 filter 挂起，放行并行的有效项，触发 1 秒期限后切换 run、重绑全局函数，再释放旧函数。测试分别尝试新增 leak、按 id 删除 protected 和调用旧句柄。目标代次另有 protected=keep。将实际发出的编辑附在这条独立种子后，用 `owner-probe.kt.in` 把帧别名映射为原生分配的 UUID，逐条经生产 InjectionDocument.edit 及 InjectedPromptStore.claim 核对。

|顺序|3B.1 实测|3B.2 实测|
|---|---|---|
|A→B、A→B→A 新代次|两个目标都收到新增和删除，Store 只剩 leak=late|两次迟到写序列均为空，Store 只剩 protected=keep|
|同会话下一轮窗口已结束|旧函数仍能登记 late|拒绝，仍只有原登记|
|同会话与新 filter 交错|新求值窗口本身已能挡住编辑|旧结果不回填，新 filter 正常返回，保留 protected|
|纯命令或全部 filter=false，审批暂停后关闭文档|两者恢复校验都失败|两者均可恢复，分别只有命令文本和空扫描视图|

- `shims/inject-shims.js` 把当前批次收集期与 JS 函数寿命分离。达到期限后停止收集，保留此前已完成的严格 true。原生单次交换仍限 1.5 秒。未结束 token 留在该文档的集合中，只有函数真正返回或抛错才移除。重复批次不再启动同 token，其他有效 filter 仍能完成。
- 裸全局调用无法可靠归属。集合非空时同一 JS 环境的动态登记、显式删除及活句柄删除统一拒绝。旧帧句柄也不能触及替换项。若此时收到下一轮 AFTER_COMMANDS，直接回空批并对该阻塞期警告一次。**代价是无辜脚本也暂时不能编辑**。永久不结束时要销毁并新建 JS 文档才能恢复该环境的写能力。仅切换聊天、重绑、abort 或 pagehide 不解除保护。未把超时当成 JS 取消，也没有长期持有宿主锁。只覆盖返回的 Promise 生命周期，无法追踪函数已结束后独立安排的任意定时任务。
- `InjectionDocument.kt` 与 `TavernRuntimeManager.kt` 返回实际接收结果。窗口失败、桥拒收时 JS 清理临时 token。桥已接收后协程取消、过期或整批因失效帧拒绝时由原生退回 token。清理不删除已替换的 Store 版本。
- `DynamicPrompts.kt` 仅在有效 JS 项参与扫描或发送时跟踪其文档。未参与的候选仍保留本次 once 认领和终态比较。审批仍核对消息 UUID、工具 id、名称和输入，以及会话、助手和实际来源。ChatService 的 park、take、finally 和停止清理路径未改，ConversationSession 清理仍会关闭暂停对象。有效 JS 来源失效仍取消请求。
- Chromium 实测新 iframe 首装时曾缺少 `_bind._injectPrompts`，另见旧 filter 经 setExtensionPrompt 被桥拒绝后仍改写本地镜像。`runtime.js` 先准备子帧别名表，镜像赋值移至动态 API 接受操作后。复测裸函数、TavernHelper、两个 _bind 别名一致，帧拆卸后拒写。真实计时器超时后旧操作既不发编辑也不留镜像，结束后新登记和删除均可用。镜像不承担原生事务回执。独立 Panel 的 openTavernEvents 及 hooks(key) 仍因非主 WebView 或 panel 标记拒绝，缺凭据时不借用活动会话。此项为源码核对，待 Android 验证。

### P02 动态发送行与真实历史

使用同一组主提示、助手 REPLY、用户 PLAYER，加深度 1 作者注释。宏列顺序为 lastUserMessage、lastCharMessage、lastMessage、input、allchatrange。注释位置从 0 计。首轮按主提示 UUID 找回实际展开结果，并核对真实用户 UUID 是否为冻结键。各组独立聊天，避免冻结缓存掩盖故障。

|深度 0 注入|3B.1 宏输出|旧注释位置|旧冻结键正确|
|---|---|---:|---|
|无|PLAYER / REPLY / PLAYER / PLAYER / 0-3|2|是|
|USER|D-user / REPLY / D-user / D-user / 0-4|3|否|
|ASSISTANT|PLAYER / D-assistant / D-assistant / PLAYER / 0-4|3|是|
|SYSTEM|PLAYER / REPLY / D-system / PLAYER / 0-4|3|是|
|三角色|D-user / D-assistant / D-system / D-user / 0-6|5|否|

修订后五组均为 **PLAYER / REPLY / PLAYER / PLAYER / 0-3**，注释位置 2，冻结键为真实用户 UUID。发送行仍保留各自角色、顺序及 synthetic 标记。未伪造可见前缀，未修改静态 isInjectedBlock 规则。

1. PromptInjectionTransformer 在关键词扫描前调用 PlaceholderTransformer.prepareDynamic。用 GenerationLoop 给出的裁剪后聊天 UUID 选取上下文，按实际 MacroEngine 展开有花括号的有效文本。DynamicPrompts.renderOnce 保存该操作的文本，扫描和插入共用，后续步骤不重算。普通无动态路径不构造该上下文。
2. 静态世界书、作者注释、宏冻结和消息展开先完成。发送专用动态行推迟到 PlaceholderTransformer.transform 末尾插入，仍早于后续转换及 F05。原本的真实历史选择、深度锚点和楼层计算不再被动态行直接改写。由动态扫描实际激活的静态书项仍按原规则处理。动态文本自己的 allchatrange 以扫描前裁剪的两条聊天行为 0-1，静态上下文含主提示和注释的 0-3 保持原义。
3. 旧版扫描收到字面量，发送端 lastUserMessage 会读回含自身宏的动态 USER。修订后 `SEND-{{user}}-{{char}}-{{lastUserMessage}}` 两边均为 `SEND-Bob-Alice-PLAYER`。实际外置书匹配 BOTH_HIT 和 SCAN_HIT，仅扫描的 SCAN-PLAYER 没有发送，仅发送的 ONLY-Bob 没触发 BAD_HIT。
4. 对同一操作重复组装、改变昵称、追加工具行，三条有效宏文本累计只展开三次，既不扫描也不发送的第四条不执行。原消息、工具、UUID 及 mvuData、mvuRevision 保持相等。旧组合样本中简写 ++ 把 x 从 7 改成 8，并提交一次设置。修订后 `{{incvar::x}}/{{setvar::x::99}}/{{.x++}}/{{getvar::x}}` 的读值为 `7//7/7`，可变后端写入和设置提交均为 0。
5. 动态宏采用只读策略。沿用现有变量读取，命名写宏受 allowVarMutations 限制，简写运算另受只读 MacroVars 限制。未实现写宏顺序、嵌套副作用、跨扩展变量域一致性等完整语义。F07/F09 后续须分别验证 scan-only、双用途和 send-only 的变量依赖、读后写和失败重试，再决定写入契约。未改变普通历史宏、静态注释、无关脚本或正则。仍只覆盖上文列出的前台入口，不扩展后台、Panel、quiet、genraw 或斜杠闭包。

### 变更与复核入口

|提交|变更|
|---|---|
|`9ba82efb945dcba5b6ee6367a93792460702362b`|P01，inject-shims.js、InjectionDocument.kt、TavernRuntimeManager.kt、DynamicPrompts.kt、DynamicPromptsTest.kt、late.test.mjs、owner-probe.kt.in|
|`e212daa6ee6f1baf82b8bbbb168ea37fa55b1ccf`|P02，PromptInjectionTransformer.kt、PlaceholderTransformer.kt、DynamicPrompts.kt、macros.py、macro-probe.kt.in 及审批回放|
|`3afe262e6116952c47efce5d37373fefb98ffe87`|窗口边界复核，runtime.js、inject-shims.js、positive.py、positive.cjs.in、realm.js.in|

沿用上文 F05_LIB、F05_OUT、MVU_TEST_CP 及编译步骤，再运行以下专项。旧版本命令会验证能观察到旧故障，退出成功表示复现成立。旧 shim、Store、文档、操作和相关转换器均由 git show 读取，不切换工作树。

```bash
node --test tools/st-runtime/f06/*.test.mjs
python3 tools/st-runtime/f06/macros.py --before
python3 tools/st-runtime/f06/macros.py
python3 tools/st-runtime/f06/positive.py
```

`macros.py` 使用实际 MacroEngine、PlaceholderTransformer、AuthorsNoteTransformer 和外置书 transformMessages、isTriggered。移除 Android 显示标签，替换 Koin、设备 API 和设置存储为离线环境，计数点在临时源码中。计数覆盖宏引擎调用、可变后端 set/delete 以及设置提交。合成数据不含内置角色书。直接复用同一快照重复组装是宏层测试。实际网络重试、工具和审批另由 positive.py 的无宏标记场景验证。该夹具从 PlaceholderTransformer 取回移动后的插入表达式，省略中间的设备依赖阶段。没有把两套证据当成完整 Android 调用链。

### 后续 Android 集中验收

|场景|应核对的结果|
|---|---|
|主窗口和实际脚本 iframe，Panel 无令牌|裸 API、TavernHelper、_bind 一致，拆帧及独立 Panel 拒绝写入，确认 WebView 桥的 Boolean 回执|
|异步超时、同会话下一轮、A→B→A、永久等待、完整重建|旧函数登记、删除和旧句柄不能写新版本。未结束时原生生成可继续，文档重建后新调用成功|
|多帧暂存后拆帧、取消和超时|无半批登记，宿主待处理数归零，临时回调可清理|
|审批暂停和恢复、停止、替换工具、关闭文档|有效 JS 输入随文档失效，纯命令仍按会话及工具身份恢复。核对 once 不重复、不误删新版本|
|真实预设和作者注释、混合注入、续写、重生成|用回环 HTTP/SSE 对照世界书关键词、消息角色及位置、真实用户冻结键、工具参数、插件遮蔽和变量写入次数|
|保存并重启|对照 Room 原始节点、Swipe、选中索引、变量与消息事件，确认发送行未落库。未执行真实设备持久化差分|

### 局部验收结果

|范围|实测及限制|
|---|---|
|F06 Node|固定 ST 和 JSR 的 reference.mjs 通过。原 6 加新增 6，12/12。包含迟到新增和删除、旧句柄、跨代、同会话新轮、交错、永久等待、文档替换、并行有效结果及拒收清理|
|生产 Kotlin 与宏对照|独立原 60/60，DynamicPromptsTest 8/8，含无监听和无 filter 时 1000 次空操作及 1000 次纯命令，JS 调用 0。旧版故障与修订版对照均符合上表，MacroEngineTest 与 AuthorsNoteTransformerTest 合计 57/57|
|Chromium 与回环请求|原 F05 15 组、F06 正向 15 组通过。流式和非流式重试各 1 次 Hook、3 次 Provider。工具和审批各 2 步、2 次请求，中止 0 请求。新增脚本帧、迟到镜像断言通过。独立 Chromium MVU 通过，含 B15 旧写入拒绝及事件回执|
|数据安全及关联测试|DataLossPreventionTest 4/4，CustomThought 与 Provider 等 190/190，会话与恢复 21/21，注册表 14/14。文件 SQLite 17 类异常拒写且原始行相同，FTS 回滚、跨连接、过期写入、并发及重开 67 行 134 分支通过。恢复预检 34 个本地及 5 个上游布局通过，10 类不兼容输入拒绝|
|原 Node 全量|117/118，唯一失败仍是 native-events.test.mjs 第 117 行的旧保存源码检查。保留原断言|
|已知限制|[U-R02 对照](HD_U3A_1.md) 保留。未改动外置书预算逻辑与原失败断言，未重跑该 Android JVM 用例。未处理 Q01，未开展 F07–F10|
|范围|相对 3B.1 的 git diff --check 通过。未调度 Android CI、长历史矩阵、APK 或付费模型。未修改正式分支、上游、安全机制及存储代码|
