# HD-4F.3 / F21-C-R1 独立审查修订

分支 `review/hd-4f-3-f21-c-r1` 从 [F21-C](HD_4F_3_F21_C.md) 的 `3461e05337a58e3b05d8931c4644127094f7ac0d` 直接创建。父提交是 [F21-AB-R1](HD_4F_3_F21_AB_R1.md) 的 `0393c01f194389b06683143b9ade45ad5f4baa81`。仅提交候选，保留原真机清单 C01–C15。下文 06–08 按任务末三项的顺序编号。

## F21C-01 方向与首次回调

[MotionEvent.getRawY](https://developer.android.com/reference/android/view/MotionEvent#getRawY()) 沿屏幕向下增加。[View.canScrollVertically](https://developer.android.com/reference/android/view/View#canScrollVertically(int)) 使用内容偏移的方向。Compose UI 1.12.1 的 AndroidViewHolder 将未消费的 Android 位移取反用于 post-scroll。固定源码片段回放得到以下映射。

| 手指 | Android dy = 上次 rawY − 本次 rawY | direction | DOM 可用方向 | Compose available.y |
| --- | --- | --- | --- | --- |
| 上移 | +12 | +1 | down，向文档底部 | −12 |
| 下移 | −7 | −1 | up，向文档顶部 | +7 |

原逻辑在任意方向有余量时放弃所有待定位移。现在越过 scaledTouchSlop 后，每次 MOVE 只查询该方向的根余量。命中前分别按正负方向累计，并区分根已到边界、根有余量两种情况。首次有效结果按以下规则结算一次。

1. 命中链在该方向有余量，保留网页原生处理。根可达且有余量时同样不补发。
2. 命中链无余量，交接根已到边界的部分。只有 CSS 明确阻断根时才把另存的根有余量部分也交接。先判各自方向再合并未消费净值，防止反向的网页位移抵消宿主位移。
3. 只有净值与末次方向一致才允许这次交接参与甩动判断。后续回调只更新缓存。多指、横向、UP、CANCEL 和生命周期清理丢弃未确认的缓存。若短划在首个结果之前已经抬手，列表可能没有移动。此时再补发会在手指离开后或新手势中引入跳动。

## F21C-02 浏览器滚动链

从命中元素向外，只统计可达 CSS 容器。Java Bridge 第五个参数 `blocksRoot` 与实际滚动锁定 `latched` 分开，避免 Kotlin 再用根余量推翻 CSS 限制。两者任一成立都会停用根回退。网页尚能消费时不交给列表。下表假设单指纵向已越过阈值且没有选择操作。

| CSS 与触点 | 浏览器内部预期 | Compose 宿主预期 |
| --- | --- | --- |
| 内外都有余量 | 先内滚，实际滚动后锁定内层 | 暂不交接 |
| 内层抵边，同指继续 | Blink 可继续锁定该节点 | 确认边界后下一段同向位移交列表，反向有余量时回到内层 |
| 边界处新 DOWN，默认 auto | 可向外层或根传播 | 仅在该方向无网页余量时交接 |
| 内层或中间滚动容器的 overscroll-behavior-y 为 contain 或 none | 允许本层滚动，链止于该层。边缘视觉反馈由浏览器处理 | 该层及以内均无余量时可交接，忽略不可达根的余量 |
| 命中路径 touch-action 为 none | 不允许浏览器平移，保留原生触摸事件，当前触摸中途改样式不重新开启平移 | 允许宿主处理纵向拖动。作者自定义的 JS 拖动仍可能与宿主并行 |

宿主列表在网页之外，CSS 不直接修改其滚动开关。没有写入 DOM 偏移、改作者样式、拦截 DOM 默认事件或从 MOVE 查询 JS。这里不推断脚本 preventDefault、自定义手势或所有单向 pan-* 组合。

## F21C-03 选区与手柄

Chromium [RenderWidgetHostViewAndroid::OnTouchEvent](https://chromium.googlesource.com/chromium/src/+/main/content/browser/renderer_host/render_widget_host_view_android.cc) 会将手柄事件交给 OnTouchHandleEvent，普通路径命中后也可请求禁止拦截。[TouchSelectionController](https://chromium.googlesource.com/chromium/src/+/main/ui/touch_selection/touch_selection_controller.cc) 处理起止手柄及长按拖动。以上为上游源码依据，设备提供程序可能不同。禁止父拦截本身无法阻止子 View 主动派发 nested scroll。

begin 读取现有 Range。以折叠端点下方的局部区域估计手柄，空矩形时用首尾文本矩形回退。横向各约 20 CSS px、向下约 40 CSS px，按视觉视口缩放调整。这是启发式估计。已有选区的其他正文仍按普通手势处理。忽略重复的原选区通知，触点相关的新选区或端点变化保护本次操作，折叠时解除。没有更改选区、焦点、长按处理或 ActionMode。

WebView 没有向 DOM 公开原生手柄热区。换行、双向文字、系统缩放和手柄形状可能让相邻文字误中或漏中。不能从桌面程序化选区推断原生拖柄或复制菜单通过。

## F21C-04、08 动态范围与监听成本

固定高度盒中远端文本原地变化可以只改变 scrollHeight。手势期间监听 characterData、childList 以及 class、style、hidden 变化。MutationObserver 同一帧合并，只遍历命中祖先，路径没变时不重新注册 ResizeObserver。删除命中节点后按原触点重新命中替代节点。scroll、selectionchange 和 ResizeObserver 直接更新，清理时取消未执行的帧。桥仅发送不同状态。

Chromium 用固定 260 CSS px 盒，触点在第一个子节点，仅更新最后一个文本节点的 data。500 次写入后 scrollHeight 超过 9000，缩短后恢复 260。另在五帧内反复插入和移除 500 个元素并改透明度。注册数保持 4，手势中 disconnect 为 0，含初始值共 3 个桥报告。此结果验证了合并与去重。整棵文档仍有生成变更记录的开销，持续动画可能每帧触发一次路径检查，未做真机帧耗时测量。

## F21C-05 异步边界

捕获阶段在收到 scroll 的同一次分发中立即上报，绕开 DOM 变更批处理。新增反例把内层从 340 缩到 300 CSS px，浏览器在 260 高的视口中将偏移从 80 收回到 40。下一次 DOWN 早于旧 scroll 通知时，旧通知会误锁新目标。现在记录新路径的初始偏移，未发生新纵向变化的通知不能加锁。Java 侧仍以每个 WebView 的序号拒绝迟到回调。

跨边界的 MOVE 及 JS、Java Bridge、主线程投递期间的继续移动仍可能损失。JVM 用例假定剩余 6 px，在三段 6 px 后才收到通知，后两段共 12 px 可能未传给列表，随后三段各 6 px 正常交接。这是构造的时序示例，既非设备测量也非损失上限。公开接口无法逐段确定 Chromium 已消费量，猜测补发可能导致双滚或突然跳动。主线程越忙、手指越快，短暂停顿越容易被察觉。

## F21C-06 Android 设备验证

原三项通过窗口注入覆盖短面板交接和 UP、长页保留滚动并接收 CANCEL、内层抵底后列表接手并同指反向。测试使用 AndroidView 内的 FrameLayout、WebView、生产 PanelTouch 与 LazyColumn，覆盖实际 holder 与 NestedScrollingChildHelper 路径，未涵盖整个聊天页和缓存池。新增四项覆盖长按选中后普通短面板拖动、原生起始柄向上跨行扩选、双指转单指与下一次 DOWN、可滚根内快速连续 MOVE 抵边后继续交接。拖柄同时断言选区变长和列表静止，不能靠没碰到手柄通过。

设备复核时记录 Android、WebView 版本、密度、刷新率和屏幕录像。检查 C03–C08、C10、C12、C14，至少复测以下场景。

- 慢速和快速分别跨上下边界，在边界继续滑动约四分之一面板高度。对照 PanelTouchTest 日志的列表偏移序列与录屏。确认边界后继续同向移动应看到列表跟进，不需抬手，无持续停滞、倒退或整段突跳。低帧率复测并记录停顿帧数、移动距离和是否双滚。
- 抵边反向、立即开始下一手势和交替滑动两张卡。检查新方向、根及列表不会受上一手势的迟到通知影响。短划若先抬手，检查没有事后补跳。
- 原生长按出现复制菜单，拖动两端手柄，检查选中内容和复制结果。保留选区后从普通正文及短面板空白处拖动，确认页面或聊天可滚。双指过程中列表不抢，抬起后新手势恢复。

## F21C-07 Shadow DOM

兼容范围是当前文档的普通 DOM。document.elementFromPoint 与 parentElement 不进入开放或封闭 ShadowRoot。两者只能判断宿主元素和外部祖先，也不进入 iframe。开放根若要完整支持仍需处理嵌套命中、slot、独立观察及不跨边界的 scroll 事件，本轮未扩展。

## 复跑与证据分层

依赖目录按 [F21-AB](HD_4F_3_F21_AB.md) 设置。以下在仓库根运行，F05_LIB 已通过 fetch.sh 准备，COMPOSE_SOURCES 指向 AndroidX 源码缓存。P2D、P2F、P2B 另需各脚本引用的历史提交。Java 21、Kotlin 2.4.21、Node 24、Playwright、Chromium 156.0.8078.79。

```bash
p=me/rerere/rikkahub/ui/components/richtext
f=tools/st-runtime/f21
cp=$(echo "$F05_LIB"/*.jar | tr ' ' :)
out=$(mktemp -d)
java -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect \
  -cp "$cp" -d "$out/gesture.jar" "app/src/main/java/$p/PanelGesture.kt" \
  "app/src/test/java/$p/PanelGestureTest.kt"
java -cp "$out/gesture.jar:$cp" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.ui.components.richtext.PanelGestureTest
python3 "$f/c/interop.py"
node "$f/c/scroll.cjs"
node "$f/c/revision.cjs"
python3 "$f/r1/width.py"
python3 "$f/r1/queue.py"
python3 "$f/run.py"
python3 tools/st-runtime/p2d/layout.py
python3 tools/st-runtime/p2f/run.py
python3 tools/st-runtime/p2b-viewport.py
```

| 层次 | 本轮结果 |
| --- | --- |
| 实际执行通过 | PanelGestureTest 原 9 项及新增 7 项，F21 原 69 项，Host 探针 |
| 实际执行通过 | interop.py 固定版本 AndroidX 片段回放，事件、父级和布局为 JVM 替身 |
| 实际执行通过 | 原 scroll.cjs、修订 revision.cjs、panel.html 的 Chromium 回归。真实浏览器触摸，桥参数收集器没有 Android 父级 |
| 实际执行通过 | R1 队列最终仅接受 A1、B4、A7、D9、S11、C13。恢复宽度 990 px，三次高度均为 1834 px，下一项位置均为 1934 px。GPU 限高连续两次 4095 px。P2D 测量、恢复和清理通过 |
| 仅编译通过 | 以 Android 37 android.jar、AndroidX Core 1.19.1、Compose 1.12.1、Kotlin 及 Compose 编译器插件 2.4.21 独立编译 PanelGesture、PanelTouch、PanelTouchTest。沿用原 createComposeRule 的弃用警告。没有完整应用构建 |
| 静态检查通过 | 三个变更脚本的 node --check、git diff --check。生产差异仅涉及 PanelGesture.kt、PanelTouch.kt 和 panel-scroll.js，未改 48 ms 合并、请求身份、DOM 内容校验、heightGeneration、缓存恢复、GPU 预算与生命周期代码 |
| 未执行 | Android Instrumentation 7 项与真机清单。adb devices -l 为空，无可用 AVD 或 /dev/kvm。仅尝试 :app:connectedDebugAndroidTest --dry-run，在配置阶段停止，未生成或交付 APK。实际事件分发、复制菜单、惯性、卡顿与跳动仍待设备核验 |
| 实际执行通过 | P2B 三档密度视口与独立 Dialog，P2F T01–T15。BEFORE 的 FAIL 是历史版本预期复现。T09 仍是无 owner 绑定的旧回调探针，当前 owner 校验见 Host 和 R1 队列 |
| 附加回归有失败 | `node --test tools/st-runtime/*.test.mjs tools/st-runtime/hd4f2/draft.cjs` 共 171 项，170 通过，1 失败。在原候选 SHA 单独复跑 native-events.test.mjs 同样为 8 通过、1 失败。第 117 行的源码正则期待 insertConversation(toSave) 和单参数 updateConversation(toSave)，现有 ChatService 使用 insertSession 和带 expectedStamp 等参数的更新。两文件均未改动。建议单独复核保存路径的事件提交时序 |
| 实际执行通过 | 另跑 hd4f1/browser.cjs 32 项，mvu-browser.cjs 常规与 --f19 两组，以及 [AB-R1](HD_4F_3_F21_AB_R1.md) 所列业务 JVM 88 项 |

下一轮独立审查建议优先检查两处交界。第一处是命中前反向、CSS 阻断与根仍有余量同时出现时的一次性位移结算。第二处是实际设备上原生选择柄、快速抵边、低帧率及回调跨手势的行为。重点对照录屏、原始手指方向、DOM 偏移和列表偏移，避免从桥参数直接推定设备表现。
