# HD-G3C · 整页脚本上下文与事件调查

## 结论

**G3-P04 不阻塞当前 F04 的合并审查，建议单独登记模式契约问题。** 三版的输入栏 `/js` 都固定在离屏 Host 执行。整页有自己的消息端口，但命令没有路由到那里。修订前也没有可靠访问整页当前会话的能力。F02 解绑和 F03 守卫改变了失败形式。F04 没有引入该路径的失败。本调查未合并 F04。

**整页的自动更新能力须单列。** 测试中的页面可读写当前消息，收到正常生成及重新生成事件，但默认没有内置 MVU 更新监听器。整页卡片提供的 Mvu 读写接口不能自动解析 JSONPatch。没有证据支持宣称三模式功能等价。若验收要求扩展到整页也必须运行内置 MVU，目前不满足，需另行立项。切回 COMPAT 历史数据正常不代表整页生成过的空楼层会自动补齐。

| 分类 | 判定与依据 |
| --- | --- |
| A 上游已有缺陷 | 成立。入口可执行但没有模式提示。上游热切换后可返回前一会话身份及内容，冷启动可返回空结果。 |
| B 原有支持范围 | 行为上成立。仅 COMPAT 配置 Host，整页卡片回调还明确只接受 /send。没有找到输入栏 /js 的整页执行契约，不能据此断言上游有明确禁用声明。 |
| C F02/F03 | 改变可见错误，未发现丢失原本正确的当前会话访问。旧脚本若依赖空结果或上个会话会观察到变化。 |
| D F04 | G3-P04 不成立。正式分支已经复现相同两类错误。整页事件来源及等待语义确有变化，边界见下。 |
| E 只有诊断入口异常 | 部分成立。入口异常与页面读取、收到事件可同时出现。整页默认未自动更新，不能判为内部功能全部正常。 |

## 基线与证据

| 版本 | 固定提交 | 源码或实测 |
| --- | --- | --- |
| 上游 | dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158 | ChatPage.kt 461–497、573 非 COMPAT 直接退出，旧 supplier 不清空。StSlashExecutor.kt 547、ChatSlashHost.kt 331、TavernRuntimeManager.kt 2154 仍调用 Host。 |
| 正式 F01–F03 | 792411cc986983ae03a731560ceae5b54a8bbfc4 | ChatPage.kt 485–493、576 主动解绑。runtime.js 994–998、3130、4494–4514 和 message-data.js 157、163 已有失效/未绑定拒绝。 |
| F04 | 69ed62051018e60bce5a6ee99154d24ff519036a | 本文未另注时使用此版本的行号。三版逐一从 git 对象加载脚本。 |
| HD-G3A.1 | 87cc20f15291ac40da0192c487937b0082a88c94 | 相对候选仅工作流、app/build.gradle.kts、证书指纹及开发记录有差异。 |
| Baseline | 67b7c791e8cabb87c98b9f314bf0466343844c32 | 相对上游仅工作流、Gradle、debug Manifest、证书指纹有差异。未重测 APK。 |

用户真机记录中，19:48:07 绑定 slashRunner 后 19:48:31 报 Expired。19:51:25 强停后 Host 启动，boot_complete 的 mvuReady=false，19:51:31 报 Unbound。19:54:19 切回 COMPAT 后绑定并加载 bundle，19:54:22 得到会话 `f0e32abb-3883-45bf-b1c8-ca53fc962b29` 的 [0,0,1,1,2,2,3,3,4]，第 4 楼两个 Swipe 均为 2。用户确认 G3-P01 复验通过，COMPAT 初始化、自动更新、继承、分支及会话隔离、编辑事件去重、正常保存和删除后完整性通过。上述九楼数据来自用户，自动化使用独立合成会话。

## 三种模式的实际调用链

应用 Kotlin 路径相对 app/src/main/java/me/rerere/rikkahub，脚本相对 app/src/main/assets。页面文件位于 ui/pages/chat，运行时文件位于 data/st/runtime。

**输入栏共用路径**　ChatPage.kt 454–479 把反向调用 slashRunner 绑定到 VM。原生输入栏 737–739、764–766 → runSlashScript 583–586 → data/st/script/StSlashExecutor.kt 547 → ChatSlashHost.kt 330–333 → TavernRuntimeManager.runScript 2180–2182 → eval 2115–2124 在主线程取单例 webView。没有页面实例、调用方 UUID 或代次参数。Host 缺席时 eval 可直接返回。Host 存在时 st-runtime/runtime.js 3167–3193 刷新、运行表达式或语句并发 js_result，Manager 3626、1460–1473 回送 UI。slashRunner 日志只说明命令处理器已安装，不能证明 Host 绑定成功。整页插件与卡片另走 webui/app.js 754、2706、3082–3083 → WebChatSurface.kt 507–509 → ChatPage.kt 1573–1586，只支持 /send，其他提示暂不支持。

| 路径 | COMPAT | CONVERSATION | NATIVE |
| --- | --- | --- | --- |
| 视图 | ChatPage 1629 → ChatList 171–178，Compose 加逐条 Panel，另有共享 Host | ChatPage 1039–1045、2052–2053 → WebChatSurface，整页 WebView 内嵌卡片 iframe | ChatList 171–178 禁用卡片；本会话不要求新建 WebView |
| 绑定 | ChatPage 484–505、575 等待 RESUMED、会话就绪和助手一致，安装 VM 端口并绑定 | 同一 effect 491–494 解绑 Host；1138 创建可见投影端口 | 同样解绑 Host，没有整页端口 |
| /js | 已绑定 Host 的 ST 上下文 | 同一个 Host 入口，无整页转发 | 同一个 Host 入口，无原生 JS 会话 |
| 脚本 | Host 的 ST、TavernHelper 和受管理的脚本 iframe，Panel 独立轻量启动 | 页面插件 API 和卡片桥；SillyTavern 是 tavernApi 别名，没有 getContext | 无本模式 MVU 脚本 |
| F04 接收 | 已绑定的 host inbox | 独立 page inbox | 稳定状态无接收端，原生聊天继续工作 |

### Host、Panel 和卡片

- Manager 1507–1520、1605 启动共享 Host。2338–2375 和 RuntimeBinding.kt 9–20 换代、关闭旧收件箱、更新身份、通知 JS。解绑不等于销毁单例。runtime.js 3048–3058、4237–4261、4532–4555 销毁旧运行、撤销 iframe，空 chat 不建立新运行。旧命令可能撞上过期 API。冷启动的 995–999 API 允许尝试读，但 Manager 3144–3151、3225–3237 校验绑定、端口会话、视图，无法读取则返回 null。chat-shims.js 15–16 → message-data.js 165–176、317 分别产生 Expired / Unbound。不得移除守卫。
- runtime.js 4458–4506 优先挂载声明 MVU 的脚本，无可用发布者时走 3902、4074、4086 的内置 bundle，普通卡脚本也有独立 iframe。2361–2390 按帧和事件选择 API。3021–3045 取当前快照并等待监听器。COMPAT Panel 由 ui/components/richtext/HtmlWebViewBlock.kt 336–337、455–459 注册为辅助 WebView，加载 panel.html，runtime.js 6944–6951 走轻量分支。Panel 通过绑定守卫读写，没有独立 F04 host inbox。
- 上游 Manager 2305、3090–3094、3136–3140，runtime.js 924–961、1150–1158、3081，chat-shims.js 24–31、86–87、123 说明旧 chatId、原始数组、JSR data 来源不同。热切换暴露旧 supplier 的可能性取决于先前 VM 及调用次序。F02 的 7ec48a360 引入非 COMPAT 清空绑定，F03 的 9c08b26df 引入按运行重建消息 API。候选的旧式 getChatJson 仍在 Manager 3164 直接读 supplier，不能把 F03 的安全结论扩大到全部原始桥方法。不要用它回退。eval 取执行时视图也不能保证排队脚本始终属于提交者。

### 整页与事件

- WebChatSurface.kt 226–311 以 rendererEpoch、messagePort 为 key 创建 WebView。WebViewLocalAssets.kt 18、44–60、131 映射 https://rikkahub.local/assets/webui/index.html 和 JS。WebCardShared.kt 51–107 的 rikkaNative.syncCall 转到独立 inbox 和随机令牌端口。页面完成后 540–584 注入状态、库和插件。ChatPage 612–615 → plugin/manager/PluginManager.kt 63–84 只读取启用插件的 frontend.scripts。没有调用 Host 的 readCardScripts 或 loadBundle。
- webui/app.js 118–123、2758–2790 页面通过 createMessageApi 读写。888–982 生成 srcdoc 卡片，822–866 绑定 MID、frame.isConnected 和 pagehide；Mvu 提供 get/replace 和局部事件表。WebChatSurface 105–112 的 MvuStore 世界书初值仅作缺失时的预览，见 message-data.js getMvuData。不能用预览证明变量已保存。卡片 eventOn 在 814 为空实现。2935–2944 调用 __rikkaEmit，866–870 派发 rikka:大写事件名 的 CustomEvent。
- ChatVM.kt 315–333 → TavernMessageData.kt 49–104、114–190、281–289 以完整节点和 Swipe UUID、版本、正文和编辑投影校验，整页按隐藏前缀调整可见楼层。ChatService.kt 3003 起提交，ConversationSession.kt 64–74 同步发布，异步落盘成功后释放 TavernEvents.kt 200–222 回执。Host 与整页共用会话存储，不共用 JS 实例。
- ChatService.kt 752–792、1591、1793 → TavernEvents.kt 24–80、95–121、143–169 捕获接收者并在提交后入队。WebChatSurface 293–300 唤醒页面。app.js 2888–2895、3155–3169 等插件注入后 drain，shims/native-events.js 3–53 解析当前 UUID、正文及版本，app.js 2134–2183 等待页面监听器并发别名。上游 ChatPage 688、正式 ChatPage 665–690 依据列表和 Job 推断，正式 WebChatSurface 535–546 转发。F04 改为原生提交事件并增加 type，未引入整页 MVU 加载器。
- 243、257–270、322–335 导航重置 inbox、崩溃重建、释放时清空 webView 并销毁。写入有效性检查是 localBridge.webView != null 加 VM 和端口校验。令牌在 factory 创建，同视图 reload 仅重置事件代次，不应宣称每次导航都更新消息令牌。旧页释放前的竞争、跨文档回调及旧页读行为仍需真机确认。

## 可重复验证与边界

测试提交 `367019a27432a7197a189570f848a22a2304d5c7`。根目录执行。需要本地 Git 有三版对象。沿用 MVU_COMPAT_REPAIR.md 第 5 节独立 Kotlin 编译清单、Android 依赖桩及 Playwright/Chromium 环境，重编 TavernBrowserFixture、TavernEventsTest。MVU_TEST_CP 需包含生成的 JVM 测试类、生产类和运行依赖。Chromium 默认 /usr/bin/chromium，可设置 CHROMIUM。

```sh
node --test --test-isolation=none tools/st-runtime/*.test.mjs
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.RuntimeBindingTest \
  me.rerere.rikkahub.data.st.runtime.TavernMessageDataTest \
  me.rerere.rikkahub.data.st.runtime.TavernEventsTest
node tools/st-runtime/g3c-browser.cjs
node tools/st-runtime/mvu-browser.cjs --lab --reason
```

Node **110/110**。独立 Kotlin 修改前 **48/48**，新增换代和重叠接收两项后 **50/50**。两个浏览器命令均通过。调查脚本断言当前行为，包含预期失败现象，后续改契约须同步复核。

| 实验 | 观测 |
| --- | --- |
| Chromium 三版真实 Host index.html 与 __rikkaRunScript，模拟绑定及供数 | 用真机同形命令。上游冷启空 ID、[]；从 A 切到整页 B 后 ID 仍 A，counts=[null]。另读到 A 的标记正文及原始变量 17。正式和候选均冷启 Unbound、热切换 Expired。B 是路由场景标记，不向旧 Host 塞入 B 的数据。两条错误均不依赖 F04 事件。 |
| 上游和正式整页 | 加载各自 index.html 和 app.js，空插件，无 getContext、无页面 Mvu、未请求 bundle。仅调用旧的 JS 入口校验事件别名，未验证旧 Android 生成。 |
| 候选整页 + JVM | 加载真实页面、srcdoc、读数插件。真实 TavernMessagePort、GenerationMessageTargets、TavernOperation、TavernInbox、内存会话。首楼页面和卡片均读到 0。第一轮先生成后注入插件，就绪前卡片收到 0 次，就绪后收到。两轮及重生成的插件回调为 [2,normal]、[4,normal]、[4,regenerate]，均可读 JSONPatch。每轮重复完成和唤醒未重复投递。晚注册插件只见后两次。卡片 DOM 事件 3 次，卡片 eventOn 0 次。 |
| 无额外更新插件 | 计数依次 [0,null,null]、[0,null,null,null,null]，重生成后第 4 楼两分支均为空对象。零变量提交，未请求内置 bundle。没有继承或自动计算。 |
| 显式写入与跨模式读 | 生成验证结束后单独写入分支 UUID 探针。匿名覆盖被拒，使用新读对象写入仅影响新 Swipe。移除 iframe 后拒绝旧方法，模拟释放页面时拒绝异步 updater。新 Host 用不同令牌从同一 JVM 会话经 /js 读回两分支，旧分支仍为空。只验证内存可见性。 |
| COMPAT 阳性对照 | 原生产 bundle 加推理分段中文夹具，首轮 [0,0,1]、第二轮 2、重生成旧 2 新 6。异步切换、正文、版本、删除、截断、换代拒绝及脚本回执测试通过。 |

**投递保证的范围**　稳定的支持路径每个有效消费者一次。Kotlin 强制同一会话两个 inbox 同时存活时，两端各收一次同一回复，没有跨端全局去重。稳定整页绑定会关闭 Host inbox，默认整页也没有第二个内置 MVU。本实验未发现双重计算，但不能排除转场窗口或额外插件。另一个测试在生成中关闭原 inbox 再开新页，旧完成两端均未收到，下一操作新页正常。这是按代次失效的代价。队列另有 64 项和 90 秒上限。setPlugins([]) 同样会就绪，插件异步初始化、注册太晚、监听器挂起或消费前目标变更均不保证送达。未证明用户真机出现这些竞争。

Chromium 通过路由加载 Git 中的生产资源，用同步请求模拟 JavascriptInterface。测试桥用 attached 表示视图释放。未运行 Android Compose、实际 WebView、真实 Provider、完整 ChatService、Room 或完整第三方卡。未将 UI 展示、空数组或模拟读回当作设备持久化结果。

## 契约建议与条件方案

保留 COMPAT 的 Host /js。原生输入栏没有明确承诺整页 ST 环境，整页的同名对象也缺少 getContext。建议独立处理命令提示，明确非 COMPAT 暂不支持该 Host 命令。不要为了让诊断通过而创建第二个完整运行时。额外 Host 将引入第二份脚本、WebView 内存和事件接收者，可能重复写入或发生版本冲突。

**可选 HD-2B.3，待人工决定，未实施。** 若要求合并前消除误导或排队请求错投，最小方案在 ChatSlashHost.kt 的 js 方法捕获发起 VM、模式和会话，非 COMPAT 直接给明确提示。COMPAT 在 Manager.runScript 入队前及主线程执行前双检会话、binding 对象、原 WebView 和就绪状态，回传结果也核对请求标识和代次。禁止复用无目标的 eval 或重试已执行的脚本。此方案不新增整页 API。

若产品要求整页执行，需单独批准更大的改动。仅将原生输入栏请求定向到当前 RESUMED 页，WebChatSurface 注册和撤销带会话、实例、文档代次的执行入口。导航即失效。用 pageMessages 和只读 chatId 适配器明确支持的上下文子集，未支持项明确报错。异步读写和结果回调都要核对原页面、请求与目标。保留可见偏移、原生版本与正文投影、跨 API 数组保护和回执。不能直接把现有命令发给 window.webui，也不能把页面执行能力自动授予卡片。整页自动 MVU 属于另一个功能决策，须先确定唯一监听器所有者。

| 方案测试矩阵 | 应断言 |
| --- | --- |
| COMPAT 冷启、就绪、A→B→A、排队后切模式 | 仅就绪原绑定执行一次，旧任务及回调失效 |
| 整页、NATIVE、Host 从未创建或残留 | 最小方案明确拒绝，Host 零执行，无其他会话内容 |
| 可选整页路由、压缩前缀、同页 reload、旧 iframe、后台页 | 当前 UUID、正确可见楼层、文档令牌隔离，释放后拒绝 |
| 合法编辑与外部正文、版本、Swipe、数组冲突 | 合法投影推进，过期写入拒绝，拒绝时无成功回执 |
| 两端重叠、插件晚注册、重生成及重复确认 | 明确消费者归属、每端次数和不重放边界，检查真实写入次数及旧 Swipe |

## 最小真机复验

1. 保留九楼主会话。用独立实验会话在 COMPAT 写入已知初值，再切整页。通过已开启调试的 WebChatSurface（第 234 行附近）连接 Chrome 远程调试，选择 URL 为 https://rikkahub.local/assets/webui/index.html 的页面。不要选 Host、Panel 或 iframe。若设备未提供调试则记录未验。
2. 在顶层控制台执行以下只读探针。核对会话和已知楼层特征，另用原生输入栏执行原 /js 区分两条路径。若隐藏前缀非零，应按可见楼层比对。

```js
const inspectG3 = () => ({
  chat: JSON.parse(rikkaNative.syncCall('readMessageRows', '{"range":[]}')).snapshot.chat,
  counts: getChatMessages('all').map(m => m.data?.stat_data?.计数器 ?? null),
  mvu: typeof window.Mvu
})
const traceG3 = eventOn('message_received', (i, type) => console.log(i, type, inspectG3()))
inspectG3()
```

3. 使用不含可执行更新块的自然语言提示，确认回复包含有效 delta +1。待事件结束再运行 inspectG3()，检查实际新增楼层和次数。再发一轮、重生成，用 `getChatMessages(i,{include_swipes:true})[0].swipes_data` 查看两分支（i 换成实际可见楼层）。执行 `traceG3.stop()`。切回 COMPAT 后读取同一会话并重启复查。记录插件列表、是否加载额外更新脚本以及切换时机。不要人工补发事件。
