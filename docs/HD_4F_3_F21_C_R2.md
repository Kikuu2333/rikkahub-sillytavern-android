# HD-4F.3 / F21-C-R2 定向修订与复审记录

**候选，等待独立复审。** 仅涉及消息内联 WebView。保留 [C 交接架构与 C01–C15](HD_4F_3_F21_C.md)、[C-R1 的位移与退出约束](HD_4F_3_F21_C_R1.md) 和 [AB-R1 高度与缓存契约](HD_4F_3_F21_AB_R1.md)。未合并、未构建或发布 APK。

| 身份 | 已核实的提交 |
|---|---|
| AB-R1，原候选直接父提交 | `0393c01f194389b06683143b9ade45ad5f4baa81` |
| C 原候选 | `3461e05337a58e3b05d8931c4644127094f7ac0d` |
| C-R1，唯一修订基线 | `ad214142cd15341712805d06e383491a74ae9f2e` |
| R2 | `review/hd-4f-3-f21-c-r2`，从上述 R1 完整 SHA 建立 |

## 1　先复现，再改动

[revision-r2.cjs](../tools/st-runtime/f21/c/revision-r2.cjs) 的 `--before` 用 git show 固定读取 R1 生产脚本。首次执行时工作树生产文件仍为 R1。Playwright 驱动 Chromium 156.0.8078.79，390×780、DPR 3，CDP touchStart / Move / Cancel。比较实际 scrollTop、根 scrollY 和桥报告。以下为一次记录，精确惯性距离与合帧有关，断言方向、边界和状态。

| 场景 | R1 负对照与控制组 | R2 判据 |
|---|---|---|
| 内层 320 / 700，从 180 起步 | pan-up 手指上移保持 180，下移到 95。pan-down 上移到 265，下移保持 180。四者初始桥都报 up/down 可用 | 初始许可分别 1、2。合法起步后同指反向偏移回转，非法起步反向仍未滚。JVM 验证被拒时即使根可滚也交列表 |
| hidden 可程序化滚至 45 | contain、none 的外层实测 0，桥却报 down=true、blocksRoot=false。auto 的外层到 85 | hidden 自身保持 45，前两者 chain=0、barrier=true，auto 允许外层 |
| 无范围、clip 控制组 | 零范围 hidden+contain 也漏阻断。零范围 auto+contain 正确阻断。双轴 clip+contain 的外层到 85 | 分别阻断、阻断、放行。多层测试同时检查可滚内层、屏障与同指反向 |
| 按住未移动，脚本将内层写到底 380 | R1 locked=true、down=false，后续真实触摸却能滚动外层 | owner=0、chain=3，外层仍可用。仅发生偏移变化不能证明来源 |

## 2　生产契约和相对第一阶段的取舍

### R2-01　一次性起步许可

`dy = previousRawY − rawY`。负向位 1 为手指向下、偏移减小，对应 pan-up。正向位 2 为手指向上、偏移增加，对应 pan-down。auto / manipulation / pan-y 为 3。none 或只有水平、缩放 token 为 0。按计算值拆 token，单个声明内取纵向并集，各适用祖先按位相交。非替换 inline、无盒和表行列不授予限制。非法声明交浏览器级联。Compose 接收的 available.y 仍由 AndroidViewHolder 反号。

[Pointer Events 的交集规则](https://www.w3.org/TR/pointerevents3/#determining-supported-direct-manipulation-behavior) 与 [方向及合法反向](https://www.w3.org/TR/pointerevents4/#details-of-touch-action-values) 需要结合实际引擎。Chromium 156 在外层 none 下，零范围 auto 中间盒允许真实外滚，hidden 中间盒禁止，专项已做两组触摸对照。故采用 [Blink 按轴恢复许可](https://chromium.googlesource.com/chromium/src/+/main/third_party/blink/renderer/core/css/resolver/style_adjuster.cc#222) 的单一结果，不并行维护两套掩码。纵向 auto/scroll/overlay 包含自身后截止，不要求当前有范围。hidden 可截断滚动链，但不恢复纵向许可。视口的 html/body 传播单独处理。上游链接只作实现背景，具体版本以实测为准。

JS begin 与被动 touchstart 两种先后顺序均测试。按原始点匹配仍活跃的接触，优先复用已采样的许可。初始命中之后只刷新余量和传播，不重读 touch-action。Android 记录第一个超过 scaledTouchSlop 的纵向方向，允许后可反向，禁止后整指不能靠反向重启浏览器。采用首方向加不可变 mask 表示起步结果，不再为每次 MOVE 重新判定 CSS。斜划、系统阈值、极短手势及异步命中与浏览器内部时间差仍要上机。

### R2-02　容器与传播

依据 [CSS Overflow](https://www.w3.org/TR/css-overflow-3/#overflow-properties) 及 [Overscroll Behavior](https://www.w3.org/TR/css-overscroll-1/#overscroll-behavior-properties)，使用计算后的轴值。clip 在另一轴约束下可能被计算为 hidden。仅可触滚盒有正范围时贡献余量，含 column-reverse 负区间与 0.5 CSS px 容差。先计本层再检查 contain/none。hidden 只参与屏障，不能取得内滚所有权。clip 不设屏障。根自身的 contain 不排除根的余量。只有 CSS 链未切断、视口可触滚、许可允许且没有确认内层时，Android 才能以根余量保留位移。

### R2-03　来源证据、为何不能完全识别

[WebView 的滚动回调](https://developer.android.com/reference/android/webkit/WebView) 不含每个内层 DOM 节点的逐 MOVE 消费信息。[CSSOM View](https://drafts.csswg.org/cssom-view/#scrolling-events) 的 API 与用户滚动共享事件队列，可合并。[isTrusted](https://dom.spec.whatwg.org/#dom-event-istrusted) 描述派发者。只用 token、偏移或固定时间窗会误收脚本与惯性，按可滚性直接预测整指目标也会错过实际链。采用分级推断，保留原生输入，未包装网页 API，生产代码不写 scrollTop。

1. 每文档仅在 inline 桥存在时安装一组被动输入监听。以接触对象身份、屏幕 Y 方向、同向段和移动序号记录输入。pointercancel 只为可能的浏览器接管提供佐证。作者取消默认移动可否决推断。多指和结束清接触，Android CANCEL 独立优先。Android MOVE 无 JS 调用。
2. JS 保存按内到外排列的可达节点、旧 top、区间、scrollHeight 与 clientHeight。scroll 捕获时用**变化前**首个有同向余量的节点比较实际目标。无新位移、原接触不符、方向相反、非首选、几何变化不能新建锁。缩短 clamp、增长、替换都重建相应基线。首个输入前漂移禁止单样本快速升级。
3. 首份合格变化通常为候选，不排根。同一方向段、同节点、两个不同移动序号的一致变化可推断所有权。若有相符接管迹象、无已知漂移且刚抵边或从边界起滚，可在一次变化后升级。原方案只考虑抵边。实测离边先报告余量再报告锁定会让 scroll.cjs 的桥计数从 2 增至 3，因此同样对离边使用有接管佐证的通道。保留原 2 次断言。不能凭 pointercancel 单独升级。
4. Kotlin 再验证 token、递增序、活动轴、越阈值、方向及该段实际留给网页的层级。被拒的同一授予不会因后续余量变化自动生效。内层锁排除根，抵边后下一 MOVE 交接，反向仍可回到该层。根锁只问根。无关层滚动不能夺权。选择、目标失效、路径换代或几何失稳撤销，后续可重建。无锁保留整条可达链。
5. 两个世界可以完全同观测。手指向上滚动最后 8 px 或脚本在同一移动期间先写完 8 px，都可能只产生相同目标、方向、接管信号及一次 scroll。误锁可能让实际外滚与列表重叠。弱证据保留祖先则可能丢几段位移，若 Blink 留在内层边缘且完全没有足够证据，极端时本指剩余距离可能停滞。下一 DOWN 无条件重新命中，旧 token、节点、方向、监听与待发不沿用。没有用猜测补发掩盖损失。无设备证据不能宣称零双滚、零停顿。

### 桥接与状态转移

保留 `__rikkaScroll.begin(id,x,y)` 与 `end(id)`。局部 x、y 同除 WebView 宽度。新桥为 `RikkaPanelScroll.rangeV2(id, seq, start, chain, barrier, selecting, owner, room, direction)`，两个 Boolean 是 barrier、selecting，其余为 Int。桥在主线程收件，未改变原生触摸 listener 的 false 返回值。

| 字段 | 含义 |
|---|---|
| id / seq | 每 WebView 手势 token 和本手势内递增快照序号。seq=1 必须无主。重复、乱序旧回调、非活动轴无效 |
| start / chain | 冻结的起步掩码、全可达内层余量掩码，取值 0–3 |
| barrier / selecting | CSS 阻断或视口不可触滚、独立选区保护。选区优先于起步禁令 |
| owner / room / direction | 0 无主，1 内层，−1 根。目标双向余量与取得所有权时的方向。无主时方向为 0 |

相比第一阶段提议，节点身份、路径、候选等级、同向段、输入序号留在 JS 闭包。只在路由状态变化时发送完整快照。JS 换目标先发布无主，Kotlin 保存接受结果，不需要跨进程节点表、时间换算或额外每段 IPC。未增加 ACK，依赖同一 JS 调用和主线程 Handler 顺序。首包在 begin 内同步发布，已加无主检查。原脚本与桥必须成套更新。缺少脚本时沿用根回退。

- Idle → Pending → Vertical 或 Native。横向、多指留原生。只扣一次 slop。首包前仍按正负及根有无余量分桶，未重新设计 PendingDrag。首方向被明确禁止时两个方向都按本指拒绝结算，已允许时按原余量规则。只有初始禁令或屏障可补根有余量部分。净值同末方向才有 fling 资格。
- 选区保护清待发和宿主甩动资格。后续正常报告仅更新路由。保留真实父消费、余数、速度同向、pre-fling 及 WebView 原生 UP。CANCEL 不甩动。detach、导航、停放、释放、rendererGone 保持原清理路径，旧 end 不结束新手势。

### R2-04 / 05 / 06

- 先折叠 Range 两端读取实际 caret。无盒才从同侧沿选区局部搜索相邻文本，最多 64 步，仍无 caret 再用相邻字素片段的两边估计。保留缩放后的局部保护区、选区折叠解除与正文拖动。未读父 direction 猜左右，未改真实选区、菜单、焦点或 ActionMode。Range 几何测试不能证明 Android 原生柄命中，WebView 未公开精确热区。
- 保留文档级 class/style/hidden、childList、characterData 观察。增加仅绑定命中祖先自身的全属性观察，覆盖 data-*、aria 等。共用 RAF，路径变化才重绑，ResizeObserver 用集合差增量更新。节点脱离或隐藏无盒时从原点重命中。scroll、selectionchange、resize 仍直接更新。
- 本指 overflow 和 overscroll-behavior 在相关信号后刷新，桥送达后用于新位移。纯 insertRule、replaceSync、链外属性间接选择器没有全局即时保证，其他刷新可顺带读取，下个 DOWN 重算。不轮询、不改写 CSSOM。当前 touch-action 始终冻结。普通 DOM 之外的 iframe、Shadow DOM、复杂变换和作者自定义拖动不扩展为支持承诺。

## 3　持续负载和清理

[observer-load.cjs](../tools/st-runtime/f21/c/observer-load.cjs) 只在测试页面为生产 refresh 注入计数，包装 DOM 观察器、样式读取与 RAF，桥收集器不去重。对 R1 与 R2 分别单独启动 Chromium，均同时运行两份独立页面。每页深度 64，命中链 68 个节点。持续 1,200 个动画帧回调，每次对 2,000 行文本、相关祖先 style 和 data、无关区域 transform 和 data 各写 20 次，另有 CSS 动画。按相同方式采样。下表按单页统计，两个实例的计数一致。

| 指标 | R1 | R2 |
|---|---:|---:|
| 两页各自用时，含开始与收尾信号检查 | 23,707 / 23,705 ms | 24,034 / 24,255 ms |
| 负载内 Mutation 回调 / records | 1,200 / 72,000 | 2,400 / 120,000 |
| 实际合并 RAF / 负载内 refresh | 600 / 600 | 600 / 600 |
| 负载内 getComputedStyle / 每次 refresh | 40,800 / 68 | 40,800 / 68 |
| 从初始到退出的 refresh / 样式读取总计 | 601 / 40,936 | 601 / 41,002 |
| 桥报告，含首包 | 1 | 1 |
| ResizeObserver 节点注册 / 注销 | 68 / 68 | 68 / 68 |
| MutationObserver 节点注册 / 注销 | 1 / 1 | 69 / 69 |
| 仅链外 data 的额外刷新 / 退出残留 RAF | 0 / 0 | 0 / 0 |

R2 的局部属性监听增加回调和记录，style 可能被两组观察器同时看到。共用 RAF 后未增加稳定链的刷新和样式读取。额外 66 次读来自独立的起步快照。测试调度中两个写入批次可在一次实际刷新前合并。退出前再排入一次变化，R2 含这一步共 2,402 回调、120,002 条记录。结束后再过两帧所有计数不变。

随后每页交替 10 批 × 50 个手势，导航到新文档并重新安装后重复，共 1,000 次/页。每次安排旧 end、变更微任务和有效 end。导航后每页 34,000 次 resize 与 34,500 次 mutation 目标注册均成对清理。此处模拟 detach 触发的 end，未执行 Android View detach。并发其他测试时墙钟时间明显变长，表中只列隔离数据。单次桌面测量不能推出手机帧率或长期 CPU、堆泄漏结论。未做第一阶段建议的多轮数十分钟真机测量。

## 4　复跑与分层结果

使用 OpenJDK 21、Kotlin 2.4.21、Node 24.22.3、Playwright 与 Chromium 156。按 [AB 依赖说明](HD_4F_3_F21_AB.md) 设置仓库外 F05_LIB、F05_OUT、COMPOSE_SOURCES。保留历史 git 对象。以下为根目录复跑入口。

```bash
d=tools/st-runtime
c=$d/f21/c
p=me/rerere/rikkahub/ui/components/richtext
bash "$d/f05/fetch.sh"
bash "$d/f05/compile.sh"
cp=$(echo "$F05_LIB"/*.jar | tr ' ' :)
out=$(mktemp -d)
export MVU_TEST_CP="$F05_OUT:$cp"
java -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect \
  -cp "$cp" -d "$out/gesture.jar" "app/src/main/java/$p/PanelGesture.kt" \
  "app/src/test/java/$p/PanelGestureTest.kt"
java -cp "$out/gesture.jar:$cp" org.junit.runner.JUnitCore me.rerere.rikkahub.ui.components.richtext.PanelGestureTest
node "$c/revision-r2.cjs" --before
node "$c/scroll.cjs"
node "$c/revision.cjs"
node "$c/revision-r2.cjs"
FRAMES=1200 node "$c/observer-load.cjs" --before
FRAMES=1200 node "$c/observer-load.cjs"
python3 "$c/interop.py"
python3 "$d/f21/run.py"
python3 "$d/f21/r1/queue.py"
python3 "$d/f21/r1/width.py"
python3 "$d/p2b-viewport.py"
python3 "$d/p2d/layout.py"
python3 "$d/p2f/run.py"
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{RuntimeBinding,TavernMessageData,TavernEvents,GenerationHooks,DynamicPrompts}Test \
  me.rerere.rikkahub.service.{ConversationSession,ConversationSessionDraft}Test
node --test "$d/hd4f1/browser.cjs"
node "$d/mvu-browser.cjs"
node "$d/mvu-browser.cjs" --f19
node --test "$d"/*.test.mjs "$d/hd4f2/draft.cjs"
```

| 层级 | 实际结果 |
|---|---|
| JVM 手势 | 25/25。原有 16 项保留，新 9 项覆盖双方向、延迟首包、拒绝后反向、乱序与错误授予、内层或根、选区及双实例 |
| Chromium 交接 | 原 scroll.cjs、revision.cjs 使用 V2 收集器投影出原五项语义，未改变原断言、未过滤重复报告。修订前后专项和持续负载见上。实测覆盖角度仅为纵向直接触摸和规定的轴组合 |
| Chromium 竞争条件 | 脚本 instant/smooth、错层、相反方向、取消默认移动后连续同向写入、缩短 clamp、增长、真滚中脚本插入、同指抵边反向、UP 后仍发生偏移时新 begin。实际注入并检查内外层与桥。重合样例验证可见路由，不能反推每像素来源 |
| AndroidX 1.12.1 | interop.py 固定源码片段回放通过，nested 数列 [0,2,2,2,2,1]，parent [−12,+7]，父级和输入为 JVM 替身 |
| F21 与 AB-R1 | 原 69/69、Host、panel、队列及宽度通过。仅接收 A1/B4/A7/D9/S11/C13。宽度 990 时三次首帧 1834、下一项 1934。GPU 限高两次 4095 |
| P2B / D / F | 三档密度、独立 Dialog、测量与恢复、生命周期、T01–T15 通过。历史 BEFORE 复现及 T09 旧 owner 探针沿用原解释 |
| 业务 | JVM 88/88。MVU 常规、--f19 通过。hd4f1 与压力测试并行时 31/32，R02-03b 实际选择 bundle。无其他负载隔离复跑原整组 32/32。保留超时敏感性，不改断言 |
| Node 全组 | 171 项，170 通过、1 失败。`tools/st-runtime/native-events.test.mjs:117` 仍期待 insertConversation 及旧 updateConversation 签名。R1 git archive 独立复跑该文件同为 8/9，未改该测试和 ChatService |
| Android 编译 | 实际直接编译生产 PanelGesture、PanelTouch 与完整 PanelTouchTest。Kotlin JVM target 17、Compose 插件 2.4.21、SDK 37.0 r02 android.jar、Core 1.19.1、AndroidX Test monitor 1.8.0、Compose Android 1.12.1。保留 createComposeRule 弃用警告。未做 Gradle 整应用构建 |
| 设备 | **Instrumentation 实际执行 0/12**，原 7 项和新增 5 项均仅编译。环境无 adb、无 /dev/kvm。C01–C15 和真机负载未执行 |
| 静态 | 生产及改动的 JS/CJS 语法、git diff --check 通过 |

独立编译可将上述 android.jar 及 AAR 的 classes.jar 组成 ANDROID_CP，包含 Core、monitor、Compose runtime、foundation、foundation-layout、ui、ui-unit、ui-geometry、ui-graphics、ui-text、ui-test、ui-test-junit4 的 Android 变体。COMPOSE_PLUGIN 指向 kotlin-compose-compiler-plugin-embeddable 2.4.21。

```bash
java -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect \
  -jvm-target 17 -cp "$cp:$ANDROID_CP" -Xplugin="$COMPOSE_PLUGIN" -d "$out/instrument.jar" \
  "app/src/main/java/$p/PanelGesture.kt" "app/src/main/java/$p/PanelTouch.kt" \
  "app/src/androidTest/java/$p/PanelTouchTest.kt"
```

## 5　一次设备会话与 Windows ADB 可行性

本轮仅准备执行路径，未生成安装包。保留原 [验收页面](../tools/st-runtime/f21/c/acceptance.html) 与综合诊断卡流程。测试类从目标应用 assets 取生产脚本，用本地夹具依次启动各场景，无需为 CSS 组合逐次导卡或换包。它未跑完整聊天页与缓存池，仍需一次真实会话补验。

| 包 | 用途和前提 |
|---|---|
| 用户安装的优化版 APK | release 应用 `me.rerere.rikkahub.huadeng`，优化和签名按用户现有发布线。保持原位，不用于本次 debug 注入 |
| 供验证的目标应用 APK | 当前 [app/build.gradle.kts](../app/build.gradle.kts) 的 debug 变体加 `.debug`，含生产代码、assets 与 Compose 测试宿主。必须与待验 R2 版本匹配 |
| Android Instrumentation APK | 包含测试类和 AndroidJUnitRunner，通常为 debug 应用 ID 加 `.test`。需匹配已安装的目标包、测试目标声明、代码版本和签名，不能单独验证任意优化版 |

后续可以沿用 Windows 平台工具。若已有同源同签名同版本的 R2 debug 目标，只需匹配的 androidTest 包。否则后续经授权一次交付成对构建的目标与测试包，优先在独立测试设备或无冲突的独立包名环境运行。先用 adb devices、pm list instrumentation、包信息及签名摘要核对。已有同名包但身份不符时停止，保留现有安装和数据，不卸载、不清数据、不替换签名。当前云端无法核验用户实际设备或证书。

两包已匹配并就绪后可由一个 PowerShell 脚本执行以下流程。示例按 debug 默认命名，须与设备列出的 runner 和 target 对照。多台设备时指定唯一序列号。一次运行整类，保留一份结果，不清日志。

```powershell
$serial = Read-Host "ADB device serial"
$target = "me.rerere.rikkahub.huadeng.debug"
$runner = "$target.test/androidx.test.runner.AndroidJUnitRunner"
$testClass = "me.rerere.rikkahub.ui.components.richtext.PanelTouchTest"
$registered = adb.exe -s $serial shell pm list instrumentation
if ($LASTEXITCODE -ne 0 -or $registered -notcontains "instrumentation:$runner (target=$target)") {
    throw "Check installed runner and target"
}
adb.exe -s $serial shell am instrument -w -r -e class $testClass $runner |
    Tee-Object -FilePath .\F21-C-R2-results.txt
```

需核对输出中实际运行数量、失败栈、启动崩溃和最终 JUnit 结果，不能只看 adb 退出码。建议另收集该次 PanelTouchTest 标签的边界采样、Android 版本、WebView 包与版本、密度、刷新率和录屏。测试材料只用诊断内容。脚本示例未在 Windows 或设备上执行。

| 原验收项 | 本轮集中补验 |
|---|---|
| C01–C02 | 根与独立内滚先慢拖再甩动。核查 pan-up/down 双向起步及反向、惯性中再次 DOWN，确认没有双滚 |
| C03–C07 | 内层及根上下边界，快慢两档，同指反向与边界处新 DOWN。用测试类补 hidden+contain、动态 data、程序化写到底，真机记录边界到列表首次消费的帧数 |
| C08–C09 | 短面板、按钮、点击与拖动区分。快速 UP 早于桥时不发生事后跳动。列表与普通消息惯性正常 |
| C10 | 长按后复制，拖起止两柄跨行，LTR、RTL、双向、缩放及折叠。选区实际变化且列表不动。选区外正文仍能拖动 |
| C11–C12 | 输入、弹窗、横条、多指与单指恢复。核对原生 UP/CANCEL。额外测退后台恢复 |
| C13–C14 | 两张卡交替，上一张抵边或仍有惯性。滚出视口、缓存重挂、导航、流式替换。无旧位移、错锁和高度闪跳 |
| C15 | 全屏独立滚动、返回后内联首帧与触摸恢复，不影响其他消息 |

新增窗口测试覆盖禁止方向、合法起步反向、hidden 动态屏障、无 MOVE 的 scrollTo 和 RTL 结束柄。原 7 项仍保留，包括起始柄、快速抵边和双指。首轮复审建议优先查单样本从边界离开或抵达时的接管证据、延迟首包前反向、旧惯性与同向脚本重合、屏障变化能否撤销所有权。设备重点观察交接迟滞与原生选择柄。出现持续停顿、明显重复消费或跨手势污染时保留轨迹并退回修订。

## 6　差异清单

生产 `3579bb7e58f432ece239f0af0814f1660051b715`，测试 `3847a9d0f674f4b08c3ac9efae544e1553e25dd6`，文档另行提交。

- [panel-scroll.js](../app/src/main/assets/st-runtime/panel-scroll.js)
- [PanelGesture.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/PanelGesture.kt)
- [PanelTouch.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/PanelTouch.kt)
- [PanelGestureTest.kt](../app/src/test/java/me/rerere/rikkahub/ui/components/richtext/PanelGestureTest.kt)
- [PanelTouchTest.kt](../app/src/androidTest/java/me/rerere/rikkahub/ui/components/richtext/PanelTouchTest.kt)
- [scroll.cjs](../tools/st-runtime/f21/c/scroll.cjs)
- [revision.cjs](../tools/st-runtime/f21/c/revision.cjs)
- [revision-r2.cjs](../tools/st-runtime/f21/c/revision-r2.cjs)
- [observer-load.cjs](../tools/st-runtime/f21/c/observer-load.cjs)
- `docs/HD_4F_3_F21_C_R2.md`

未动 HtmlWebViewBlock、PanelMountState / PanelBridge、PanelWebViewPool、会话、调度、panel.html、runtime.js、聊天列表、全屏、构建或签名。48 ms 合并、挂载身份与真实 DOM 校验、heightGeneration、缓存首帧、GPU 预算、停放和销毁路径沿用 AB-R1。
