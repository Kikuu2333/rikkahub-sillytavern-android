# HD-P2F 面板装载与会话切换

基于 HD-P2D `73eb8a77908593053da021a734ac7ee2bef2698e`，修复和测试提交 `ebe45f56d6debb4236c6f110199357eff3f30c79`，review/hd-p2f 随后追加本记录。正式分支保持 `8c1e05fa54a0e754a82306494c4dc59d3a9fee9f`。[HD-P2G 构建与核验](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/test/hd-p2g-release/docs/HD_P2G.md) 单列。

## 结论与证据

**会话切换误清理已成立为生产代码可复现缺陷**。仍需真机确认三张异常面板是否都因此不可见。

2026-12-19 HD-P2E 真机，density 2.75、windowDp 873。自制面板四层初高 220px、innerHeight 80，随后 237px，展开 1834px、innerHeight 667，3/8 秒均正常。历史计数 [0,0,1,1,2,2,3,3,4,4,5,5,6,6,6] 完整。星途、MyGO 开场白及 MyGO 历史栏分别早于新绑定约 70、659、38ms 创建。均在绑定后 mount、有正高度而无 P2D 几何。历史栏变量读取成功。全屏在绑定后创建并正常。

历史栏滚出再回后用户确认可见。15:19:39.850 新实例随后四层 2560px、innerHeight 931。15:19:48.424 恢复出现 ownerMatch=false，15:19:52.406 又建实例，8 秒仍正常。缺少操作与实例一一对应，不能认定某次恢复或重建单独导致恢复。两张单消息开场白未测试滚动。

ChatVM 初始化后发布 conversationReady。ChatPageContent 的 LaunchedEffect 还需 RESUMED、设置加载完成和助手匹配。原 ChatList 不等此条件，COMPAT 下 ChatMessage → MarkdownBlock → HtmlWebViewBlock 可独立入队。旧 setActiveConversation 从非空 A 切 B 时先换绑定再全局 resetForTest、清活跃池及离场缓存。若 B 已 acquire，slotGranted 仍真而 activeKeys 丢失，hibernated 成立，AndroidView 被占位替换。panelKey 不变，已完成的 LaunchedEffect 不会自动重启。若已放行但尚未 acquire，旧 gate 不可撤回。若还在队列，清空后 gate 无完成者。旧 cancel、markDone、release 仅凭键也可能影响同名新请求。原生诊断缺失与脱离或代次变化相容，单凭日志不能判断具体路径。

## 修改和成本

- ChatPage.kt 用随 VM、会话、助手和模式重建的 PanelRoute 向普通 ChatList 传递许可。完成原 canBind 下的接线和 setActiveConversation 后才 publish。等待期间仅面板预留 80dp。已绑定页面短暂暂停不主动重建。同目标重复绑定复用代次。原 ChatList 仅 COMPAT 渲染卡片，NATIVE 纯文本与 CONVERSATION 整页路径不改。聊天外 Markdown 不依赖此路由。
- TavernRuntimeManager 在真实 RuntimeBinding 切换前调用 PanelSessions.invalidate。旧面板停止接受桥接、注销辅助视图，重置队列、活跃池和离场缓存，AndroidView 释放时销毁。PanelSession.kt 在原生模式间运行时绑定同为空时也区分目标。面板代次独立于运行时代次，内部队列、缓存、高度键加代次，JS 消息键不变。没有修改 F02–F05 的事件、变量或 Hook 校验。
- PanelLease 按对象核对请求、持有、完成与释放。PanelLoadScheduler.reset 取消活动和待处理 gate，完成 done，已放行者在恢复和 acquire 时检查有效性。pump 按代次和对象核对，空队列在锁内撤销任务引用。保留宿主等待 800ms、单项超时 2500ms、冷却 60ms。手动重载先退役再重新排队。无自动重试、轮询或定时刷新。
- PanelMountState、PanelWebViewPool、HtmlWebViewBlock 在退役后阻止旧高度、旧释放与延迟缓存回收影响新会话，区分全屏和内嵌。活跃 LRU 16、离场 2、高度 64、GPU 限高、P2B 单位和 P2D matchParentSize 均不变。切换后不复用上一代高度，可能短暂显示初始占位。仅跟踪在场挂载和请求，切换清理成本随在场数和等待数增长。
- **独立保留** 同代缓存恢复持有旧 Compose 高度回调。自制和历史栏均曾 ownerMatch=false。T09 用同一个 PanelBridge 在 park/take 后再次上报，原回调仍收到 667。P2D 探针也能观察旧 owner。首次异常早于缓存恢复，未重绑此回调。恢复后的动态展开仍可能失效，需单独验收。未处理 PERF-02。

## 自动化与边界

在仓库根目录按 F05 设置 F05_LIB 后执行 `python tools/st-runtime/p2f/run.py`。编译旧提交及当前实际 scheduler、pool、mount、bridge，新版还编译 PanelSession 和 RuntimeBinding。提取旧清理与休眠表达式、新绑定函数至 postEvent 前的函数体，核对页面接线。Android View、Handler、Compose 状态和宿主服务使用 JVM 替身。测试直接指定交错次序，未在 Android 上制造导航或绘制。旧版 FAIL 行是成功捕获反例。

|编号|事件及结果|
|---|---|
|T01|先绑定再加载，重复入队同一 slot，活跃数 1|
|T02、T05|旧版阻塞首项后清队，两个 gate 均未完成且找不到位置。新版目标绑定前无许可，旧三名等待者全部返回 false，新请求可获名额|
|T03|旧版已放行再切换仍能 acquire。新版过期 grant 不可用|
|T04|旧版 acquire 后清池得到 hibernated=true、队列 0。新版绑定前禁止该顺序，同目标再次绑定保持活跃|
|T06、T07|旧版迟到的同键完成及释放能命中新项。新版切换后旧桥高度不再送达，迟到 done/dispose 不影响同名替代者|
|T08|A→B→A 代次键不同，旧请求不能释放返回后的名额|
|T09|同代重新申请复用挂载状态，旧回调问题如上|
|T10、T11|第 17 项淘汰最旧项，第三个离场项挤出第一个，串行测试实测冷却 60ms|
|T12、T13|独立全屏状态释放不清内嵌，渲染器退出清挂载，手动重载的退役与重新申请、排队取消通过|
|T14、T15|COMPAT→NATIVE→NATIVE→COMPAT 隔离通过，关闭后拒绝入队，诊断上限通过|

Node 118/118、独立 Kotlin 60/60、mvu-browser.cjs --f05 生产链路及本地 HTTP/SSE、重试、工具、中止零调用通过。P2B 视口原断言复跑通过，首次并行执行时 large 在 settled 后首次只读到 120、750ms 后读到 120→320，合成脚本有 100ms 定时展开，未修改夹具或断言。P2D 原测量与诊断、Chromium --layout 六组各内嵌和全屏均通过，脚本各一次。git diff --check 通过。无模拟器，AndroidView 实际回收顺序、合成、触摸及像素显示待真机确认。

## 诊断和一次批量复验

按 [P2F] 的 g 面板代次、n 序号、p 内部键哈希、req 请求身份关联 bind、closing、cleared、enqueue、grant、acquire、slotGranted/hibernated、release、park/take/evict。容器 create、attach、detach、mount、首正高度、skip/invalid 通过 id 对应 [P2D] id 的第一段。skip 给出活动、owner 和预算，invalid 给出挂载、释放、实例与运行时代次。无须先满足 P2D 采样条件。每请求最多 24 条，每代最多 160 条，文件轮转额外保留旧段最多 96 条短 P2F 记录。日志仍可能轮转或异步乱序。无需导出卡片内容。

1. 独立审查后覆盖安装，核对关于页、旧聊天与历史变量。冷启动后首次打开星途单消息开场白，不滚动、不先点小眼睛，停留 9 秒。
2. 直接切到 MyGO 单消息开场白，再切到 MyGO 历史栏，各停留 9 秒。先记录内嵌首屏，再对照一次全屏并退出。历史栏滚出再返回，记录滚动前后变化。
3. 自制状态栏展开，滚出再回后再展开。快速 A→B→A 一次，最后停留 9 秒。只在结束时导出一次运行时日志，附各面板现象和操作顺序。无需导入或生成。
4. 检查新 g 先 bind 后入队，首次 acquire 后有无异常休眠，比较 create/attach/mount/height 与 3、8 秒尺寸。若调度与尺寸正常仍空白，再单独调查绘制。仅恢复后异常且 ownerMatch=false 则单列缓存问题。

## HD-P2H 正式结案

2026-12-19。依据用户真机结果和 ChatGPT 对候选源码、Release 及最终日志的独立核验，正式接受 P2B、P2D、P2F。fix/mvu-compat 从 `8c1e05fa54a0e754a82306494c4dc59d3a9fee9f` 快进至 `4587c27f0d1be733c536c97fdd8ba8772fbcde15`，随后仅追加验收文档。未引入构建分支的专用提交。

真机使用 [HD-P2G Release](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50472136874/artifacts/17303534844)，构建提交 `e28703e22c86be7f36246a697d570edfc064399b`，APK SHA-256 `513e205e9c6ba4f4ceb49efb613d70ff4979a1c48b12ee33e118f6226b489d06`。

|真机用例|结果|
|---|---|
|T01 星途璀璨单消息复杂开场白|通过|
|T02 MyGO 单消息复杂开场白|通过。用户此前在上游已观察到超长面板滚动不流畅，本轮未量化|
|T03 MyGO 历史状态栏|通过|
|T04 滚动返回|通过|
|T05 自制状态栏动态展开|通过|
|T06 滚动返回后折叠及展开|未测试（用户更正，不要求补测，缓存旧回调问题继续暂缓）|
|T07 快速 A→B→A|通过|

最终 1045 条日志中 152 条 P2F 诊断。入队、放行、acquire、创建各 9 次。未观察到 hibernated=true、P2F skip 或 invalid。上述三个原异常面板均在绑定后创建，依次相隔 25、62、32ms。density=2.75、windowDp=873。两张开场白原生高度均为 4095px，innerHeight=1489 CSS px。历史栏 2560px、931 CSS px。自制面板 86→667dp 对应 237→1834px。主要样本 8 秒诊断正常。

实验会话 `f0e32abb-3883-45bf-b1c8-ca53fc962b29` 历史计数 `[0,0,1,1,2,2,3,3,4,4,5,5,6,6,6]` 完整。本轮无新模型生成，沿用既有 F05 验收边界。没有观察到离场缓存 take，滚动返回通过不能证明旧高度回调所有者缺陷已修复。超长滚动性能、PERF-02 按钮残留、eventOnButton 缺失、第三方脚本异常、正则兼容及原清单其他未完成项继续保留。结论仅限以上场景。
