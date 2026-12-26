# HD-4F.2.2B · F14.1 斜杠命令受理与执行生命周期

候选分支 [review/hd-4f-2-2b](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/review/hd-4f-2-2b) 仅处理 F14.1，等待独立源码复审。继承 [HD-4F.1.1](HD_4F_1_1.md)、[HD-4F.2](HD_4F_2.md)、[HD-4F.2.1](HD_4F_2_1.md) 和 [HD-4F.2.2A](HD_4F_2_2A.md)。不构建 APK，不合并，不启动下一单元。

## 基线与变更

初始工作区没有仓库。克隆指定分支后，工作树、索引和未跟踪文件均干净。本地和远端均无同名 2.2B 分支。`git ls-remote --heads`、`git merge-base --is-ancestor` 和提交图核对如下。

| 远端分支 | 开始时完整 SHA | 关系 |
|---|---|---|
| review/hd-4f-2-2a | `b162d3c86451a5cd223282972c7145008ffbaad9` | 直接从该 R3 提交创建候选 |
| fix/mvu-compat | `1b214b1e2c05ecb26d0f7808e1125d62dc495af2` | review/hd-4f-2 的祖先 |
| review/hd-4f-2 | `7dba7da722892d8c96b36acff6a393ec9e70a989` | R3 的祖先 |
| test/hd-4f-2-1-release | `0621b75a362ed99cf9615c8d384ab933e7385cd2` | 与 R3 的共同祖先为 7dba7da72 |
| test/hd-4f-2-2a-r3-release | `624ca767e853516f4602628957df58cd21fa3e10` | R3 的构建后继 |

- `0fb1b5f6edb308b8f251dab5121d37e02520a68e` 修改 TavernRuntimeManager、TavernEvents、ChatPage、ChatSlashHost、ChatVM 和 ChatService。两个构建分支的配置都没有进入本分支。
- `a952d9fc2a9e1a93db36b774ce9202bc059a6dc6` 增加 `tools/st-runtime/hd4f2/slash.py`、`slash.kt.in` 和 `slash.cjs`。
- 最后一笔仅提交本记录。可用 `git log -1 --format=%H -- docs/HD_4F_2_2B.md` 核对，完整 SHA 与推送后 refs 见交付报告。

## 生产调用链和检查点

以下行号指本候选。物理停放可以保留同一 WebView 和文档。导航、注销、运行时换代和会话替换具有独立的失效条件。

1. `shims/util-shims.js` 第 160 行的 triggerSlash 固定变量端口和启动监听器标记，异步执行前检查帧。`runtime.js` 第 803–851 行生成 requestId，将 finish 放入当前窗口的 Map，携带 variableKey 和时限调用 panelCommand。绑定入口使用 120000 ms，普通面板默认 5000 ms。桥返回 true 只说明已排队。绑定入口遇到失败回执抛错，triggerSlashAsync 保留原结果对象。完成或超时删除等待项，重复回执无效。
2. `HtmlWebViewBlock.kt` 第 624–629、718 行构造并注册 panel 桥。`TavernRuntimeManager.kt` 第 3100、3288–3309、3527 行固定构造时的 panelOwner、调用时的 RuntimeBinding 和文档键。主框架使用原 WebView 与有效 hooks 键。panel 还检查注册、聊天和 messagePort。detach 将 attachment 清空，attach 总是生成新对象。导航更新 panelKey，`PanelMountState.retire/release` 注销 WebView。A→B→A 也无法通过原 binding 的引用比较。合法 Swipe 只完成结构选择，后续调用仍要重新受理。
3. `dispatchPanelCommand` 第 2440、2555–2594 行捕获来源、runner、原 TavernInbox 和 epoch。异步 slash 在 runtimeScope 的 IO 协程复核权限。`ChatPage.kt` 第 483–495 行在解释器首段前再次核对原 VM、就绪状态和完整 attachment 凭据，至此受理。`ChatVM.isSlashSessionCurrent` 与 `ChatService.ownsSession` 比较 VM 持有的原 session.state 和管理器当前实例的 StateFlow 引用，不为检查创建会话。`TavernInbox.captureEpoch` 允许同代首次 open，reset、close 或换收件箱都会使原运行失效。主运行时导航可能早于面板销毁。
4. `StSlashExecutor.kt` 第 203、285、482 行保留同步语法解释器、命名参数、宏和错误短路。带 startupListener 时仍由 startupHost 拒绝五种插入，避免监听器等待依赖自身完成的初始化。`ChatSlashHost.kt` 第 63–70、144–174 行只将 messages 用于插入与触发。IO 工作线程等待插入 Deferred，异常退出时取消未完成的回执。同步 JavaBridge 不等 Room，旧入口仍受线程与凭据约束，未得到跨挂载权限。
5. `ChatService.kt` 第 850–918 行由 `ConversationSession.startCommand` 在锁内登记并启动惰性任务，生成忙时拒绝抢占。插入前后核对有效性，按需等待原 TavernOperation 的 MVU 初始化，维持 5000 ms 上限。按角色处理持久化文本，构造新消息和节点 UUID，在当前快照确定 at 位置。`saveCurrent/saveConversationLocked` 保留 saveMutex、历史归属、已提交戳、救援和消息代次、NativeEdit 兼容性及 reserveCommit。事务末端仍检查 valid 与原调用协程取消状态。
6. 事务返回后在原会话发布 UUID 增量并 recordCommit。已在事务内外使用的 NonCancellable 交接及事件回执顺序保持不变。committed 回调检查节点，`TavernOperation.insert` 按节点去重，向原 epoch 投递事件。`published && valid()`、宿主 await 后检查仍在。单独 /send 到此结束。管线在插入成功后才进入 /trigger，成功表示已启动独立生成 Job，后续模型及启动过程中遇到的异步错误仍走原服务。整条脚本完成后才返回 panel 回执。
7. `ack` 第 2456–2474 行在主线程投递前核对原 slash 文档及来源 WebView，执行 JS 时再比对原变量键，覆盖排队后发生导航的窗口。回执不依赖原 attachment。文档已经消失时丢弃回执，不转发或补发。事件收件箱与 JS Promise 是两条不同的通知路径。

## R3 负对照与修复范围

首次修改生产代码前已在 R3 上运行三处屏障。最终探针可用 `--r3` 通过 git show 读取固定 SHA 再现。测试只改变 attachment，原文档、绑定、会话、运行代次和时钟保持有效。以下写入为内存事务替身确认的提交数，事件为真实 TavernInbox 所取的对应消息事件。生成数计至进入生成处理方法。

| 屏障 | R3 实测，提交 / 事件 / 生成 | 候选实测，提交 / 事件 / 生成 |
|---|---|---|
| B03 初始化检查中 detach，保持停放 | 0 / 0 / 0，Check failed. | 1 / 1 / 1，成功 |
| B04 updateNativeEdit 替身内 detach 并 reattach | 0 / 0 / 0，Expired edit | 1 / 1 / 1，成功 |
| B09 单独发送，事务提交后、交接前重挂载 | 1 / 1 / 0，Insertion expired | 1 / 1 / 0，成功 |

R3 将 attachment、deadline 和文档有效性合为一个 variables 闭包。从桥受理到宿主 active、MVU 等待后、Room 事务末端、提交后和宿主等待返回都复用该闭包。原 attachment 即使重新挂载也不会恢复。由此可分别在第 866、3321、889 行对应检查处确定性复现失效。入口前失效还可以直接返回 expired document。没有历史真机 Kotlin 堆栈，不能据此认定设备上的唯一失败位置或证明当时已经提交。

每次异步调用单独构造 SlashAccess。messages 固定 runner、运行和文档，检查原 launcher 是否取消及原生单调时钟 deadline，宿主同时校验 VM 会话实例。正常结束的 launcher 允许已启动的生成任务完成入口检查，取消的 launcher 不允许。权限只沿本次解释器的插入和触发回调传递，不进入 JS、缓存或后续独立调用。没有文本去重、全局任务表或自动重放。deadline 仍按 1000–120000 ms 限定。JS 定时器与原生时钟各自起算，Promise 超时不会自动取消原生任务。

- 尚未受理时，桥内旧 lease 在恢复后仍被拒绝。已受理未提交时，真实失效、取消、超时及事务冲突会阻止写入和后续生成。
- 已提交后仍按原提交契约交接。文档销毁造成无法送达，原写入不会被撤销。提交后超时或取消可得到管线失败或无结果，已提交的消息可能仍然存在。旧接口没有单独的部分提交状态，失败不能作为安全重试的依据。进程终止、Room 与变量文件的跨存储原子性、任意外部重发的跨进程恰好一次均无保证。
- F17 的草稿版本、显式发送、输入所有者和 P03 冲突处理继续依赖原 attachment。/fill、/setinput 在实际编辑处检查当前输入所有者和严格凭据，代写草稿的回调也复核。管线前段已提交不授予后段草稿权限。原生发送一经受理仍按队列语义处理。
- R03 的原始绑定、F14.3 的结构身份和相对地址、F19 只读聚合未改。未调整 F06 扫描、F07 变量隔离、F09 冻结、F10 完成步骤交接、F12/F13 脚本生命周期或 R02 所有者规则。面板缓存、停放策略、MVU 核心、P04 的等待和拒绝规则均保留。

## 专项回归

在仓库根使用 F05 独立类路径。`bash tools/st-runtime/f05/fetch.sh` 下载依赖到仓库外的 F05_LIB，`bash tools/st-runtime/f05/compile.sh` 编译到 F05_OUT，MVU_TEST_CP 由该目录和 F05_LIB 下各 jar 组成。运行 `python3 tools/st-runtime/hd4f2/slash.py --r3` 取得三个预期失败回执并通过负对照断言，去掉 `--r3` 运行候选。最终为 **42/42 个 JVM 场景，另有 1/1 组 Node 双上下文回执验证**。

`slash.py` 明列提取区间，保留生产桥的 document、accepts、panelCommand、dispatch 中草稿、发送和 slash 分支，ChatPage 的 runner，宿主插入、触发、setInput，VM 委托，ChatService 插入、触发和 saveConversationLocked 的 NativeEdit 事务分支。复用实际解释器、PanelDraft、ConversationSession、patchMessages、GenerationMessageTargets、TavernOperation 和收件箱。通过 StandardTestDispatcher 控制受理，手动排空主线程队列，使用初始化、事务前和提交后钩子改变状态。不靠随机 sleep。真实 MVU 挂起和 Deferred 屏障另见 messages.sh。

WebView、挂载通知、主线程、时钟、设置、正则、存储和模型用替身。输入编辑在 Unconfined 下执行。测试把一次事务成功返回写入独立的内存快照并推进戳，核对快照、会话、事件中的 chat、node、branch 和次数。未执行 Room SQL、仓库原生基线扫描、真实 Android 缓存或远端 Provider。生成入口用固定回复和真实输出槽合并，另由 messages.sh 检查 GenerationLoop 与记录 Provider。`slash.cjs` 使用 JVM 实际生成的回执 JS 和 runtime.js 的命令片段。此处的 VM 上下文与 Chromium DOM 回归分开计数。

| 编号 | JVM 数 | 已核对行为 |
|---|---:|---|
| B01 | 1 | /send 保存 name，1 次插入尝试、1 次提交、1 个消息事件、0 次生成 |
| B02 | 1 | 事务前尚无回执或生成，生成入口可见已提交用户消息，提交、事件、启动各 1 次 |
| B03、B04 | 2 | 初始化时停放、提交前重挂载均得到有序成功结果，见负对照 |
| B05 | 2 | 入桥后换 lease 或停放中入桥再恢复，均拒绝，0 次事务尝试 |
| B06 | 2 | 导航换键和注销后无写入、无旧回执 |
| B07 | 8 | A→B→A、助手换代、VM 清理、事务中及首次插入前同 UUID 新实例、runner 更换、收件箱更换、同箱换代均阻止提交 |
| B08 | 5 | deadline 到达、取消插入 Job、取消 launcher、事务抛错、存储戳冲突均 0 次提交、事件、生成 |
| B09 | 2 | 提交后重挂载、成功回执已经排队时 detach，保持 1 次提交及成功结果 |
| B10 | 4 | 提交后换键或投递前换键不串线。提交后超时或取消保留 1 次写入和事件，管线失败，0 次生成 |
| B11 | 1 | patchMessages 选择第二个 Swipe，重新挂载后发起管线，提交前再重挂载。保留两个开场分支，当前序列 opening → choice → reply，3 节点、4 个消息 UUID 互异 |
| B12 | 1 | 两调用方连续 3 次相同文本各提交一次，回执按来源区分。另在两个 JS 上下文制造相同 requestId，换键窗口不接收，重复回执不结算第二个 Promise |
| B13 | 4 | sendas、sys、nar、comment 在事务前重挂载，各 1 次提交和对应角色事件，0 次生成 |
| B14 | 6 | 管线内 fill、setinput 旧 lease 和替换的输入所有者均拒绝，保留前段写入。排队的草稿和显式发送在换主、重挂载、手改后拒绝，新凭据有效 |
| B15 | 1 | 初始化监听器插入被拒，0 次事务尝试，随后正常调用成功一次 |
| B16 | 2 | echo 与 pipe 宏返回 first-last，缺参短路。忙时 send 和 trigger 都不抢占已有 Job |

一次 B11 中性样本的 chat 为 `ad58db88-67f7-4e77-82a5-baf188d7ca43`，generation 为 1，原节点 `da413336-5991-4530-8f2e-e53a24b72c31`。Swipe 从 `9ca0281b-c55c-4c53-807b-28c3a1bb465f` 切到 `e6611c18-b7f8-40d1-ba18-b988939d7d4f`。用户消息 `f3bf23b8-31b8-4def-a7b6-dfba87dc7ba6`，助手输出 `d05f28d2-93eb-4ffe-ba16-8f0a8a89c39d`。每次运行重新生成身份。

## 既有回归与环境

各组存在交集，以下不合计。Node 24.22.3，系统 Chromium 156、Playwright、JDK 21、Kotlin 2.4.21。F05 独立类来自 R3，专项直接编译各版本的 TavernEvents、PanelDraft 和解释器，messages.sh 也从工作树编译 TavernEvents 与 ConversationSession。楼层夹具按 HD-4D 在仓库外准备固定的公开 JSR 49d19ce4 源码与四项 Node 依赖。

| 命令或范围 | 本次结果 |
|---|---|
| `node --test tools/st-runtime/*.test.mjs tools/st-runtime/hd4f2/draft.cjs` | R3 及候选均 **163/164**。唯一失败为 native-events.test.mjs 第 117 行，从 AssertionError 开始的输出完全一致。静态正则仍期待 insertConversation(toSave) 和 updateConversation(toSave) 旧调用。保留原测试和生产存储实现 |
| `node --test tools/st-runtime/message-data.test.mjs` | 105/105，含 F14.3 38/38、F19 1/1、R03 2/2 |
| `node --check` 和 `git diff --check` | 14 个 JS 文件通过。覆盖 runtime.js、util-shims、native-events、variable-port、message-data、5 个顶层 test.mjs、draft、slash、browser 和 mvu-browser。差异空白检查通过 |
| `node --test --test-name-pattern='P03\|P04' tools/st-runtime/hd4f1/browser.cjs` | R3 4/4 |
| `node --test tools/st-runtime/hd4f1/browser.cjs` | 第一轮与编译并行 30/32。R02-03b 发布约 5.1 秒后进入 bundle 回退，R02-05 在 15000 ms 等待超时。停止竞争性编译负载后原命令 32/32，03b 为 A、05 为 bundle，P04 通过。浏览器脚本与生产资产和 R3 无差异，按负载敏感结果保留记录，未改超时或断言 |
| `node tools/st-runtime/mvu-browser.cjs` 默认及 `--f19`、`--f07-panel`、`--f07-page` | 4/4 命令成功。默认组拒绝 B15 旧写，F19 三分支最终值 [10,11,2]，保留 R1 地址复用验证 |
| `bash tools/st-runtime/hd4f2/messages.sh` | R3 和候选通过。draft CAS、M02–M10、V04、P02 和连续替换。初始化失败、失效及 SQL 错误 0 写入，成功 1 次写入和 1 次 Provider 请求。8 种生成类型与流式组合各 3 次重试场景请求 |
| `python3 tools/st-runtime/f06/macros.py --f07 --f09` | 晚绑定 6/6，JUnit 59/59、25/25，变量跨入口、M01–M04、I03 和 F09 M01–M08 通过 |
| `python3 tools/st-runtime/f06/macros.py --f08 --f10 --floors` | 退出 0。草稿、楼层重开、V01–V07、P01/P02、save、restart、interrupt（预期 73）、recover 通过。P01 预览取消写入/保存 0/0，其余四组 3/1。V02 版本 29 保持，V03–V05 各增加 3。原非法正则和主动取消日志保留 |
| `python3 tools/st-runtime/hd4f1/bridge.py` | R08–R10、R22 与 F11 通过 |
| JUnitCore | RuntimeBinding、TavernMessageData、TavernEvents、GenerationHooks、DynamicPrompts、ConversationSession、ConversationSessionDraft 七个 Test 类 87/87 |

探针开发中曾遇到 Kotlin 匿名对象类型被推断为 Any、代理未实现 expandMacros 和命令行参数读取错误，均在夹具内修正后完整重跑。外部 npm 默认缓存不可写，改用工作区缓存。没有因这些错误调整业务预期。

### Kotlin 编译和验证限制

首次 Gradle 尝试在配置阶段因默认 .android 目录只读而失败。把 ANDROID_USER_HOME、GRADLE_USER_HOME、JDK 和 SDK 放在仓库外的工作区后，`:app:compileDebugKotlin` 成功，116 项中执行 112 项，4 项为最新。最终使用 `--offline` 复核成功，116 项中执行 1 项，115 项为最新。最终 messages.sh 再次通过，使用其新编译的 TavernEvents 和 ConversationSession 置于类路径首位，JUnit 再次通过 87/87。

沿用历史编译办法。Corretto 21、Gradle 9.6.0、SDK Platform 37.0 和 Build Tools 36.0.0。仓库外 init 脚本在 application、library 的 finalizeDsl 中将 externalNativeBuild.cmake.path 置空。使用 `--max-workers=2 -Pkotlin.compiler.execution.strategy=in-process -x :web:buildWebUi`，未改仓库构建文件。仍有 platform-tools 缺失、签名因子占位、12 个 CI 生成的 JS 引擎缺失、Kotlin 及 Gradle 警告。未验证 NDK、网页构建、优化 Release、R8、APK 或 instrumentation。未运行外部 MVU 版本矩阵。

## 后续集中真机建议

1. 用中性双 Swipe 开场，在桥接收、IO 受理、初始化、事务末端、提交后和回执投递处分别设可控屏障。区分同一面板停放、恢复、导航和实际销毁。记录不含正文的请求 ID、文档代次、节点及分支 UUID、提交戳、事件与 Provider 计数。冷启动从 Room 重开，再核对选中开场、用户行和独立回复归属。
2. 在 A→B→A、同 ID 会话清理及主运行时重建时放行旧命令，检查旧回执未送入新页面，已提交部分不重放。分别验证显式发送、混合草稿管线、玩家手改和 P04 监听器。
3. 结合真实复杂开场、状态栏和跨会话场景集中观察。重点补充物理 WebView 缓存行为、真实 SQL 冲突与断电窗口、回执时序、端到端生成观察。R3 遗留的压缩前缀、offset 及桥调用次数和载荷仍属非阻断性观察限制。

本次交付止于 HD-4F.2.2B 候选。真机范围与独立复审结论另行记录。
