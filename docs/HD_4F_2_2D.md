# HD-4F.2.2D / F14.2A　同运行时普通脚本对象共享与生命周期

**审查候选**　独立分支 `review/hd-4f-2-2d`。本轮只处理主运行时内的普通共享对象，以及帧退出、换代和等待清理。没有更改面板事件转发、跨 WebView 共享、原生桥、MVU 核心、F14.1b、F15、F16、F19、F20、F21、宏或变量存储。没有修改私人角色卡。

## 1. 基线和变更

开发前工作区只有调查快照和证据，已从指定远端检出干净的 [e306138b659adfdd5598a195a870f2e01fe468b0](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/e306138b659adfdd5598a195a870f2e01fe468b0)。逐一用 merge-base --is-ancestor 和 rev-list 核实 A-R3 b162d3c8、F14.1 B-R2 a02b7384、历史 EJS C-R2 722ef426 为祖先，分别落后 38、29、20 个提交。263 的 2071d7a2 构建分支保持独立。

| 提交 | 内容 |
|---|---|
| [49e85bf447d7ca3fcd6c95e36dff40565a038469](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/49e85bf447d7ca3fcd6c95e36dff40565a038469) | 三个生产文件 |
| [8a3409527b8edf4ecd021e82c96544c4b5a3bd95](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/8a3409527b8edf4ecd021e82c96544c4b5a3bd95) | 三个测试文件，包括原保存断言修订 |
| 本记录 | 仅文档。最终提交由交付报告和远端引用核对 |

生产文件均位于 `app/src/main/assets/st-runtime/`。

- [runtime.js](../app/src/main/assets/st-runtime/runtime.js) 的 frameBindings、teardownScriptIframe、maintainScriptList、__rikkaInstallFrameApi。按 iframe 和文档复用或释放绑定，将普通名称交给新接口。沿用原有 pagehide 与 DOM 观察路径，处理直接移除后 contentWindow 为空的情况，不新增轮询。
- [shims/util-shims.js](../app/src/main/assets/st-runtime/shims/util-shims.js) 的 createFrameGlobals 处理发布、读取、等待与回收。宿主等待在完成后移除监听和登记。帧发布不进入宿主持久值表。
- [shims/event-shims.js](../app/src/main/assets/st-runtime/shims/event-shims.js) 的 ownedWrapper 在真正调用帧监听器之前检查有效性。未绑定帧的原有 API 保持原来的派发条件。

## 2. 根因、契约和取舍

本轮复用了 HD-4F.2.2C / F14.2 报告和 F14.2-evidence.zip。HdProbe、HdFuture、HdLate 都是合成名称，代码没有针对它们做特判。旧路径把普通名称直接交给父窗口函数。Promise 虽然返回对象，消费帧却没有同名属性。旧模块 Map 和默认事件订阅没有帧归属，帧退出后仍可从旧闭包发布或被后续会话唤醒。

SillyTavern 1.19.0 [getContext](https://github.com/SillyTavern/SillyTavern/blob/7e8663cd9c184a550b37238218bdd32c6efc68e9/public/scripts/st-context.js#L115-L139) 提供聊天上下文和事件源。对象等待契约来自酒馆助手 JSR 的 [predefine.js](https://github.com/N0VI028/JS-Slash-Runner/blob/c73b9b497d46eaa704b95159f20a9c4cea611667/src/iframe/predefine.js#L11-L24) 和 [global.ts](https://github.com/N0VI028/JS-Slash-Runner/blob/c73b9b497d46eaa704b95159f20a9c4cea611667/src/function/global.ts#L18-L62)，所用 global.ts 的 Git blob 为 `a66a19c5ba92bf0188890aabcb363e353702590f`。

| 行为 | JSR 参考 | 本候选 |
|---|---|---|
| 已发布、迟到发布 | 等待后在调用帧定义可配置 getter，动态读父窗口 | 两种顺序使用同一逻辑，裸函数、TavernHelper、_bind 对应同一帧。源对象、方法和引用身份不变 |
| 成功完成值 | void | 保留华灯已使用的对象返回值，附加 getter |
| 名称和冲突 | 上游使用 lodash 路径 | 只处理字面属性名。拒绝原型敏感键和保留接口。已有宿主自有属性、继承属性、消费帧已有同名属性不由普通帧覆盖。冲突时不保证能从本帧同名属性读到宿主值 |
| 生命周期 | 通用全局接口没有华灯原生会话代次语义 | 所有通过帧绑定接口发布的普通对象均随实际发布帧失效，包括全局、角色和预设来源的脚本帧。宿主或外部扩展持有的属性由其自身管理 |
| Mvu | 有专门初始化及等待语义 | 继续走原有发布者认领、等待及撤销路径，不适用普通对象的超时或所有权策略 |

### 帧状态与所有权

1. **绑定**　记录当前 run、代次、frame、contentWindow 和 document。相同文档重复安装复用绑定。读取、等待、发布和监听器调用均检查存活性。换文档、断开、解绑或原生代次已变时，旧帧失去相应权限。
2. **等待**　每帧每名至多一个未决 Promise、一个监听和一个定时器。等待成功才为缺失的本帧属性安装 getter。迟到派发须匹配当前未决任务。以 30 秒作为本轮普通等待上限，与现有卡脚本装载观察窗口一致。超时或释放结算为 undefined，清理监听及定时器，仍存活的帧可重试。浏览器暂停执行时定时器不保证真实墙钟时限。
3. **发布**　宿主属性描述符的 getter 标识一次发布，记录其所属帧。另一有效帧显式重发可接管，旧帧无权删除新描述符。宿主赋值接管时转回普通数据属性，即使写回同一对象也不会被旧帧删除。发布者退出后无新发布者时，存活消费者读到 undefined，不回退到被取代的旧对象。
4. **退出**　撤销该帧的监听、未决等待和自己安装且未被替换的可配置描述符。消费者退出不清理其他帧的发布值。事件源已取出的回调快照仍受调用时检查约束。新会话不沿用旧帧的登记。没有通过共享对象接口以外的手段撤销第三方已经取得的原始引用。

## 3. 自动化结果

Node 24.22.3、Chromium 156.0.8078.79、OpenJDK 21。浏览器测试使用仓库实际 index.html、panel.html、runtime.js、shims 和仓库 MVU 资产，原生端为合成桥。Node 生命周期夹具提取生产代码并直接导入生产 shim。各组有交集，不累加计数。

| 检查 | 结果 |
|---|---|
| 调查附件的原始三轮 Chromium 探针和 JSR 函数控制 | 在基线上三轮都缺本帧属性，B 读到 A 的 7，迟到发布写入 11。JSR 函数控制有 getter，重发后读到 7 |
| 候选上的对应三轮探针 | 三轮均从消费帧读到 3，重发后读到 7。B 新等待保持未决直到合法发布，旧等待已以 undefined 结束，旧闭包未写入。独立面板对照保持隔离。另有一组 JSR 函数控制通过 |
| 新增 Node 生命周期负对照 | 同一组 5 项在原始 e306138b 生产源码上 5 项失败，候选上 5 项通过。未跳过或取消 |
| 原定向组加新增 Node 用例 | 基线 150/151，候选 156/156 |
| ST runtime 顶层 Node、hd4f2/draft 与 f06 的 .test.mjs | 189/189 |
| hd4f1/browser.cjs 全组 | 34/34，含新增 2 项。普通帧、内置和卡载 MVU、双发布者、失败回退、延迟模块、Schema、重载和启动监听均有覆盖 |
| F05 独立 JVM 编译与 JUnit | 编译成功。TavernEvents、GenerationHooks、RuntimeBinding、TavernMessageData、DynamicPrompts、ConversationSession、ConversationSessionDraft 共 88/88 |
| hd4f1/bridge.py 与 hd4f2/persistence.py | 原生脚本合并与桥 R08–R10、R22 通过。持久化场景 51/51 |
| hd4f2/messages.sh | 退出 0，含草稿 CAS、提交与过期、R20、流式及非流式四种模式、P02 交接 |
| hd4f2/slash.py | 已完成 JVM 场景及 B10/B12 JS 双上下文回执检查。使用生产段落与 Android、存储、网络替身 |

### 新增用例与确定性控制

- [chat-lifecycle.test.mjs](../tools/st-runtime/chat-lifecycle.test.mjs#L825) 覆盖迟到与先发、同一对象方法与身份、重复安装、同名接管、帧退出与其他消费者存活、伪时钟超时重试、代次先变而 JS 尚未卸载时的事件快照、同一会话重载、A→B→A、迟到闭包、保留属性及换文档。
- [hd4f1/browser.cjs](../tools/st-runtime/hd4f1/browser.cjs#L659) 在实际页面创建发布帧和两个消费帧，直接移除 DOM 后检查另一帧的等待、监听计数及对象可用性。第二组在实际事件源首位设置屏障，派发开始后切换会话再放行，检查旧回调、旧等待与新帧收到的值。
- 原报告的旧探针将“仍然能读取旧值”作为复现成功条件。候选对照保留输入和两页隔离控制，更新预期，并把取消结算与被新值唤醒拆开判断。原附件未改动。

### 既有 150/151 的失败

[原 native-events.test.mjs 第 117 行](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/e306138b659adfdd5598a195a870f2e01fe468b0/tools/st-runtime/native-events.test.mjs#L107-L121) 的 B06/B07/B08/B16 wiring audit 用一个正则要求依次出现 insertConversation(toSave)、updateConversation(toSave)、committed?.invoke。[ChatService.saveConversationLocked](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L3369-L3421) 实际对新会话使用 insertSession，已有会话使用带 allowShrink 和 expectedStamp 的 updateConversation。另有编辑事务，按基线存在与否走 updateNativeEdit 或 write，随后发布并交接回执。普通保存和编辑分别有自己的提交回调。

[修订后的断言](../tools/st-runtime/native-events.test.mjs#L107-L133) 保留原测试，分别核对写入分支、事务、发布、记录存储版本、回执与两处提交回调。用仓库外源码副本分别移除新建、带版本更新、编辑回执和普通提交回调，四项均使测试失败，原样对照通过。此项仍为静态接线检查，实际行为另由 JVM 持久化等夹具验证。没有修改 ChatService。

## 4. 复跑与验收边界

从仓库根运行。浏览器使用 Playwright，可通过 CHROMIUM 指定可执行文件。F05_LIB 和 F05_OUT 使用仓库以外的专用目录。

```bash
t=tools/st-runtime
node --test "$t"/{chat-lifecycle,message-data,native-events}.test.mjs "$t"/hd4f2/draft.cjs
node --test "$t"/*.test.mjs "$t"/hd4f2/draft.cjs "$t"/f06/*.test.mjs
node --test "$t"/hd4f1/browser.cjs
export F05_LIB="$(mktemp -d)" F05_OUT="$(mktemp -d)"
bash "$t"/f05/fetch.sh
bash "$t"/f05/compile.sh
export MVU_TEST_CP="$F05_OUT:$(echo "$F05_LIB"/*.jar | tr ' ' :)"
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{TavernEvents,GenerationHooks,RuntimeBinding,TavernMessageData,DynamicPrompts}Test \
  me.rerere.rikkahub.service.{ConversationSession,ConversationSessionDraft}Test
python3 "$t"/hd4f1/bridge.py
python3 "$t"/hd4f2/persistence.py
bash "$t"/hd4f2/messages.sh
python3 "$t"/hd4f2/slash.py
```

没有在本环境找到 Android SDK 或 android.jar，未执行仓库全量 Gradle、instrumentation、物理 Android WebView、真实 Room 或真实 Provider 联测。没有构建 APK 或运行外部 beta MVU 包、完整 ST 桌面应用、私人角色卡。上游对照使用实际 global.ts 中的普通名称函数和替身事件绑定。

本轮边界是宿主安装的帧接口。无法隔离任意第三方直接写 parent、持有对象后自行修改或绕开帧 API 的监听器。没有实现跨 WebView 对象复制、通用 RPC 或额外事件转发。历史 panel_rendered 原生身份检查中断问题继续独立保留。MyGO 新旧版的实卡原因及完整兼容性仍待实证。

**状态为等待独立源码审查，未合并。**
