# HD-3B.0 · F06 动态提示词注入调查

**普通生成消费缺口在华灯 3.4.0 仍成立。** JS 和斜杠两条入口的值都到了会话存储。实际关键词匹配上下文没有动态文本，最终 HTTP 和 SSE 请求都没有动态行。F05 等到世界书已组装后才收到请求，不能承担扫描。建议 3B.1 只打通一次生成内的两种用途及其生命周期，U-R02 单独审查。本文不批准或实施生产修改。

## 取证范围

- [华灯正式基线 H](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/41b3d137c94f299cc9adb3aeeecc606d7f81b586) 为 `41b3d137c94f299cc9adb3aeeecc606d7f81b586`，含固定上游 `0833c318216e4c52def96d7cdd1acb7376bd6684`。调查分支 review/hd-3b-0。沿用[主记录](MVU_COMPAT_REPAIR.md)、[F05](HD_3A.md)、[U5](HD_U5.md) 的验收边界。以下 H 行号重新取自正式提交。
- [SillyTavern S](https://github.com/SillyTavern/SillyTavern/tree/7e8663cd9c184a550b37238218bdd32c6efc68e9) 固定 `7e8663cd9c184a550b37238218bdd32c6efc68e9`。S 指 public/script.js，命令、WI、O 分别指 public/scripts 下的 slash-commands.js、world-info.js、openai.js。
- [JS-Slash-Runner J](https://github.com/N0VI028/JS-Slash-Runner/tree/49d19ce4d63118a8dc77de104063bc6ccd83ae05) 固定 `49d19ce4d63118a8dc77de104063bc6ccd83ae05`。公开声明见 @types/function/inject.d.ts 1–末，J 以下路径相对 src/function。两个参考仓库在工作目录外按指定 SHA 检出。没有跟随分支最新版本。

## 1. 契约对照

|行为|ST 实现|JSR 声明及实现|华灯 H 现状|差异或风险|
|---|---|---|---|---|
|登记与读取|S 627、8926–8935 setExtensionPrompt 按 key 赋值，3257–3277 按名读，3301–3329 按位置聚合。命令 3773–3845 用 script_inject_ 前缀和 chat_metadata.script_injects，返回 id|index.ts 77、342 与 inject.ts 21–34 使用 ST 表、原 id。类型必填，运行时 nullish 才生成 UUID|shim 82–138 拒空白 id，Kotlin 同会话按 id 最后写胜。/inject 缺 id 用毫秒时间，返回空串。/listinjects 看过滤后结果|ST 两入口同名可共存，H 共用裸 id 会互相覆盖。J 缺 id 的清理仍取原对象 id，不能保证删除自动 UUID|
|位置|S 484–500，命令 3780–3805。before=2、after=0、chat=1、none=-1。默认或无效位置为 after|inject.ts 5–32 声明 in_chat 或 none，仅 none 转 -1，其余转 1|JS 同样二分。StSlashExecutor.kt 640–650 默认 chat，其他小写串直接保存|不能把 before/after 当 depth。当前 chat 和 in_chat 连消费映射都没有|
|深度|命令默认 4，Number 非 NaN 保留。O 810–875 按整数 0–10000 遍历，超过现有长度的 splice 落至逆序数组末端|J 缺省 0，沿用 S，负数、分数、超上限通常不命中|JS 非负向下取整，非法归 0，桥转 Int。斜杠 toIntOrNull 失败回 4，负数可登记|不能按系统提示、工具结果或完整数据库楼层倒数|
|角色与顺序|S 494–498，O 829–874、1157–1168。system=0、user=1、assistant=2，同角色的扩展 key 按 JS 默认字典序换行合并|J 28–31 同映射，默认 system|JS 只认 user/assistant 否则 system。斜杠任意小写串，Store 为 ConcurrentHashMap|表遍历顺序不稳定，ST 最终反转还会倒转同深度角色组|
|扫描|WI 4719–4726 只看 scan 并按名求值，独立于 position。命令 scan 缺省假|声明 none 可仅激活世界书。should_scan 的注释含糊，inject.ts 29 实际默认 false|JS 读 should_scan，桥传 shouldScan，命令读 scan|none+false 两路均无，none+true 仅扫描。H 两路都未接|
|filter|命令 119–131、3805–3810 复制闭包、等待执行、按 pipe 真值，异常 false。S 按名等待，聚合有缺陷，详见下文|声明允许 boolean 或 Promise，原函数交给 ST，不保证仅执行一次|JS 登记即执行，Promise 暂按 true，之后回填，异常按 false。斜杠未实现 filter 闭包|不能信任登记瞬间的值，不能依赖 JS 异步回填顺序|
|一次性|命令 3827–3844 使用 ephemeral，监听 ENDED/STOPPED，删除元数据、清空扩展值|声明 once 仅下一次生成，默认 false。inject.ts 35–54 监听 js_generation_ended、generation_ended、generation_stopped，首个事件清理，另有 pagehide|JS options.once，斜杠 ephemeral 优先于 once。Store.consumeOnce 只按 id 删除，无调用|参考事件未绑定登记版本，旧事件可删新值。H 则一直保留|
|删除、清空|命令 2893–2960、3814–3825、3872–3891。空值删除，/flushinject [id] 或 /flushinjects，仅处理命令记录|inject.ts 36–60 返回幂等 uninject，uninjectPrompts(ids) 用 _.unset|JS 清本地 Map 和宿主，斜杠空内容删除，flush 支持 id= 或正文，未指定清全会话，包括 JS 项|固定 ST 内建命令和 H 内建分支均未找到 /uninject。不能把 J 函数当作命令，外部插件自定义命令不在此结论内|
|生命周期|S 1586–1590 clearChat 重置表。命令 227、3893–3933 在 CHAT_CHANGED 从聊天元数据重建并解析闭包|声明限定当前聊天，可在 CHAT_CHANGED 或 GENERATION_AFTER_COMMANDS 重新注入。pagehide 清理不等于每次切聊天都卸载页面|宿主按会话驻进程，切换不清，进程死亡丢失。JS Map 属于文档，宿主寿命更长|H 返回旧聊天可见旧项，重建后回调可能已丢失。切换时活动会话并不能证明调用者归属|

### 参考路径的关键区别

1. S Generate 4290–4321 普通生成先处理命令，dryRun、工具递归、regenerate、swipe、quiet 跳过该命令分支，但仍发 AFTER_COMMANDS。4399–4414 重生成可能先移去末条回复。4562–4572 非预览才跑拦截器。4623–4636 临时把 quiet_prompt 加入扫描，扫描后清空。WI WorldInfoBuffer.get 280–326、addInject 380–381 在深度有效时将注入缓冲与聊天、人物字段、递归文本分开拼接，深度为零的提前返回也会跳过缓冲。固定实现只收集一次 scan 文本，递归不应重复追加动态行。
2. S 4700–4717 在故事模板放 anchorBefore/After。4742–4746、5628–5674 的非 OpenAI doChatInject 逆序插入，continue 将 0 改作 1。OpenAI 走 S 4834、5300 → O setOpenAIMessages 570 起（新到旧）→ preparePromptsForChatCompletion 1449–1467 → injectToMain 1265–1307。before/after 对应 main 的 start/end，若 main 在绝对组则继承它的角色和深度。O 1320–1334 续写预填先取出最新项，不预填时另见 905–925 的 nudge。
3. O populationInjectionPrompts 810–875 按深度从 0 开始，在逆序池 i+已插入条数处 splice，扩展在 order 100 同角色预设之后。角色先 system/user/assistant，整体 reverse 后同组为 assistant/user/system。O 948–1075 上下文裁剪和工具成组、1608 系统合并均可能改变最终消息数。S 3281–3287 直接返回上限 10000，后面的动态上限计算不可达。
4. **filter 有可执行反例。** S 3257 按名读与 O 1456 相对位置确实 await。S 3301–3317 却把 async 谓词传给同步 Array.filter，Promise 对象恒真，后面的 Promise.all 等的是提示词对象。即使原函数同步返回 false，in_chat 也会保留它。J generate/generateRaw.ts 430–468 同样写法。S 3231–3250、5344 的 allAnchors 还可能再次求值并记录 none 的内容，不能据此推断已发送。
5. S 5320 dryRun 在发送前返回，可能已扫描和调用 filter。O 1561 还可能因预览无活动角色提前返回。S 4430、5336、3532–3537、5607–5619、5693–5704、7075–7086 通过按钮状态和停止动作发结束事件，停止时可能先 ENDED 后 STOPPED。并行 quiet 有跳过解锁分支。5435、5558 工具递归再次 Generate。J event.ts 180、203–204 和 generate/responseGenerator.ts 137、505、generate/index.ts 87、100、444 使用全局事件。**没有证据保证每次失败、取消、HTTP 重试或每个工具步骤与一次清理严格一一对应**，也没有按请求 id 过滤的 once 处理。
6. J generate/index.ts 285–365 先发 AFTER_COMMANDS 再分路径。generate/dataProcessor.ts 113–131、255–263、292–325 仅预设路径将参数 inject 注册为 TH-CustomInjects-* 一次项，随后调用 ST 扫描。generate/generate.ts 50–70 转交 prepareOpenAIMessages。generate/generateRaw.ts 226–228、281–428 对直接 customInjects 只取 role/content/depth，不能保证 none、filter 或 should_scan 语义。该路径另读全局扩展，相对项按深度放入，filteredGetExtensionPrompt 排除部分保留 key。直接 generateRaw 参数与事先注册的 JSR 项要分测。

## 2. H 生产调用链

路径根为 app/src/main，Kotlin 相对 java/me/rerere/rikkahub，JS 相对 assets/st-runtime。下文 T 指 data/ai/transformers/PromptInjectionTransformer.kt，R 指 data/st/runtime/TavernRuntimeManager.kt，C 指 service/ChatService.kt，L 指 data/ai/GenerationLoop.kt。

- **登记已实现。** runtime.js 27、2352–2355、2426 → shims/inject-shims.js 14–153 → R 3362–3424 → data/st/runtime/InjectedPromptStore.kt 41–94。shim 尝试当前或父窗口，未核对桥布尔返回，返回句柄本身不能证明入库。R 无 activeConversationId 返回 false。Store 注释说忽略 filter，代码实际有原始与过滤快照。归属是接收时的 activeConversationId，不携带调用时的绑定代次。
- **命令已实现一部分。** ui/pages/chat/ChatPage.kt 465–479、590–594 → data/st/script/StSlashExecutor.kt 199、274–290 展开参数 → 640–658 → ui/pages/chat/ChatSlashHost.kt 62、588–646，以 VM 当前会话为键。list 输出通过过滤的记录。两个入口写同一 Store，命令 flush 不会同步清掉 JS 闭包。
- **另外两张 JS 表不能替代宿主快照。** st-compat/script.js 32、141–176、557–558 写模块 extension_prompts，按名取原值，聚合和最大深度返回 null。runtime.js 1769–1770、1897–1920 写上下文表并转 shim，除 none 外折叠为 in_chat，未转第七个 filter。JSR 直接走 shim 没有反向同步这两张表。st-compat/world-info.js 266–292 → R 3880、4033–4065、4157、4190 为另一个只读扫描入口，使用传入或回退聊天文本，不读动态 Store。
- **缺少生成消费者。** 全部生产源码检索 Store 仅见定义、R 和 ChatSlashHost。R 608–639 可向主 WebView 发起 1200 ms 求值，但没有调用者，桥内阻塞会短路。shim 44–78 逐项 await 后按 id 回填，只有完成信号携带 seq（R 3684），超时移除等待者并不撤销迟到回填。R 1004–1007、2297–2310 的取消和重绑不清 Store。consumeOnce 无调用且不验版本。普通事件触发重算也未找到生产接线。

|阶段|实际执行|缺口|
|---|---|---|
|扫描之前|C 926–936、1595–1716 经 TavernEvents.operation 捕获接收者，start 后调 L 129、439–458、697。C 252–263、2102–2128 配置转换器。L 1032–1047 在裁剪与系统、插件组装后调用 transformers/Transformer.kt 73–109，发送副本先去自定义思考，再顺序折叠|T 68–117 以助手、会话、最后用户 UUID 和模式、书、卡指纹冻结，动态项及其版本未参与。没有获取生成专用快照|
|扫描及之后|T 119–167 → transformMessages 398–523 → collectInjections 547–854。绑定模式和外置书、内嵌卡、人物字段、非系统历史、递归文本参与。Assistant.kt 890–900 取尾部窗口。T 738–756 交 isTriggered。T 501–521 发布 outlet、排序、applyInjections，1227–1290 按深度锚定合并合成行|没有动态扫描缓冲、动态请求组。冻结命中会直接跳过收集。只改 collect 会漏重生成或复用过期条目。T 460 空集合提前返回也要覆盖|
|F05 之前|T 之后还有作者注、占位符、文档、模板及预请求 MCP 等。L 1080–1093 对插件来源和新增行保守遮蔽。data/st/runtime/GenerationHooks.kt 23–111 校验操作、等待及失效回退，generation-hooks.js 1–15、61–114 顺序等待 CHAT_COMPLETION_PROMPT_READY、GENERATE_AFTER_DATA、CHAT_COMPLETION_SETTINGS_READY|三个阶段已晚于扫描。不能把 Hook 可见文本当实际发包，不能放宽受保护行|
|发送之前|L 1093–1146 校验改写、转义、调试遮蔽、逐次重验，1186–1189 与 1257–1263 调 streamText 或 generateText。网络和空响应重试复用步骤，工具新步重跑转换|没有补充动态项或消费 once。仅补发前拼接会绕过扫描和 F05|

**生成入口差异**

- C 1152–1227 重生成走 REGENERATE。1320–1387 续写可回退普通生成，正常续写传 CONTINUE 与 hooks。1424–1473 代写走 IMPERSONATE。data/st/runtime/TavernEvents.kt 93–110、145–176 捕获操作，取消发 stopped，成功以已保存对象交付。C 1772–1803 的非取消失败与保存失败未必调用 complete，不能只挂成功事件清理。
- data/service/ProactiveMessageTriggerService.kt 301–341 检查前台生成，追加临时触发消息，取目标会话 operation → C 2053–2094 共用转换器，headless=true。无对应前台运行时时不可借当前其他聊天的 filter。data/ai/ChatRequestFactory.kt 81–83、197–238 也使用 T，调用 transforms 未传会话 id，不能将无身份入口回退到当前聊天。
- runtime.js 1794–1828 的上下文 generate 触发 /trigger，generateRaw 和 generateQuietPrompt 走 R 3270–3295 同步桥。ChatPage 472–479 → ChatSlashHost 212–259 → ChatVM.kt 493–522 → C 2387–2446、2516–2528。/gen 带历史，/genraw 不带，QUIET 默认无 hooks。另有 C 1521–1584 草稿入口。同步桥内反向等待同一 JS 会阻塞。st-compat/openai.js 261–282 直接发 JS 自组请求，是独立路径。没有发现普通 L 的 ST 同等 dryRun 入口，F05 发送 dryRun=false。

## 3. 可执行证据

[独立探针目录](../tools/st-runtime/f06)。在 H 上使用 Node 24、Java 21、Kotlin 2.4.21、Playwright 和 Chromium，参考源码只读，全部生成物在临时目录。ST_DIR 和 JSR_DIR 指向分别检出上述 SHA 的仓库根目录。已有 F05_LIB 可略过 fetch。Playwright 须可由 Node 解析，CHROMIUM 默认 /usr/bin/chromium。

```bash
scratch=$(mktemp -d)
export F05_LIB="$scratch/lib" F05_OUT="$scratch/probe.jar"
export MVU_TEST_CP="$F05_OUT:$F05_LIB/*"
bash tools/st-runtime/f05/fetch.sh
bash tools/st-runtime/f05/compile.sh
node tools/st-runtime/f06/reference.mjs "$ST_DIR" "$JSR_DIR"
python3 tools/st-runtime/f06/run.py
node tools/st-runtime/mvu-browser.cjs --f05
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore me.rerere.rikkahub.data.st.runtime.{RuntimeBindingTest,TavernMessageDataTest,TavernEventsTest,GenerationHooksTest}
node --test --test-isolation=none tools/st-runtime/*.test.mjs
```

**断言方向**　两个新增入口均以退出 0 表示复现当前差异。修复前基线应保留，后续另加正向验收。没有用模型复述标记。

1. reference.mjs 校验两个 HEAD，从 Git 对象抽出 ST 登记、读表、扫描交接循环、OpenAI populationInjectionPrompts、slash 回调及 JSR inject.ts。用 Node EventEmitter 触发停止，代替 DOM、宏替换、闭包环境和元数据落盘。扫描记录的是 addInject 实参，不是完整 ST 世界书或最终网络请求。
2. register.mjs 运行原 shim，记录真实 JSON 和回填顺序。run.py 按 H 行号抽出 R 三个桥函数、命令分支和 ChatSlashHost 方法，使用真实 StSlashParser、InjectedPromptStore。测试只走首段字面参数，省略宏、管道上游、Android WebView 调度和 VM。将同一组桥调用重放到本次生成的会话。后台、取消、重试与工具测试也保留这批登记。
3. 临时编译时提取 T 398 至末及 Assistant.kt 匹配函数，在实际 isTriggered 前只增加上下文采样。用仅具外置书的助手代替 Android 配置，卡为空，未测向量、内嵌卡、Koin 或 T 外层跨轮冻结。在 F05 ProviderProbe 发送转换器前加入上述扫描，对两种 wire 加入 U06、A06，监听器选择最后一个 user。未改仓库原探针。生产 GenerationLoop、GenerationHooks、实际 Chromium runtime/MVU、ChatCompletionsAPI 和 OkHttp 发送到 127.0.0.1。其余依赖边界同 HD-3A。两端由夹具连接，未在 Android 上贯通输入框至 WebView。
4. 先注册后移除 gone，重复调用句柄幂等。JS 同 id 的 send 被替换为 KEY06new，旧值不在快照。斜杠执行 `/inject id=slash position=chat role=system depth=0 scan=true ephemeral=true KEY06slash`。A 原始 10 项、过滤后 8 项，其中 7 项 once。B 同名 slash 和 send 可单删及清空，不改 A。实际存储没有人为排序。

|样本|位置及扫描|参考扫描交接 / 聊天插入次数|H 匹配上下文含关键词 / 指定书项命中 / HTTP、SSE 中动态正文次数|
|---|---|---|---|
|JS no|none，关|0 / 0|否 / 0 / 0，负对照符合|
|JS scan|none，开|1 / 0|否 / 0 / 0，漏扫描|
|JS send 覆盖后 new|in_chat，关，user d1|0 / 1|否 / 0 / 0，漏请求|
|JS both|in_chat，开，assistant d2|1 / 1|否 / 0 / 0，两路缺失|
|slash|chat，开，system d0|1 / 1|否 / 0 / 0，两路缺失|
|JS far|in_chat，关，system d99|0 / 1|否 / 0 / 0，漏请求|

ST 同构位置样本只使用短标签。组装结果从早到晚为 **system:far → past → U06 → assistant:both → A06 → user:new → last → system:slash**，每项一次。额外 d10001 未入组。同深度独立样本在 last 后依次为 assistant:same、user:async 换行 deny、system:slash，按键排序而非登记顺序。两侧比较的是聊天段，参考函数没有模拟 Provider 对 system 的改写。

H 两次发包各记录 **10 个关键词匹配上下文，动态词 0，对照命中 1**。原始 U06 触发 WI06control，F05 的插件保护使该控制内容在 JS 载荷中不可见，实际 JSON 仍出现一次。HTTP 和 SSE 各一步一次，消息角色均为 user、assistant、assistant、user、assistant、user。past、U06、A06、hooked 各一次，零基下标 2、3、4、5。全体行均无 KEY06 或 WI06hit。最后一条仍有图片，F05 异步改写生效。表中的“否”指匹配上下文缺词，不表示所有 scan=false 都应入扫描。**首个断点在登记之后、世界书匹配之前，请求装配也独立缺少读取。**

### 生命周期反例及回归

- H 同步 true 保留，false 和异步 false 在稳定后排除。先登记未决 Promise，再同 id 换成 true，放行旧 false，宿主新记录实际被隐藏。手动 evaluateAllInjectFilters 后恢复。此手动操作只为探测，未发现生成自动调用。跨会话迟到回填是源码风险，未模拟 Android A→B→A。
- S 按名扫描正确排除同步及异步 false，但聊天组装两个都保留。stop 后 J 的旧 once 删除了同名新常驻项，斜杠 ephemeral 将独立前缀值清空。flush 清除另一个普通斜杠值。未测试整个页面卸载或真实聊天文件重载。
- H 等待 Hook 时取消和主动 abort 均零调用。流、非流重试各 1 次 Hook、3 次 Provider 调用，工具及人工审批各 2 次 Hook、2 次调用。各次 Provider 均无动态标记，结束后 7 个 once 仍在。只有 wire 两例走本地网络，其余为 Recording Provider。没有把 F05 步骤数视作 F06 期望消费次数。
- 重新编译 H 的独立 Kotlin 60/60，原 F05 本地 15 组通过。**当前 Node 全量 117/118**。唯一失败为 native-events.test.mjs 108–117 的 B06/B07/B08/B16 源码检查，仍匹配 insertConversation(toSave) 及单参数 updateConversation(toSave)。C 3276–3330 已使用 insertSession、带 expectedStamp 的更新及原生编辑独立提交。对 Git 归档隔离复跑同一测试，H 失败、70ca8d01f 的父提交通过。U5 引用的 118/118 不能直接作为该 HEAD 的实测结果。现有证据支持源码断言过时，不证明事件行为退化或全部正确。未修改历史记录或断言，建议独立维护双路径提交后交付检查。

## 4. U-R02 外置世界书预算

**建议独立修订，F06 不顺带改变裁剪策略。** 当前不注入任何动态文本也可触发 U-R02。扫描会扩展候选集合，但识别哪些词供匹配与决定允许多少条目进入请求可以分别测试和实现。

- H data/st/import/StSettingsImport.kt 194–195、252–253、323–324 导入、应用及导出百分比和 cap。data/datastore/Settings.kt 109–117 默认为 100 和 0，SettingsFields.kt 285–286 存储，SettingsNormalization.kt 120–121 限制百分比。T 132–143、412–413、443–444、557–558 接收参数，671 起明确停用预算裁剪。100 本身不保证无限，实际原因是未执行裁剪。
- T 622–640 按书来源策略及 priority 降序排列，688–758 校验触发类型、延迟、冷却、黏性、向量和关键词，760–795 组筛后以黏性、优先级和概率决定接受。preventRecursion 不进入下轮文本，excludeRecursion 限制递归命中。798–839 处理层级、递归、最小激活重扫并报告 budget=0。激活和摆放顺序不同，501–511 按 priority 升序分位置，OUTLET 另供宏读取。516、854、960–971 的 CJK 字符加其余字符向上除四是日志估值，没有实施 Token 限额。
- PromptInjectionTransformerTest.kt 1519 起的原例期望 cap=6 时保留 High、丢弃 Low，既有三版结果见 [U3A.1](HD_U3A_1.md)。本轮独立外置书对照用 U06 同时触发优先级 100 的长 HIGH06 和优先级 1 的 LOW06，后者触发 CHAIN06。cap=6、递归开启，实际三者均出现。该对照在单独一次 transformMessages 调用中核对，不混进 wire 输入。
- S WI 88、4590–4625 先按聊天、人格、全局及角色策略和 order 排序，4736–4744 用 round(百分比×maxContext/100) 或 1，正 cap 再封顶。4993–5075 黏性优先、原排序次之，分组和概率检查后宏展开，计既有 allActivatedText 与累计 newContent 的异步 Token 数，达到或超过限额即跳过普通项，ignoreBudget 例外。5077–5143 溢出抑制常规递归和最小激活，延迟级别另有分支。successfulNewEntries 只显式排除概率失败，不能等同最终入选表。5169–5186 扫描事件还可回写，5203 起按位置组装。
- scan-only 原文只进匹配缓冲，不直接扣该 WI 内容预算或生成一条请求消息。被激活的内容及其递归后继可能占用 WI 和最终模型上下文。send-only 只增加请求成本。H 当前动态两路均断，接通后可能突然激活大书、增加费用或挤出历史。若同时恢复全局硬裁剪，又可能丢掉卡片格式约束。应先确定外置与内嵌分配、计量器、相等边界和 ignoreBudget，再单独变更，不以删测试或默认静默截断处理。

## 5. HD-3B.1 最小方案（待审查）

### 生成边界及数据流

1. **登记有归属。** 在 InjectedPromptStore 内把 key 扩成会话、来源、原 id，维护单调登记版本。一次短临界区内复制有序不可变候选并预留 once，绝不持锁等待 JS。斜杠使用等价 script_inject_ 排序键，JS 按原 key。空会话不参与。JS 入口增加文档及 RuntimeBinding 代次，校验发起帧归属，再以相同版本处理显式清理、pagehide 和旧句柄。不可只读接收时的 activeConversationId。
2. **每个逻辑生成一次。** C 在确定会话、类型和接收者后、首次世界书解析前建立操作级快照。沿已有操作传递，不依赖 F05 有监听器。若需要兼容 AFTER_COMMANDS，应先等待受绑定保护的登记窗口关闭再取样，不能假设 F04 的异步 start 已执行完 JS。第一阶段可限定生成前已完成登记。无动态项直接走原路径。
3. **过滤与失效。** 带回调项由所属 JS 文档在快照阶段求值，按 seq、会话、绑定代次、文档、id 和版本一次返回，超时或异常排除此项，取消传播。移除乐观 true 作为发送依据，丢弃迟到结果。避免使用仅按 id 更新全局表的异步回填。桥内同步生成不反向等待同一 WebView。切换或文档失效时不得把已捕获内容转发到其他会话，步骤启动及发包前重验。动态归属失效时建议终止受影响请求，单删动态行无法撤回由它激活的书项。
4. **两份视图。** 一次求值后，scan 取所有 shouldScan 且允许的内容，send 单独取允许且非 none 的项。用同一生成的宏上下文，明确只展开一次。T 在构造逐条 context 时增加独立扫描段，不写入聊天，不改变 scanDepth、delay、消息计数或向量查询。保留字符、递归和最小激活规则。动态行本身不重新喂给扫描。扫描结果按操作冻结，工具后续步沿用该结果及锚点。动态扫描时绕开旧的跨操作冻结读写，不污染无动态的下一次生成。黏性、冷却仍沿用原用户轮去重。不能只在缓存键加 id 或只在收集末尾追加。
5. **请求组装。** T 在静态书项解析之后合入发送项，覆盖静态集合为空的情况。基于裁剪后的原聊天 UUID 边界，一次定位各深度，排除系统、示例、临时插入及工具附属行。按参考角色顺序和键序合并，超出聊天长度放到最早合法聊天边界，禁止跨系统前缀。工具调用与结果作为不可分割单元，遇冲突移到完整单元外。before/after 使用主提示的语义锚点，不能简单等价为系统列表首尾。只在发送副本创建合成行，保留原 UUID、图片、工具参数和结果、变量及序列化元数据。不得为动态注入调用保存、广播消息事件或修改 F03、F04 和 U 系列提交逻辑。
6. **保留 F05。** 将两视图通过 L 现有步骤参数和 TransformerContext 传递。T 负责装配，仍由原 L 执行一次 F05、保护校验、转义及发包。不得为使动态内容可见而绕过 protectedIds。网络重试复用本步，工具新步从未注入历史重新装配同一快照。若工具审批跨调用暂停，按原操作关联挂起状态，恢复后校验归属并复用，拒绝跨会话继承。
7. **一次性清理。** 由生成操作的成功、停止及失败出口统一幂等释放，按版本比较删除并通知 JS 清回调。只对已启动的合格生成消费，含该次 filter=false 的 once，未启动预留应归还。不能以第一轮 scan、每次请求或仅保存成功回执为清理点。明确移除或替换影响下一份快照，旧操作收尾不得删除新值。审批暂停不算终态，要有明确取消和代次销毁出口。

### 需要审查决定

|争议|建议|替代及代价|
|---|---|---|
|参考 filter 缺陷|按声明等待真假一次，两路共用|逐阶段复刻会重复副作用，异步 false 可能泄漏本应排除的内容|
|once 消费点|普通、继续、重生成启动后到终态算一次，含取消和失败。dryRun 不占用|首次成功发包才消费会让已取消的临时指令泄漏到下一轮。严格跟随 ST 全局事件会误删新登记|
|入口范围|首轮限定有明确归属的前台生成。quiet、genraw、后台主动消息、无会话工厂不默认继承或消费，另定显式授权|全面跟随 ST 可能更兼容，但同步桥自等待、后台意外消费、重入及错误会话风险更高|
|会话和命令|分离 JS 与命令 id，命令默认改 after，保留 once 别名。JS 文档销毁失效，命令本轮保持会话内存|维持默认 chat 对旧脚本更友好。持久化 slash 元数据、完整闭包解释器及 /uninject 别名需单独批准。未支持的 filter 不应静默放行|
|深度和刷新|有效整数 0–10000，非法值明确拒绝或诊断。每次新操作重算动态扫描，静态轮次计数不重复推进|保留当前归零可能把非法项提升到尾部。严格按用户轮冻结会漏掉同一末条消息后的覆盖、删除和重生成|
|JS 时机|先接受显式完成登记的快照，若要求同轮 AFTER_COMMANDS 再做有界等待|仅监听已有 start 不保证 JS 完成，增发全套 ST 事件易重复执行脚本|

拟修改范围限于 data/st/runtime/InjectedPromptStore.kt、TavernRuntimeManager.kt、shims/inject-shims.js 与必要的 runtime.js 转发，StSlashExecutor.kt 和 ChatSlashHost.kt 的参数与命名空间，ChatService.kt、GenerationLoop.kt、Transformer.kt、PromptInjectionTransformer.kt 的操作传递及装配。优先复用 RuntimeBinding、TavernOperation；仅在审批跨调用需要时增加局部状态。对照测试覆盖 generation-hooks.js、GenerationHooks.kt，原则上不改其行为。不新增通用引擎、持久化表或独立生成循环。

## 6. 下一轮验收矩阵

|组|必须验证的观察点|
|---|---|
|登记及隔离|JS/命令同名、空值、覆盖、单删、全清、旧句柄、辅助帧、A→B→A、重建、错代通知、无宿主|
|扫描|四种 scan/position 组合，真实匹配文本、激活集合、只读入口边界、深度 0、递归、延迟、最小激活、无书空集合、同末条重生成与下轮无残留|
|装配|d0/1/2/超长/负数/分数、三角色同深度、同角色排序、before/after、前缀、裁剪、图片和工具组。逐条比较原始输入、F05 可见投影、Provider 和 HTTP/SSE 的角色、次数和顺序|
|生命周期|同步及异步真假、抛错、超时、跨代迟到、生成前后覆盖、并发竞争 once、失败、取消、空回复重试、工具多步和审批恢复。检查每次求值数、清理版本及最后存储|
|安全回归|F05 无监听、改写、中止、超时、插件遮蔽，F03 变量、F04 事件、原始历史及提交来源不变。分别验证普通、续写、重生成、quiet、预览、后台策略，U-R02 用独立期望|
|必要 Android 验证|只在实现后用主 WebView 与面板桥、本地假端点、合成关键词卡，切换会话、卸载文档、超时取消、跨桥 /gen 及审批恢复。采集绑定代次、调用次数、请求顺序和保存前后身份，不输出私有载荷|

本轮未运行 Android 工程、模拟器、Actions、真实设备或付费模型。未改正式分支、业务源码、既有测试或预算行为。待独立审查后决定 3B.1。
