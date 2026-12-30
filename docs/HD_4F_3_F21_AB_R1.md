# HD-4F.3-F21-AB-R1 独立审查修订

两个风险均在原候选上复现。R1 修复了延迟命令把 C 的高度写给 B 的问题，也消除了有匹配缓存时离场重组的首帧高度回退。结论限于下述源码、JVM 与 Chromium 证据。[合成诊断摘要](../tools/st-runtime/f21/r1/evidence.txt) 包含修订前后的逐步结果。

| 范围 | 引用 |
| --- | --- |
| 正式分支，保留 | `fix/mvu-compat` · `f654de4aaf34f4575572802cd6e57001f739d597` |
| 原候选，保留 | `review/hd-4f-3-f21-ab` · `870a08f4133d3b385ed6e16435ec49b490fafbaa` |
| 本次独立分支 | `review/hd-4f-3-f21-ab-r1`，从原候选创建 |
| P01 复现 / 修复与扩展回归 | `f3c572065` / `c0fff11a4` |
| P02 复现 / 修复与扩展回归 | `c38e0b7c7` / `702919160` |

## P01　挂载命令与实际 DOM

### 复现与自动化结果

[队列驱动](../tools/st-runtime/f21/r1/queue.cjs) 分开控制提交、48 ms 定时器、JavaScript 执行与主线程收件。JVM 编译生产 PanelMountState 和 PanelBridge，WebView 替身只收集命令并统计导航。Chromium 加载真实 panel.html 和 runtime.js，执行原样命令。同步对话把取值请求转交给仍在运行的 Kotlin 桥。上报来自页面测量，主线程队列到指定步骤才排空。两版使用相同的输入顺序。

| 执行点 | 原候选 | R1 |
| --- | --- | --- |
| A1 就绪 | A，接收 120 | A，接收 120 |
| 投递 B2 后 8 ms 提交 C3 | B 已记为挂载目标，C 等待合并 | 同左 |
| 此时才执行 B2 | DOM 为 C，发出 2 / 630 | DOM 仍为 A，无上报 |
| 再过 8 ms 提交 B4，触发合并任务 | DOM 仍为 C，发出 4 / 630 | DOM 为 B，发出 4 / 240 |
| 主线程排空 | B4 错收 630 | B4 接收 240 |

另测 A5 → B6 → A7，延迟到 A7 之后执行 B6，A5 已在主线程队列里。只新增 A7 的 120。A8 的同步命令晚于同高的 D9 执行，DOM 保持 D，D9 收到 120。脚本页和离开脚本页各触发一次 loadUrl，驱动为每次导航创建新文档。脚本页在原生 ready 前先行读取，S10 挂载后离场，S11 回来时是原 DOM 节点，脚本累计一次，S11 收到 240。旧文档的 S12 和释放后的 A14 均无新上报，C13 收到 630。

### 源码确认

- 原候选把代次写进命令，执行时才通过 getPendingHtml 取最新内容。mountedHtml 在投递阶段更新，单凭它决定绑定新代次会错配。
- [PanelMountState](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/PanelMountState.kt) 现在用单个 volatile 请求对象发布编号、HTML 引用和代次。内容改变、解绑、释放和切换文档使旧请求失效。桥按来源 WebView 和编号读取同一份快照。命令没有内嵌 HTML。启动先读仍使用 getPendingHtml。
- mountedHtml 继续服务于调度与重载决策。刷新时也按编号取源串，与运行时已插入的源串精确比较。相同才直接同步高度，否则执行挂载。代价是恢复或重新绑定时多一次跨桥读取与比较，原生只保留当前请求。
- [runtime.js](../app/src/main/assets/st-runtime/runtime.js) 在插入成功后提交内容和高度代次，提前暂存的命令也保留代次。已被替换的异步脚本准备任务不能再启动新 DOM 上的脚本或触发旧内容的变量重挂。正常的同 DOM 恢复不重建节点。原来的按代次去重、owner、会话、来源及释放检查仍生效。

## P02　新组合首次布局

### 复现与自动化结果

[布局驱动](../tools/st-runtime/f21/r1/width.py) 使用校验过的 AndroidX Compose 1.12.1 源码。抽取 LazyList 子约束、FillNode 横向填充、Box 测量、AndroidViewHolder 高度规格和 LazyList 普通有序放置循环。编译生产宽度初始化、缓存键、占位及高度选择、尺寸回写和高度缓存。remember 槽位、测量对象及 dp 修饰符由 JVM 模拟。第一次测量得到键后写入 667 dp，丢弃该组合，保留同一会话键和缓存，再用全新槽位测三次。恢复期间没有 JS 回调。

密度 2.75，父宽 990 px，窗口高 873 dp。上一项高 150 px，顶部固定在 −50 px，列表剩余内容足够填满视口。

| 指标 | 原候选三次布局 | R1 三次布局 |
| --- | --- | --- |
| 查缓存时的宽度 px | 0 → 990 → 990 | 990 → 990 → 990 |
| 面板分配 px | 220 → 1834 → 1834 | 1834 → 1834 → 1834 |
| 下一项顶部 px | 320 → 1934 → 1934 | 1934 → 1934 → 1934 |

原候选首次按 80 dp 最小高度分配，宽度回写使查找键改变，需要再次调整高度。示例中后续内容移动 1614 px，锚点保持不变。R1 首次即命中，同宽回写不改变状态。三次是测试主动请求的布局样本，不能据此推算实际帧数或系统总重测次数。等待状态使用可放入最小高度的指示器，未测量 Material 字体与多行文案。

### 源码确认

[HtmlWebViewBlock](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/HtmlWebViewBlock.kt) 在面板局部使用 BoxWithConstraints，从 fillMaxWidth 后的约束取得槽位宽度并初始化 BoundPanel。无界时仍从 0 等待实际测量。代价是每个内联面板多一层局部子组合。缓存仍按会话资源键、HTML hash、实际宽度、密度和窗口高度隔离。没有为未知配置借用旧高度，也没有新增缓存写入口。

同一实例改宽再还原，分配先为 220 px 再恢复 1834 px。新组合分别改变宽度、密度、窗口高度、横竖布局和内容，均未命中原配置，连续测量后缓存仍只有原条目。密度 3 的 9000 dp 输入按原预算截到 1365 dp，恢复两次均为 4095 px。

## 复跑方法

在仓库根目录沿用 [F21-A/B 的依赖与环境](HD_4F_3_F21_AB.md#复跑与边界)。JDK 21、Node 24、Playwright、Chromium 156，F05_LIB 和 F05_OUT 指向独立依赖与已编译业务夹具，COMPOSE_SOURCES 指向 AndroidX 源码目录。两个 --before 都通过 git show 固定读取原候选，无需切换分支。

```bash
d=tools/st-runtime
export MVU_TEST_CP="$F05_OUT:$(echo "$F05_LIB"/*.jar | tr ' ' :)"
python3 "$d/f21/r1/queue.py" --before
python3 "$d/f21/r1/queue.py"
python3 "$d/f21/r1/width.py" --before
python3 "$d/f21/r1/width.py"
python3 "$d/f21/run.py"
python3 "$d/p2b-viewport.py"
python3 "$d/p2d/layout.py"
python3 "$d/p2f/run.py"
node "$d/mvu-browser.cjs"
node --test "$d/prompt-ejs.test.mjs"
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{RuntimeBinding,TavernMessageData,TavernEvents,GenerationHooks,DynamicPrompts}Test \
  me.rerere.rikkahub.service.{ConversationSession,ConversationSessionDraft}Test
```

## 既有回归结果

| 层次 | 本次结果 |
| --- | --- |
| F21 | Host、69 项 JUnit 和 Chromium 通过。覆盖缓存重取、旧 WebView、同 DOM 重同步、动态高、延迟资源、宽度变化及全屏等 |
| P2B | 通过。密度 1、2、3 下稳定视口依次为 800、800、360、480、800，包含独立 Dialog。浏览器桥替身补齐 getMountHtml，无断言变更 |
| P2F | T01–T15 通过。BEFORE 的 FAIL 是原脚本对历史版本的预期复现。T09 显式调用未绑定 owner 的独立 panelResize 闭包，保留其原断言。当前内联 owner 的验证见 F21 Host 和 R1 队列 |
| 业务 JVM | RuntimeBinding、消息数据、事件、生成钩子、动态提示、会话与草稿共 88 项通过 |
| P2D | 通过。初始高度规格 EXACTLY(220)，动态高度、GPU 边界、恢复 owner 以及采样取消场景通过 |
| MVU 与 EJS | MVU 浏览器驱动通过，包含注入旧写入并确认拒绝的场景。prompt-ejs 共 6 项通过 |
| 面板源码编译 | 使用 Android 37 android.jar、Compose 依赖和编译器插件，单独编译 HtmlWebViewBlock、面板状态、会话、池及调度相关源码通过。项目外围依赖用替身 |

## 边界与待验证项

未在 Android 真机或完整 Compose 运行时验证 WebView 消息调度、列表快速离场回场、旋转时的真实阅读位置、帧耗时及子组合开销。Chromium 文档重建不覆盖 Android 导航和渲染进程的全部行为。所有样本均为合成数据。

本次不改变缓存容量、调度策略、稳定视口、matchParentSize、会话生命周期和 GPU 预算。未构建 APK、签名或合并正式分支，未实施 F21-C/D。等待独立审查。
