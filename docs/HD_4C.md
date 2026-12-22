# HD-4C · F08 正则作用范围与执行层

**HD-4C 候选完成，等待独立审查。** F08 尚未正式接受。

| 分支 | 固定提交与用途 |
| --- | --- |
| fix/mvu-compat | `1b214b1e2c05ecb26d0f7808e1125d62dc495af2`，正式基线 |
| review/hd-4a | `ee52b5b21066449371e66dcea097fcb9a5a418b6`，F07 阶段性通过 |
| review/hd-4b | `697f8544e39935e624ee5d3f4213675460549c22`，F09 阶段性通过，F08 分支起点 |
| review/hd-4c | `5ea1d00` 单独补录 F09 审查、F07 完整 cross 及 F09-R02。业务与测试见下文，最后一笔仅更新交接文档 |

## 1. 固定参考与实际调用

依据 SillyTavern 1.20.1 的 `591f1ebe607ef8939317be695b4c6235b98ae4fc`。下列行号均对应此提交。

- [引擎 L98–130、281–302、334–378](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/extensions/regex/engine.js#L334-L378) 遍历允许的全局、角色、预设脚本，按两个独立标志筛选。位置 1 用户、2 AI、3 斜杠、5 世界信息、6 推理。0 和 4 已弃用，未选位置不匹配。编辑另需 runOnEdit。传入数值深度才过滤，最小值 ≥ −1、最大值 ≥ 0 才启用，两端都包含，缺省不限制。
- [引擎 L388–465](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/extensions/regex/engine.js#L388-L465) 与 [utils.js L1376](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/utils.js#L1376) 将 findRegex 按 0 不替换、1 原样展开、2 转义宏值处理，再交 JS RegExp。g 控制全部匹配。替换串中 {{match}} 对应 $0，可用 $n 与 $<name>。只对引用的捕获值逐个移除展开后的 trimStrings 字面串，最后对替换结果执行 substituteParams。
- [script.js L6112–6122](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/script.js#L6112-L6122) 用户输入先正则再替换参数。L6720 清理 AI 输出，L8091、8096 处理开场白及候选。L8543–8564 编辑按用户、旁白、AI 选 1、3、2，传 isEdit。以上调用均不传深度。[reasoning.js](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/reasoning.js#L430) 的推理保存和编辑另选 6。
- [script.js L1925–1961](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/script.js#L1925-L1961) 显示位于 BEFORE_REGEX 和 AFTER_REGEX 之间。深度为其后非 is_system 消息数，最新可见为 0，隐藏行本身也有深度但不增加计数，非聊天索引未知。
- [script.js L4663–4755](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/script.js#L4663-L4755) 构造 coreChat，排除普通系统行及 swipe 目标，工具支持会影响展开。首条消息有一次参数展开。正文按 `长度 − 下标 − (续写 ? 2 : 1)` 做 prompt 正则，再附文件，推理另处理。续写末行是 −1。随后有拦截器、世界书扫描、注入和 OpenAI 组装（L4768、4828–4839、4949、5038）。[world-info.js L5446–5451](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/world-info.js#L5446-L5451) 对已激活内容使用位置 5、isPrompt，只有定深插入给实际深度，结果为空时跳过。

## 2. 华灯修复前的可重复证据

历史反馈没有留下完整旧规则。以下用自建 `/A/g → AA`，用户与 AI 原文各为 A，在 F09 固定源码提取用户预处理，调用输出转换、生产 Kotlin 显示、PlaceholderTransformer 以及真实 ChatCompletionsAPI，读取本机 HTTP 服务收到的 JSON。表内保存值是处理后的内存消息。没有启动 Android 服务或 Room。

| 输入来源和设置 | 保存用户 / AI | 显示 AI | Provider 用户 / AI |
| --- | --- | --- | --- |
| P01 导入 AssistantRegex，仅提示词 | AA / AA | AA | AA / AA |
| P02 仅原始 RegexScript，仅提示词 | A / A | A | A / A |
| P04 全局导入，普通 | AAAA / AA | AAAA | AAAA / AA |
| P04 同卡转换副本和原始脚本，普通 | AAAA / AA | AAAAAAAA | AAAA / AA |

旧 `visual=false` 同时用于输入保存和 AI 输出，误收 promptOnly。原始脚本在输入被过滤，显示不传 isPrompt，请求缺少入口。普通规则可从原生及合并脚本重复进入，又在显示阶段匹配。P03 另有直接断言，两个标志都为 true 时导入得到 visualOnly=false。详见 [基线断言](../tools/st-runtime/f08/before.kt.in) 和 [HTTP 夹具](../tools/st-runtime/f08/requests.kt.in)。

## 3. 候选的三份文本

[RegexStage](../app/src/main/java/me/rerere/rikkahub/data/st/regex/RegexStage.kt) 同时约束原生适配和酒馆脚本。表中为 R01 实测，每行都覆盖用户及 AI，分别跑原生、原始卡、全局导入、同卡原始加导入，共 16 组。每个显示副本和每次请求各从保存值开始。

| markdownOnly / visualOnly | promptOnly | 原文 | 持久副本 | 显示 | Provider | 执行次数（普通 / 每次显示 / 每次请求） |
| --- | --- | --- | --- | --- | --- | --- |
| 关 | 关 | A | AA | AA | AA | 1 / 0 / 0 |
| 开 | 关 | A | A | AA | A | 0 / 1 / 0 |
| 关 | 开 | A | A | A | AA | 0 / 0 / 1 |
| 开 | 开 | A | A | AA | AA | 0 / 1 / 1 |

次数由非幂等输出和输入不变断言验证。缓存命中可复用结果，刷新允许重新计算，未把重绘次数等同于引擎调用次数。

### 注册与数据兼容

- [RegexScriptSources](../app/src/main/java/me/rerere/rikkahub/data/st/regex/RegexScriptSources.kt) 保留宿主顺序。助手可编辑规则、已启用的全局文件夹与插件、有效预设的剩余原始脚本、卡片剩余原始脚本依次处理。助手总开关同时管助手和原始卡，不关闭独立全局规则。预设文件夹按原有 globalRegexes 行为启用，新导入默认关，关闭时不从原始预设绕过。原始预设归属取助手及会话启用的模式绑定，保留运行期映射，并读取持久化 presetGroup。
- [导入](../app/src/main/java/me/rerere/rikkahub/data/export/ExportSerializer.kt) 与 [映射](../app/src/main/java/me/rerere/rikkahub/data/datastore/TavernRegexScriptMapping.kt) 独立保存两个标志及 ST 的位置、编辑、深度、trimStrings、substituteRegex 和来源 ID。原始相同对象先去重。同来源优先用 ST ID 配对，无 ID 则按名称、表达式、替换串精确配对，已禁用的可编辑副本也消耗镜像。不同所有者独立执行。助手编辑器允许同时勾选。助手 JS 格式用额外 persist 区别两个目的地都开的普通与双标志，旧格式无该字段时按原默认处理。
- 旧 AssistantRegex 未标来源，零深度仍表示无限制，缺失 runOnEdit 默认关。精确匹配旧原始镜像时可恢复 ST 字段及被压掉的双标志。没有原件时沿用现有标志。无 ID 且内容改过时无法可靠判定同一来源。新导入用非空值或空字符串标记 ST 来源，用 −2 和 −1 区分未提供的下限、上限与显式 0。原始 RegexScript 保留可空边界。无 Room 变更，不重写或反推旧消息。
- 原生继续 Kotlin 全局替换、原有模板和可变后顾降级。ST 导入与原始脚本使用 [RegexScriptEngine](../app/src/main/java/me/rerere/rikkahub/data/st/regex/RegexScriptEngine.kt)，保留执行预算和 Kotlin 兼容范围。斜杠表达式无 g 只替换首项。宿主裸表达式仍按全局处理，与 JS 裸表达式有差异。未扩展为完整 ECMAScript 或通用宏执行器。

### Android 调用链与顺序

1. [ChatService](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt) 在创建用户节点前处理新输入。新开场白在宏替换前处理，选择器与群聊同样从原文开始。/send 取用户位置，/sendas、/sysgen 取斜杠位置，/sys 跳过。编辑以原角色和 isEdit 处理本次提交内容，不遍历其他分支。不额外推断本地未区分的 ST 旁白类型。
2. [GenerationLoop](../app/src/main/java/me/rerere/rikkahub/data/ai/GenerationLoop.kt) 每步保留生成前尾消息。流式临时帧可进入 ConversationSession，故不在 visualTransform 做普通正则。完成时经过输出清理、引用、思考块和图片转换，最后由 [RegexOutputTransformer](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/RegexOutputTransformer.kt) 处理新助手文本和推理。相同 UUID 的已存部件保持不变，合并文本只处理新增后缀。续写返回时从匹配的预填中取增量，避免把预填再次追加。另一个 ChatRequestFactory 入口复用请求阶段及 transformNewParts 完成回调，主实测路径是 GenerationLoop。
3. COMPAT 和原生 Compose 由 ChatList → ChatMessage → [StRegexedText](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/StRegexedText.kt) 处理，先前置 formatter 和显示宏，再 DISPLAY，随后后置 formatter、Markdown 或 HTML 分段。纯 Kotlin 首帧和异步最终结果分别从输入计算。推理块按位置 6。CONVERSATION 由 [ChatPage](../app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatPage.kt) → RegexVisualTransformer → WebChatSurface 使用显示副本。流式尾行保留深度位置，完成后排版，已完成行的文本变化参与页面更新。两个入口不串接。显示宏变量后端只读，显式第三方脚本调用不在此保证内。
4. 普通发送、重生成和续写使用 ChatService 的基础输入列表。GenerationLoop 在 limitContext 后保留聊天 UUID，组装系统和角色等行。RegexRequestTransformer 先在实际历史的请求副本运行，续写同步更新本次请求内的宏来源投影。系统、合成、检查点、工具载荷及额外注入行不当成用户或 AI 正文。深度自尾向前，隐藏行不占计数，跳过其请求正则。工具在宿主中是消息部件。F08 没有改变隐藏行的发送资格，不能据此假定宿主一定像 ST 一样删除所有隐藏行。
5. 之后是非酒馆模式的时间提醒、[PromptInjectionTransformer](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PromptInjectionTransformer.kt) 准备 F06 只读动态扫描、世界书匹配，命中后运行位置 5，再解析作者注位置和冻结。请求规则参与冻结指纹，复用不重跑世界书替换。AuthorsNoteTransformer 之后，PlaceholderTransformer 执行原有 F09 请求宏与 F06 只读发送。再经文档等处理、模板、预请求 MCP Hook，GenerationLoop 在 Provider 步骤执行 F05 Hook，重试沿用该步结果。请求正则不会反向处理这些后加的注入。正则字段仅做局部读取替换，未把显示宏迁入请求，未提前批量执行写操作。

## 4. 专项与关联结果

业务及夹具提交 `d04fa90a98d5b2919868f24022dffb4326a584d2`。[候选断言](../tools/st-runtime/f08/candidate.kt.in) 使用当前源码和 [夹具边界](../tools/st-runtime/f08/fixtures.py)。下表全部通过。

| 项目 | 可核对的证据 |
| --- | --- |
| R01 | 见四组合表。设置 JSON、酒馆脚本导出再导入、助手 JS 格式均往返。每行重复显示两次，原始对象未变 |
| R02 | 生产 GenerationLoop 与 OpenAI ChatCompletionsAPI 连接 127.0.0.1，分别走 JSON 与 SSE。普通 A→AA，再请求 A→AX，发出 AXAX。AI 返回 A，流式中间帧为 A，最终与非流式均保存 AA。重生成相同 |
| R03 | 续写请求末行 AXAX。流式保留两个 AA 部件，非流式合并为 AAAA，返回新增均为 AA。两步工具循环用记录型 Provider 验证两次请求各有两条 AXAX，原 AA 历史不动。追加部件单独验证 AA、工具、A → AA、工具、AA |
| R04 | 预设导入默认关、文件夹启用和禁用子项、角色总开关、助手和会话模式绑定、配置反序列化均验证。同卡镜像或重复原始对象一次得 AA，不同所有者两次得 AAAA。助手 A→B、全局 B→C 得 C。旧双标志有精确镜像可恢复 |
| R05 | [0,0] 对未知、−1、0、1 分别得 AA、A、AA、A。[1,2] 对 0…3 得 A、AA、AA、A。覆盖隐藏、系统、伪用户注入、裁剪到一行、续写、用户和助手编辑及推理位置。编辑未提供深度，min=8 仍按 runOnEdit 匹配 |
| R06 | 原生 /A/ 对 AA 得 AAAA，ST 得 AAA。转义模式下角色 B. 匹配 B.xy，引用结果为 [B.&#124;y&#124;B.y&#124;User]，原样模式也匹配 BBxy。覆盖编号、命名捕获、{{match}}、trimStrings、角色及用户宏 |
| R07 | 合成正文 `BODY<status>7</status>`，先注册仅提示词删除，再注册仅显示 HTML。用户和 AI 持久副本保留标签，Provider 正文为 `BODY`，两路显示得到正文和完整 HTML。流式、非流式、重生成、清显示缓存、同步与异步生产函数通过。两种生产分段结果送入 [Chromium 模拟页面](../tools/st-runtime/f08/panel.cjs)，首次和刷新均可见 HP 7 |
| R08 | 显示写宏、清缓存三轮，F06 动态处理和冻结复用后 mutationVersion 保持 1。两次回环分别收到同一组 `["hit-WI-WIRE\\nhit-WI-SCAN","WIRE","SEND-A"]`，未命中 DISPLAY，无 WI-WI。两个历史部件各执行一次 incvar 后版本为 3，重复续写投影仍为 3。F05 实际 Hook 请求另跑独立专项 |
| R09 | 无新字段旧配置、已保存 AA 的 JSON 重读和关→开→关，显示及请求均 AA，保存序列不变。只验证配置和消息冷读，未模拟系统杀进程后的 Room 恢复 |

### 复跑

在仓库根目录运行。复用 F05 依赖、Node、Playwright 和 Chromium。依赖空缺时先按 [HD-4B 同版本补验](HD_4B.md#同版本补验) 准备。基线选项读取固定 F09 的正则、导入、预处理、显示和输出源码，复用未涉及的公共夹具。候选重新编译生产 GenerationLoop、Transformer、两类规则、导入和显示函数。仓库设置、Android、Koin、数据库及 formatter 外部回调等有替身。未加载第三方卡作为通过条件。

```bash
export F05_LIB=/workspace/lib F05_OUT=/workspace/f05.jar
export MVU_TEST_CP="$F05_OUT:$F05_LIB/*"
bash tools/st-runtime/f05/compile.sh
python3 tools/st-runtime/f06/macros.py --f08 --baseline
python3 tools/st-runtime/f06/macros.py --f08
python3 tools/st-runtime/f06/macros.py --f09
node tools/st-runtime/mvu-browser.cjs --f05
python3 tools/st-runtime/f06/positive.py
git diff --check
```

- F08 独立专项、Chromium 合成案例、四组正则 JUnit 27/27 通过。非法正则用例按预期打印 PatternSyntaxException。未运行可选外置卡文件套件。
- F09 M01–M08、宏与作者注 JUnit 59/59、F06 late 6/6、F05 Hook 和 F06 positive 通过。F05 单独夹具隔离正则，F06 positive 隔离世界书正则，R08 另用真实规则和 transformMessages 核查扫描与发送。没有重复 F07 全矩阵。
- 沿用 [HD-4A](HD_4A.md) 的 Node 全组 130/131 基线，唯一已知失败为 [native-events.test.mjs L108](../tools/st-runtime/native-events.test.mjs#L108) 旧源码顺序断言，未修改或重跑全组。

## 5. 独立审查及联合验收边界

- 没有构建 APK、运行大型 CI、Android 模块编译、Room 仪器或真机 UI。实际 HTTP/SSE 验证了序列化请求及回复，内存消息、设置 JSON 和浏览器模拟不能证明设备持久化与 WebView 行为。联合验收需核对 Room 行、编辑分支、实际重启、两模式刷新、工具后续写、流式取消与重生成。未正常结束的流可能只保留临时文本。同 UUID 预填若被其他转换器改写且前缀无法识别，不猜测分界。未据此关闭其他续写问题。
- 不承诺修复失去原始脚本的旧双标志、已污染历史、隐藏行实际发送资格或第三方 JS 主动调用的全部语义。检查长文本和低端机显示耗时、真实 formatter、角色切换和插件来源仍需 Android 环境。
- F10 观察仅限合成状态栏。隔离请求删除规则后，标签可供显示规则生成 HTML，重复显示没有写变量。不能由此断定原始故障原因或关闭 F10。未调整独立的宏时序、缓存或脚本调度。
- [F09-R02](HD_4B.md) 保留为联合验收前专项。变量已持久化，宏执行记录仅在进程内，应用重启后历史宏可能再次执行。本轮未修改权威存储或执行记录寿命，进程内次数测试不覆盖该风险。
