# HD-4F.3 F21-A/B 长 HTML 面板

**结论**　同一会话内从离场缓存恢复，基线桥仍写首次创建时的 Compose 状态。内容、宽度与密度变化也可能沿用旧分配。已针对这些路径修复。另一个独立现象是长页面超过安全上限后只有局部视口。完整阅读还取决于 WebView 能否接收滚动手势。本轮没有改变滚动策略。

## 基线链路和历史

正式基线 `fix/mvu-compat` 为 `f654de4aaf34f4575572802cd6e57001f739d597`。工作区和暂存区干净后从该提交新建 `review/hd-4f-3-f21-ab`。所有输入由测试生成。

1. 展示正则处理后的正文经 Markdown 混排分段。普通 Markdown 保留原生路径，HtmlPanel 走 HtmlWebViewBlock。首段用消息键，其余段追加 subIndex。无键面板退回内容哈希。PanelSession 的代次只进入内部 lease.key，JS 楼层定位仍用原键。
2. BoundPanel 排队取名额，活跃池 16，离场缓存 2，高度 LRU 64。AndroidView 没有 onReset，复用来自按键取回的 FrameLayout、WebView 和 PanelMountState。新建时加载 panel.html，桥提供 pending HTML。启动先行取值和原生 ready 后挂载都可能发生。无脚本更新可在原文档合并重挂（48 ms），涉及脚本则重载文档。休眠移出父节点并 onPause，恢复 onResume 并等待资源稳定，淘汰先 retire 再释放。
3. installPanelMode 使用稳定屏高换算受支持的 vh，measure 取 root 盒高、scrollHeight、直接子元素包络和可见浮层等的最大值。documentElement.scrollHeight 可能至少等于旧视口，不能用于决定折叠高度。ResizeObserver 观察 html、body、root，MutationObserver 合并至下一帧，另有字体、图片、交互和定时补测。report 去重，资源稳定检测另行测量。
4. CSS px 在初始缩放 1 下按 dp 上报。桥经主线程到 applyHeight。computePanelHeightConstraint 采用 48 dp 下限和 max(480, min(1600, floor(4096 / max(density, 0.5)))) dp 上限。4096 是预算常量，未查询设备 GL 上限。初始 Box 最小 80 dp，随后请求指定高度。matchParentSize 的 AndroidView、FrameLayout 和 MATCH_PARENT WebView 跟随实际 Box。可见矩形还受列表裁剪。小眼睛另建填满 Dialog 的独立面板，关闭时释放。
5. 基线容器 onInterceptTouchEvent 返回 false，手指事件允许父级拦截，竖滚动条隐藏。PanelMountState.desiredInternalScroll 只声明并初始化为 false，无读写链路。

对照 `712ce41c1c8043c84baf1f113ce5b468c8318428` → `2455482ff7fe5b67ee005800227d296be69dd7ad`（2026-11-10）。父版已按内容全高分配，保留 CardWebView.onTouchEvent 的 DOWN 抢占、MOVE 按方向和边界放行、UP/CANCEL 释放。旧注释记录过 520 dp 双滚动冲突、WRAP_CONTENT 无滚动区间和 detach 焦点风险。旧 contentHeight 与原生 height 直接相减的单位不可照搬。迁移目标是统一酒馆挂载、脚本和逐楼 MVU，删除旧轮询与宿主桥，改用普通 WebView，缓存从页面匹配改为连容器和状态一起复用，活跃数从 3 改为 16。同一提交引入两个 GPU 高度函数并实际应用。提交说明没有单列移除仲裁的唯一原因，也没有给出这三个预算数值的实机推导。纹理与内存压力是保留预算的理由，未证明本次用户设备发生 GPU 故障、OOM 或渲染进程崩溃。

## A 的证据

### 原生状态与回调

[独立 JVM 驱动](../tools/st-runtime/f21/run.py) 用 git show 固定基线或直接编译候选。沿用 P2F 的 Android 服务替身，主线程队列可手动排空。编译生产状态机、桥、会话、调度器和两个缓存，抽取真实的桥注册、update、applyHeight 和 release 片段。容器、时钟和 Compose 状态存储为替身。测试手动推进离场与重组，未模拟完整 Compose 运行时。

同一 g=21，同一资源键和 WebView，不同租约、HTML 和状态对象。表中为 dp，0 表示尚未获得分配。t 是队列顺序。浏览器另记 performance.now 毫秒，两者不能按同一时钟对齐。

| 事件 | 正式基线 | 修复后 |
|---|---|---|
| t1–3 A 收到 120，931 入队，A 离场 | A 和缓存 120 | A 和缓存 120 |
| t4–5 B 取回容器，投递 A 的 931 | A 和缓存变 931，B 仍 0 | A 保持 120，B 仍 0 |
| t6 B 上报 2400，density=3 | A 和 A 的缓存变 1365，B 仍 0 | A 保持 120，B 原始 2400、分配 1365 |
| B 再次离场，恢复 A | 原配置缓存已被污染。直接以 density=4 恢复仍取出 1365，超过当前 1024 | 同配置取回 120，动态折叠至 90。宽度 1080→1440 px、密度 3→4 分别未命中旧配置，重新上报 2400 后分别分配 1365、1024 |

基线 park 不等于 retire。普通 lease.dispose 移除了租约，原 guard 仅检查 session.open、!superseded 和 !isDisposed，仍可通过。take 只换生命周期日志和采样几何。首次注册的 lambda 保留旧 contentHash、density 和高度状态。实验确认的是**写回旧对象、污染旧缓存及新对象漏更新**，没有观察到任意不同消息键之间互借 WebView。原来 remember(panelKey) 也不能区分同键的内容变化，JS 仅按数值去重使同高恢复有漏报风险。

### DOM、视口与触摸

[Chromium 探针](../tools/st-runtime/f21/panel.cjs) 拦截网络，只使用仓库 panel.html、runtime.js、随附字体和合成资源。DPR=3，初始 360×80 CSS px，稳定屏高 800，实际调用 JVM 的 computePanelHeightConstraint，再把结果送回 Chromium 视口。输出 root.scrollHeight、documentElement.scrollHeight、clientHeight、桥时序和滚动位移。以下是合成测试结果。

| 输入 | 观察 |
|---|---|
| 固定块 | 96、620 原高分配。1450、1800、5100 的文档高度保留，视口均为 1365。1450 在 1600 以下仍触顶 |
| 单 box 包住整段正文 | 3360→1365，触摸位移 377 px，另用程序滚到底验证尾标可达。阻止 touchmove 的负对照位移 0 |
| CSS 裁剪对照 | overflow:hidden 外壳 100，根和文档 scrollHeight 都为 100，尾标超出。子元素 scrollHeight 仍能把 measure 推到 3360。扩大原生宿主也不会撤销页面自身裁剪 |
| 动态增高、折叠 | 96→2000→72，对应视口 96→1365→72，折叠未被旧视口锁住 |
| 多页和换宽 | 第二页宽 360→210，报告 180→320，第一页仍 72 |
| 延迟图片和字体 | 本地字体加载成功，文本行 24，SVG 加载后 357 |
| vh、fixed、absolute | 100vh 取稳定 800，正高度仅上报一次 |
| 对话框 | 按钮打开、输入并读回 ok、关闭，浮层高度和折叠均检查 |

候选一次 Chromium 记录（毫秒为独立页面内的相对时间，不作性能基准）。单 box 在 2714 ms 报告 3360。延迟资源页在 1878、2207、4213 ms 依次报告 25、24、357。交互页在 2098、3561、3816 ms 依次报告 355、560、355。关闭时 documentElement.scrollHeight 仍是 560，root.scrollHeight 已回到 355。同一 DOM 的 72 px 在代次 1 和 2 各交付一次，同代重复绑定不重复上报。

这些对照可以定位 CSS 裁剪、宿主限高，以及在明确可滚文档上没有触摸位移的情形。Chromium 没有 LazyColumn 父级。没有把 1365 dp 的测试视口当成实机 WebView 高度，也没有把程序滚动当成触摸读完全篇。

## B 的变更与代价

- `HtmlWebViewBlock.kt` 按 lease、HTML 和布局条件记忆高度与几何对象，使用 Box 实测宽度，只在宽度有效且仍匹配、租约 current 时写缓存和状态。流式更新等待合并重挂期间，同一布局可保留上次占位空间，不把占位记入新内容缓存。AndroidView.update 在 submit 前绑定，release 在 park 前解绑。全屏保持独立，不写内联高度。
- `PanelWebViewPool.kt` 高度缓存以会话消息键、HTML hash、物理宽度、density 和稳定屏高区分分配。精确按消息键失效，避免误清同前缀的其他面板。缓存不保存正文、图片或 DOM。哈希仍沿用 String.hashCode，极端碰撞可能短暂命中错误占位，真实上报仍会修正。
- `PanelMountState.kt` 每次换 owner 增代，实际挂载时传给页面。相同 DOM 恢复只换代并要求一次当前报告。主线程检查 WebView 实例、代次、已挂内容与 pending 内容以及有效 sink。离场、渲染器退出、退役和释放时解除回调。无代次通道仍可供独立全屏采样，不能更新已绑定的内联状态。代次仅用于时序校验，不是安全凭证。
- `runtime.js` 只调整面板高度传递。按代次与高度去重，挂载沿用原 report，恢复时不重跑脚本。没有新 observer、轮询、宽度回写、WebView 或重挂通道。未改 MVU、EJS、变量、STscript、Swipe、会话逻辑和触摸处理。
- 诊断复用 P2D 每容器最多 12 个样本。关联同一 id 的原生日志与异步 JS 快照，查看 owner、gen、reportedDp、capped、limitDp、reqDp、boxPx、slotPx、webPx、rectPx、rootScroll、docScroll、client。ownerMatch 仍比较首次工厂几何，恢复后 false 本身不再表示投错。结合 P2F 的 g、req、挂载、park、take、release、evict 区分生命周期。样本有上限，异步快照可能跨布局，不能替代逐帧测量。
- 成本是宽度首次确定或变化引起状态更新、相同 DOM 换代时一次 JS 调用和报告、缓存按配置细分后的命中率变化。高度值相同的换代不增加高度日志。保持原调度、缓存容量和纹理预算。未实测 261 Release/R8 的帧耗、内存、GPU 或手感，不能承诺无掉帧、白屏或黑屏。

## F21-C 开发规格（未实施）

1. 先在与 261 相同的 Release/R8 优化条件下复测上表。记录设备、Android System WebView 版本、density、方向、窗口和面板宽度。用合成首尾标记、P2D 可见矩形与触摸序列对齐，分清页面 CSS 隐藏、WebView 自滚、内层 overflow 容器滚动和外层列表移动。至少先证明一个有真实滚动余量且触摸到不了尾标的用例。
2. 限于内联面板边界实现按方向的手势协调。保留同一 DOM、GPU 上限及全屏入口。候选条件为内容超过实际分配，最终根据命中滚动容器和 WebView.canScrollVertically(direction) 判定该方向余量。统一比较物理像素。原生外层应使用聊天列表实际的 Compose 滚动连接，验证 reverseLayout 的符号。禁止仅靠旧父级拦截开关或混用 CSS 高与物理高。
3. DOWN 留给网页，超过 touch slop 且确认竖向才仲裁。优先页面内部可滚控件，再交 WebView，抵达边界把未消费位移交给外层。反向应立即恢复有余量的一层。每段位移和 fling 速度只消费一次。短页、未触顶方向没有余量的页面应允许列表顺畅通过。保留横向 Swipe、点击、长按、文本选择、输入、dialog、可缩放和嵌套滚动控件行为。
4. UP、CANCEL、多指切换、失焦、park、宽度或内容换代、会话关闭和渲染器退出时清理手势状态，取消旧惯性。展开和折叠后根据实际布局复核范围。现有 CardScrollRangeTest 明确禁止旧仲裁，后续设计需保留不拦截控件及不混算单位的保护。
5. 验收时使用 Android 触摸注入，禁止用 JS 滚到底替代。连续上滑可见尾标并进入下一条，反向回到首标及上一条。单次越界、快速反向、甩动、宽度切换、缓存恢复、并列面板和全屏返回都不能卡住、双滚或误触。同步回归 Markdown、MVU、EJS、消息切换与会话失效。相同数据和设备上对比 261 的冷暖启动、帧耗分位数、掉帧、峰值内存、WebView 数、重挂数与每次有效变高的回调数。记录差异，再决定是否接受。

## 复跑与边界

仓库根目录，JDK 21、Kotlin 2.4.21、Node 24、Playwright 和 Chromium 156。F05_LIB 指向独立依赖目录，F05_OUT 指向仓库外的 jar，COMPOSE_SOURCES 指向可写的 AndroidX 源码缓存目录。浏览器路径可用 CHROMIUM 指定。

```bash
d=tools/st-runtime
bash "$d/f05/fetch.sh"
bash "$d/f05/compile.sh"
export MVU_TEST_CP="$F05_OUT:$(echo "$F05_LIB"/*.jar | tr ' ' :)"
python3 "$d/f21/run.py" --baseline
python3 "$d/f21/run.py"
python3 "$d/p2d/layout.py"
python3 "$d/p2f/run.py"
python3 "$d/p2b-viewport.py"
node --test "$d"/*.test.mjs "$d/hd4f2/draft.cjs"
node --test "$d/hd4f1/browser.cjs"
node "$d/mvu-browser.cjs"
node "$d/mvu-browser.cjs" --f19
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{RuntimeBinding,TavernMessageData,TavernEvents,GenerationHooks,DynamicPrompts}Test \
  me.rerere.rikkahub.service.{ConversationSession,ConversationSessionDraft}Test
```

测试新增文件位于 `tools/st-runtime/f21/`。run.py 组织编译与断言，Probe.kt.in 提供宿主替身，Before.kt.in 和 After.kt.in 分别固定基线反例与新契约，panel.cjs 驱动真实浏览器。开发记录为本文。全屏入口验证覆盖按钮打开状态、独立提交和释放的源码连接。另开 Chromium 独立文档，800 px 视口可触摸滚动，关闭后内联仍为 1365 px。未执行 Android 设备点击。Swipe 专项模拟原生键交替，浏览器 MVU 用例另验真实脚本。未构建 APK、签名、发布或合并。

### 回归记录

- `2673d335e` 首先提交 A 的反例，`47be27e6b` 为 B 的四个生产文件，`84d19ead2` 为后续回归和夹具。按最终驱动的 --baseline 跑出旧写入和错误缓存，候选拒绝旧代、无代和旧 WebView 的回调，接受当前有效上报。覆盖十次 Swipe 键交替、多面板、反复停放恢复、销毁、流式合并和同 DOM 换代。十二次相同 update 未再向 WebView 注入 JS。候选 JVM 场景及浏览器对照通过，既有卡片高度、缓存、挂载、手势、HTML、混排 69/69。
- 浏览器用例调试时，字体回退阶段出现 25 px，原先同时加载图片可能看不到中间的 24 px。现分步确认字体就绪后再插入图片。初版 dialog 停在初始 80 px 视口，浏览器限制了弹窗高度，未进入浮层测量分支。现先应用生产约束再点击，验证 355→560→355。未更改旧断言。
- 额外在仓库外使用 SDK 37.0 r02 的 android.jar、Compose Android 1.12.1、Material 3 1.5.0-beta01 和 Kotlin 2.4.21 Compose 编译插件，直接编译完整 HtmlWebViewBlock、WebViewPresence、PanelLoadScheduler、PanelSession、PanelMountState 和 PanelWebViewPool，通过。图标、应用设置、资源、外围运行时和工具服务使用桩。未做完整 Gradle 构建或真机验证。
- 运行时、会话 JUnit 88/88。mvu-browser 默认及 --f19 通过。Node 全集含 draft 在基线与候选均 170/171，EJS 等通过。唯一失败为 native-events.test.mjs:117 仍断言旧的 insertConversation(toSave)、updateConversation(toSave) 调用形态，与 HD_4F_2_2C_R2 记录一致。ChatService 和该检查均未改。
- P2D 实际 AndroidX 测量代码片段和诊断取消用例通过。P2F 初跑发现既有夹具漏了 setActiveConversation 引用的 scriptButtonsFlow。`tools/st-runtime/p2f/After.kt` 只补充了供清空用的空列表流，未修改断言。P2F 的 T09 仍使用独立无代次观察函数，验证原桥对象可复用。新 F21 测试另行编译真正的 AndroidView 更新和桥注册片段，检查最后的写入目标。
- P2F T01–T15 复跑通过，含 T12 全屏实例独立释放。旧版的 BEFORE FAIL 行属于脚本主动断言的历史反例。
- HD4F1 浏览器首次并发运行 27/32。P03 首请求和 R02-01、02 等待超时，R02-03、03b 回退到 bundle。按原测试名和原时限重跑通过 4/5。03b 在独立导出的正式基线上也出现同样的 bundle 回退。候选最后单独运行通过，5122 ms 开始等待、7359 ms 收到 A 的 offer，最终 script A、一次提交。32 项各有通过记录，未取得同一轮全绿。该测试打开 index.html，生产改动只在面板模式执行。资源竞争与限时回退相符，原因未作设备级验证。
- MVU 重跑使用 `node --test --test-name-pattern='P03 first request|R02-0(1|2|3)' tools/st-runtime/hd4f1/browser.cjs`，单项使用 `--test-name-pattern='R02-03b'`。
- P2B 最终通过。旧 `tools/st-runtime/p2a-browser.cjs` 未提供 panelVariableKey，脚本读消息时报 Expired message context。给合成桥补上已绑定面板的文档键和只读空变量响应，未动生产变量逻辑和旧断言。一次 large 在资源就绪后先读到 120，之后才出现 320，与 HD_P2F 记录相同。复跑额外留存了 Kotlin 输出的六组 JS 输入，原浏览器检查全部通过。DPR 1/2/3 下 800→360→480→800 的高度和中心位置正确，GPU 上限依次为 1600、1600、1365 dp，独立全屏 800，动态脚本只执行一次。

本轮停在独立审查分支。没有实现 F21-C/D，也没有处理 F15、F16 或 MyGO 专项。
