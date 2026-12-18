# HD-P2B · 内嵌面板视口单位

2026-12-19。固定上游 `dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158`，正式 `8c1e05fa54a0e754a82306494c4dc59d3a9fee9f` 不动。从 [HD-P2A](HD_P2A_INVESTIGATION.md) 的 `ffa1a869abd595533e0968f870eaff792772d9b4` 建立 review/hd-p2b。业务和探针提交 `4c77aac19a94c1561709305c3039a50d2f239164`，候选 HEAD 是随后仅登记本记录和开发日志的提交，可用 `git log -1 --format=%H -- docs/HD_P2B.md` 获取。构建记录由独立分支 test/hd-p2-release 保存。

## 生产路径与边界

- [HtmlWebViewBlock.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/HtmlWebViewBlock.kt) 读取 LocalConfiguration.current.screenHeightDp。panel.html 使用 width=device-width、initial-scale=1，面板未另设初始缩放，useWideViewPort 和 loadWithOverviewMode 为 false。默认比例下窗口逻辑 dp 与 CSS px 数值对齐，DPR 描述物理像素与 CSS 像素的比例。旧代码 roundToPx 把 density 引入 CSS。新代码直接传逻辑窗口高，避免用可能与窗口不同的整屏高度或随内容变化的 innerHeight。页面自行改 viewport、缩放或系统窗口边界仍需实测。
- [PanelMountState.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/PanelMountState.kt) 明确以 viewportCssPx 存储。保留 JS 接口名 __rikkaViewportHeightPx 和 CSS --rikka-panel-vh，沿用 runtime.js 的 convertPanelVh 对受支持 min-height 写法的转换。仅当正值变化时注入。相同内容、颜色、键且已挂载时只检查视口，未就绪则随原挂载应用，不重置资源状态或重跑脚本。全屏依旧不传高度，使用 screen.height。高度回报仍按原 dp 上下限处理，4096 物理像素的 GPU 预算换算仍需 density。
- 自审基于调查 HEAD 逐文件对照。生产仅上述两文件。缓存、调度、渲染层、JS 运行时、事件与读写身份、F01–F05、数据库及正式构建安全逻辑未改。未处理回调归属、事件转发、PERF-02、第三方脚本、正则或 F06。不能据此认定实机全部异常已解决或归因 F05。

## 有界诊断

在既有运行时日志检索 `[P2B]`。id 为进程内 WebView identityHashCode，结合时间和既有 boot 序号定位，跨进程不可比较。mode 区分 inline 和 fullscreen。reason 为 height 或 update。density 和 windowDp 来自当前组合。raw 是最近一次正高度，limitDp 按初始回调密度及原限高函数计算，全屏为 fill。它不证明 Box 实测高度。restored 表示容器曾从离场缓存取回，ownerMatch 比较当前组合令牌与创建时令牌，false 仅提示可能写到旧状态。全屏无高度所有者。

末尾数组依次为注入 CSS 高度（0 表示未注入）、根样式视口变量、DPR、innerHeight、内容根 offsetHeight。仅允许有长度限制的数值数组，读取失败可能为 null 或无日志。采样异步，可能早于最终排版。每个容器只在前两次正高度和所有者或窗口配置变化后采样，合计最多六次。无逐帧轮询，不记录正文、变量、URL 或密钥。不替换缓存回调。

## 可重跑证据

按 [HD-3A](HD_3A.md) 准备独立 JDK 21、F05_LIB、F05_OUT、MVU_TEST_CP 及 Chromium 和 Playwright。仓库根目录执行，保留完整历史。

```sh
bash tools/st-runtime/f05/fetch.sh
bash tools/st-runtime/f05/compile.sh
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore me.rerere.rikkahub.data.st.runtime.{RuntimeBindingTest,TavernMessageDataTest,TavernEventsTest,GenerationHooksTest}
node --test --test-isolation=none tools/st-runtime/*.test.mjs
node tools/st-runtime/mvu-browser.cjs --f05
node tools/st-runtime/mvu-browser.cjs
node tools/st-runtime/p2a-browser.cjs
python tools/st-runtime/p2b-viewport.py
git diff --check ffa1a869abd595533e0968f870eaff792772d9b4
```

[专项驱动](../tools/st-runtime/p2b-viewport.py) 从调查提交和当前检出抽取实际 Compose 取高表达式、submit 调用及 GPU 约束，编译两份完整 PanelMountState，替身提供配置、密度换算、线程、状态和 WebView。把 evaluateJavascript 的实参逐批送入[浏览器探针](../tools/st-runtime/p2a-browser.cjs)执行。候选 JS 取 HEAD，业务 JS 未改变。导航或意外延时任务会失败。仅模拟配置数值变化，未覆盖真实 AndroidView、窗口旋转重建、缓存复用、硬件合成或真机桥回调。

| 800 dp · DPR | 修前 100vh 高 / 中心 y | 修后高 / 中心 y | 修后 50vh | GPU 上限 dp |
| --- | --- | --- | --- | --- |
| 1 | 800 / 400 | 800 / 400 | 400 | 1600 |
| 2 | 1600 / 800 | 800 / 400 | 400 | 1600 |
| 3 | 2400 / 1200 | 800 / 400 | 400 | 1365 |

三组均测试同 HTML 依次 800 → 800 → 360 → 480 → 800。旧版一直停在首值。新版重复 800 无调用，其余每次仅一次视口更新，中心依次 400、400、180、240、400，脚本只执行一次。全屏高 800。静态正常，408196 字符合成页脚本一次，变量 5、本地字体和图片通过，高 120 → 320，额外 750 ms 观察无持续增长。限高下界 48 保留。

Node 118/118、独立 Kotlin 60/60、默认 MVU 联合夹具、HD-P2A 原探针、专项和 F05 联合测试通过。生产 GenerationLoop 与本地 HTTP 服务捕获流式和非流式改写，两种重试各三次，中止零调用。HTTP 200 后 SSE 取消日志符合既有夹具行为。未调用付费 API。

## 真机一轮验收（待执行）

1. 核对 APK 摘要后覆盖安装，若提示卸载或清数据立即取消。核对关于页阶段和两个 SHA，检查旧聊天、设置、变量和已保存凭据是否仍可用，无需展示凭据。
2. 冷启动打开已有异常开场白、状态栏和历史面板，先等约 8 秒再点眼睛，记下首次内嵌、全屏和退出后的差异。观察变量和异步展开高度。任选其一旋转或分屏再还原。
3. 滚出再返回，切到普通角色卡检查显示，再切回原会话。标记异常时间、是否裁切或空白。无需重新导入。检查已有 F05 会话的历史原文、提示词记录和 MVU 计数，重启确认保留。若已有本地测试端点，可另做一次既有 G4 同步/异步改写与中止，核对下一楼变量；无端点可暂缓新请求，历史检查不能替代新生成验收。
4. 全部完成只导出一次运行时日志，分享前检查并脱敏。关注 inline 的 injectedCss 是否等于 windowDp、切换后是否更新、restored 和 ownerMatch。若几何正确仍异常，保留操作时间和症状给下一轮审查。
