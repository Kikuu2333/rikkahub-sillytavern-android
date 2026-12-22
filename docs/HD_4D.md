# HD-4D 变量执行、楼层读取与只读查看器

## 审查起点

本轮只在 `review/hd-4d` 开发。未合入正式分支，未更改依赖基线、签名、发布设置、存档格式或外部 bundle。仍需独立审查和 Android 联合验收。

| 分支或阶段 | 固定提交 |
|---|---|
| fix/mvu-compat | `1b214b1e2c05ecb26d0f7808e1125d62dc495af2` |
| F07 | `ee52b5b21066449371e66dcea097fcb9a5a418b6` |
| F09 | `697f8544e39935e624ee5d3f4213675460549c22` |
| HD-4C / F08 | `efdd56d79ff248d5ae870fa3d9096b1e1ec594e4` |
| HD-4D 代码及测试 | `55e86f6eafa55be27bec5f1acf0c8698db317446` |

最后一笔文档提交在代码提交之上。用 `git rev-parse review/hd-4d` 及 `git ls-remote origin refs/heads/review/hd-4d` 对照交接回复中的完整 HEAD。

## 先复现再修改

在 `98ca656c2` 仅增加测试，生产代码与 HD-4C 相同。合成输入经 F08 的生产正则、提示词组装、宏展开、OpenAI Provider 和回环 HTTP，记录保存文本、消息 UUID、文本部件序号、请求投影、请求 JSON 和权威存储。Android 依赖沿用 JVM 夹具替身。以下 UUID 来自一次运行，重新运行会生成新值。

### F10 跨层读写

- 基线用户消息 `3e49739b-6f02-41ce-88b9-64a1bb2cfdbe` 的文本部件 0 保存为 `A/{{getvar::HP}}{{setvar::HP::90}}{{getvar::HP}}`，HP 仍为 100，mutationVersion 为 1。模式注入、请求正则先读，遍历用户文本时才写，后方世界书已经读到 90。请求完成时 HP 为 90，版本为 2。可复现的是阶段顺序差，未发现所有读者固定滞后一轮或必须刷盘才能读到写入。
- 候选同一输入在提交时保存为 `A/10090`。两个原地读数分别为 100、90。提交后 HP 为 90，版本为 2，请求后版本不变。
- AI 完成文本 A 经过两条卡内 ST 持久化规则，先把 A 换成 `B{{setvar::HP::80}}`，再把 B 换成 `HP={{getvar::HP}}`。基线保存 `HP=90{{setvar::HP::80}}`，发出 `HP=90` 后权威值才变成 80。候选保存和发出的均为 `HP=80`，第二条规则执行前已经可读。临时帧无写入。

两次请求体节选，依次为基线和候选。

```json
{"model":"probe","messages":[{"role":"system","content":"before=100"},{"role":"user","content":"request=100/10090"},{"role":"system","content":"after=90"}],"stream":false}
{"model":"probe","messages":[{"role":"system","content":"before=90"},{"role":"user","content":"request=90/10090"},{"role":"system","content":"after=90"}],"stream":false}
```

### F10-P01 和 F09-R02 历史重放

基线同一助手、同一消息 `af911445-4f9a-40b1-b7a7-48607857d035`、部件 0，原文 `A{{incvar::history}}`，初始 history 为 0，版本为 4。只改变请求深度或请求规则。下表记录 HTTP 中该行和请求后的权威计数。

| 请求投影 | 基线正文 / 计数 | 候选正文 / 计数 |
|---|---|---|
| 原文 H1 | A1 / 1 | A0 / 0 |
| 深度 1，A 换成 B，H2 | B2 / 2 | B0 / 0 |
| 恢复 H1 | A3 / 3 | A0 / 0 |
| 重复 H1 | A3 / 3 | A0 / 0 |
| 全部替换为 plain | plain / 3 | plain / 0 |
| 恢复 H1 | A4 / 4 | A0 / 0 |
| 完整保存，独立 JVM 恢复 H1 | A5 / 5 | A0 / 0 |

基线版本从 4 到 8，进程重启后从 0 到 1。候选在这组投影中保持 4，重启读取保持 0。版本值只用于进程内观察。独立 JVM 使用真实变量文件及序列化的 UIMessage，另存处理过的新用户消息并校验恢复文本。没有把清缓存当作冷启动。

D09 分别在 SSE 收到临时帧后取消、注入抛 IOException 的写入器、在写入一半的独立临时文件后用 Runtime.halt(73) 终止 JVM。取消未提交正则写入，写失败返回 false 且内存仍有未保存值，第三种情况新进程可读原完整文件，未读到半份数据。后两种是 VariableStorage 写入接口的故障注入，没有在 Android 文件替换或 Room 事务中途杀进程。变量写入和聊天落库仍可能一方成功、一方失败，尤其要验收取消和异常时的保存顺序。

### F10-P02 和 D13 楼层、镜像与未提交事件

用 F03 桥接数据、仓库随附的 MVU 环境、Chromium、F05 的 GENERATE_AFTER_DATA 和 GenerationHookProjection 串接回环 HTTP。测试通过 Node 转译固定酒馆助手源码中的变量读取、选楼与 demacroOnPrompt 函数，在浏览器监听器中传入 ST live chat。没有安装完整扩展。候选将发送历史裁到一行，不裁 F03 数据。世界书依次在角色描述前、深度 1、深度 0 插入对象 JSON、对象 YAML、HP 路径。

- 首楼 AI 有 `{"stat_data":{"HP":90,"$hidden":"internal"}}`，新用户页没有绑定。HD-4C 仅 Shim 时发送原始宏，接入固定 MacroLike 时发送三个 null。桥接行明明带有 `variables_present[0] == false`，但 ST 镜像里的空对象被判为已绑定。候选两条路径均得到下方请求，内部属性未出现在对象中。
- 首次提交用户楼层 HP 75，三处分别收到 JSON、YAML 和 75。明确写入空对象后存在性仍为 true，三个结果为 null，不穿透空对象。替换并选择第二个 Swipe 后读到 55，从另一桥接调用直接提交后立即读到 42。跨会话快照注入被判 STALE。返回值本身像楼层宏时未被 Shim 再替换。
- 用受控 Promise 在 MESSAGE_SENT 中暂停，等待未释放时基线已发出请求。候选在等待上限到达后读最后提交的 90，释放并提交后读 75。第二次在 hook 读取后用微任务释放，候选同次请求读 37。这区分了尚未提交、已有提交但楼层选错、另一文档提交后镜像过期三种情况。未用随机 sleep 模拟。
- 完整序列化 Conversation，在独立 JVM、新 Chromium 页面恢复并逐项比对 node UUID、所有 Swipe UUID、选择和 revision。一次样本中楼层 2 为 `9aa9eae8-d053-4aaf-a942-31686eaf9b5f`，Swipe `98638643-b3a4-48bf-b7da-331f7664ed41`，rev 3，重启后 HTTP 仍为 37。该测试不覆盖 Room DAO。

```json
{"model":"probe","messages":[{"role":"system","content":"D0={\"HP\":90}"},{"role":"system","content":"D1=HP: 90"},{"role":"user","content":"next"},{"role":"system","content":"D2=90"}],"stream":false}
```

## 修改与兼容边界

### 原生生命周期

参照 [ST 1.20.1 发送和编辑](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/script.js#L6113)、[正则替换](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/extensions/regex/engine.js#L444) 和 [preparePrompt](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/PromptManager.js#L1277)。沿用 F01–F09 的宿主和版本约定。

- `ChatService.kt` 的普通发送与队列实际出队共用 MessageRegexes。提交用户文本或显式编辑 USER / ASSISTANT 文本时先跑适用 PERSIST 规则，再消费正文中的自包含变量表达式。按部件索引跳过编辑时未变的文本。改过的整个文本部件视为一次提交，同一部件里仍保留的旧宏也可能执行。该入口同样服务没有角色卡的助手。仅排队、输入框、展示、未改动的部件不获得写入机会。斜杠命令正文沿用原解析器，明确配置的斜杠正则仍走自己的 placement。静默生成和代写只形成草稿。开场白初始化与 ChatPage 切换开场白沿用已有 substituteGreetingMacros 单次消费。
- `MacroEngine.kt`、`PlaceholderTransformer.kt` 复用原解析树、条件惰性和 TavernVariableStore，按原位顺序求值，保留依赖请求上下文的完整块。没有提前跑整段预设。含 lastMessage、模型等依赖的未展开块留在历史，后续只读，所以其中的写操作可能永远不执行。该取舍避免按旧文本猜测写入授权。
- `RegexOutputTransformer.kt`、`RegexScriptEngine.kt` 为 ST 原始和导入规则提供逐匹配模板求值。捕获值经原 trimStrings 后作为数据，防止普通模型内容变成可执行模板。与 ST 无限制地重新解释拼接结果有差异。原生 Kotlin 规则仍用原替换器，不增加逐匹配宏回调。最终提交的用户或编辑正文仍按上述规则处理。保留 F08 来源、开关、编辑和深度判断。AI 仍先经过 OutputTagCleanupTransformer，只在完成时处理最后一条的新增部分。显示和请求正则自身不授予写权限。
- 真实历史由 GenerationLoop 的 macroSources 及原部件识别。请求投影摘要仅用于渲染缓存，历史读缓存同时校验 mutationVersion。即使缓存淘汰或重启也不重放旧写宏。历史原文、存档和既有值不清洗、不补算。仅提示词正则从历史生成的写宏同样只读，这是有意保守于 ST 的地方。
- 合成提示词继续用 F09 的本轮身份、文本及出现序号保护重复构建，续写前缀只读，识别出的新 extraPrompt 单独处理。S008 合成测试每轮清空、追加 a 和动态段再读取，HTTP 为 ab、ab、ac、ac，同轮重建版本不变。该保护仍在进程内，不保证跨进程对合成提示词去重。F06 动态扫描及发送保持只读，也不回溯刷新已完成的扫描。
- F09 的 M 组现在先提交新用户和编辑文本，再断言隔离、追加、重试、工具步和缓存淘汰。保留写宏的 AI 工具历史从 T1 改为 T，新增续写后缀仍为 X1，缓存淘汰后保持真实保存结果。F08 R08 改为断言历史及续写前缀计数器从未创建。没有删掉旧覆盖场景。

### 酒馆助手与异步

- 参考 [酒馆助手固定提交](https://github.com/N0VI028/JS-Slash-Runner/tree/49d19ce4d63118a8dc77de104063bc6ccd83ae05/src) 的 function/variables、function/macro_like 和 panel/render/macro_like。`runtime.js` 仅在 ST 镜像把未绑定槽位投影为 undefined，保存比较前即建立一致快照，成功写回更新存在性。F03 桥接仍提供稠密对象、存在性数组、UUID 与修订保护，保留原有未提交草稿合并和冲突守卫。
- `generation-hooks.js` 在 F05 的 AFTER 阶段前仅遇到目标宏时刷新绑定会话，验证 run、token、chat，通知 ST live import。已有真实处理器优先。`shims/message-macros.js` 仅在原生 Shim 对象未被替换、没有 AFTER 监听器且已有 F05 监听通道时补两个只读宏。支持路径、HTML 反转义、嵌套内部键过滤、JSON 与缩进 YAML。按最新绑定的当前 Swipe 选择，无需存在 stat_data。没有实现 quoted、自定义注册或任意多次递归展开。无宿主、无生成监听器、尚未就绪或存在无关 AFTER 监听器时可能保留原始宏。没有为此强制创建宿主或启动 JS。
- 仅短暂等待同一 run 正在派发的 MESSAGE_SENT / MESSAGE_RECEIVED，最多 300 ms，支持 run 中止，继续前复验请求。没有把 F04 改成阻塞队列。事件内部再发起生成时等待有上限。未开始的事件、较慢解析、MVU 节流、定时器、脱离回调的工作及额外模型请求可能仍晚于本次读取。超时使用可见的最近提交。未重写 MVU、Zod 或 VARIABLE_UPDATE_ENDED 的对象修改与写回。没有证明全部异步路径无竞争，也没有将固定参考源码视作设备或 CDN 实际版本。

## F11 使用与数据来源

聊天侧栏打开「查看提示词」所在的菜单，选择「查看变量」。左上切换当前聊天、全局、楼层、可识别的角色、预设或脚本。楼层编号从 0 开始，显示角色，Swipe 从 1 开始，列表中的勾表示实际选中页。查看其他页不会改变聊天选择。面板显示绑定状态、rev 和每楼按当前 Swipe 判断的最新已绑定楼层。

- `ChatDrawer.kt` 从当前会话对应助手、绑定且启用的预设组、可识别的卡内、全局及预设脚本生成允许的键。仅查询这些显式键，不枚举会话。无法确定归属的 char:0 和 default 桶不显示。同名预设、复用的脚本 ID 仍遵循宿主已有共享键，不能区分来源。
- `VariableSnapshot.kt` 直接读 TavernVariableStore 及 ChatVM.conversation 中由 node 和 Swipe UUID 指定的 mvuData、mvuRevision，不使用 messageVars。未绑定、已绑定空对象、JSON null、无匹配键、页已删除和解析失败分开显示。界面不执行宏、JS 或请求。
- `VariableViewer.kt` 点击节点展开折叠，按名称、JSON Pointer 路径或值搜索。搜索期间显示匹配路径。「复制 JSON」复制当前作用域完整快照，会写入系统剪贴板，请注意敏感数据。无编辑、上传或持久化观察历史。
- 可暂停、手动刷新、恢复。仅打开时每 350 ms 检查当前目标，版本及原始页内容未变复用快照。树按需展开，使用 LazyColumn。高亮保留最近一次观测到的差异，删除的键显示已移除。刷新间隔内的多次写入可能合并或不可见，不能据此推断宏执行次数。面板离开组合时取消任务，会话 ID 变化停止旧观察。

## 复现命令及本轮结果

从仓库根目录运行。使用 JDK 21、Node 24、Python 3、系统 Playwright 和 Chromium。F05 库及编译结果放在仓库外。每次切换测试提交重新编译，基线使用 f05.jar，最后补入恢复 RPC 后使用独立 f05-final.jar。F06/F08 子测试各自编译到临时目录，不能并行覆盖共享 jar。以下为等价复现步骤。

```bash
export F05_LIB=/workspace/lib F05_OUT=/workspace/f05-final.jar
export MVU_TEST_CP="$F05_OUT:$F05_LIB/*"
export JAVA_TOOL_OPTIONS="-XX:TieredStopAtLevel=1 -Xmx2300m"
bash tools/st-runtime/f05/fetch.sh
bash tools/st-runtime/f05/compile.sh

# 仅楼层测试需要固定版助手的 src 和测试用 Node 包。保持仓库依赖不变。
ref=49d19ce4d63118a8dc77de104063bc6ccd83ae05
mkdir -p /workspace/refs
curl -fsSL "https://codeload.github.com/N0VI028/JS-Slash-Runner/tar.gz/$ref" |
  tar -xz -C /workspace/refs "JS-Slash-Runner-$ref/src"
npm install --prefix /workspace/refs --ignore-scripts --no-audit --no-fund \
  lodash@4.17.21 yaml@2.9.1 lodash-omitdeep@1.12.0 typescript@5.9.3
export JSR_SRC="/workspace/refs/JS-Slash-Runner-$ref/src"
export NODE_PATH="/workspace/refs/node_modules:$NODE_PATH"

# 以下一行只在 98ca656c2 的独立工作区用该提交的 F05 构建运行
python3 tools/st-runtime/f06/macros.py --f08 --f10 --hd4c --floors

# 以下在候选工作区运行
python3 tools/st-runtime/f06/macros.py --f08 --f10 --floors
python3 tools/st-runtime/f06/macros.py --f07 --f09
python3 tools/st-runtime/f06/macros.py --f08 --baseline
python3 tools/st-runtime/f06/macros.py --f08
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{RuntimeBinding,TavernMessageData,TavernEvents,GenerationHooks,DynamicPrompts}Test \
  me.rerere.rikkahub.data.sync.PendingRestoreTest
node tools/st-runtime/mvu-browser.cjs
node tools/st-runtime/mvu-browser.cjs --f05
node tools/st-runtime/mvu-browser.cjs --f07
python3 tools/st-runtime/f06/positive.py
node --test tools/st-runtime/*.test.mjs tools/st-runtime/f06/*.test.mjs
F11_LIB=/workspace/compose bash tools/st-runtime/f11/check.sh
git diff --check efdd56d79ff248d5ae870fa3d9096b1e1ec594e4 HEAD
```

| 验证 | 实际结果与范围 |
|---|---|
| 98ca656c2 的 --hd4c | 复现断言通过，基线存在上表的时序、历史、选楼和提交竞争问题 |
| D01–D03 | 提交、编辑、顺序、条件、嵌套、移除写宏、捕获文本安全、开场白、草稿与斜杠正文隔离通过 |
| D04–D05 | SSE 临时 AAA 时计数 1，完成 N2N3N4 后为 4。续写前缀、重生成、工具循环及重建保护通过 |
| D06–D09 | 真实 HTTP 投影序列、旧历史、独立 JVM 重启、取消及上述两种写失败注入通过 |
| D10–D11 | S008 式两轮及同轮重建通过。F06 late 6/6，扫描和发送权威版本不变，positive.py 通过 |
| D12–D13 | 固定源码片段、Shim、Swipe、面板等价提交、上下文裁剪、格式、异步屏障、超时、陈旧绑定、跨进程恢复及回环请求通过。完整扩展及设备调度待验 |
| D14–D16 | 查看器和快照独立编译通过。两个 JVM 读同一存档，rev 7 和身份一致。作用域白名单、空值、路径、搜索、虚拟时钟刷新、高亮、移除、暂停单次读、取消和换会话均通过。观察期间版本分别保持 4 和 0，原消息未改，变量内宏未执行 |
| F01–F06 关联 | JUnit 77/77。随仓库 MVU 浏览器、F05 浏览器均通过，故意制造的陈旧写入被拒绝 |
| F07、F09 | JUnit 59/59、25/25，跨端变量测试、F07 浏览器、M01–M08 通过 |
| F08 | --baseline 复现固定 F09 旧行为。候选 R01–R09、Chromium、JUnit 27/27 通过。无效正则和 SSE 取消用例会打印预期异常 |
| Node 全组 | HD-4C 和候选均 130/131。唯一失败为 native-events.test.mjs 第 108 行 B06/B07/B08/B16 组，第 117 行要求 insertConversation(toSave)、updateConversation(toSave)、committed 顺次出现的源码匹配未通过。未删改或跳过断言 |
| 差异 | git diff --check 通过 |

夹具调试时修正过深度类型、投影案例误换助手身份和独立 Compose 编译的 JVM 目标。以修正后的完整运行计。F11 使用 Kotlin Compose 编译插件 2.4.21、AndroidX Compose 1.12.1、Material3 1.5.0-beta01、JVM target 17 和 Maven android.jar 类路径。仅编译查看器、快照、语言辅助与探针，模型及环境依赖沿用 F05 测试类路径。环境没有完整 Android SDK，未编译整个 ChatDrawer、ChatService 或 Android 工程，未执行设备 UI 测试、APK 构建和发布。

## 独立审查和后续 Android 联合验收

建议按提交审查。先看 98ca656c2 的基线与 253cf4950 的重启扩展，再看 f9ef2649a、6b3b9d366、55e86f6ea 的原生时序与写权限。6dea82f2c 和 e202afc2e 分别处理镜像和短等待。e4e0bf30a 是独立的 F11。优先检查编辑的授权粒度、异常保存、未提交 ST 草稿合并、无监听器路径和脚本归属。以下仍需真机或完整 Android 环境。

| 路径 | 操作与期望 |
|---|---|
| 聊天与队列 | 原生、后台及整页模式切换。含变量消息入队后撤销零写入，出队执行一次。检查实际编辑、斜杠、开场白、静默生成、代写及未启用酒馆的助手 |
| 流式与上下文 | 首帧取消、续写、重生成、工具重试、Swipe、裁剪、静态预设与动态扫描。对比保存文本、权威值及 Provider 请求，旧历史不重放 |
| 存储 | 使用隔离测试会话，完整关闭重启后核对 Room 和变量文件。再分别在写文件、替换文件、Room 保存时中断，记录不一致和恢复情况 |
| 真实扩展 | 记录实际加载的助手、MVU、Zod 与 CDN 版本，验证未就绪、仅 Shim、真实助手、空页、面板切页、会话切换、内部键、多行 YAML 和三个注入位置 |
| 事件 | 分别延迟 SENT 和 RECEIVED，测试同轮提交、超时、取消、旧代次、回调内 /trigger、额外解析及节流。核查无死锁、无越权写入和最后可见版本 |
| 查看器 | 编译完整应用，检查菜单、旋转、窄屏、大数据、复制、暂停和恢复、关窗及换会话。核对各明确归属范围，确认订阅释放、消息和变量零写入 |
