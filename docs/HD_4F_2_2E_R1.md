# HD-4F.2.2E / F14.2B-R1 渲染请求来源一致性

开发分支 `review/hd-4f-2-2e-r1`。开发前工作区、暂存区及未跟踪文件检查干净。原候选远端 `review/hd-4f-2-2e` 与本地起点同为 `d0ddb59ea41e6258c4d6a3b2d97820ebefff9596`，其祖先包含已接受的 `5ddd1ab8e2ae1f9310b610d06dcdae52e2186304`。从原候选 SHA 创建独立分支，未引入 263 配置。

## R01 请求与文档

原候选先换 renderId，再分别写 HTML 和 key。冷启动又分次读 key、ID、HTML。固定交错能让 B 的 ID 配到 A 的内容并消耗 B 的票据，也能让 A 的 ID 配到 B 的内容。后者导致 B 进入 DOM 但没有票据，相同 HTML 快速路径也不再申请。

- `PanelMountState.kt` 用不可变 Content 保存 HTML 引用、key、原生来源、文档随机值和请求 UUID。提交、失效、启动文档和生成 MountRequest 在同一对象锁内串行化。一次 volatile 引用写入发布完整 Content。桥读取者只使用捕获的对象。F21 的数字派发序号和高度代次单独保留，派发查找还要求其 Content 与当前快照为同一实例。读取和插入间如果再次提交，旧 ID 仍会在原生受理时失效。
- `HtmlWebViewBlock.kt` 只为主框架精确匹配的 panel.html 成功响应写入文档随机值和启动请求的 ID、key，更新长度并禁止缓存。原始消息与卡片 HTML 均不进入启动模板。同 URL 新响应也换文档和请求。原有 onPageStarted 继续使旧请求和桥文档失效。若启动 ID 在加载期间已轮换，首次读取返回空，由 ready 后的正常派发接续。桥不再提供读取最新渲染 ID 的接口。
- 正常派发先核对文档，再用挂载序号取 HTML。运行时尚未就绪时只暂存元数据，保留较大派发序号，待就绪再按该序号取内容。冷启动按模板中固定的 UUID 取内容。两者都走 getMountHtml，不匹配不插入。旧宿主未带文档标记时仅提供显示兼容，分开读取的旧接口不能申请通知。
- `runtime.js` 让同一命令取得的 HTML 与 ID 成对进入原三参数挂载入口，实参不符即退出。48 ms 合并、原地挂载和脚本整页重载仍由原状态机调度。新请求使旧命令无法取到新 HTML。只改变高度时仍复用内容，已成功通知的 DOM 不因高度、普通重绘或变量补载再通知。
- 首次 begin 无票时，只允许同一次插入在脚本完成 120 ms 后补一次，以及同 ID、同 HTML 的原生重绑补一次。重绑早于脚本完成也要等脚本完成才提交。已取得票据不重复申请，完成前清除本次待办。没有轮询、补跑卡片脚本或测高和滚动热路径新增桥调用。换插入、旧 ID、过期消息、错误文档不能借新请求补发。脚本失败、完成被拒、两次机会用尽仍无有效宿主时不保证补发。相同 HTML 的纯重绑不把旧完成记录移交给不同 ID。

## R02 原生消息来源

原候选在 begin 才把实时行定义为初始身份，无法辨别生成显示内容之后到申请前的同 UUID 编辑。

1. `ChatMessage.kt` 从交给 MessagePartsBlock 的同一条 node.messages[node.selectIndex] 捕获会话、node 与消息 UUID 组合键、选中索引、用户或助手角色、原始 toText()。在显示正则处理前绑定输入，按需生成一次正文，同一消息的面板共享该来源。CompositionLocal 将来源交给内嵌和全屏的 submit。缺少可信来源时不能发通知。
2. `TavernRuntimeManager.kt` 在 beginPanelRender 以请求 ID、WebView 和完整面板 key 取得来源。首先检查所属会话和 UUID 对。沿用 renderedRow 对会话、node、当前选中消息 UUID 的核验，再对照来源角色、选中索引及正文。发送方没有选择事件名和楼层的权限。正文无需下发给卡片来计算身份，无需将变换后的 HTML 与正文比较。
3. 申请、panelRendered 及主运行时实际取件调用同一个 resolve，读取前后检查来源仍属于同一请求。保留 RuntimeBinding、auxWebViews、attachment、文档、主 WebView、消息端口、inbox 与 epoch、一次性票据和专用队列。只在当前行上读取最新楼层，前置插入合法。变量 revision 不参与内容身份判断。通用 emitEvent 主运行时限制和主文档消费路径未修改。

## 确定性对照与覆盖

| 场景 | 证据 |
|---|---|
| R01-T1/T2 | r1_before.py 从固定 SHA 导出实际挂载类、桥与消息路径，在旧 ID 更新和 HTML 写入间设置观察点，复现两种错配。修订后 bridge.py 在唯一发布点前阻塞写入，让另一线程经 PanelBridge 读到完整 A。发布后 A 查询为空，B 只读到 B |
| R01-T3/T4 | 固定版本 Chromium 在返回 A 的 ID 前将模拟原生内容切为 B，记录 DOM B、申请 A 和丢失的通知。修订版在按 A 取内容时切到 B，旧读不挂载。正反两种 HTML 与参数错配均不进入 begin，正确 B 仅完成一次 |
| R01-T5/T6 | 真实 runtime.js 和提取的派发命令覆盖暂存倒序、同 HTML 快速重绑、首次拒绝后成功、脚本仅运行一次、旧文档命令拒绝。JVM 同 URL 两次生成文档，旧 UUID 和旧派发序号均无效。F21 队列覆盖合并与脚本整页加载 |
| R02-T1/T2 | 固定候选在申请前同 UUID 编辑后仍为旧 HTML 发出新正文回执。修订后同 UUID 编辑、同正文换 Swipe 都无法申请 |
| R02-T3/T4/T5/T6 | 提取实际 Compose 输入生成段，更新真实来源后允许不同于原文的美化 HTML。前置插入后楼层为 1，变量单独改变、颜色、视口和高度重绑不换渲染 ID、不增加回执 |
| 原候选 | 保留 21 种变化分别在完成前和受理后取件前检查。JVM 真实回执交生产 JS 消费器，AI 和用户分别得到楼层 1、2。保留跨票据、权限、主线程唤醒与 ABA 负例 |

F21 和 P2B 的提取脚本随 submit 新增来源参数，旧基线仍断言原始全屏签名，当前版本严格断言带来源的签名。无消息的几何夹具传 null。未删减高度、脚本执行次数或生命周期断言。

## 执行与限制

仓库根目录执行，使用本机已有离线 F05 库。命令按验证类型列出，先运行原候选负对照，再修改生产代码，最终重跑使用本轮生成的 classes。

```bash
t=tools/st-runtime
export F05_LIB=/workspace/scratch/d/lib F05_OUT=/workspace/scratch/er/classes
JAVA_TOOL_OPTIONS=-XX:TieredStopAtLevel=1 bash "$t"/f05/compile.sh
java -cp "$F05_OUT:$F05_LIB/*" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{TavernEvents,GenerationHooks,RuntimeBinding,TavernMessageData,DynamicPrompts}Test \
  me.rerere.rikkahub.service.{ConversationSession,ConversationSessionDraft}Test
python3 "$t"/hd4f22e/r1_before.py
python3 "$t"/hd4f22e/bridge.py
python3 "$t"/f21/run.py
python3 "$t"/f21/r1/queue.py
JAVA_TOOL_OPTIONS=-XX:TieredStopAtLevel=1 python3 "$t"/p2b-viewport.py
node --test "$t"/*.test.mjs "$t"/hd4f2/draft.cjs "$t"/f06/*.test.mjs
node --test "$t"/hd4f1/browser.cjs
node --test "$t"/hd4f22e/panel.cjs
```

| 验证层 | 实际结果 |
|---|---|
| 静态 | node --check、Python AST 解析和 git diff --check 通过 |
| 独立 Kotlin | F05 JVM 11 目标编译通过。挂载状态机、PanelBridge、管理器相关片段、消息捕获片段编译通过。首次提取夹具缺少 JsonObject 导入，补齐后复跑 |
| JUnit | F05 七类 88/88，F21 面板相关 69/69，均无失败或跳过 |
| JVM 和 JS | 固定原候选负对照、修订后桥夹具和真实回执消费器退出码 0，21 种原有变化各测两个时点 |
| Node 24.22.3 | 204 通过，0 失败，0 跳过，0 取消 |
| Chromium 156.0.8078.79 | 主文档和 iframe 37 项，面板 1 项，合计 38 通过，0 失败，0 跳过，0 取消。F21 挂载页、JVM 与浏览器命令队列、P2B 视口探针另计 |

JVM 测试在临时副本中增加观察点，Android WebView、队列、Compose remember 和外围服务由夹具提供。Chromium 加载实际 panel.html 和 runtime.js，原生方法为替身。浏览器用例验证插入、命令和回调顺序，不能证明 Android 的受理结果。主文档套件运行期间的末次 JS 调整只涉及面板暂存派发读取，面板套件在调整后运行。

未执行完整 Android/Gradle 编译、Android 真机、私人卡、线上扩展或全仓其他模块。真机复审建议覆盖 shouldInterceptRequest 和 onPageStarted 的先后顺序、同 URL 刷新、脚本面板快速修改、Compose 原生更新与 JNI 交错、停放复用及全屏。注入依赖当前内置模板的 `<head>`。同源脚本可直接调用同视图桥，回执不证明任意脚本可信或屏幕已合成。未修改普通文本 RENDERED、跨 WebView 共享、MVU、F14.2A、正则语义和 F21 高度滚动策略。

## 交付

- 生产提交 `712eb2fe0d3b011a956aa5b90858fd816381c389`
- 测试提交 `40c55024821a4bfbeb86ebb9395873573ca0f150`
- [候选分支](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/review/hd-4f-2-2e-r1) · [相对固定候选的差异](https://github.com/Kikuu2333/rikkahub-sillytavern-android/compare/d0ddb59ea41e6258c4d6a3b2d97820ebefff9596...review/hd-4f-2-2e-r1)

文档提交自身的 SHA、远端复读及前后快照对比见仓库外同名交付报告和证据包。已核查六个工作流。分支 push 仅匹配 master、mingli、huadeng、review/hd-4e，发布 push 仅匹配 v* 标签。未修改工作流、构建 APK、创建标签、发布或合并。

**F14.2B-R1 候选完成，等待独立源码复审。**
