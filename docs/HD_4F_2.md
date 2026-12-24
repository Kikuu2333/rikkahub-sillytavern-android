# HD-4F.2 消息完整性、输入桥接与焦点退场

本阶段是供独立审查的候选。未构建 APK，未动正式分支、测试构建分支、包名、签名、数据库版本及依赖，未实施 F15/F16。

## 版本与范围

| 引用 | SHA |
|---|---|
| fix/mvu-compat | 1b214b1e2c05ecb26d0f7808e1125d62dc495af2 |
| review/hd-4f-1 开发基线 | b39896e12a8db0c82b449e3e1953ec545e18492b |
| 基线最后业务提交 | b8022432b7c153e78b81bc922a26501e27c6b153 |
| test/hd-4e-1-release | c3bc79bc089f021e2269acea3500827f85f189a3 |
| review/hd-4f-2 最终代码及测试 | eb8a55ce0f40ef3c083c182b14e0111c32e9c84c |

起点工作区干净，远端三条分支匹配。正式分支是开发基线的祖先，测试构建分支与开发基线的共同祖先为 bd84052fd9996b09cd9476eafadc4ceab56fd453。由 b39896e12 单独建分支，未继承测试构建配置。记录提交追加在代码之后，含本文件的交付提交用 `git log -1 --format=%H -- docs/HD_4F_2.md` 核对，远端 HEAD 在交付报告中列出。

## F18 焦点重入

已知真机栈从 AndroidViewHolder 移除进入 View 焦点搜索，经 LazyList 再入 subcompose。未知被拆除的具体 View。未在本环境复现该崩溃。

- 对照 AndroidX [346392106](https://issuetracker.google.com/issues/346392106)、[435544101](https://issuetracker.google.com/issues/435544101)、[469958424](https://issuetracker.google.com/issues/469958424) 以及 [569ed71](https://android.googlesource.com/platform/frameworks/support/+/569ed71ef169bd4428af782967de0f966b8271de)、[76508c6](https://android.googlesource.com/platform/frameworks/support/+/76508c6c66db37a4d103756e61b91be76e24cd21)、[749a0e8](https://android.googlesource.com/platform/frameworks/support/+/749a0e8f7c3769659935ba441d5b1577aaaae520) 的调查线索，以本版本源码为判断依据。
- 用 Gradle 9.6.0 和 JDK 21 分别执行 `:app:dependencyInsight --configuration releaseRuntimeClasspath --dependency androidx.compose.ui:ui-android` 及 runtime、foundation 同名坐标。三者均解析为 **1.12.1**，BOM 2026.09.00。原配置缺 NDK 28.2.13676358 和许可。只在外部 Gradle 初始化脚本的 application/library finalizeDsl 中将 externalNativeBuild.cmake.path 置空，关闭可选 Firebase。没有改仓库构建文件，没有解析优化 APK 内部版本。
- 核对 ui-android 构件及源码，ComposeUiFlags 的可写静态字段默认 true。AndroidComposeView.requestFocus 在当前默认组合下由 bypass 分支回到 requestFocusCurrent。Application.onCreate 在 super 之后、启动业务初始化之前设 false。检查 AAR 与应用规则未见该字段的强制常量假定。未验证 R8 输出与进程更早的初始化，开关影响整个应用，需检查键盘、方向键和无障碍回归。
- FocusedInteropRemovalTest 在 Activity 创建前分别切换开关，验证 EditText 已附着并真正获焦，再从 LazyColumn 删项并断言脱离。每种配置单独启动进程。保留面板缓存、焦点能力和物理拆除顺序，未改 Haze，未吞异常。未确认额外的宿主拆除缺陷。
- 独立 Kotlin 2.4.21 + Compose 编译器编译复现用例通过。Gradle 编译时还排除了无关的 `:web:buildWebUi`（pnpm 失败）。主模块首次通过，测试模块暴露原有 CustomThoughtUiTest 缺少必传 regexChatRow，给普通助手文本传 true，未改任何原断言。最终代码在上述临时条件下运行 `:app:compileDebugKotlin :app:compileDebugAndroidTestKotlin` 成功（198 项任务）。这只证明 Kotlin 编译，未执行 instrumentation，createComposeRule 弃用警告仍在。

## F14 开场、斜杠与消息归属

旧实现的确定性负对照把插入 Job 停在提交前，按旧 trigger 的取消顺序得到写入 0 次。真实 GenerationLoop 在末尾是助手时，非流式 NORMAL 得到一行 `<form>choose</form>ok`。两种机制可以分别发生。它们没有证明旧设备每一次网页重现都由这一竞争造成。

- JavaScript 使用现有异步 panelCommand，回执仅返回来源 WebView。宿主在 IO 上运行同步语法解释器，插入命令等待 Deferred，主线程与同步 JavaBridge 不等待数据库，旧同步入口遇到依赖回执的插入会明确拒绝。上下文 generate 也走绑定通道。原生脚本入口用可中断的 IO 工作线程。普通管线返回值、命名参数、宏仍经 StSlashExecutor。
- 插入和触发在会话锁内注册惰性任务，忙时拒绝抢占。先等当前文档的 MVU 启动结果（仅需要 MVU 时，沿用 5 秒上限），再建消息。用现有 saveCurrent/NativeEdit 的 Room 事务、存储版本及提交前身份检查，提交后合入 UUID 增量并发布一次事件。失败、取消、失效或冲突会中止插入管线。单独 /send 不生成。/trigger 成功指已启动生成，后续模型错误仍走原服务。绑定的 triggerSlash 默认上限 120 秒，普通面板命令 5 秒，调用方时限在原生端限于 1–120 秒，过期后授权检查拒绝新写入，已提交内容不撤回。
- 请求组装后才选择输出目标。首步 NORMAL、REGENERATE、SWIPE 不复用历史助手，重试共享同一输出 UUID。再生成由原始目标槽和截短输入决定分支。CONTINUE、工具后续步骤保留续写。空续写不能把已有正文算作新响应。ChatService 的专用 continue 仍提取增量并追加。未改显示/请求正则、卡片内容或私有运行时。
- ChatMessage 使用 node.id 和 message.id 组合键，Markdown 对同条多个片段增加序号。检查 StRegexedText 的原文缓存匹配，未证明旧渲染器单独导致网页回退。检查时要分别比较持久化原文、选中 Swipe、变量修订和面板键，历史中保留开场是正常行为。

| 用例 | 实测范围与结果 |
|---|---|
| M01 | 解释器单独插入，只有一次 commit，无 trigger。 |
| M02 | CompletableDeferred 阻塞提交，放行后按 commit、request 顺序。消息探针另查事件、请求尾部与三行结构。 |
| M03 | 宿主抛错、过期返回及模拟持久化失败均不触发后续请求。 |
| M04 | 关闭原 TavernInbox 取消等待，旧会话无写入。实际页面导航待设备验证。 |
| M05 | 初始化闸门未开时原 Swipe 不变，失败零提交，成功后允许插入。 |
| M06 | 两种输出路径末尾为助手时新增独立回复并保留原文。 |
| M07 | 同 UUID 续写，旧内容不重复执行。 |
| M08 | 两种生成类型及截短输入的原槽合并，保留旧分支。未操作 Android Swipe 手势。 |
| M09 | 流式、非流式均经网络错误、空响应、成功三次尝试。工具续接另见 V07。 |
| M10 | JVM 验证 pendingGreetingNode 展开与清理、MessageNode JSON 往返、两条 Swipe 身份、选择与变量修订。Android 缓存和 Room 重开仍待真机。 |

M01–M09 对应 JVM 断言通过。M02 受控成功路径验证一次 message_sent、一次 Provider 请求、原开场 → choice → ok 三行，M03/M04 无请求和事件。解释器宿主替身、真实会话状态/事件与受控 Provider 分层验证，未把各层结果当作 WebView → ChatService → Room → 网络的端到端测试。

## F17 草稿与显式发送

修复前 Chromium 给隐藏 textarea 赋值并派发 input，DOM 为 choice，宿主写入次数仍为 0。现在复用当前 ChatInputState.setMessageText，不清除附件，不写入历史消息编辑态。赋值或 jQuery.val 本身只改 DOM。input 和 change 表示填充，原生监听和 jQuery 合成事件各接收一次，连续同值合并。空的首次同步不清空输入。挂载只取不透明版本，不回传原生私有草稿，不做完整双向同步。版本比较反映观测到的文本，无法判断两次观测间改动后又完全恢复相同内容的情形。

同一面板串行提交，多个面板按预期版本竞争，先成功的更新使旧版本失效。写入前检查聊天绑定、文档凭据、挂载代次和当前输入所有者。检测到玩家改动时拒绝并提示，不自动重放。/setinput 和 /fill 为明确覆盖，在主线程完成修改后才返回。发送按钮与表单共用进行中保护，已同步草稿还需版本相符。受理后仅清理匹配的已发送文本，拒绝时保留 DOM；原生发送入队回执不承诺模型成功或落库，MVU 启动失败仍保留队列项目。

| 用例 | 结果与边界 |
|---|---|
| I01、I02 | Chromium 真实 DOM 与仓库 jQuery，赋值不发送，input、change 写入，无重复。 |
| I03 | JVM 解释器两条命令与宿主替身通过。Compose 主线程实际编辑待真机。 |
| I04、I08 | JVM 真实 PanelDraft 的手动修改、两面板版本冲突、跨所有者拒绝通过。 |
| I05、I06 | Chromium 模拟回执，按钮、submit、requestSubmit、并发点击防重及失败保留通过。 |
| I07 | 更换文档凭据后旧写入与发送拒绝，Android 停放/恢复代次尚待实测。 |
| I09 | 重复安装监听不重复写入或发送。全屏、关闭与物理重挂载未验证。 |

## R02 优先权与失败路径

参考 [MVU beta 82ec094](https://github.com/MagicalAstrogy/MagVarUpdate/tree/82ec094c04bc7a050d9aacddda23ec162ef6de79) 的 registerAsUniqueScript。共享 Set 表示注册状态，取宿主 DOM 中最后一个仍注册的 ID。发布优先权与下载完成顺序分开。保留原有 realm、代次、有效 iframe、唯一持有者和已撤销对象检查。未修改框架算法或预设任何角色卡身份。

1. 动态 import 门控的负对照中，A 在 1624 ms 提供对象，B 在 3939 ms 被卸载，A 获选后初始化超时，提交为 0。页面关闭时未决路由也报错，后续测试补了卸载时的路由释放条件。
2. 初版只对仍在执行的模块给一次额外预算。仓库完整组合 29/29，固定 beta 28/29。原有双真实发布者场景两组均通过，但新 R02-03 中 B 注册前退出，A 在截止前还没有可见 offer，回退 bundle 并提交 1 次。该轮无法从日志推断当时 A 是否已注册。
3. 追加 R02-03b，显式注册 A，等发现期结束才允许真正的框架模块发布。改前 1324 ms 注册，3770 ms 被拆，bundle 接管。已注册但未发布的候选可用一次 2500 ms 发布期。第二轮完整组合仓库 30/30，beta 29/30。R02-03 恢复正常，R02-08 在 3935 ms 进入动态等待，6460 ms 提前认领尚存的 A，B 被拆，最终提交 0。
4. 最终版在基础发现期 2500 ms 后区分仍执行的模块与执行完毕后的发布。利用已有探测周期观察顶层执行结束，此后最多再给 2500 ms 发布。仅探测到仍在执行的动态模块时，执行加发布共用发现期后 5000 ms 硬上限，无限 await 不会续期。静态依赖保留原加载预算（从挂载起 30 秒）及加载后的发布期。成功、失败或换代清除探测与等待，未获选者拆除。已观察到失去优先权的对象作废。对于注册后停滞且没有新合法发布的竞争，允许内置接管，不强认旧对象。启动等待仍可能早于慢加载结束而失败，原生队列保留输入。
5. 完整组合离线运行，固定 beta 文件 SHA-256 为 `67a07d2bacb9bebe6f37d6c117eb0d16bc03ded483c3735cc3481d738de4a5dd`，沿用测试 URL 的本地映射，未按 URL 猜测构建版本。阶段记录包括相对时间、脚本 ID、挂载、offer、认领、释放原因和提交次数。最终 beta R02-08，距页面计时起点 3453 ms 检测到执行中，5594 ms 执行结束，5789 ms B 提供对象并获认领，5792 ms 拆除 A，6080 ms 初始化提交完成，共一次。固定 beta 完整组 30/30。

| 场景 | 核对项 |
|---|---|
| R02-01 | A 先给候选，后位 B 正常发布，B 获选。 |
| R02-02 | B 先发布，A 保留的旧 realm 迟到写入被拒。 |
| R02-03 / 03b | B 未注册退出。分别测正常 A 与 A 注册后异步发布。 |
| R02-04 | B 注册后未发布，不复用失效 A，内置接管。 |
| R02-05 | 外部超时后迟到对象不能夺取所有权。 |
| R02-06 | 两候选竞争中换代，只有新代次发布。 |
| R02-07 | 两外部均未发布，内置接管。 |
| R02-08 | 路由门控延迟动态 import，后位 B 获选。 |

门控组使用空脚本、暂存对象和真实加载模块构造竞争。每项断言只有一次初始化提交、最终所有者稳定。另保留 R02/R03 双真实框架实例的原断言。没有证据证明历史所有回退都来自同一原因。

## F10 受控流式与取消

保留 [HD-4F.1.1 的双树原始失败证据](HD_4F_1_1.md) 与 f10_compare.py。旧断言在收集到 AAA 后读共享变量，有时拿到后一步的 4。新探针只在临时编译副本中记录每个生产帧的文本、值和 mutationVersion，按对象身份配对。真实 OpenAI 回环 SSE 的提前取消用独立 CountDownLatch 扣住该请求最后一个协议帧，不改生产 Flow 缓冲或提供方完成条件。

本轮另有独立缺陷。未加保护时，在 finish 前取消的 V02 仍进入转换并写入 3 次（版本 30 → 33）。V03 在第一次宏写入后取消，版本 18 → 21；V04 在 finish 返回后取消，版本 22 → 25。两者收集端都只看到原始 XXX，没收到 N1N2N3。此样本没有出现只写 1 或 2 次的部分宏提交，出现了变量和最终消息不一致。

- 进入结束转换及每个结束转换器前重新检查协程。已经进入同步正则处理的三个宏按本步骤完成，不在中间逐个强行撤销。
- 前台 handleMessageComplete 每个生成目标最多暂存一个已完成的步骤列表引用，在投递前登记，收集端按同一列表引用确认。取消时等待 Flow 退出，在保存锁下检查会话、任务、救援代次、原槽和分支内容。仅补交已完成但未交付的尾消息。已接收的内容不重放，保留最新 F07 数据。满足条件时通过既有 saveLatestConversation 保存，不伪造正常结束事件。草稿、后台生成和专用 continue 未接入前台尾消息恢复。
- 限制：宏存储和 Room 独立持久化。取消保护只覆盖本次验证的协作式取消窗口，不保证异常中断、写库失败、进程死亡或目标已被并发删除时跨存储原子性。旧目标失效时宁可放弃补交，也不复活已删除分支或回滚全局快照。若要求强一致，需独立设计按会话、操作、步骤和分支标识的幂等提交日志，校验变量版本与磁盘历史，再对未完成步骤恢复；工具步骤逐步可见。此次未引入该架构。

| 场景 | 探针与结果 |
|---|---|
| V01 | 保留 AAA 与完整更新标签的提前取消断言，结束帧放行前变量值及 mutationVersion 不变。 |
| V02 | 取消发生于结束转换前，未进入 finish，零写入。 |
| V03 | 第一次写后取消，三个宏完整执行一次，最终消息由会话接收。 |
| V04 | 结束转换后、最终 emit 之前取消，恢复最终消息，第二次恢复无效。 |
| V05 | 会话收到 N1N2N3 后、UI 通知前注入取消。仍有 3 次写入，允许刷盘，再次恢复返回 false。 |
| V06 | 续写保留相同 UUID，再生成使用新 UUID，历史 X 不重放。 |
| V07 | 工具后续模型请求可读上一步的值，网络失败重试不重复计数，输出 UUID 不变。 |

V01–V07 的 JVM 断言通过。最终样本中 AAA 与变量 1 对应版本 11，N2N3N4 与 4 对应版本 14。完整标签对应 EXP=0、版本 15，完成帧 EXP=10、版本 16。V03、V04 版本分别为 17 → 20 和 21 → 24，均补交一次。V05 为 25 → 28，V02 保持 29。另验证目标已删除或手动编辑时拒绝恢复，变量已更新到修订 8 时保留新值。用的是实际 GenerationLoop、转换器、变量存储与 ConversationSession，测试侧模拟 ChatService 的收集与取消交接，不含 Android Room 故障注入。

## 文件与审查顺序

下列路径以 `app/src/main/java/me/rerere/rikkahub`、`app/src/main/assets/st-runtime`、`app/src/androidTest/java/me/rerere/rikkahub` 或仓库根为起点。精确清单可用 `git diff --name-only b39896e12..HEAD` 提取。

| 提交 | 文件 |
|---|---|
| F18 e82daa69a、6a137afd2 | RikkaHubApp.kt、FocusedInteropRemovalTest.kt、ui/components/message/CustomThoughtUiTest.kt |
| F14 e74d82814 | data/st/script/StSlashExecutor.kt、data/ai/GenerationLoop.kt、service/ChatService.kt、service/ConversationSession.kt、ui/pages/chat/ChatVM.kt、shims/util-shims.js、st-compat/script.js、st-compat/slash-commands.js、st-compat/slash-commands/SlashCommandClosure.js、tools/st-runtime/f07/cross.kt.in、tools/st-runtime/hd4f2/messages.sh 和 messages.kt.in |
| F14 / F17 共用 e74d82814、93c7247ef、c74d09560 | runtime.js、data/st/runtime/TavernRuntimeManager.kt、ui/pages/chat/ChatPage.kt 和 ChatSlashHost.kt |
| F17 93c7247ef、07a47f725 | data/st/runtime/PanelDraft.kt、tools/st-runtime/hd4f2/DraftTest.kt 和 draft.cjs |
| R02 a35bb1c73、15804686b、d9fb0ec66 | runtime.js、tools/st-runtime/hd4f1/browser.cjs |
| F10 eb8a55ce0 | data/ai/GenerationLoop.kt、data/ai/transformers/Transformer.kt、service/ChatService.kt、service/ConversationSession.kt、tools/st-runtime/f08/fixtures.py 和 requests.kt.in、tools/st-runtime/f10/lifecycle.kt.in、tools/st-runtime/hd4f2/finish.kt.in 和 messages 两文件 |
| 交付记录 | docs/HD_4F_2.md |

## 相关回归

依赖沿用 HD-4F.1.1 的 F05 JVM 类路径、Chromium、Playwright 与本地固定 beta。以下命令从仓库根执行。仅记录实际运行过的范围。

| 命令或组 | 结果 |
|---|---|
| `node --test tools/st-runtime/*.test.mjs tools/st-runtime/f06/*.test.mjs` | **134/135**。native-events.test.mjs:108 的 wiring audit 仍期待旧 insertConversation(toSave) / updateConversation(toSave) 字面调用，当前为 insertSession 与带 expectedStamp 的更新。保留失败，未删除或放宽断言。 |
| `python3 tools/st-runtime/f06/macros.py --f07 --f09` | F06 晚绑定 6/6，JUnit 59 + 25，跨入口、M01–M04 管线、I03 与 F09 M01–M08 通过。 |
| `bash tools/st-runtime/hd4f2/messages.sh` | M02–M10 的会话和生成探针、草稿 CAS、取消后目标删除/编辑/新变量修订保护通过。 |
| `node --test tools/st-runtime/hd4f2/draft.cjs` | Chromium 通过，实际 JS 片段和 jQuery，模拟 Android 命令回执。 |
| `node tools/st-runtime/mvu-browser.cjs --f05` | 通过。流式/非流式、两类重试各 3 次请求，工具和审批各 2 步，取消、失败回退和终止断言保留。 |
| `node tools/st-runtime/mvu-browser.cjs --buttons` | HD-4E Counter 0 → 1，重载后一次点击增量 1，旧代次拒绝。 |
| `python3 tools/st-runtime/hd4f1/bridge.py` | 通过 R08–R10 世界书绑定、R22 合并和 F11 身份探针。 |
| `node --test tools/st-runtime/hd4f1/browser.cjs` 和前置 `MVU_BETA_DIR=/path/to/pinned-assets` 的同命令 | 最终仓库 MVU **30/30**，固定 beta **30/30**。两组都包含原双发布者、R02-01 至 08 和 03b、世界书隔离、聊天变量失败保护、首次生成和 Counter。 |
| `python3 tools/st-runtime/f06/macros.py --f08 --f10 --floors` | 通过。含草稿、楼层更新与重开、save、restart、interrupt（预期退出 73 并留下 partial）、recover。夹具的非法正则负例仍会打印 PatternSyntaxException，退出状态与后续断言均核对。 |
| F05 独立 JVM 的会话、事件、消息数据、队列、动态提示词、代次与钩子 | JUnit 98/98。首次套用既有编译类时有 3 个 NoSuchMethodError，原因是 merge 增加默认参数改变 JVM 描述符。恢复原二参入口并把三参实现设为私有后，用新生产类和原测试重新验证。 |

## 真机验收和合并阻塞

**本阶段不建议合并正式分支。** 先复核取消交接、原生输入所有权和竞争预算，再完成下列设备检查。当前未连接 Android 设备或模拟器。既有静态检查仍红，未验证完整优化 Release、跨存储崩溃恢复和真实 WebView 的焦点重入规避效果。

1. 在有 SDK、NDK、Web UI 构建依赖和设备的环境分别执行下列两条命令。两次之间停止应用进程，保存设备型号、API、WebView 版本和完整崩溃栈。未确认 editor.hasFocus 和视图实际移除时不记作成功。如果默认组也不能复现，只记录该条件下未触发，不能推断开关有效。
   ```sh
   ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=me.rerere.rikkahub.FocusedInteropRemovalTest#upstreamDefault
   ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=me.rerere.rikkahub.FocusedInteropRemovalTest#applicationWorkaround
   ```
2. 后续获准的优化 Release 需核对混淆后字段取值及实际焦点路径。在 LazyColumn 内点击网页输入获得焦点，用中文 IME、组合输入、选区与方向键，执行删除/替换、快速滚动退场、缓存停放/恢复/驱逐、全屏与 inline 往返、手动重载、会话切换及 renderer 恢复。检查无主线程重入、焦点卡死、残留页面或迟到销毁。
3. 两会话、每会话两个开场 Swipe，预置不同变量版本。冷启动立即点击选择，延迟 Schema、拒绝一次事务、切换会话，检查失败无发送或错误楼层，重试成功只有一个用户楼层、一次事件和一次模型请求。检查重开后数据库原文、分支 UUID、修订、渲染与历史开场一致。单独触发末尾助手、续写、重新生成、工具调用和网络重试。
4. 面板填写原生输入后关闭，检查附件、草稿、IME、手工修改保留。两面板同时填充、停放后迟到回调、失效会话、重复点击与表单提交分别验证授权和次数。宿主拒绝后可恢复文本，MVU 失败后队列项目可恢复，不自动发空变量请求。
5. 慢网络下记录双脚本注册、发布、认领、卸载、提交数量与首请求数据。流式分别在协议完成前、finish 前、宏写入中、最终消息交付前后取消，重开 Room 与变量文件核对。已完成步骤不得因 UI 未刷新而回退，未完成步骤不得授权写入。诊断仅记录中性标识、时间、版本和计数。
