# HD-P2D 内嵌面板首次测量与尺寸跟踪

从 HD-P2B `f2e25dd509d728ab562bc50d713f2425980c68aa` 建立 `review/hd-p2d`。生产和探针提交 `88df5ef371cc359c94a1627cf2f89127b5a7a263`。候选分支随后只追加记录。正式分支仍为 `8c1e05fa54a0e754a82306494c4dc59d3a9fee9f`。Release 的来源、构建和验签见构建分支的 [HD-P2E](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/test/hd-p2e-release/docs/HD_P2E.md)。

**结论**　已证实首次测量缺少高度保证。本候选只修这一点并增加诊断。尚未证明该缺口导致复杂面板持续异常，未做新版本真机验收。

## 旧版真机证据

2026-12-19 用户反馈及日志摘要，HD-P2C `a4c37f78e4e7c66efb1b9aa8dd9c162f036c77ff`，覆盖安装及数据正常，历史变量复查为 `[0,0,1,1,2,2,3,3,4,4,5,5,6,6,6]`。density 2.75，窗口高 873dp，内嵌注入和 CSS 基准均 873，全屏不注入。以下高度除限高外均为 CSS px。

|面板|原始高度|限高后 dp|innerHeight|root|间隔|
|---|---|---|---|---|---|
|星途璀璨开场白|2925|1489|0|2925|单点|
|MyGO 开场白|3765→3841|1489|0→0|3841|76ms|
|MyGO 历史状态栏|932→931|932→931|0→0|879→878|630ms|
|正常自制状态栏|86→667|86→667|0→86|85→667|约 1.15s|
|星途、MyGO 历史全屏|2843、996|填充|816|2843、943|各单点|

均为新实例且 ownerMatch=true。正常样本首次也为零，回调与重测、JS 读取之间无同步屏障。无法推定 8 秒后仍为零，DOM 有内容也不能证明像素可见。历史状态栏小于限高，缓存旧回调和 GPU 限高均不足以解释整批样本。保留 P2B、F05 的结论和边界。

## 源码与选择

1. ChatList.kt 的 ChatListNormal → LazyColumn → ChatMessage.kt 的 MessagePartsBlock → Markdown.kt → HtmlWebViewBlock.kt。该内嵌路径没有固定的纵向上限。PanelLoadScheduler 控制装载名额，PanelWebViewPool 控制驻留、离场缓存及限高。未获得名额或休眠时占位符不代表 WebView 已存在。
2. 对照 P2C APK 的 AndroidX 版本和 Google Maven 1.12.1 源码。LazyListMeasuredItemProvider.kt 34–39 纵向子项 maxHeight 为 Infinity。外部 Box 设 heightIn(min=80.dp)，Box.kt 68、132–194 默认不传播最小约束，普通子项经 copyMaxDimensions 失去最小高度。Size.kt 694–723 的 FillNode 在无界方向无法填满。AndroidViewHolder.android.kt 460–489、533–552 将 MATCH_PARENT 与无穷上界组合成 UNSPECIFIED(0)。AOSP android-16.0.0_r1 FrameLayout.onMeasure 179–260 对单个 MATCH_PARENT 子项不保证二次测量。空内容时外层可占 80dp，里面却允许为零。UNSPECIFIED 的参数零不代表设备必然测得零。
3. **仅内嵌 AndroidView 从 fillMaxSize 改为 BoxScope.matchParentSize**。Box 先按 20dp 进度指示器及 80dp 最小约束确定大小，再固定测量匹配子项。已有缓存高度或正高度时按 Box 的实际尺寸固定测量。这样不会把最小约束传给指示器，也不依赖 FrameLayout 将最小高度再次传给 WebView。无需为子项另写一份高度计算。代价是初始阶段不再依靠 WebView 的固有高度撑开 Box，若没有正回调仍需排查挂载或桥接。
4. runtime.js panelResize → PanelBridge.panelResize 主线程投递并检查释放 → applyHeight → 缓存并更新 heightDp、释放调度名额 → Box.height → AndroidView → PanelContainer(FrameLayout) → MATCH_PARENT WebView → 浏览器更新 innerHeight 与绘制。按默认缩放把上报数值作为 dp，限制为 48 至 min(1600, floor(4096/density)) dp（安全上限另有下界）。正高度阶段旧实现已有有限上界，fillMaxSize 给出精确尺寸。状态快速写入可合并为最后值，两次同为 1489dp 时不需要再布局。未证明正高度后存在漏测，未添加 requestLayout、重载或脚本调用。缓存旧 owner 风险独立保留。
5. WebViewPresence.active 时 ChatList 走 topScrimOverlay，另一条路径走 topFadingEdge，仍有 hazeSource 和消息形状 clipDrawing。LazyColumn 裁切、图层合成、attach、可见性及超限后的内部滚动仍需真机区分。全屏 Dialog 保留 fillMaxSize。没有更改这些路径、硬件加速、缓存、事件或 F01–F05。

## 如何读日志

按 `[P2D] id=WebView身份/采样代次/样本序号` 配对。原生行沿用 [P2B]，先记原生状态，JS 回复异步、可能延迟或缺失，两行不保证同帧。仅输出几何和状态。每实例最多 12 对，跨重挂和缓存不重置。挂载或恢复、前两次正上报、最多三次 WebView 尺寸变化、首次正上报后约 500/3000/8000ms 和配置变化共享预算。布局通过主线程排队观察，可合并到较新状态。无逐帧观察。内存队列 400 条，文件约 256 KiB 滚动，单实例通常几 KiB，其他运行时大量输出仍可能轮转。

- mode、reason、density、windowDp、restored、ownerMatch 区分环境。h 为当前采样窗口的正回调计数，raw 为最近一次上报，limitDp 对应回调所有者，reqDp=当前请求#变更次数，按当前 Compose 所有者计。全屏 fill 无固定请求，reqDp=0。
- boxPx、slotPx 为 Compose Box 和 AndroidView 物理尺寸，尚未收到尺寸时为零。framePx、webPx 为测量宽高/实际宽高，逗号后四位依次为 attached、laidOut、layoutRequested、shown，斜杠后为 visibility 整数。rectPx 为 WebView 全局可见矩形或 none，另有 alpha、hw、layer。矩形非空不证明最终像素可见。
- JS 数组依次为注入高度、CSS 基准、DPR、innerHeight、root.offsetHeight、innerWidth，除 DPR 外单位为 CSS px。只允许长度受限的数字数组。
- PanelMountState 只新增挂载通知。容器有独立 Handler，退出、脱离、重挂或渲染器退出时清除任务。TavernRuntimeManager 只读暴露已有 binding.generation，任务触发时若代次、实例、挂载或释放状态失效即放弃并清除余下任务，旧 JS 回复丢弃。没有为观察代次另设轮询。

## 可执行证据

复用 F05 独立 Kotlin 环境的 F05_LIB，COMPOSE_SOURCES 指向可写缓存。运行 `python tools/st-runtime/p2d/layout.py`，缺失的 3 个源码包按固定版本下载并校验 SHA-256。读取 P2B 和候选的实际修饰符，提取上述 Lazy、Box、Fill、obtainMeasureSpec 函数体及生产限高函数，JVM 替身提供约束、子项和空内容测量。宽 990px、density 2.75 下初始 Box 均为 220px，旧子项 UNSPECIFIED(0)，新子项 EXACTLY(220)。以下正高度两版相同。

|输入|原生精确高度 px|Chromium 内嵌最终 CSS px|
|---|---|---|
|86|237|86|
|86→667|237→1834|667|
|932→931|2563→2560|931|
|2925|4095|1489|
|3765→3841|4095→4095|1489|
|100vh|2401|873|

- 同一 JVM 探针提取生产 PanelContainer，用替身时钟验证早到回调、缓存恢复身份、同限高仅一次变化、三个延时、配置预算和 detach、stop、dispose、切代、替换、重挂后无旧输出，均通过。
- `node tools/st-runtime/p2a-browser.cjs --layout` 在 Chromium 156 运行生产 JS。模拟内嵌初始 80、全屏 816，按真机时间间隔改变高度。12 组均仅执行一次脚本，达到预期后继续观察 1.6 秒无多余上报，全屏始终 816。此处浏览器大小由夹具设置。
- HD-P2B 专项 `python tools/st-runtime/p2b-viewport.py` 通过，DPR 1/2/3 下屏高 800 时中心 400，配置切换 360→480→800 同内容更新。Node 全量 118/118，独立 Kotlin 四组 60/60，mvu-browser.cjs 默认及 --f05 本地 HTTP、SSE、重试、工具及中止通过，中止零调用。未调用付费服务。
- HD-P2A 原始浏览器探针也已完整运行并正常退出。git diff --check 通过。
- 无 Android 模拟器或真机。JVM 没有执行真实 Compose 重组、FrameLayout 与 Chromium 合成。上述数据不能代替真机像素验收。

## 一次批量复验

1. 独立审查后覆盖安装，核对关于页与旧聊天、变量。无需导入或生成。先打开自制状态栏，展开并停留约 9 秒。
2. 打开原有星途璀璨开场白、MyGO 开场白及历史状态栏。每个首次进入后保持目标在屏幕内约 9 秒，记录空白、截断或正常，再用小眼睛全屏对照并退出，检查长内容能否滚动。
3. 在 MyGO 历史状态栏滚出再返回，切一次会话再返回。如方便旋转或分屏一次，观察展开和回到原配置。完成后立即导出一次运行时日志，附各面板现象和大致顺序即可。
4. 优先比较 +3000、+8000。请求为正而 slot、frame 或 web 仍为零则沿第一个分歧点查布局。原生高正确而 inner 仍零则查 WebView 视口同步。均正确时结合 rect、flags 与肉眼结果再查裁切、图层、内容及长页内部滚动。仅恢复时 ownerMatch=false 再单列核查缓存。不要据此直接认定泄漏或 F05 回归。
