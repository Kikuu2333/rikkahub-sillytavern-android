# HD-4F.2.2E / F14.2B 消息 HTML 面板渲染通知

## 基线和范围

开工工作区干净，本地与远端 review/hd-4f-2-2d-r2-1 一致，固定提交为 `5ddd1ab8e2ae1f9310b610d06dcdae52e2186304`。用 git merge-base --is-ancestor 核对 e306138b659adfdd5598a195a870f2e01fe468b0 和 e8c0ab8446346440fc1a538f2093579335e3d322 均为祖先。从固定提交创建 review/hd-4f-2-2e。没有引入 263 构建配置。

## 旧路径和负对照

runtime.js 原 emitRenderedEvent 在插入、脚本执行后调用 RikkaBridge.emitEvent('panel_rendered', ...)。TavernJsBridge.emitEvent 在面板 host !== 主 webView 时立即返回。handleJsLifecycleEvent 内根据 JS 的 messageId 和 isUser 转换事件的分支不可达。即使放行，fireEvent 会在调用时取当前 binding，postEvent 将楼层写进脚本，postBound 直到主线程执行才校验目标和该快照。__rikkaEmit 又会丢弃未 ready 的会话事件。这条链无法证明原始消息和 Swipe 在投递时仍然匹配。

tools/st-runtime/hd4f22e/before.py 用 git show 提取固定提交的 Kotlin 入口、首个守卫、实际分派调用及转换分支。仅省去与该事件无关的其他分支，视图用两个对象表示，fireEvent 为捕获端。相同消息 3 从独立面板对象得到空列表，从主对象得到 character_message_rendered 及 args [3]。这是 JVM 生产片段负对照，未运行 Android。

## 新路径与权限

| 入口 | 允许 | 拒绝或失效结果 |
|---|---|---|
| RikkaPanel.getPendingRenderId | 属于该视图的待挂载内容标识 | 错视图、无 key 或已释放不提供有效标识 |
| RikkaBridge.beginPanelRender | 原生登记的 panel.html，当前请求且存在已选消息，返回一次性随机票据 | 主窗口、无 owner、未挂载、非面板登记、错 key、重复请求返回空 |
| RikkaBridge.panelRendered | 本实例当前票据，完成前后再次确认来源 | 错票、跨面板、迟到、重放均不入队。返回 true 仅表示受理 |
| takeTavernEvent | 当前主 WebView 和当前文档的 token | 面板不能消费，过期文档取不到新旧事件 |
| emitEvent、emitHostEvent | 原有主运行时权限 | 保留非主视图拦截，删除信任 JS 载荷的旧转换分支 |
| panelCommand 的 emit_event | 保留普通自定义事件 | 辅助视图不能借此直发 panel_rendered、两种消息 rendered、mvu_ready/error 或宏、斜杠、函数工具注册事件。该通道原本调用 fireEvent，不调用原生生命周期处理器 |

1. HtmlWebViewBlock 用闭包固定实际 WebView、mountState、key。PanelMountState 在内容或 key 改变、解除挂载、重载和文档导航时更新渲染标识。该标识独立于高度代次。保留原三参数挂载调用，正常注入和提前暂存路径传递同一渲染标识，启动读取待挂 HTML 时也读取对应标识。
2. runtime.js 在实际插入后、执行卡片脚本前申请票据。runScripts 完成且 insertion 仍然领先时仅提交票据。无楼层、角色、目标会话或任意事件名称参数。原有高度、滚动、缓存、MOVE 路径未增加调用。
3. TavernJsBridge 复用 panelOwner 与 accepts。来源必须是构造时 RuntimeBinding 本身，且 messagePort、聊天、auxWebViews 登记、attachment、主 WebView、panel.html 文档、渲染标识、TavernEvents.host 和 captureEpoch 均有效。文档导航和同聊天重载分别通过 panelDocument 与主收件箱 epoch 隔离。只比较聊天 ID 无法防住 A→B→A。
4. ChatMessage 生成 node UUID#selected message UUID，分块及全屏后缀只区分视图。TavernMessageData 在同一份 Conversation 快照中通过 ownerIndex 定位已选分支，校验两个 UUID。只有 USER 和 ASSISTANT 可生成相应名称。锁定聊天、节点、消息、Swipe 序号、正文、角色。楼层允许随前置插入而移动，完成和投递时重算。没有匹配就丢弃，不使用末条消息。
5. PanelRender 完成时复核并消费一次。TavernInbox 在独立的弱引用队列内保存待取通知，上限 64，满时淘汰最早项，不挤占消息事务队列。原始持有者是面板桥。主线程的 bindEventInbox 唤醒只携带 __rikkaDrain 调用，owner.accepts 核验来源 binding 与目标视图。没有通过 fireEvent 再读取新会话。未就绪时由既有 ready 后 drain 拉取，reset 清空旧项。
6. 主文档 take 时在收件箱锁外复核来源、节点和分支并再校验 token。此时才返回带当前原生楼层的事件。JS 的 createTavernDrain 强制刷新聊天，resolveTavernEvent 再对照 chat、node、branch、text、swipe、角色、索引和 message_id，向 eventSource.emit 传入一个数字。取件到调用监听器之间没有新增异步等待。已进入第三方监听器的工作不作撤回承诺。

## 渲染与重复通知

- 一次有效原生内容请求对应一次通知。新 HTML、已选分支换面板、显式重载新文档可再次通知。同一消息的独立内容块与全屏视图各有请求，按实际插入分别报告。没有按 UUID 永久去重。
- 相同 DOM 重挂、恢复停放视图、颜色和高度调整、图片加载、动画、滚动和普通重组不发新通知。现有变量就绪后的内部重绘仍属于原请求，无额外票据。仅刷新数据不等于新消息渲染。
- 停放或解绑立即撤销尚未投递的旧通知。新 attachment 不接续旧资格。原因是通知代表仍有效的面板展示，不能继承消息写入事务的有限后台执行权限。恢复同一 DOM 不补发旧通知。过期、未绑定、队列淘汰或脚本未完成时不保证送达，不轮询重试。

## 上游对照

[SillyTavern 1.19.0](https://github.com/SillyTavern/SillyTavern/blob/7e8663cd9c184a550b37238218bdd32c6efc68e9/public/script.js#L5912-L5919) 的 USER_MESSAGE_RENDERED 参数是插入位置或 chat_id。CHARACTER_MESSAGE_RENDERED 在 3800、3829、6693、6718、6740、6783 行还可传生成类型，7706、9919 行含 first_message。[JSR displayed_message.ts](https://github.com/N0VI028/JS-Slash-Runner/blob/c73b9b497d46eaa704b95159f20a9c4cea611667/src/function/displayed_message.ts#L158-L162) 对显示重绘只传楼层。[macro_like.ts](https://github.com/N0VI028/JS-Slash-Runner/blob/c73b9b497d46eaa704b95159f20a9c4cea611667/src/panel/render/macro_like.ts#L127-L139) 监听两种事件，用 Number(message_id) 刷新单楼。采用显示重绘契约，不推测生成类型。

固定基线 app/src/main Kotlin 中两种名称的显式转换仅见原 panel_rendered 分支。普通消息路径的 message_sent、message_received、message_updated 等是独立事件，未见自动双发。普通原生文本气泡没有相同的专用完成通知，属于独立差异。本轮不补发，也不限制扩展主动触发自己的事件。

## 测试矩阵与复跑

生产提交 `93bffdd00151262a71a15f8f4cb7a61b0e2cd910`。测试提交 `f98d55683e156eb9a0b0a4f4474efb9f243cc9d5`。文档提交及推送后远端快照见交付报告。生产改动限于 runtime.js、shims/native-events.js、TavernEvents.kt、TavernMessageData.kt、TavernRuntimeManager.kt、HtmlWebViewBlock.kt 和 PanelMountState.kt。未改共享对象层、MVU 发布或 F21 高度和交互策略。

| 编号 | 主要证据与结果 |
|---|---|
| T01–T03 | 两个真实 Conversation 消息节点生成原生回执，插入前置消息后 JVM 回执经生产 JS drain 分别触发 character_message_rendered(1)、user_message_rendered(2)。Chromium 主文档另测角色、楼层与参数个数 |
| T04–T05 | 跨视图票据、伪 JSON、错误请求、无节点、错 Swipe、无登记、错 tag、面板取件及冒充受保护事件均失败。保留主入口正对照及普通自定义事件 |
| T06–T07 | A→B、A→B→A、同会话换代、主视图更换、主文档重新 open、收件箱和 port 更换均拒绝 |
| T08–T09 | 删除和复用、同文本不同 Swipe、编辑、新请求、内容 A→B→A 均不接受过期通知。前置插入不改变目标身份，取件返回新索引 |
| T10–T11 | 退休、解绑、换视图、注销、停放、重挂、导航及同 URL 新文档均拒绝旧通知。单独运行 bindEventInbox 实际唤醒正文，先排队再切回 A，未执行旧视图 JS。以上 21 种变更各在完成前及入队后执行一次 |
| T12–T13 | 同请求重复开始、完成或消费不重复派发。不同请求可报告。两面板票据互斥。Chromium 覆盖两种早期挂载、实际脚本执行、相同挂载、resize、连续替换、无新请求的内部重绘 |
| T14–T15 | 全量运行时 Node 及 hd4f1 浏览器套件覆盖 MVU、主文档、共享对象、失效帧与事件生命周期。未修改 native-events.test.mjs |

在仓库根执行。F05_LIB 指向现有 f05/fetch.sh 依赖目录，F05_OUT 是本轮独立输出目录。JVM 用例名称与附件 junit.list 相同。

```bash
t=tools/st-runtime
export F05_LIB=/workspace/scratch/d/lib F05_OUT=/workspace/scratch/e/final
python3 "$t"/hd4f22e/before.py
JAVA_TOOL_OPTIONS=-XX:TieredStopAtLevel=1 bash "$t"/f05/compile.sh
java -cp "$F05_OUT:$F05_LIB/*" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{TavernEvents,GenerationHooks,RuntimeBinding,TavernMessageData,DynamicPrompts}Test \
  me.rerere.rikkahub.service.{ConversationSession,ConversationSessionDraft}Test
python3 "$t"/hd4f22e/bridge.py
python3 "$t"/f21/run.py
node --test "$t"/*.test.mjs "$t"/hd4f2/draft.cjs "$t"/f06/*.test.mjs
node --test --test-name-pattern='F14.2B|native pending' "$t"/hd4f22e/panel.cjs "$t"/hd4f1/browser.cjs
node --test "$t"/hd4f1/browser.cjs "$t"/hd4f22e/panel.cjs
```

### 证据边界

- before.py 和 bridge.py 按固定边界提取 Kotlin 生产片段。bridge.py 编译真实 PanelMountState、PanelBridge、管理器构造及 attachment 监听、授权与取件、专用入口、通用入口首个身份检查和主线程唤醒正文。调用 F05 实际编译的 RuntimeBinding、TavernInbox、消息投影和选择逻辑。用替身表示 Android 视图、Handler、Compose 服务、外围状态和回执，不创建真实 Android WebView。receipts.mjs 直接消费该 JVM 生成的合成 JSON。
- Chromium 加载仓库 panel.html、主文档、JS 和 iframe。面板测试的原生桥只记录调用与返回合成票据。主文档测试从替身桥取合成回执。二者无法证明 Android 原生桥实际受理。
- 第一次面板回归发现增加第四个注入参数破坏已有三参数调用检查，恢复原调用形式并重新跑原套件，未改其断言。开发中首次完整 Chromium 37/38，运行过程中加入了原生楼层复核，该进程已加载的旧夹具缺少 floor，新增主文档测试得到空列表。最终夹具带原生楼层字段且增加错楼层负对照。保留首轮日志，完整结果以固定最终源码重跑为准。
- 未运行整包 Android/Gradle、真机 WebView、私人角色卡、在线第三方扩展或全仓其他模块。真机建议检查首次快速挂载、主运行时冷启动、切换 Swipe、停放并复用、主页面重载及多面板同屏时的实际 JNI 时序。渲染回执证明当前绑定下的挂载脚本阶段已完成，不能证明屏幕合成、所有异步资源就绪或第三方脚本诚实。Android JS 接口无法鉴别同一视图内的调用脚本，权限只限该面板当前请求。

### 最终结果

| 级别 | 实际执行结果 |
|---|---|
| 静态检查 | 5 个 JS 文件 node --check、git diff --check 通过，工作流、native-events.test.mjs、event-shims.js、util-shims.js 均未改 |
| Kotlin 独立编译 | F05 K2JVMCompiler 目标 JVM 11 成功。管理器提取片段和实际挂载类编译成功。未单独编译完整 Android 管理器或 Compose 页面 |
| JVM | F05 七类 JUnit 88/88，面板相关 JUnit 69/69。挂载探针与其 Chromium 页面检查退出码 0 |
| 原生桥夹具 | before.py 复现原始拒绝。bridge.py 退出码 0，含 21 种变更 × 两阶段、主线程唤醒对照、正向和拒绝用例。实际 JVM 回执进入生产 JS 消费器，得到 AI 楼层 1、用户楼层 2 |
| Node 24.22.3 | 204 通过，0 失败，0 跳过，0 取消 |
| Chromium 156.0.8078.79 | 定向 2/2，最终完整 38 通过，0 失败，0 跳过，0 取消。定向用例在完整套件内 |

推送前检查 .github/workflows 下六个文件。push 分支仅 master、mingli、huadeng、review/hd-4e，发布 push 仅 v* 标签，其余为手动、定时和 issue。未修改工作流，未构建 APK、创建标签、Release 或合并。
