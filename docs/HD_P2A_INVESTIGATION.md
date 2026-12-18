# HD-P2A · 普通聊天内嵌 WebView 显示异常调查

2026-12-19 · 由 [HD-G4C 正式收尾](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/8c1e05fa54a0e754a82306494c4dc59d3a9fee9f) 建立 `review/hd-p2a`。仅调查，未改生产代码或构建 APK。F05 及 G4-T02 的验收边界见 [开发记录第 5 节](MVU_COMPAT_REPAIR.md)。

## 1. 结论和证据边界

**尚不能认定为 F05 回归，也不能断言 HD-P1 或固定上游已出现同一真机症状。** 三个版本都复现了一个能让内容落在首屏之外的视口单位问题。另有内嵌缓存复用后回调仍指向旧 Compose 状态的风险。两者应优先用同一条消息的实际几何和实例身份区分。没有取得异常帧的像素、可见矩形或缓存命中记录，不能据此选定修复。

**PERF-02 分开登记。** 浏览器复现了单实例双路诊断日志和跨脚本 ID 的旧按钮残留。两者均不需要内嵌面板即可出现。尚无证据证明设备上存在重复监听、WebView 泄漏或二者与显示异常同源。

用户在 HD-G4A 观察到复杂开场白、状态栏和多种预设面板内嵌异常，小眼睛迅速显示，退出仍异常。下表为同一 MyGO 历史消息、相同变量和 408196 字符 HTML 的摘录。时间为 00:16 分内的秒数。

| 观察 | 内嵌 | 小眼睛全屏 |
| --- | --- | --- |
| 创建、就绪、挂载 | 创建时间缺失，40.641 ready、40.642 mount，40.926 再次 ready | 42.489 创建，42.788 ready 和 mount |
| DOM 与变量 | 40.873 高 932，40.876 读成功，40.878 hasStat=true，40.879 rendered，41.665 高 931 | 42.886 首高 996，42.890 hasStat=true，42.891 rendered |
| 后续 | 未观察到 resources_settled | 43.152 首次触摸，43.246 settled complete |

从内嵌挂载到全屏创建仅 1847 ms，短于 JS 资源等待预算。不能将缺行当作超时或停止绘制。全屏触摸先于 settled。高度日志没有提供实际布局尺寸，JS 的普通 height/probe 行也没有独立视图序号。用户描述未细分空白、遮挡、裁切、冻结或仅交互失败。其他面板存在首读未初始化，不能覆盖这一条已成功读取的样本。

## 2. 最短生产调用链

下列行号对应业务 `9310d86d8`。Kotlin 路径从 [rikkahub](../app/src/main/java/me/rerere/rikkahub) 起，JS 从 [st-runtime](../app/src/main/assets/st-runtime) 起。

1. [ChatPage.kt](../app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatPage.kt) 483–579、1629、2051–2053。整页 CONVERSATION 另走 WebChatSurface。本次是 COMPAT 的普通列表。页面 RESUMED、会话及设置就绪、助手匹配后启动离屏主运行时，绑定 ChatVM.messagePort 和脚本供应器，设置活动会话。ChatList 还会兜底 ensureStarted。主 WebView 加载 index.html，onPageFinished 只代表页面就绪，脚本及 MVU 就绪更晚。
2. [ChatList.kt](../app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatList.kt) 169–200、404–448 → ChatListNormal → LazyColumn.itemsIndexed 按 node.id → ChatMessage.kt 204–215、454、625–640 的 MessagePartsBlock → 展示正则 → [Markdown.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/Markdown.kt) 263–302。生成中的片段和 NATIVE 跳过面板，完整文本解码、分段，以 subIndex 为 Compose 键。面板键为 `nodeId#selectedMessageId[#subIndex]`，无消息键时 HtmlWebViewBlock 才按内容哈希兜底。不同文本块各自分段，同消息多块的同下标值得记录。
3. [HtmlWebViewBlock.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/HtmlWebViewBlock.kt) 97–247、274–319、328–489 → AndroidView.factory → createPanelContainer。新建时两端共用透明 MATCH_PARENT WebView、JS/DOM storage、本地资产及 CDN 拦截、RikkaPanel 和 RikkaBridge，注册辅助视图后加载 panel.html。未切换软件层或单独关掉硬件加速。Manifest 的显式硬件加速项属于 BrowserActivity，聊天窗口和 Dialog 的实际加速、裁切与合成状态须现场测量。
4. [PanelMountState.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/PanelMountState.kt) 174–197、266–295、344–485。update 调 submit。JS 的 onPanelRuntimeReady 与 WebView.onPageFinished 的函数探测都能记录 runtime_ready 并触发 onPageReady。探测失败 220 ms 后复探。mountedHtml 在 evaluateJavascript 前写入，代表已发起。相同 HTML 不再注入正文，带脚本的变更重载文档，无脚本可原地重挂，连续更新有 48 ms 合并。viewport 不参与相同输入判断，单独改变高度参数可能提前返回。
5. [runtime.js](../app/src/main/assets/st-runtime/runtime.js) 6716–6723、4520–4582、4734–4812、4984–5027、5130–5218。panel.html 设 PANEL 标志，拉元数据，安装独立事件总线、DOM 桩和 Mvu 代理，跳过主机的卡脚本及 MVU 引擎启动。JS 可先从桥取 pending key/html 自挂，再通知 Kotlin。相同 mount 仅 report 和重启 settle 等待。正文归一化、写 root.innerHTML，按需加载 KaTeX，替换 script 执行，外链等 load/error 或 8 秒。随后上报几何、探测、尝试发 rendered、启动变量等待。异步模块和实际像素提交不由 rendered 保证。

### 内嵌和全屏的关键区别

| 环节 | 普通内嵌 | Dialog |
| --- | --- | --- |
| 进入与可见 | [PanelLoadScheduler.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/PanelLoadScheduler.kt) 37–89、150–173。队列启动最多等主页面 800 ms，单槽 2500 ms、间隔 60 ms，首个正高度、取缓存或释放可提前放行。未放行或已休眠显示占位。获准后高度为零仍建视图并叠加进度圈。 | 独立 PanelMountState、键追加 `#fullscreen`，直接进入共用工厂，不排队、不申请活跃槽。退出 release，不把 DOM、高度或绘制状态传回。 |
| 测量 | 缓存高度或最小 80 dp，收到正高度后按 dp 固定 Box，写高度缓存并重排列表。上限为 max(480, min(1600, floor(4096 / density)))，下限 48。注入 screenHeightDp.dp.roundToPx() 对应的物理像素数作为 CSS px。 | 填满 Dialog，onHeight 为空，首高仍可由桥记录。没有注入屏高，JS 回退到 screen.height。 |
| 绘制 | ChatList 232–264、414–426 通过 WebViewPresence 计数将顶部离屏渐隐切为普通遮罩，仍有 hazeSource、列表视口和气泡 clipDrawing 路径。初始合成、滚动及高度变化可改变可见区域。 | 独立窗口和背景，脱离列表的布局、遮罩和裁切。ACTION_DOWN 即记 first_interaction，不能证明脚本点击已响应。 |
| 离场 | 无 onReset，未启用 AndroidView 的显式复用。onRelease 对已挂载者手动 park，移除父容器并 onPause。take 后 post onResume 和 JS 重新等待资源。DisposableEffect 取消排队并释放活跃键。 | 关闭即注销、停载、about:blank、destroy。没有 park。 |

[PanelWebViewPool.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/PanelWebViewPool.kt) 16–78、84–163、165–212 分别管理 16 个活跃键、2 个离场容器和 64 个高度条目。活跃键数不等于 WebView 数，不能与缓存数相加推算存活量。缓存淘汰异步 release。未挂载即 onRelease 的分支只按键清缓存和活跃槽，未直接 release 当前未入缓存的实例。另有 renderer gone 的独立注销、销毁和主机探活路径。均需用成对实例记录判断是否遗漏释放。

### 变量、身份与宿主事件

- [TavernRuntimeManager.kt](../app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernRuntimeManager.kt) 535–600、694–710、1501–1604、2296–2316、3082–3095、3190–3205。辅助注册是 WebView 弱键表。会话或助手改变生成新 RuntimeBinding，离开非空旧会话时重置调度、活跃池及离场缓存。panel 首次满足当前端口和注册条件的读写绑定到该代，换代拒绝旧桥。shims/util-shims.js 42–50 和 runtime.js 992–1000 取键前两段，TavernMessageData.kt 49–55、85–102 校验节点及当前选中消息。全屏后缀不应改变目标。不得绕开过期检查或退回最后一楼。
- runtime.js 4909–4967、5130–5149 → TavernHelper.getVariables → shims/message-data.js 293–313。命中关键词且首读为空时每 200 ms 轮询，最多 30 次，首次非空重挂一次。任意非空对象可能提前结束等待，变量在脚本首读与检查之间到达也可能错过重挂。超窗、单靠初始化事件或重跑有副作用的卡片需单列。
- **确认一处事件路径中断。** runtime.js 4969–4981 的 rendered 日志在 emitEvent 调用返回后打印。面板传入自身 WebView，TavernJsBridge.emitEvent 在 3540 行对非主视图直接返回，未到 1442 行 panel_rendered 转发。emitHostEvent 在 3449 行有同类检查。两端均受影响，可能影响依赖主机刷新事件的扩展，无法单独解释同内容的显示差异。不得直接放宽主机身份检查。

### resources_settled 的含义

runtime.js 4583–4657、4686–4733、5005–5017、5044–5127。测量使用根节点、子项包络及浮层高度，变化才上报。ResizeObserver、MutationObserver、字体、定时及交互均可触发。资源检查通常延后 120 ms，先等两次 requestAnimationFrame，字体最多另等 800 ms，再约每 80 ms 看非懒加载图片 complete、document.complete 和两次连续等高，末尾再等一帧，仅最新 token 回调。2.5 秒限制的是检查循环，帧回调暂停仍可能一直没有结果。坏图也可能 complete。重复 mount、take 或重挂可替代旧等待。

PanelBridge 452–464 写日志和状态。内嵌获槽 4 秒后的 Kotlin 兜底仅在已挂载时写超时标志，不补同名日志，甚至可覆盖先前状态。5 秒看门狗面向仍未挂载的加载阶段。UI 不读取 settled 标志来放行绘制。缺行可以是观察窗口、帧调度、重新挂载或销毁的结果，不能反推某资源阻塞显示。

## 3. 三个业务基线和构建对照

核对 Git 对象及路径差异，未同步上游。以下三组业务树和对应 Release 提交的 `app/src/main` 树逐对相等。

| 业务版本 | Release 提交 | main 树前缀 |
| --- | --- | --- |
| 固定上游 `dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158` | `4d24f2cf2d4ba4287324e51946174ed0255faa6f` | `302b439c3` |
| HD-P1 业务 `243d5c708ec894932943b8d8c82ad94c25d46560` | `7e493c62cd76483f212c98c23e6e48f1cf7456f0` | `0c3799f5e` |
| HD-3A.1 `9310d86d8882564f7f1a7219f7fe62b421dd5793` | `06c62a9e32b82ef63871d205edaaf9abb81a44c1` | `200049124` |

- **固定上游已有**普通列表与全屏分支、视口注入、convertPanelVh、首高机制、资源检查、调度和离场复用、按钮 Map 与双路诊断。三个业务点的 ChatList、Markdown、PanelMountState、PanelWebViewPool、PanelLoadScheduler、panel.html、button-shims.js 无差异。上游以 node.id 为键，JS 直接按整键在 chat 查找并可沿用旧楼层缓存，全屏后缀可能匹配失败。
- **F01–F04**　[业务差异](https://github.com/Kikuu2333/rikkahub-sillytavern-android/compare/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158...243d5c708ec894932943b8d8c82ad94c25d46560)。HD-1B 的 `7ec48a360`、`e21df4b7f` 等增加会话代次、事件来源校验、iframe 监听清理和 MVU 就绪管理。HD-2A 的 `9c08b26df` 等把 ChatMessage 的键改为节点加选中消息，将 HtmlWebViewBlock 唯一改动落在带具体视图的 panel 桥，结合此前的非主视图守卫形成第 2 节的转发中断。消息变量改为按身份读行，不再由 panel 非空快照合成两种 MVU 事件。HD-2B 的 `ae7305fa1` 等将主机消息事件从页面观察转向按操作、持久化结果和代次交付。以上可能改变首读、刷新和换代时序，没有改变列表高度算法。
- **HD-P1 构建**　业务版本之间 app/build.gradle.kts、app/proguard-rules.pro、Manifest 和依赖版本表 gradle/libs.versions.toml 无差异。对照 [HD-P1A](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/7e493c62cd76483f212c98c23e6e48f1cf7456f0/docs/HD_P1.md) 和 [HD-G4A](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/06c62a9e32b82ef63871d205edaaf9abb81a44c1/docs/HD_G4A.md)，构建差异仅工作流、app Gradle、测试证书指纹、验证脚本及记录。独立包名、签名步骤和标识资源不改面板源码。G4A 延续 P1 的 Release optimization 和 proguard-android-optimize.txt、项目规则。配置相同无法保证优化后机器行为、冷启动开销或系统 WebView 版本相同。
- **F05**　[业务差异](https://github.com/Kikuu2333/rikkahub-sillytavern-android/compare/243d5c708ec894932943b8d8c82ad94c25d46560...9310d86d8882564f7f1a7219f7fe62b421dd5793)。中间 `6697d9d41` 仅文档。生产变化共 10 文件。无 UI、面板模板、installPanelMode 函数体、测高或脚本 iframe 挂载改动。公共 runtime.js 2786–2813、4291 在所有加载该模块的环境安装 [generation-hooks.js](../app/src/main/assets/st-runtime/generation-hooks.js)，包装事件注册方法，特殊 once 和监听发布限三个生成事件，st-compat/openai.js 改用 emitJsSettings。TavernEvents 绑定主机收件箱与 Hook 端点，重置、取消和渲染进程退出时关闭或中止。GenerationLoop 等在模型步骤消费改写。panel 启动提前返回，不能打开主机收件箱或取得主机生成端点。公共模块导入、总线包装、并发负载仍可能间接影响时序，不能用静态差异排除。样本是历史消息，已有 mount、变量和 rendered，缺生成重叠或导入失败的证据。

## 4. 离线最小复现

[独立探针](../tools/st-runtime/p2a-browser.cjs) 在仓库根目录执行，需本地有上表三个提交及可解析的 Playwright。默认 Chromium 为 /usr/bin/chromium，可用 CHROMIUM 指定。只跑主机可加 `--host`。

```sh
node tools/st-runtime/p2a-browser.cjs
```

Node 24.22.3、Chromium 156.0.8078.79，最终命令退出 0。24 次面板装载，另有两个主机各 4 代。通过 git show 读取各版原始 panel.html、index.html、模块和本地库，拦截所有请求。模拟 Android 桥、单条消息、pending 自挂后再调同文 mount。CSS 屏幕 360 × 800，DPR 3，内嵌从 80 开始按正高度回写 48–1365，全屏高 800。只测 DOM、桥调用尝试、事件和几何。模拟 ID 简写，未运行 Kotlin UUID 校验、Compose、Android WebView、原生绘制或商业卡。环境未发现 adb、emulator 或 /dev/kvm。未新建 Android 环境。

| 合成输入 | 实际观察 |
| --- | --- |
| 纯静态 div，三版各两端 | 内容高 24，两端均有文本。内嵌回写 48，settled 超时约 3.1 秒，全屏约 0.31 秒 complete。这个小视口现象限本浏览器环境。 |
| 408196 字符，内联 CSS、一次性脚本、模拟消息变量、仓库 WOFF2、data SVG、100 ms 后增高 | 三版两端均读到 5，脚本执行一次，字体检查成功、图片自然宽 20，高 120 → 320，约 0.35–0.39 秒 complete。长度用注释补齐，并未模拟 MyGO 的 DOM 复杂度。上游全屏有正文但 rendered 调用尝试为 0，与整键不匹配一致。后两版两端各尝试一次，模拟桥只记调用，不代表 Kotlin 收到。 |
| 同一大页面，候选内嵌固定 80 不跟随高度 | 仍读到 5、报告 320，视口停在 80，约 3.14 秒才回调超时。初跑固定小视口时预期 complete 的断言失败，增加跟随高度的对照后保留此例。不能把该超时外推到真机。 |
| 居中标记，唯一尺寸规则为 min-height:100vh | 三版内嵌均由 800 变 2400，回写上限 1365，标记顶部 y=1188，落在 800 高首屏之外。全屏高 800，y=388。候选只将模拟注入值换成 800，内嵌恢复 800 和 y=388。该对照证明单位路径可制造首屏空白，不证明 MyGO 命中该规则。 |
| 候选，初读空再提供变量 | 观察到 wait 后提供 5，脚本执行两次，高 120 → 320 → 120 → 320，最终为 5。确认一次重挂机制可工作。 |
| 候选，失败图片和延迟 3.3 秒图片，另加 180 高的块控制视口 | 坏图自然宽 0 仍约 310 ms complete。延迟图约 2634 ms 报超时，之后自然宽 20，高 228 → 229。两者均有正文。 |
| 候选，人工阻止 requestAnimationFrame 回调 3 秒 | 首高 24，文本存在，rendered 尝试一次，未收到 settled。仅验证等待依赖，不代表真机也停帧。 |

表中耗时从 JS 就绪通知开始，属于一次采样，不作性能阈值。未在可跟随尺寸的大页面复现用户报告的普遍内嵌异常。

## 5. PERF-02 独立结果

主机路径为 ChatPage 504 → TavernScripts.kt 52–81 合并全局、卡内及启用预设脚本 → runtime.js 3432、4304–4339 的 readCardScripts 和 bindChat → initializeChat → mountCard → mountScriptIframe。代次变化、显式重载或降级恢复可重挂，同代正常绑定会复用。按 ID 的旧 frame 被拆除，releaseChat/disposeChatFrames 取消任务并清表，teardownScriptIframe 尝试注销事件 API、撤销 Blob 并移除节点。不能保证第三方自行加在父窗口的监听和计时器都受其管理。

探针在 HD-P1 业务与 HD-3A.1 分别载入真实 index.html，用空的既有 Mvu 对象隔离引擎启动，单个合成脚本调用 eventOn 和 appendInexistentScriptButtons。会话 A → B → C → A，脚本 ID 为 x → x → y → x。两版结果一致。

| 维度 | 证据和判定 |
| --- | --- |
| 日志 | 每轮脚本体实际执行 1 次，predefine-ok、module-start 各上报 2 次，四轮分别累计 8 条。runtime.js 2915–2934、3114–3115 同时走 parent.__rikkaLog 和 postMessage，父页面均转给桥。固定上游已有。 |
| iframe 和监听器 | 每轮采样时只剩 1 个匹配的卡脚本 iframe，测试事件监听器 1 个，派发一次只命中一次。生命周期重建与同时存活多份需分开。未测所有扩展或瞬时峰值。 |
| 按钮 | 单次上报列表长度 1、1、2、2。y 挂载时仍有 x 的同名按钮。三版 [button-shims.js](../app/src/main/assets/st-runtime/shims/button-shims.js) 一致，按 scriptId 分 Map，拆 frame 未同步删除按钮。另测同一个 `__global__`，重复 append 仍为 1，update 返回追加同名项后为 2，replace 传两个同名项也保留 2。TavernRuntimeManager 3610–3630 整表替换，未做累加。 |
| 设备曾达 10 项 | 缺脚本 ID、调用方法、上报 WebView 和同代快照，不能指认具体来源。不同 ID 的同名按钮也可能合法。上报数量不等于 UI 正在展示的数量。 |
| WebView 与内存 | 主机 ensureStarted 在 post 前后判空。renderer gone 可触发恢复。辅助注册、全屏新建、页面重载、取缓存及双 ready 均有各自语义。登记总数含弱键及离场视图，不能代表未释放对象。没有稳定空闲后的存活曲线、堆引用链或实例配对，未证实内存泄漏。 |

双路日志和按钮残留在无面板的主机即可复现。脚本与 WebView 同时重建可能竞争主线程、渲染进程或日志 I/O，仍缺同时间轴帧耗时证明。PERF-02 单列，不把按钮清理并入显示修复。

## 6. 判断、反证和最小修复选择

**已排除的单一解释**包括本样本完全没有挂载、全部由 MVU 未就绪造成、缺 settled 会直接锁住 UI、两次 ready 必然代表两次实例创建。eventOnButton 缺失、第三方语法错误、长文本正则回溯保护可能破坏个别输入，尚无跨卡一致证据。合成用例不依赖这些条件。未排除 Android 设备特有的显示问题。

| 假说 | 支持证据 | 反证、缺口及下一步判据 |
| --- | --- | --- |
| 内嵌视口单位或裁切 | 可控地改变了居中标记位置。高密度下物理像素数直接用作 CSS px，convertPanelVh 只改部分 min-height 写法。 | 不知道原内容是否命中。931/932 与 996 不能推出倍率或触顶。先看实际 CSS 变量、根和首个可见内容的位置、原始及限高值，若完全在可见区则降级。 |
| 缓存复用后高度仍写入旧状态 | HtmlWebViewBlock 115、164–172、229–236、339–343、451–455。take 直接返回旧容器，PanelBridge 持有创建时的不可变 onHeight，旧回调捕获旧 heightDp、stage、contentHash。缓存返回后新组合可能只读到旧高度，JS 又会跳过相同高度。 | 需要 park → take 或内容变更。全新首挂也失败则不足以解释。对比回调所有者、当前组合和 Box 实测高。另查同键多个内容块、Swipe 后 panelKey 改变但 AndroidView 只按 rendererEpoch 建键的情形。 |
| 列表重排、裁切或 WebView 合成异常 | Dialog 绕开 LazyColumn 和缓存，DOM 已可读但无对应像素证据。JS 资源等待也依赖帧推进。 | 未见 renderer gone、零尺寸或明确丢帧证据。若正确几何、可见、持续帧回调和 visual-state 完成时合成标记仍不可见，再针对单个绘制层做对照。 |
| 调度或休眠 | 槽超时、取消、切换时清池、同键合并、活跃键被淘汰都能改变是否存在 AndroidView。休眠时 reloadPanel 只在 !slotGranted 时重新 acquire。 | 本样本已有 mount 和高度，不能以首次未获槽解释。采集异常瞬间 active、slot、park 和 attach，若持续活跃则排除这一支。 |
| 变量、事件及特定脚本 | 存在首读为空、一次重挂机制和非主桥转发中断。外链脚本串行等待、坏图回退也会造成时差。 | 本例两端 hasStat 均为真，桥守卫共用。记录首读与重挂时的目标、非空性、脚本完成及具体资源类型。静态标记也失败时降低优先级。 |
| F05 或 PERF-02 间接施压 | 共享模块和主机生命周期，重建与高频日志可能放大时序问题。 | 无 F05 独有的最小失败，双路日志和按钮残留在 P1 也可复现。需同设备、同输入、同配置的前后差异，或可切换的单一因果证据。 |

**建议先按命中条件选择一处修改，以下均未实施。**

1. 若命中 vh，优先只在 HtmlWebViewBlock.kt 传稳定的 CSS 视口高度，结合实测 DPR 和页面缩放校验，默认比例下用 dp 对应值。PanelMountState.kt 仅在需要时补视口变化更新，避免因旋转或分屏跳过。不要用随面板内容变化的 innerHeight 作固定基准。风险为依赖旧高度的滚动、浮层及视频布局。
2. 若命中复用，先用仅该样本绕过 take 的对照。确认后在 HtmlWebViewBlock.kt、PanelMountState.kt 和必要的 PanelWebViewPool.kt 显式更新活动所有者及回调，离场解绑，按实例和代次拒绝迟到更新，重新上报当前高度。未挂载的孤立实例只释放其自身。风险为误销毁正在复用的视图、重复脚本和丢失表单状态。避免全局关缓存或给每次重组强制重载。
3. 若仅合成失败，先在隔离测试中一次只改变裁切、遮罩或 haze 其中一项，限定修改到有对照证据的列表或容器。风险为滚动性能和既有 WebView 离屏层崩溃。不全局关闭硬件加速。变量、主机刷新和按钮另案评估，保留会话、来源和消息身份校验。

## 7. 下一步真机验证，单轮一次导出

以下是待审方案，现有 G4A 的日志缺少下列字段。本轮没有加入生产埋点，也不要求现在重复导出。建议后续经批准在**一次短时诊断会话**中自动准备合成样本、编号和归档。

1. 冷启动后打开本地合成历史页，顺序展示静态高对比色块、100vh 居中标记、408196 字符异步增高页和延迟变量页。每张首次保持可见至少 8 秒，记录正常、空白、裁切或冻结。首个异常先保留原状，再开小眼睛、关回内嵌。无需发送请求。可在同轮观察原异常历史消息，不收卡片内容。
2. 同一消息短距离滚出再返回，确认是否真的 park/take。再经过至少三个不同面板，确认淘汰后冷建。切换 A → B → A，切一次 Swipe，回到原样本静置。由探针自动对照原值和 CSS 屏高、复用和新建，每次只改一个变量。若没有缓存命中，标为未覆盖。每步只需在本地标记显示状态。
3. **仅结束时导出一份日志。** 使用诊断专用有界摘要，记录设备/系统 WebView 版本、构建、单调时间和序号。现有 appendLog 异步写盘且约 256 KiB 会裁尾，不能只靠时间相邻或普通日志顺序配对。只记录会话内匿名 ID、长度、布尔值和尺寸，不记录 HTML、变量内容、提示词、URL 或密钥。
4. 每项关联会话代次、节点及选中消息、分段、内容摘要、组合所有者、容器/WebView/文档/mount 序号和模式。串起 enqueue、grant、factory、submit、ready 来源、attach/detach、park/take、pause/resume、release、注销、destroy 和 renderer gone。记录 density、DPR、屏高、CSS 变量、root 与标记矩形、原始/限高/Box/原生宽高、列表及全局可见矩形、窗口焦点、isShown、alpha、硬件加速和层类型。
5. 在挂载、首高、首高后约 0.5/3/8 秒和返回时采样。对齐 DOM ready、变量首读及重挂、图片 pending/失败数、字体状态、settle token、帧计数、onDraw 与 postVisualStateCallback。后者仅代表可供下一帧绘制。对合成色块可在设备本地比对像素并只写命中布尔值。主机另记 WebView 创建与文档导航、脚本来源/ID、frame 创建销毁、监听增删及一次派发命中数、按钮操作方式和各 owner 数量，静置后复点。
6. 若几何异常随单项对照消失，按第 6 节选择最小方案。若只有变量或扩展用例失败，转相应专项。若仍无法判定 F05 来源，保留未知。只有确需划定版本边界且已有同机可比的 HD-P1 资料或可安全使用的既有产物时，再做相同输入对照。不要为比较而卸载、清数据或强行降级。

到此停止，等待人工审查。未实施渲染或 PERF-02 修复，未改安全机制，未启动 F06。
