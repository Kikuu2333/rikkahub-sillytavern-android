# HD-4F.2.2C · F20 动态提示词开发报告

## 基线与边界

开发前 `git ls-remote` 与克隆后的本地核对均得到正式分支 `fix/mvu-compat` 为 `1b214b1e2c05ecb26d0f7808e1125d62dc495af2`，R2 分支 `review/hd-4f-2-2b-r2` 为 `a02b7384834a34431d5bd11bd03a064a906149da`。merge-base 为前者，is-ancestor 返回 0，中间有 85 个提交。初始工作区干净，远端无同名 C 分支。核对根目录 AGENTS.md、CONTRIBUTING.md 后从 R2 执行 `git switch -c review/hd-4f-2-2c`。仅提交审查分支，无 PR、合并、构建 APK、签名或 Release 操作。所有输入为合成数据。

## 问题定位

以下 Kotlin 简写分别相对 `app/src/main/java/me/rerere/rikkahub/`（K）、`K/data/`（D）。JS 相对 `app/src/main/assets/st-runtime/`（A）。引用新代码按业务提交，旧代码按 R2。

- R2 的 A/index.html:11–12 加载 EJS，A/runtime.js:3142–3201 创建 WebView API 并定义批处理。D/st/runtime/TavernRuntimeManager.kt:2230 的 renderEjsBatch 只有声明，`git grep 'renderEjsBatch('` 无 Kotlin 调用方。A/shims/ejs-render.js:40–88 的 getVar 默认走 chat，variables 又取 getAllVariables。A/runtime.js:6455–6456、6491–6524、6571–6575 是第三方开关和测试台，不能代替 Provider 路径。该 API 还可修改变量并执行斜杠命令（89–128）。直接把这个实时上下文传到生成路径会引入会话、权限及重复写入问题。
- R2 的 D/ai/GenerationLoop.kt:1069–1195 在转换后执行扩展钩子、转义和重试准备，两条 Provider 路径都没有内建 EJS 步骤。扩展可自行改写请求，所以不能笼统地说所有启用第三方扩展的请求都缺失渲染。未发现内建 EJS 结果被后续转换器覆盖的证据。默认作用域偏差是独立问题，无法解释从未执行的宿主路径。
- 合成负对照及请求结果见后文。本轮没有读取私人卡、真实日志或接入远程模型，不以某个样本推导通用契约。

## 上游核实

| 参考 | 源码与结论 |
| --- | --- |
| [SillyTavern 1.19.0](https://github.com/SillyTavern/SillyTavern/tree/7e8663cd9c184a550b37238218bdd32c6efc68e9)，对应 A/UPSTREAM.json | public/scripts/world-info.js:4604、5058 发出条目加载事件并在扫描中执行 substituteParams。public/scripts/openai.js:3146 发送前发 CHAT_COMPLETION_SETTINGS_READY。public/script.js:5318 为 GENERATE_AFTER_DATA。复核 [release 1.20.1](https://github.com/SillyTavern/SillyTavern/tree/591f1ebe607ef8939317be695b4c6235b98ae4fc) 对应位置 4869、5301、3196、5522。ST 核心通过事件交给扩展处理 EJS。 |
| [zonde306/ST-Prompt-Template 1.17.10.1](https://github.com/zonde306/ST-Prompt-Template/tree/49bc7edb87fa41f2283d5eec31c91a73ce9338dd) | src/modules/handler.ts:27–76、76–129、174–246、261–293、974–985。enabled、generate_enabled 控制发送渲染。OpenAI 跳过 generate-after，settings-ready 才逐条处理，含多段文本。普通世界书随组装好的消息渲染，特殊预处理在加载期（src/function/worldinfo.ts:833–838）。src/function/ejs.ts:211–214、238–251、303–314 提供上下文与读写函数，652–655 的 escape 原样返回。src/utils/evaluate.ts:19–53 报错后返回 null，调用方保留该段。src/modules/exports.ts:11–48 导出 EjsTemplate。 |
| [N0VI028/JS-Slash-Runner 4.13.2](https://github.com/N0VI028/JS-Slash-Runner/tree/6ddfef8581bd0bbb578efe5c9082553ba27a416b) | src/function/variables.ts:39–80、89–110，getVariables 默认 chat，latest 选非系统末层，getAllVariables 按 iframe 加入 character、script 或截至当前层的选中分支。这是 F19 的依据，EJS 不调用它。 |

模板扩展的 src/function/variables.ts:36–63、111–165、418–502、699–703、775–843 及 src/modules/handler.ts:863–875、967–971 给出以下契约。

1. 创建消息时对未初始化的 Swipe 复制前一份可用消息变量，再以本层覆盖。生成时选择末层，swipe/continue/append 等原地操作选择前一层。负索引由 precacheVariables 归一化，消息创建事件承担常规继承。缓存浅覆盖次序是全局、初始、聊天、所选消息，最后深复制。不能把全部历史逐层累加，也不能把角色脚本作用域混进来。
2. getvar 默认 cache，支持字符串或选项对象。message 不带 withMsg 时仍查缓存，带过滤器时选楼层和 Swipe。lodash 路径缺失取 defaults，null 保持 null。上游允许显式读取其他 Swipe，本轮遵守宿主身份约束，只向引擎提供已选分支。角色过滤按实际角色匹配，不复制上游多个布尔比较用 OR 造成的宽匹配。
3. 上游支持副作用。variables.ts:184–199、295–388 的 setvar 默认目标 message，另有 cache/global/local/initial 以及 flags、合并和返回策略，dry-run 有独立检查。handler.ts:397 在发送处理后调用 checkAndSave。src/features/initial-variables.ts:9–47 从特殊条目初始化 JSON/YAML。这些操作依赖扩展的消息生命周期、保存和初始化机制。

## 实际路径与实现

1. K/service/ChatService.kt:723–766 的 sendMessage、sendQueuedMessage 发送入队，907–923 处理 trigger，1107–1172 的 regenerateAtMessage 重新生成时裁到目标之前，1273–1376 的 continueGeneration 继续生成时以原回复作预填。handleMessageComplete:1590–1736 在 MVU 等待、会话和助手确定后取生成历史。普通发送与重新生成使用同一截取范围内的原始节点，继续生成单独保留截至预填的节点，避免从重建的临时文本 UUID 查变量。审批沿用 pendingInjections。独立 quiet、impersonate 和后台请求不新开模板窗口。
2. D/ai/GenerationLoop.kt 中 generateText 和 generateInternal（202–337、377–414、758–1067）组装主提示、会话覆盖、角色字段、示例、Persona 和裁剪后的历史。K/service/ChatService.kt:258–267 的基础列表、2142–2167 的 buildGenerationInputTransformers 和 2440–2594 的 generateForAssistant 列出两条输入管线。酒馆模式仍保留世界书、普通宏、文档和 Pebble。D/st/preset/StPresetBundleCompat.kt:34–89 将预设提示映射为模式注入。D/ai/transformers/PromptInjectionTransformer.kt:93–189、307–355、415–553（transformMessages）、575–889（collectInjections）、1059–1298（applyInjections）处理绑定、常驻、关键词、触发类型、分组、概率、递归、冻结、正则及合并位置。递归仍使用已激活条目的内容，扫描、预览不执行本轮 JS。作者注释随后插入。
3. D/ai/transformers/PlaceholderTransformer.kt:489–544 完成普通宏后、动态扩展行插入前登记来源。只选原来已有 EJS 标签、标签代码未被宏改写的非历史单文本行。聊天、工具、后添的文档、扩展插入、受保护插件行和被改写的行不进入宿主执行。依靠请求 UUID 和文本双重比对，扩展输出不会作为新程序执行。D/ai/transformers/TemplateTransformer.kt:20–44 是 Pebble，跳过 synthetic 行。
4. A/generation-hooks.js:63–123 顺序派发 prompt、after、settings，回传上游 EjsTemplate 所有权。A/st-compat/script.js:40 为 openai。D/st/runtime/GenerationHookProjection.kt:37–78 和 GenerationHooks.kt:69–121 校验后把标记带回本次请求。钩子返回所有权标记时让扩展的开关生效。宿主不向扩展传入变量快照。没有变更 WebView 写桥、文档令牌或 MVU bundle。
5. D/st/runtime/DynamicPrompts.kt:14–58、72–105、154–185 复用一次生成、工具审批暂停、恢复、取消和关闭的归属校验。D/st/runtime/TavernVariableStore.kt:159–165、214–232 在同一锁内只读当前 chat 和 global，对已移除会话拒绝取值。宏按既有 F09/F10 缓存完成后，宿主首次实际渲染以当时的全局和聊天变量配本轮原始选中楼层快照。使用独立的本轮结果缓存，重新生成或下轮不会复用这个结果。没有新增变量保存动作，不推进 mutationVersion。
6. D/ai/GenerationLoop.kt:1069–1094、1126–1203 在本步扩展返回后，XML 转义、调试快照及请求重试之前处理合格的文本。重试使用同一 prepared，工具后续步骤按相同有序模板复用输出。1242、1321 分别进入 streaming、非 streaming。ai/src/main/java/me/rerere/ai/provider/providers/openai/ChatCompletionsAPI.kt:114–150、272–300、398 起的 generateText、streamText 和 buildChatCompletionRequestInternal 实际编码 HTTP 请求。原始归档、输出清理和已完成步骤的持久化路径不变。

## 使用和兼容边界

- 华灯兼容设置中开启酒馆模式和「EJS 动态提示词」。新选项默认关闭，见 D/datastore/Settings.kt:244 和 K/ui/pages/setting/SettingHuaDengCompatPage.kt:217–233。这是新的全局选择，启用后只使用可信的卡和预设，模板能够把读到的变量放进模型请求。WebView 实时测试台与实际发送的执行环境各自独立。
- D/st/runtime/PromptEjs.kt 的 capture:39 登记来源，render:54 选取本批并冻结输出，evaluate:86 限时执行并处理异常。A/prompt-ejs.js 的 renderPrompts:3、getvar:27、setvar:42 使用现有 EJS、Lodash 和独立 QuickJS。D/st/preset/SpresetJsRuntime.kt:115–128 设置 64 MiB 内存、256 KiB 栈、原生执行限时和外层协程时限。本轮传入 2000 ms，外层再留 1500 ms。不给引擎 WebView、文档、网络或宿主函数。仍有 JS 引擎和资源消耗风险，不能把删掉写接口当作安全沙箱。
- 支持常规条件、表达式、print、variables、getvar、getLocalVar、getGlobalVar、getMessageVar 和简单的显式 cache 写入。仅批次内可见。上游有持久写入契约，但 F07 聊天存储和 F14.3 消息提交是不同的持久化单元，新建无凭据跨域写桥或在请求重建时回放写入均不安全。宿主不实现默认 message 写入、持久 setvar、incvar、命令、文件 include、扩展装饰器、预扫描 JS 或完整世界书加载 API。initial 为空。特殊初始化条目及完整副作用交给扩展。宿主冻结读取，不用 noCache 访问实时界面。扩展自己的副作用、超时和工具多步行为不受宿主缓存控制。
- 上游失败时弹窗并保留该段。这里为用户明确启用的宿主渲染选择停止本次请求，日志只记录异常类型，避免发送半成品及输出私人模板。插件遮蔽、来源变化和扩展拥有的内容不强制执行。若工具步骤改变整批模板则停止，避免错误套用或重复执行。真实大历史、多层嵌套、跨消息脚本及第三方扩展版本差异需单独验收。

## 验证方法与证据

JDK 21，独立 Kotlin 2.4.21，QuickJS-KT JVM 1.0.15，Node 24.22.3，Chromium，Playwright。F05 独立测试采用仓库的 Android、配置、工具、仓储等替身。F20 通过 F06/F08 脚本提取实际 transformMessages、collectInjections、applyInjections、PlaceholderTransformer 等生产逻辑，以内存配置代替 Koin、向量服务和 Android UI。F05 的 Context.assets 从仓库读取实际 JS。以计数器和取消同步点观测批次，不模拟 EJS 输出。用实际 GenerationLoop、QuickJS JNI、ChatCompletionsAPI、OkHttp 向 127.0.0.1 随机端口发送。服务端解析 HTTP body，按 stream 返回 JSON 或 SSE，非网络的工具与重试用 Recording Provider 检查传参和次数。

在独立目录导出 R2 的生产源码和测试脚本，使用 R2 的 F05 编译产物和同类 F08 探针。常驻世界书加入 `World:{{char}}-<% if (getvar('flag')) { %>YES<% } else { %>NO<% } %>`，聊天变量 flag 为 true。R2 服务端收到的首项 content 为 `Main\nWorld:Alice-<% if (getvar('flag')) { %>YES<% } else { %>NO<% } %>`，验证普通宏已执行、模板原样进入请求。该临时负对照在 HTTP 断言通过后误继续执行依赖 panel.html 的 F08 面板用例，因临时探针不生成该文件报 ENOENT，不能计为 R2 整组通过。

可从仓库根目录复跑下列独立测试。F10 楼层场景先按 docs/HD_4D.md:105–112 准备固定版酒馆助手 49d19ce4d63118a8dc77de104063bc6ccd83ae05 和 JS 依赖。F05_LIB 和 F05_OUT 指定两个仓库外独立目录。

```bash
d=tools/st-runtime
bash "$d/f05/fetch.sh"
bash "$d/f05/compile.sh"
export MVU_TEST_CP="$F05_OUT:$(echo "$F05_LIB"/*.jar | tr ' ' :)"
python3 "$d/f06/macros.py" --f08 --f20
node --test "$d"/*.test.mjs "$d/hd4f2/draft.cjs"
```

### 请求级判据

`tools/st-runtime/f20/requests.kt.in` 1–54 行建立常驻、未匹配、模式及楼层夹具，55 行起验证 C01–C09。最后一次 `--f08 --f20` 退出 0，9 类通过、0 失败，C01 与 C09 共用一次端到端断言。共捕获候选 13 个 HTTP 请求，其中 12 个非流式、1 个流式。单独保存合成请求 JSON 供审查，不在仓库中存储请求日志。

| 场景 | 实际观测 |
| --- | --- |
| C01、C09 世界书到 HTTP | 同一轮常驻条件与模式模板进入模型首项，内容为 `Main\nMode:L\nWorld:Alice-YES`，无模板标签。未命中的条目包含主动抛错代码，未被执行。 |
| C02 作用域 | 请求中依次为 `right/G/L/right/0/true/8/right`，含同名键、显式 global/local、隐式消息缓存、数组值 0、保留 null、缺失默认值及 variables。 |
| C03 消息 | 选中第 2 个 Swipe 时得到 `1/3/3/9`，指定另一 Swipe 只得到默认值 9。切至第 1 个后得到 `1/2/2/2`。继续生成读到 `prev=1`。原用户消息未写入，原索引不变。 |
| C04 动态更新 | true 的首轮为 YES，修改为 false 后流式收到 NO，改回 true 后重新生成为 YES。 |
| C05 工具与异常 | Recording 的两次工具步骤请求都含 `1-YES`，仅运行一次批次，版本只因夹具主动修改聊天变量增加 1，memo 未持久化。独立重试为 3 次调用、1 次批次。进入批次后取消，0 次请求。 |
| C06 隔离 | 另一会话读到 `scope=other`。旧对象拒绝变更归属，关闭后拒绝校验。另在钩子等待时关闭旧文档，迟到回执无效、无请求，再次请求另一会话值不变。搭配原撤权测试，没有增加任何文档写权限。 |
| C07 普通内容 | 普通世界书和宏、用户原文及经 lastUserMessage 插入的 `<%=99%>` 不启动引擎。关闭宿主时保留 EJS 源文。开关条件在 ChatService 核查，探针直接传空快照参数模拟关闭，未操作 Android UI。 |
| C08 所有权与失败 | 扩展声明拥有处理权且原样返回时，宿主执行 0 次。语法错误、主动抛错、默认持久写入、死循环各运行 1 批并拒绝发送，版本不变。未加载 EJS 的失败由 Node 独立验证。 |

### 回归结果

同一用例可能出现在不同命令中，以下逐组计数，未累加。没有独立用例计数器的脚本按一次进程退出状态计数。

| 命令或范围 | 通过 / 执行 | 失败及说明 |
| --- | --- | --- |
| R2 `node --test tools/st-runtime/*.test.mjs` | 162/163 | 1，native-events.test.mjs:117 |
| C 分支 Node 全集加 hd4f2/draft.cjs | 168/169 | 1，仍为同一行。它匹配旧 insertConversation(toSave)、updateConversation(toSave)、committed 调用序列。对比 R2 未改保存函数和断言。新增 F20 为 5/5。 |
| message-data.test.mjs 单跑 | 105/105 | 0，含 F14.3 38/38、F19 1/1、R03 2/2 |
| mvu-browser.cjs 默认、--f19、--f07-panel、--f07-page | 4/4 | 0，Chromium，面板登记为模拟 |
| f06/positive.py | 1/1 | 0，15 个 passed 标记，含双流式设置、工具、审批、失败及取消 |
| f06/macros.py --f07 --f09 | 1/1 | 0，含只读扫描、宏、世界书、作者注释和会话切换。late.test.mjs 6/6，宏与作者注释 JUnit 59/59，斜杠及作用域 JUnit 25/25，V01–05 和 M01–08 通过 |
| f06/macros.py --f08 --f10 --floors | 1/1 | 0，含 V06、V07、D01–D10，工具完成仅写一次，重启和恢复通过 |
| hd4f2/persistence.py | 51/51 | 0，B-R2 分支、未完成工具清理、事务及撤权 |
| hd4f2/slash.py | B 42/42、JS 1/1、B-R1 78/78 | 0，覆盖命令受理、回执、过期文档及严格入口 |
| ChatCompletions 六个测试类，独立 JUnit | 25/25 | 0 |
| hd4f2/messages.sh | 1/1 | 0，草稿 CAS、M02–10、V04、P02。R20 5/5，四种模式各跑两种流式设置 8/8 |
| Conversation 的 Checkpoint、Messages、RegenerateVersion、ToolCalls、UpsertMessage 五个类，独立 JUnit | 25/25 | 0 |
| f06/macros.py --f08 | 1/1 | 0，四类正则来源 × 两个布尔开关共 16/16，JUnit 27/27。日志包含预期取消和坏正则注入 |
| 运行时及会话，独立 JUnit | 87/87 | 0，RuntimeBinding、TavernMessageData、TavernEvents、GenerationHooks、DynamicPrompts、ConversationSession、ConversationSessionDraft |
| Android Debug 类优先，独立 JUnit | 58/58 | 最终 0。ChatServiceTest 和 Conversation 的 Fork、Messages、Checkpoint、UpsertMessage、ToolCalls、RegenerateVersion、Config、ModelSnapshot |
| hd4f1/browser.cjs 全组 | 首轮 32/32、编译并发 31/32、最终 32/32 | 并发时 R02-03b 失败 1 次。该项额外单跑，编译中 0/2，编译结束后 1/1 |

### 编译与复测记录

- 重新从空目录编译 F05 独立类路径成功。最初 Gradle 包装器直连镜像失败，另行准备 JDK、SDK、Gradle 和代理后完成生产编译。使用 JDK 21、Gradle 9.6.0、SDK 37.0，`bash gradlew -I /workspace/skip.gradle --max-workers=2 -Dorg.gradle.jvmargs="-Xmx2350m -XX:MaxMetaspaceSize=768m" -Pkotlin.compiler.execution.strategy=in-process -Pandroid.builder.sdkDownload=false -x :web:buildWebUi :app:compileDebugKotlin` 成功，116 个任务中执行 112、最新 4。检查到了 ChatService 和 PromptEjs 实际 Debug 类文件。外部 init 脚本只在 app、workspace 两个模块的 finalizeDsl 将 externalNativeBuild.cmake.path 置空，沿用 R2 检查方式。未执行 APK 组装、完整 Gradle 单测、网页打包、CI 生成的 JS 引擎、NDK、R8 或签名检查。编译日志有既有废弃 API 和 Gradle 兼容性警告。
- 开发时遇到过独立编译目标不一致、QuickJS 异步结果跨 JNI 变成 Promise 字符串。统一探针 JVM 目标为 11，并在 JS 模块内 await 后再返回字符串，重新执行真实请求断言。F10 初跑缺 TypeScript 依赖，补齐后重跑。首次 messages 和 F08 的独立类路径仍是开发中间版本，因渲染函数签名不同在编译期停止。单独跑模型测试初次未带 ConversationMessages.kt，补上后重跑。均未改动原断言。
- Debug 类测试使用真实 app 类、各模块 classes.jar、Gradle 缓存的 Android 依赖以及 SDK。第一次单独编译测试漏用了 Compose 编译插件，41/58 通过，其余 17 项在构造 ProviderSetting.OpenAI 时 NoSuchMethodError。独立测试编译加入项目同版 kotlin-compose-compiler-plugin-embeddable 2.4.21 后 58/58。
- 浏览器偶发失败在 tools/st-runtime/hd4f1/browser.cjs:574–597，预期 script，实际 bundle。并发全组轨迹显示 A 已登记，3986 ms 出现 mvu_module_pending，8443 ms 在收到 A 的 offer 之前回退。无并发编译的单跑中，3244 ms 出现 pending，3850 ms 收到 A 的 offer，最终全组同样成功。A/runtime.js:4684–4706 的注册等待逻辑、MVU bundle 和该测试均与 R2 相同。现象与时序有关，无法仅凭这些运行断定唯一原因，仍保留负载下的回退风险。未放宽时限或断言。
- 两个业务 JS、两个测试 JS 的语法检查，F05 两个 shell 脚本和两个 Python 提取脚本的语法检查，以及 git diff --check 均通过。

## 变更清单

[审查分支 review/hd-4f-2-2c](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/review/hd-4f-2-2c) 仅从 B-R2 派生。

- [业务 ee9095f01d07d763d90e012f923860133ddef448](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/ee9095f01d07d763d90e012f923860133ddef448) 共 12 个文件。
  - A 下 generation-hooks.js、prompt-ejs.js。
  - D 下 ai/GenerationLoop.kt、ai/transformers/PlaceholderTransformer.kt、datastore/Settings.kt。
  - D/st/runtime 下 DynamicPrompts.kt、GenerationHookProjection.kt、GenerationHooks.kt、PromptEjs.kt、TavernVariableStore.kt。
  - K 下 service/ChatService.kt、ui/pages/setting/SettingHuaDengCompatPage.kt。
- [回归 a9c91d7b8c8d86f609adf4ce81e7114cd10107f4](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/a9c91d7b8c8d86f609adf4ce81e7114cd10107f4) 在 tools/st-runtime 下共 8 个文件。
  - f05/compile.sh、f05/fetch.sh、f05/stubs/Android.kt、f06/macros.py、f08/fixtures.py、f20/requests.kt.in、generation-hooks.test.mjs、prompt-ejs.test.mjs。
- 独立文档提交只包含 docs/HD_4F_2_2C.md。最终提交与远端核对记录随交付报告提供。

## 风险与下一次真机验收

1. 还没有 S003 或任何真机证据。用可信合成卡和本地私有样本分别检查开关、启用前后最终 JSON、普通宏与 EJS 混合、流式和非流式、连续 Swipe、重新生成、继续、工具审批恢复、会话切换和撤权。实际 Android 的设置持久化、QuickJS ABI、低内存下的中断延时、WebView 中真实第三方扩展及其他 Provider 编码仍需实测。测试证据限于本文所列路径。
2. 该宿主选项不能覆盖依赖预扫描、跨消息上下文或持久化副作用的整套扩展。宿主没有上游每个 Swipe 的 variables_initialized 标记，按选中层做一次只读继承投影，历史显式删除和已初始化的空对象有差异风险。模板内经普通宏更改的代码、复合消息、无来源证明以及后续被重写的行会跳过，可能保留源码。只有完成有效派发才能识别 EjsTemplate 标记，未加载或未注册监听器时由宿主开关决定。纯文本相同且没有所有权标记的自定义脚本无法被普遍识别。
3. 后续集中打包沿用 `me.rerere.rikkahub.huadeng.debug` 和已安装 3.4.0（259）的证书，versionCode 必须大于 259。优先沿用 258 优化 Release 及 Actions 方案，校验可下载的 GitHub Artifact、证书和 SHA-256，覆盖安装，保留数据和 API。建议集中使用 scrcpy、ADB 持续采集、按需 DevTools 及只读数据库，统一交付脱敏诊断包。
4. 本轮没有改动 F14.1b、F14.2、FileProvider、Swipe 显示差异或其他阶段问题。B-R2 非默认绑定、P02 真机专项及事务竞争等遗留验收保持原状态。后续由独立审查决定是否接受本候选。
