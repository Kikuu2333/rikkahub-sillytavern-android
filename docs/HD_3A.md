# HD-3A · F05 原生生成前 Hook

**2026-12-19 · HD-G4C**　两轮独立代码审查、HD-G4A 产物审查与 HD-G4B 核心真机验收通过。正式接受 `9310d86d8882564f7f1a7219f7fe62b421dd5793` 的 F05，HD-G4 结束。P02 跨已有 UUID 限制保留，G4-T02 渲染及性能仅部分通过。详见[开发记录](MVU_COMPAT_REPAIR.md)第 5 节 HD-G4C。下文为验收前的候选及自动化记录。

## 候选阶段

2026-12-18。华灯 3.3.2（254）。本地 OpenAI 兼容端点已经分别收到流式和非流式改写。Android 宿主尚未编译或真机验收。首轮审查修订见下文。

## HD-3A.1 第一轮独立审查修订

在 `73d34b5a547a2cae215a08e83463983b8e6b9cc3` 上追加。先提交复现用例 `c428b72a2cd86161da7750ac9e6e167cf2ea9057`，再修订业务 `e36987c711cdd15c5af1b7b50bc3c39aa26480b1`。以下结果更新首轮记录。等待第二轮独立审查。

| 问题 | 仅加探针时 | 修订后 |
| --- | --- | --- |
| P01 并发快照 | 两个原生请求在同一 Promise 处暂停，解除后 prompt once 执行 2 次。JS 与原生 settings 竞争时 once、eventOnce 分别执行 2、1 次 | 分别为 1 次及 1、1 次。获胜请求等待异步改写并收到结果 |
| P02 插件宏 | 静态插件通过。确定性输入转换将合成的 `PRIVATE_SENTINEL {{char}}` 改成 `PRIVATE_SENTINEL Alice` 后，发往 JS 的包暴露标记，断言中断 | 两种内容均未出现在 JS 包和调试 HTML。非流式 HTTP 收到 `&lt;private-plugin&gt;`，流式收到 `PRIVATE_SENTINEL Alice`，两者均含普通消息改写，无遮蔽占位符或临时行标识 |

**P01**　只改生成阶段的 once 包装器。在真正调用时同步检查并置位闭包中的消费状态，随后注销并返回监听器返回值。即使另一份快照仍持有同一函数也不能再调用。酒馆助手沿用 removeRegistration 的保护，普通事件总线不变。

**P02**　GenerationLoop 组装缓存或备用主系统消息时在宿主侧记录其 UUID。存在插件来源时才收集输入 UUID 集合。转换后按来源整行保护，覆盖姓名和文本，保留原文与 XML 片段匹配作为补充。新 UUID 可能来自拆分，也保守遮蔽。来源消失或重复时遮蔽该步全部行。投影锁定受保护行，PromptDebugCache 写入前使用独立的遮蔽副本，保留原有片段过滤。Provider 和历史不接收保护标记，不重跑 Transformer。

**边界和成本**　生产 PlaceholderTransformer 的 copy 保留消息身份。若未来转换器保留唯一来源行又把变形片段移入另一条已有 UUID 的消息，仅凭身份无法识别，须在接入前显式传播来源或扩大遮蔽。与插件共用一行的普通内容以及转换器新增行也会失去可编辑性。无插件跳过新增的集合构建与调试副本，无监听器仍跳过投影及桥派发。有插件时为保护调试缓存，每步增加随消息数线性增长的扫描和集合空间。未做耗时基准，未使用真实付费插件。

**复验**　边界测试 `e789a9b74016d1a4116a14a4adeee831f42b1243`，交付 HEAD 为紧接其后的文档提交。沿用下文命令和已有依赖，运行 compile.sh、JUnit 60/60、Node 118/118、mvu-browser.cjs 的 F05、默认、lab、lab + reason 四组，均通过。plain 验证无插件的系统行可改、无监听时零派发。lost 更换来源 UUID，JS 全行遮蔽，监听器因读不到预期用户文本报错，原请求安全回退，缓存同样遮蔽。扩充夹具时遇到 HTTP 200 后 SSE 取消日志混入 JSON 管道和流式替身预设三次重试与单次断言冲突。已将该特定日志转至 stderr，并让 lost 独立使用非流式，保留两种重试及 wire 断言。差异检查以 `73d34b5a5` 为起点。未重跑固定历史 G3C 对照、Gradle、APK 或真机验证。

## 首轮 HD-3A 比较范围

| 对象 | SHA |
| --- | --- |
| 固定上游祖先 | `dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158` |
| `fix/mvu-compat`，开发起点 | `6697d9d41170969ee858492ea4856b7b2e00f128` |
| 旧版探针，业务源码仍为起点 | `950ea346605ecd64bfd4889ec11e5d3381f954a1` |
| 业务 | `7e6dccdee8a889c5e72a1bc8500bf3fbec405068` |
| 新测试，已验证的代码与测试 HEAD | `fdae29f92eff0d50b15c9cc061c11f3eb09e8a26` |

首轮候选 [review/hd-3a](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/review/hd-3a) 的原交付 HEAD 为 `73d34b5a5`，是上述测试提交的直接子提交，仅增加本记录和更新总记录。用 `git log -1 --format=%H -- docs/HD_3A.md` 读取本文档所在提交，避免自引用。起点工作树干净，origin 为 Kikuu2333/rikkahub-sillytavern-android，创建前远端无同名候选。只读核对了 `test/mvu-release` 的 `docs/HD_P1.md`（7e493c62cd76483f212c98c23e6e48f1cf7456f0）。未同步上游。

## 旧缺陷

在旧版探针提交运行下文的独立编译，再运行 `node tools/st-runtime/f05/before.mjs` 和 `java -cp "$MVU_TEST_CP" fixture.BeforeKt`。两条证据独立。

- 原 runtime.js 的实际函数收到 user 文本 `before`，依次发出 after_commands、before_combine、after_data、prompt_ready、settings_ready、after_combine 六个事件。settings 监听器改成 `after`，函数返回 `[{"role":"user","content":"after"}]`。探针同时检查 GenerationLoop 无调用。
- 原 Production GenerationLoop.generateText 走非流式，Recording Provider 打印 `provider before`。原宿主基于 seq 等待 15 秒的桥没有生产调用者。该负例没有接上 WebView，不能解释为同一趟请求曾进入 JS 又丢失结果。新版的端到端探针依赖新增的接收端及回调签名，旧代码无法编译它。
- 起点 Node 110/110、独立 JUnit 50/50，这两套旧测试未检出断链。

## 生产位置与请求边界

1. `ChatService` 在发送、触发、重生成和工具审批恢复时建立 F04 的 `TavernOperation`。它同时捕获主 Host 的回执投递函数和当时的 `GenerationHooks`。普通入口 `handleMessageComplete` 将其传入 `GenerationLoop.generateText`。续写、代写和 `ProactiveMessageTriggerService` 同样显式传递。后台会话没有匹配接收端时直接使用原请求。群聊、子代理、直接 Provider 调用、未显式绑定的辅助生成不借用当前前台运行时。
2. `ChatService.buildGenerationInputTransformers` 按原顺序装配时间提醒、PromptInjection（含世界书）、作者注释、Placeholder 宏、文档、OCR、技能、模板和预请求 MCP。酒馆模式移除时间提醒、OCR、技能，普通模式追加工作区及可选跨窗口记忆。用户输入正则、组装阶段已有处理和输出正则保持原位置。F05 不重跑扫描、宏、模板或正则。插件提示词与预构建 system 共用一次快照，消除跨步骤重新查询与实际注入不一致的风险。
3. 每个真正调用模型的步骤，`GenerationLoop.generateInternal` 在 `internalMessages.transforms` 完成、原生 `TextGenerationParams` 构造后调用 `GenerationHooks.runGenerationHooks`（业务提交 GenerationLoop.kt L1050）。扩展可读未转义标签。应用有效结果后按原开关只转换各角色顶层 Text 的尖括号一次。原文和转义形式都登记遮蔽，`PromptDebugCache` 的设置及写入以同一锁保护。缓存记录该步骤转义后的请求基准，沿用微扰前口径。首轮仅做片段匹配，HD-3A.1 已增加来源保护。
4. 两处 `attempt(emptyRetryCount)` 向 `usageRecorder.wrap` 包装的 Provider 传入成对的消息和参数，流式走 streamText，非流式走 generateText。历史合并仍使用原来的 responseBaseMessages / baseMessages。普通网络重试复用快照，空回复重试从改写并转义后的基准微扰末条 user 的首个非空 Text，不累积。工具执行及审批等待本身不运行 Hook，下一模型步骤重新组装、重新执行。审批恢复可以是新操作。若发送或重试前发现接收端失效，放弃旧改写并用原始请求重算转义和微扰。已发出的请求无法撤回。

## 事件与参数

核对 [SillyTavern 1.19.0 固定提交](https://github.com/SillyTavern/SillyTavern/tree/7e8663cd9c184a550b37238218bdd32c6efc68e9) 的 public/scripts/events.js、openai.js L1619、L3146，public/script.js L4564、L5318、L5607，public/scripts/extensions.js L2024 及 public/lib/eventemitter.js。酒馆助手使用 [JS-Slash-Runner 固定提交](https://github.com/N0VI028/JS-Slash-Runner/tree/49d19ce4d63118a8dc77de104063bc6ccd83ae05) 的 @types/iframe/event.d.ts L404–441、src/function/event.ts、generate/index.ts L71、L368、generateRaw.ts L550、responseGenerator.ts L345、L445。以实际发包字段 temperature 为准。

| 顺序 | 参数及支持范围 |
| --- | --- |
| chat_completion_prompt_ready | `{chat, dryRun:false}` |
| generate_after_data | `{prompt}` 与第二实参 `false`，prompt 为消息数组 |
| chat_completion_settings_ready | `{messages, model, stream, type, temperature, top_p, top_k, max_tokens}` |

每阶段独立载荷，按当前总线快照逐一 await，保留 on、once、makeFirst、makeLast 和 iframe 注销。仅为三种生成事件补上原生 once 遗漏的 Promise 转交。支持原地修改和整个数组替换，后者比 ST openai.js 返回原 chat 引用更宽。兼容 mes 是指向 content 的非枚举访问器，替换对象二者冲突时以 content 为准。仅支持实际生成，未添加 dry-run 模拟。manifest 拦截器在 ST 接收扫描前的 coreChat、contextSize、abort(immediately)、type。F05 不补发这个阶段、GENERATION_AFTER_COMMANDS 或组合前后事件。动态扫描与注入仍属 F06。

- 支持 temperature 0–2、top_p 0–1、top_k 非负 Int、max_tokens 正 Int，映射 temperature / topP / topK / maxTokens。未配置可读 null，不允许把已有数值清成 null。原值不改时不重新限制。model 仅模型 ID，stream、type 仅供参考。其他设置写入忽略。密钥、URL、请求头、自定义请求体、Provider 配置、工具定义与推理参数不进入此投影。
- 既有 Provider 保留最终决定权。OpenAI ChatCompletionsAPI L235 起和 ResponseAPI L247 起限制部分模型采样，后者写 max_output_tokens。ChatGPT、Grok 复用 Responses 路径。GoogleProvider L384 用 topP、topK、maxOutputTokens，InteractionsAPI L224 用下划线字段。ClaudeProvider L451 起在推理开启时省略 temperature。原生自定义 body 仍可能覆盖参数。仅本地普通 OpenAI Chat Completions 路径验证到线上协议 JSON。
- 独立 JS `sendOpenAIRequest` 保留 settings 后 fetch。当前仓库未找到 `textGenerationHook` 非空赋值，不能宣称宿主 /generate 实际可用。同步 quietGenerator → ChatSlashHost → ChatVM.quietGenerateSync → generateForAssistant 不传接收端，避免阻塞桥回等自身。JS 发起的 settings 分派跳过同一总线上仍在执行的同一监听函数，其他监听器仍执行，独立原生请求均拿完整快照。浏览器缺少可靠的异步调用栈归属，重叠的独立 JS 调用也可能跳过同一忙碌函数。守卫至多保留 5 秒，不保证任意扩展自行递归或自行 emit 可终止。

## 消息、生命周期和退路

`GenerationHookProjection.kt` 逐请求生成随机行 ID，Kotlin 保存对应 UIMessage。JS 将 ID 放在请求私有 Symbol 上，展开对象可保留，嵌套 JSON 不带出。仅桥回传时恢复字段。原生校验唯一性、角色、name 和受保护行顺序，按 ID 引用原对象或 copy 单一 Text，保留 metadata、附件、UUID、版本和其他字段。变量、图片字节、工具参数等不投影。未命中改写时复用原请求。没有通过 F03 接口写回。扩展主动编辑仍走原守卫。

- 普通单 Text 可增删、重排。无 ID 新行只接受无名 user、system、assistant 文本。含非文本、多段、注解、名字、文本元数据或被遮蔽的行必须保留，且相对顺序不变。单 Text 加附件可改该 Text。多段用换行展示，不可改写。命中插件片段的整行以占位符展示并锁定。含工具时锁定整份行 ID 序列及工具行本身。丢失受保护身份（包括 JSON 深拷贝）、重复、伪造、空数组、未知行字段或非法参数均整批拒绝。不能从文本、顺序推断复杂行归属。
- `TavernRuntimeManager.TavernJsBridge.openTavernEvents` 绑定主 WebView、F02 RuntimeBinding 对象和 F04 文档 token。脚本重绑、同会话重载、导航、切换或销毁关闭旧端点。重叠整页和面板不接收请求。JS 在 chat_changed 等初始化完成后才发布监听状态。操作创建、模型步骤、主线程派发、JS 启动、监听器等待前后、回调和消费检查对应身份。evaluateJavascript 仅携带请求 UUID，正文由当前接收端按 token 和 UUID 拉取。迟到回调不能命中新任务。
- UNAVAILABLE、NO_LISTENERS 不进行 Hook 消息遍历、序列化、WebView 派发或定时等待。缓存按 run 建立，监听增删和优先级变更同步更新。不支持直接篡改 eventSource.events 私有数组。有效监听路径每步骤一次唤醒和一次请求/结果 JSON 往返，另有逐监听器有效性检查、行规范化和投影成本。未测 Android 耗时、内存或大上下文上限。
- UNCHANGED、MODIFIED 分别用原请求和通过校验的副本。INVALID、LISTENER_ERROR、BRIDGE_ERROR、TIMEOUT（默认 5 秒）、STALE 回退原请求。与 ST 通用总线捕获异常后继续不同，原生事务遇监听异常停止并放弃局部修改。扩展可调用每阶段非枚举的 `data.abort()` 立即中止该请求，这是宿主扩展。既有 stopGeneration 仍为全局停止语义，助手 stopGenerationById 属独立生成。ABORTED 抛取消异常，用户 CANCELLED 原样传播，均不降级发送。等待 finally 删除登记，close 唤醒失效等待。宿主只能拒绝迟到结果、阻止后续受控监听，不能撤销任意 JS 已执行的写入、网络操作或全局 stop 调用。

## 可重跑验证

仓库根目录，Java 21、Node 24.22.3、Playwright 1.62.1、Chromium 156.0.8078.79。独立编译脚本从指定目录读取 Kotlin 2.4.21、序列化插件、JUnit 4.13.2、OkHttp 5.5.0 等，完整坐标见 fetch.sh。无 Android 项目依赖变更。旧探针检出只含 compile.sh，复用相同的外部 jar 目录即可。

```bash
scratch=$(mktemp -d)
export F05_LIB="$scratch/lib" F05_OUT="$scratch/probe.jar"
export MVU_TEST_CP="$F05_OUT:$F05_LIB/*"
bash tools/st-runtime/f05/fetch.sh
bash tools/st-runtime/f05/compile.sh
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore me.rerere.rikkahub.data.st.runtime.{RuntimeBindingTest,TavernMessageDataTest,TavernEventsTest,GenerationHooksTest}
node --test --test-isolation=none tools/st-runtime/*.test.mjs
node tools/st-runtime/mvu-browser.cjs --f05
node tools/st-runtime/mvu-browser.cjs
node tools/st-runtime/mvu-browser.cjs --lab
node tools/st-runtime/mvu-browser.cjs --lab --reason
node tools/st-runtime/g3c-browser.cjs
git diff --check 6697d9d41170969ee858492ea4856b7b2e00f128
```

**通过**　Node 116/116，独立 Kotlin 60/60。三种既有 MVU 夹具、G3C 固定历史版本对照和 F05 联合夹具退出码均为 0。旧写入竞争测试预期出现 stale 拒绝。改动业务及测试 8 个 app Kotlin 文件通过 Kotlin 2.3.21 PSI 解析，JS 语法和差异检查通过。

**证据链**　`tools/st-runtime/f05/ProviderProbe.kt` 启动实际 GenerationLoop、Transformer 折叠和 GenerationHooks。provider.cjs 以进程管道和桥替身转到 Chromium 中完整 runtime.js、真实 MVU bundle 及确定性监听器。真实投影校验之后由 Recording Provider 捕获。wire 两例再委托生产 ChatCompletionsAPI、OkHttp 及 SSE 实现向 127.0.0.1 随机端口发送，断言服务端实际解析的 JSON。Android Context、设置、资源、数据库、使用量写入、插件来源和图片编码等外围依赖见 stubs。测试输入 Transformer 是确定性实现。ChatService 调用点和 Android WebView 主线程桥仅源码核查与语法解析。没有调用付费 API。

| 场景 | 实测证据与范围 |
| --- | --- |
| T01、T17、T22 | 不可遍历的列表正常快返。无监听和无目标时生产循环派发 0 次，参数保持 0.8。Node 观察 once、注册、注销及替换 run 的状态序列。 |
| T02–T04、T13、T20、T23、T24 | 两种 wire 各 1 步 1 调用。输入从 before 经 Transformer 到 `<assembled>`，同步和异步监听连续消费，MVU bundle 的 dr 消除历史状态占位符。服务端收到 `&lt;hooked&gt;`、图片、temperature 0.25、top_p 0.7、top_k 11、max_tokens 123，model 仍为 probe。临时标识和历史变量未出现。插件片段进请求，在 JS 及调试页被遮蔽。 |
| T05–T08、T18 | 关闭转义时 Provider 收到 Y、新插入 system、X、`<hooked>`，原历史不变。非法删除图片行和抛错均保留原附件、历史占位符及原参数。JVM 另验同文异 ID、附件和签名 metadata、多段拒绝、工具锁及四项参数越界。 |
| T09–T12、T21 | JVM 检查短超时、清理、迟到、中途取消、A→B→A、重开收件箱、视图对象置空或替换、接收端重叠、三路逆序完成。Node 验证异步失效停止后续回调。生产循环用户取消及浏览器主动中止均为 0 次 Provider 调用。Android 生命周期竞争仅部分验证。 |
| T14、T15 | 两种模式均一次 Hook、三次调用（IOException、空回复、成功），只有第三次追加句点。自动工具和审批恢复各两次 Hook、两次调用，第二步保留 call-1、原参数与 paired 结果。 |
| T16、T19 | 真实 JS sendOpenAIRequest 嵌套配合替代 fetch，一次内层请求且无临时 ID。未连宿主 /generate。F01–F04 旧 Node、独立 JVM 和 Chromium 套件通过。 |

**失败及环境限制**　通过临时 JDK 21 和工作区 Gradle 目录重试 `./gradlew :app:compileDebugKotlin --no-daemon --max-workers=2 --stacktrace`，最终在 app/build.gradle.kts L234 因缺少签名口令、派生因子与 libhdguard.so 不一致而配置失败，未到应用编译。未更改安全检查。完整工程 JVM、Android WebView、Room 重启、真实后台与导航竞争、其他 Provider 实际网络请求未执行。未构建 APK，未合并、未提 PR，未开始 HD-3B 或 HD-G4。
