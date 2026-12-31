# HD-4F.3 / F21-C 长面板手势交接

定向修订及后续验收条件见 [F21-C-R1](HD_4F_3_F21_C_R1.md)。下文记录原候选。

基线 `0393c01f194389b06683143b9ade45ad5f4baa81`。仅检查消息内联面板。全屏由独立 Dialog 承载。

## 修改前的调查结论

项目使用 Compose BOM 2026.09.00。用 Gradle 9.6.0 读取仓库版本目录，单独解析 app 和子模块的 Compose 依赖及传递依赖，Android UI、Foundation 均为 1.12.1。核对 Google Maven 的 [UI 源码](https://dl.google.com/dl/android/maven2/androidx/compose/ui/ui-android/1.12.1/ui-android-1.12.1-sources.jar) 和 [Foundation 源码](https://dl.google.com/dl/android/maven2/androidx/compose/foundation/foundation-android/1.12.1/foundation-android-1.12.1-sources.jar)，SHA-256 与仓库 P2D 固定值一致。以下为源码推导，未采集 Android 设备日志。

1. ChatList.kt 的 LazyColumn 使用默认正序。LazyList → scrollableArea → DragGestureNode。AndroidViewHolder 安装 nestedScroll 和 PointerInteropFilter。DOWN 经 Initial → holder.dispatchTouchEvent → PanelContainer → WebView。容器的 onInterceptTouchEvent=false 只控制自己的子 View。旧 listener 返回 false，WebView 仍会执行原生 onTouchEvent。
2. AndroidViewHolder.android.kt:297 将禁止拦截请求传给过滤器和原生父级。PointerInteropFilter.android.kt:227–285 在 Initial 就派发未消费的 MOVE。若此前禁止拦截，它在 Initial 消费，若 View 在派发中请求禁止拦截，它在 Main 提前消费。旧代码对所有手指事件请求 false，可能撤销已有保护，且没有方向、余量或生命周期状态。
3. Draggable.kt 的 AwaitTouchSlop 可以在 Main 抢到超过阈值的 MOVE。Final 发现事件已消费且允许拦截，过滤器发送 CANCEL 并进入 NotDispatching，直至触点全部抬起。先 true 后 false 也不能撤销本帧已发生的消费。AwaitGesturePickup 仅在 Final 看到未消费的事件才重新等待 slop。即便成功接管也无法在同一手势中还给已取消的 WebView。这解释了偶发短移、中断及需要重新按下的现象。
4. Chromium [AwContents.onTouchEvent](https://chromium.googlesource.com/chromium/src/+/main/android_webview/java/src/org/chromium/android_webview/AwContents.java) 转发 EventForwarder，显式保护手写笔命中编辑框。未见一般手指 CSS 边界向 Compose 报告剩余量的保证。[AwScrollOffsetManager](https://chromium.googlesource.com/chromium/src/+/main/android_webview/java/src/org/chromium/android_webview/AwScrollOffsetManager.java) 使用容器高度、最大根偏移及容器 scrollY。canScrollVertically 不能代表嵌套元素。设备 WebView 提供程序版本仍需记录。
5. 用[验收页](../tools/st-runtime/f21/c/acceptance.html)在 Chromium 156.0.8078.79、390×780 下发触摸。独立内滚时根为 0，内层到 135 并收到 touchcancel。长正文到 touchend 时根为 255。混合场景从内层距底 45 px 开始连续上划，内层到 1829，根仍为 0，同指反向内层回到 1719。Chromium 会保持已选中的滚动节点，不能假定会自动换到根。浏览器没有 Android 父级。

## 方案选择

保留原生触摸序列。到边界通过 AndroidViewHolder 的 NestedScrollingParent3 通道交接位移。其 onNestedScroll 将未消费的 Android dy 取反送到 dispatchPostScroll，ScrollableNestedScrollConnection.onPostScroll 通过 performRawScroll 处理方向，onNestedFling 可将未消费速度交给 Compose。避免让列表先取消子 View 再尝试重建手势。

## 实现与边界

- [HtmlWebViewBlock.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/HtmlWebViewBlock.kt) 保留原有 DOWN 时的池访问、交互记录和焦点设置，listener 仍返回 false。仅内联 WebView 创建 [PanelTouch](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/PanelTouch.kt)。禁拦截期间 View 持有原始触摸流，列表接收实际的嵌套滚动，未关闭 userScrollEnabled。原生 WebView 收到真实 UP 或 CANCEL。
- [PanelGesture](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/PanelGesture.kt) 使用系统 scaledTouchSlop，首段扣除阈值，后续按屏幕物理坐标逐段判断方向。横向或多指保留原生路径。根文档查询 canScrollVertically(±1)。内层实际滚动后只看其方向，未锁定时也允许根文档承接。反向不必重新越过阈值。只有外层实际消费且最后方向匹配时才把抬手速度交给父级。
- [panel.html](../app/src/main/assets/st-runtime/panel.html) 加载 [panel-scroll.js](../app/src/main/assets/st-runtime/panel-scroll.js)。每次手指 DOWN 异步命中一次，横纵坐标统一用视口宽度换算。监听滚动、尺寸、DOM 和选区变化，仅在可滚方向或锁定状态变化时通知宿主。触摸移动不执行 JS 查询，不写 scrollTop，不合成事件。命中前优先保留原生滚动，确认无内外网页余量后才转交暂存的短面板位移。
- 每个 WebView 独立维护序号及监听。UP、CANCEL、离场、重新挂载、导航和渲染进程退出时清理。旧序号或已结束的回调无效，崩溃后不再调用该渲染进程。全屏继续走独立 WebView。未改 PanelMountState、PanelContainer 的高度测量、缓存池、48 ms 合并、挂载请求、DOM 校验、heightGeneration、回调所有者或 GPU 上限。

### 实测范围

Gradle 9.6.0 的 `:app:dependencies --configuration debugRuntimeClasspath` 再次确认 ui-android 和 foundation-android 均解析为 1.12.1。此环境缺 NDK，使用仓库外的 Gradle init 脚本在 finalizeDsl 中仅清空 CMake path 以查询依赖，未修改依赖声明或提交构建配置。

| 层次 | 结果 |
| --- | --- |
| JVM | 新增 [PanelGestureTest](../app/src/test/java/me/rerere/rikkahub/ui/components/richtext/PanelGestureTest.kt) 9 项通过，F21 既有 69 项通过。R1 队列、首帧宽度、P2D 测量和释放探针通过。密度 3 的 GPU 边界连续为 4095 px |
| AndroidX 源码片段 JVM 回放 | [interop.py](../tools/st-runtime/f21/c/interop.py) 编译固定版本过滤器、拾取及 holder 嵌套传递函数，事件对象、父级越过 slop 的消费和布局使用替身。旧路径为 DOWN MOVE CANCEL，仅切换开关为 DOWN MOVE MOVE MOVE CANCEL，嵌套路径为 DOWN MOVE MOVE MOVE MOVE UP。Android dy +12、−7 对应 Compose −12、+7 |
| Chromium | [scroll.cjs](../tools/st-runtime/f21/c/scroll.cjs) 通过，覆盖真实触摸、根与独立元素、反向、CSS 变更、节点删除、点击、输入、弹窗和 DOM 选区。F21 Host 与浏览器回归通过。另用 panel.html 挂载验收页，混合正文 15480 CSS px，视口 1365，内层顶部正确报告只可向下 |
| Android 源码编译 | Android 37 android.jar、Kotlin 2.4.21、Compose 编译器及 Android 1.12.1 依赖独立编译面板、状态机、会话、调度器、缓存及测试通过。应用外围服务、图标、设置和资源用替身。未做完整 App 构建 |
| Android Instrumentation | [PanelTouchTest](../app/src/androidTest/java/me/rerere/rikkahub/ui/components/richtext/PanelTouchTest.kt) 已编译，未执行。包含窗口注入的短面板交接、长正文与 CANCEL、独立内滚到底后同指反向三项。无连接设备或可用模拟器，未构建 APK |
| 真机 | C01–C15 全部待验收 |

复跑独立探针时按 [F21-AB](HD_4F_3_F21_AB.md) 设置 F05_LIB、COMPOSE_SOURCES、CHROMIUM，安装 Playwright。P2D 需要本地有历史提交 f2e25dd。JVM 新增套件也可用项目标准 JUnit 任务运行。

```bash
python3 tools/st-runtime/f21/c/interop.py
node tools/st-runtime/f21/c/scroll.cjs
python3 tools/st-runtime/f21/r1/width.py
python3 tools/st-runtime/f21/r1/queue.py
python3 tools/st-runtime/f21/run.py
python3 tools/st-runtime/p2d/layout.py
```

仍需实机确认设备 WebView 的滚动锁定、选择柄、键盘、边缘反馈、快速甩动及低帧率。内层余量通过异步通知更新。跨边界的单个 MOVE 无法从 WebView 公开接口获得逐像素消耗量，按已确认边界后的移动交接。若整个短手势在首次命中回调前已结束，迟到结果会被丢弃。命中检测仅覆盖当前文档的普通 DOM。不会进入 iframe，也不会穿透开放或封闭 ShadowRoot，最多能识别宿主元素和外部祖先。

## 真机验收清单

把[独立验收页](../tools/st-runtime/f21/c/acceptance.html)全文放入华灯兼容模式消息的 HTML 代码块。准备两条含面板的消息，前后各留足普通消息，先把目标面板移到列表中段。记录设备、系统、WebView 版本、显示密度、手势方向和是否收到 CANCEL。手机浏览器单独打开可检查网页，外层交接必须在聊天中验收。以内层行号、正文行号和相邻消息位置分别判断三个滚动体。顶部菜单切换场景，切换长页后可先回到正文顶部。

| 编号 | 动作与通过标准 |
| --- | --- |
| C01 | 选“长正文”，在正文反复上划、下划和甩动。编号连续变化，减速自然，未到边界时相邻消息位置稳定 |
| C02 | 选“独立内滚”，从绿框中间上划。仅内层编号变化。再选“混合”复测 |
| C03 | 内层向顶部滑到标记后保持接触继续下拉。无可用网页余量时聊天向前滚动 |
| C04 | 内层向底部滑到标记后不抬手继续上推。聊天向后滚动。混合页另起一指从边界滑动时，检查可滚的根文档能否接手 |
| C05 | 正文顶部从框外下拉，能看到前面的消息 |
| C06 | 正文底部从框外继续上推，能看到后面的消息 |
| C07 | 在 C03–C06 接管后保持手指接触并反向，检查网页可滚时恢复，列表不同时继续同向滑动 |
| C08 | 选“短面板”，从文本空白处双向滑动，列表跟手并有惯性。普通消息仍能正常滚动 |
| C09 | 点计数按钮，每次只增加 1。在按钮上拖动不误点 |
| C10 | 长按文字、拖动选择柄、复制。检查文字和选择位置，列表不抢拖动 |
| C11 | 输入中文、关闭键盘、打开和关闭弹窗。检查输入内容、焦点和关闭后的滚动 |
| C12 | 黄条左右滑到两端，聊天不发生纵向跳动。再双指触摸，抬起后单指恢复 |
| C13 | 两个面板交替滑动，一个停在内层底部，另一个保持自己的位置和方向 |
| C14 | 滚出屏幕后返回，检查首帧高度与首次拖动。重载及流式替换后复测，旧手势不影响新内容 |
| C15 | 展开全屏滚动、输入后返回，内联高度和交接正常。再检查普通消息与其他面板 |
