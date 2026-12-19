# HD-U1 · 华灯 3.4.0 迁移评估

**建议满足条件后迁移，顺序放在 F06 之前。** 先在独立 HD-U2 候选中保护损坏会话、恢复生产链路夹具、验证后台工具与 Hook 的顺序，再决定是否接入正式分支。F06 要改提示注入消费，正好经过本次变化的输入变换、工具提示和发送路径。先在旧基线实现会重复做集成和验收。若 U2 不能证明数据安全，继续用 P2H 正式版，暂停迁移。

## 固定输入与可复核结果

2026-12-19 复核 MiaoWuNYA/rikkahub-sillytavern-android。远端 HEAD 指向 huadeng，二者均为 [0833c318216e4c52def96d7cdd1acb7376bd6684](https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/commit/0833c318216e4c52def96d7cdd1acb7376bd6684)。固定此提交，app/build.gradle.kts 为 3.4.0（256）。可见标签中没有 3.4.0，GitHub releases/latest 和公开列表最新正式版是 [v3.3.1-huadeng](https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/releases/tag/v3.3.1-huadeng)（2026-11-22，含 arm64-v8a APK）。仓库有 RELEASE_NOTES_3.4.0.md，不能据此认定已有正式 3.4.0 APK。未核实其他发行渠道。后续 HEAD 前移也不自动换目标。

我方输入为 P2H `13b315e61c533502fc975d476d227d34030471ef`，与 P2F 的生产树相同。实际 merge-base 为固定原基线 `dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158`。按各自从共同祖先的净差异计算，我方 54 提交、94 文件，上游 14 提交（含 3 个合并）、105 文件（29 新增、75 修改、1 删除，+7002/−409）。上游涉及 app 60、ai 18、common 10、mediagen 6、search 3、speech 2、web-ui 2、docs-site 1 及根目录文档 3。两边 */src/main/** 文件分别 42 和 83。末尾列出上游完整提交与文件清单。

本地执行以下只写 Git 对象的三方试合并，未更新正式分支、索引或远端迁移引用。以下行号来自含冲突标记的试合并树。

```sh
ours=13b315e61c533502fc975d476d227d34030471ef
target=0833c318216e4c52def96d7cdd1acb7376bd6684
base=$(git merge-base "$ours" "$target")
git diff --shortstat "$base" "$target"
comm -12 <(git diff --name-only "$base" "$ours" | sort) <(git diff --name-only "$base" "$target" | sort)
git merge-tree --write-tree "$ours" "$target"
```

## 四个交集文件与语义风险

|文件（相对 app/src/main/java/me/rerere/rikkahub）|Git 结果|U2 必须保留或处理|
|---|---|---|
|data/ai/GenerationLoop.kt|唯一内容冲突，generateText 参数区 147–153 一处|双方均在 maxTokensOverride 后加参。保留 generationHooks、headless=false 和末位 onFinalReply，调用点使用具名参数，检查尾随 lambda 与位置参数|
|service/ChatService.kt|自动合并|后台 2084–2094 同时传 Hook、最终回调和 headless=true。验证前后台同工具集、后台拒答和事件去重|
|data/repository/ConversationRepository.kt|自动合并|分支写未套 Unicode 保护，跳过坏节点后整表替换有丢行风险，阻塞正式迁移|
|ui/components/message/ChatMessage.kt|自动合并|保留 node.id#message.id 及分段子索引，检查思考块拆分、正则与 HTML 实例身份|

### 最高风险 · 数据完整性

- 上游在节点、建议、配置、FTS 等写入点替换落单 UTF-16 代理字符为 U+FFFD。正常代理对保留。读取 decodeNodeMessages 在 SerializationException 后尝试拆回 SQLite 吞并的引号或反斜杠，失败则跳过该节点。并未保证 UUID、空分支列表、越界 selectIndex 等其他异常都可恢复。
- 试合并树 327–334 的我方 saveBranchData 仍直接编码 node.messages。正常全量保存 622–630 已有 replaceLoneSurrogates。U2 应统一节点编码，并保留按 chat + node UUID 更新、影响行数为一、会话锁和事务。对非法字符验证写后内存与重读的一致性。
- 例：A、坏 B、C 读成 A、C。C 的 UUID 没变，楼层从 2 压到 1，旧数组、选中 Swipe、分支变量及事件索引可能错配。337–357 的 replaceRows 先删除该会话全部节点再按列表重写。后台 updateIfUnchanged 即使比较 updateAt 和节点，两次读取若都省略 B 仍可能相等，无法证明原始行完整。这是可达风险，未实测用户库丢失。
- U2 应显式返回不完整读取状态及原始节点身份，覆盖跳行和分页异常。对不完整会话先阻止全量替换、后台提交、按楼层迁移与不确定写回，保留原行和可恢复提示。只有验证过身份和分支映射才允许写入。不得猜测坏行对应的变量、自动删行或用压缩后的序号补齐。测试首中尾坏行、跨 64 行分页、可修复/不可修复 JSON、合法 emoji、孤立代理、越界 Swipe、切换分支后重启、并发分支写与后台旧快照。逐项比较数据库原始行、UUID、顺序、selectIndex 和变量。

### 生成与请求

- 上游后台取消过滤 HITL 工具，前后台使用一致定义。两处提示拼装跳过空工具说明、删除 ask_user 条件提示，减少前缀分叉。对同模型、相同上下文比较工具顺序、schema、系统文本与换行，区分真正的动态差异。不能据本地字节一致声称远端缓存命中。
- headless 分支须在 mustWaitForUser 和自动批准前拒绝 ask_user 并回填拒绝结果继续下一步。前台仍 Pending，其他工具遵守原审批。拒绝工具并不等同 Hook 中止。核对 512 行 onFinalReply 仅对非空、发生变化且不含待执行工具的最终回复触发。多步、重试、取消、后台写回失败不得重复产生 message_received 或变量落盘。
- 1036 行 assembled.transforms 先于 1092 行 HookRequest。Transformer.kt 检测到 InputMessageTransformer 才在折叠前过滤发送副本。CustomThoughtRequest 默认关闭，启用且排除时每条助手消息仅移除第一处完整非空、大小写匹配的字面标签对，不遍历工具或原生 Reasoning。验证无输入变换器、缺闭合、多段、流式、原生思考隐藏、重试及 Hook 再插入标签。须明确过滤发生在 Hook 前，不能据此保证 Hook 后再产生的同类文本也被排除。历史原文保持不变。
- ChatMessage 分组加入独立思考卡，加载中处理可见标签，非加载路径经过 rememberStRegexedText 再处理标签。StRegexedText 暂停残余思考块剥离，显示、导出、输入过滤和 TTTF 应分别取证。F08 需以显示/发送、角色、深度、流式完成状态为维度验证，避免同一规则重复执行，检查 UpdateVariable、JSONPatch、MVU 占位符与 HTML 标签交错。
- GenerationHookProjection 可编辑范围继续限定文本和 temperature、top_p、top_k、max_tokens，保留工具序列、角色、元数据、非文本部分、受保护来源以及失效回退。保留 P02 对任意 Transformer 将插件内容传播至已有 UUID 的限制。新增模型参数不能简单映射进可写字段。
- NovelAI 为 ApiKey 子类，区分 textBaseUrl 和媒体地址。其 /oa/v1 文本请求可能将非流式调用转为 SSE 聚合，解码新增 choices.text 分支。分别验证 delta、message、text、空响应、截断、取消与错误帧。另覆盖常规 OpenAI Chat/Responses、ChatGPT/Codex 客户端版本、Gemini thinkingLevel/xhigh 与 budget 回退、Claude、强制 HTTP/1.1 的重启生效。用本地模拟端点和序列化快照，禁止真实计费调用。媒体和搜索单测单列，勿把 OpenAI 夹具结果外推至全部 Provider。

### 已验收范围与回归门槛

|专项|风险|U2 复验|
|---|---|---|
|F01 世界书|低，主解析器未直接变化|comment/name、[initvar]、实际组装和提示可见性|
|F02 绑定和事件|中，后台和切换仍共享宿主|同助手跨会话、A→B→A、旧监听拒绝、顺序及代次|
|F03 变量和 Swipe|高，坏节点、分支写及旧数据迁移|上述原始行矩阵，重启、备份恢复、历史计数与身份逐项核对|
|F04 原生事件|高，后台拒答和最终回复边界|流式、工具循环、重试、主动消息、切换及取消，核对事件身份和次数，保留原 COMPAT 验收边界|
|F05 生成 Hook|高，唯一文本冲突且测试依赖变化|同步异步、改写、占位清理、原文保护、过期拒绝、主动中止零调用、手动取消、HTTP/SSE 及脱敏|
|P2B、P2D|中，CSS、测量文件未直接改，消息分组及列表变动|DPR 1/2/3、旋转分屏、初高 220px 对照、GPU 限高、全屏、脚本一次，按原设备密度复核|
|P2F|中，面板调度和挂载未被上游直接修改|真实调度器 T01–T15，COMPAT、NATIVE、整页模式，冷启动、首次开场白、滚动返回及快速切换。旧缓存回调和超长滚动仍独立保留|

### 夹具试编与发行边界

在独立临时目录导出试合并树所需 Kotlin 目录与 F05 工具，仅去掉一处冲突的标记行，保留两侧参数。运行原 tools/st-runtime/f05/compile.sh，退出 1。ProviderSetting、ChatCompletionsAPI 缺 NovelAIModels、NovelAIProtocol、logResponseContent，Transformer 缺 withoutCustomThoughtForRequest 和设置替身的 customThought。此结果证明独立夹具需适配，未推断 Gradle 应用编译失败。U2 补入真实 common/novelai 依赖、RequestLog、CustomThoughtParser/Request/Settings 和必要平台替身，禁止空实现绕过过滤。未运行合并版 HTTP、Android 或真机测试。

AppDatabase 仍为 34，schema identityHash `22de108f89f9fcd4880cc27f032991cf`，schema、迁移及 Manifest 无直接差异。DataSourceModule 的改动为可选 HTTP/1.1。备份主路径未见直接结构迁移，但导入器、导出显示、FTS、设置和新 Provider 序列化均需验证。用隔离副本做原版备份→新版本恢复→导出→再次恢复，验证外部变量文件、设置、插件、登录保险库、附件及分支数据。新类型可能无法由旧版解码，先保全升级前备份，不能把降级安装视为回滚保障。

上游 Gradle 将签名因子校验移至任务图就绪阶段，针对有签名口令的 Release。原生校验保持，保留官方实现。不要直接套用 P2G 的旧 Gradle 文件。未来单独批准构建后只在测试分支移植手动工作流，沿用独立包名 me.rerere.rikkahub.huadeng.debug 和原固定测试证书，验证 254→256、同包同签、Provider、存储、R8、Baseline Profile 和 DEX。用真实 P2G 作对照，重新核定 DataSourceModule 等来源差异，不能删验证。官方 APK 和测试包隔离，本轮没有新 APK 或覆盖结论。

## HD-U2 建议执行顺序

1. 获批后从 P2H 建独立候选，合入固定 SHA，保留双亲和已审查历史。避免从构建分支迁入或重放全部 54 个提交。先解决单一签名冲突，复核三处自动合并，限定其余差异。
2. 单独提交坏行保护与一致编码，先构造失败样本，再验证前后台和备份矩阵。缺行可写、错误分支更新或旧代次写回均阻止推进。
3. 适配夹具并恢复原 Node 118、独立 Kotlin 60 和新增专项。跑上游 CustomThought、NovelAI 等单测，F05 本地 HTTP、P2B、P2D、P2F 生产探针和 git diff --check。对照 P2H 保存结果，不能用模型替代生产链路。
4. 源码审查通过后另行安排测试 Release 与产物审查，隔离数据复验升级，再做P2H 已测六项（T06 未测试）和 F01–F05 验收。通过后才提请正式迁移。若失败，保留 P2H，不推迁移候选到正式分支。
5. 迁移稳定后再做 F06 动态注入消费，明确扫描、输入变换与 Hook 次序。F07 先统一会话变量读写，F08 拆分正则作用域，再做依赖 F07 的 F09 命名宏与依赖 F07–F09 的 F10 更新时序。上游变化没有证明这些问题已修复。

## 上游清单

按 git log --reverse 列出全部 14 个提交。

```text
d9abf9cb040736b7ef7a783bae43037731b4cebb feat: add global custom thought tag display and request filtering
2f8bb91e0059128905276c43dbbb7cee0fc7217a test: isolate pure parser checks and provide rendering settings
db4a1a9b4856c9432ce7329eb7b2cdfc1b42606a fix: preserve custom thought expansion when hiding native reasoning
bc48688a502001304d533f4f50a7d8b6a0d2d54e feat(novelai): 新增 NovelAI 共享协议引擎、Opus 免费保护与串行节流器
59b129167854f4abad631731b1669ee16b02a134 feat(novelai): 接入原生 NovelAI 文本(/oa/v1)与生图 Provider 及 MediaGen 适配器
cecb612810bce248a405c15121fd25301cb24043 feat(novelai): 新增 NovelAI 设置页、协议逃生舱、串行连通测试与聊天生图工具
ed65644788e6fe1b0d187dc7801c335a6d09b284 docs(mcp): 添加 Floo 远程 MCP 服务器示例
5b8d4d2c48c8ab018f944f3b0ea1c57b56a67383 fix(构建): 签名因子校验只在 release 构建时执行
a91ed3d8f2b6621e111a3286434282f24f43378f Merge remote-tracking branch 'pr/33' into huadeng
8d89727a381c3e02dd8675e7eef02ec52510bc55 Merge remote-tracking branch 'pr/24' into huadeng
e0e918a6a566c22713aa11def45f559afe014a1f Merge remote-tracking branch 'pr/30' into huadeng
f21971d54c7ecdc100e05f8b823d46f1be01118d fix(huadeng): 主动消息与前台共用工具集，修复上游前缀缓存 (#28)
4790cf0910736814fe4aa18754bcf735a05cd832 feat: 合入上游 3.3.2~3.4.0 的修复、模型兼容与小特性
0833c318216e4c52def96d7cdd1acb7376bd6684 chore: 版本号对齐 3.4.0 / 256，补充更新日志
```

<details>
<summary>全部 105 个文件的净变化（增加行数、删除行数及路径）</summary>

```text
11	2	DIVERGENCE.md
0	20	RELEASE_NOTES_3.3.2.md
49	0	RELEASE_NOTES_3.4.0.md
4	0	ai/build.gradle.kts
3	0	ai/src/main/java/me/rerere/ai/provider/ProviderManager.kt
1	0	ai/src/main/java/me/rerere/ai/provider/ProviderQuota.kt
83	0	ai/src/main/java/me/rerere/ai/provider/ProviderSetting.kt
1	1	ai/src/main/java/me/rerere/ai/provider/providers/chatgpt/ChatGPTProvider.kt
3	2	ai/src/main/java/me/rerere/ai/provider/providers/claude/ClaudeProvider.kt
32	29	ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt
5	3	ai/src/main/java/me/rerere/ai/provider/providers/google/InteractionsAPI.kt
395	0	ai/src/main/java/me/rerere/ai/provider/providers/novelai/NovelAIProvider.kt
280	45	ai/src/main/java/me/rerere/ai/provider/providers/openai/ChatCompletionsAPI.kt
56	16	ai/src/main/java/me/rerere/ai/provider/providers/openai/ChatCompletionsStreamDecoder.kt
14	3	ai/src/main/java/me/rerere/ai/provider/providers/openai/OpenAIProvider.kt
20	4	ai/src/main/java/me/rerere/ai/provider/providers/openai/ResponseAPI.kt
16	1	ai/src/main/java/me/rerere/ai/registry/ModelRegistry.kt
4	3	ai/src/main/java/me/rerere/ai/util/FileEncoder.kt
5	0	ai/src/main/java/me/rerere/ai/util/RequestLog.kt
509	0	ai/src/test/java/me/rerere/ai/provider/providers/novelai/NovelAIProviderTest.kt
22	8	ai/src/test/java/me/rerere/ai/util/FileEncoderExifTransformTest.kt
17	6	app/build.gradle.kts
5	0	app/proguard-rules.pro
115	0	app/src/androidTest/java/me/rerere/rikkahub/ui/components/message/CustomThoughtUiTest.kt
6	0	app/src/main/assets/icons/novelai.svg
60	0	app/src/main/java/me/rerere/rikkahub/data/ai/CustomThoughtParser.kt
21	0	app/src/main/java/me/rerere/rikkahub/data/ai/CustomThoughtRequest.kt
28	5	app/src/main/java/me/rerere/rikkahub/data/ai/GenerationLoop.kt
1	1	app/src/main/java/me/rerere/rikkahub/data/ai/TranslationHandler.kt
4	1	app/src/main/java/me/rerere/rikkahub/data/ai/tools/ConversationTools.kt
10	0	app/src/main/java/me/rerere/rikkahub/data/ai/tools/LocalTools.kt
159	0	app/src/main/java/me/rerere/rikkahub/data/ai/tools/NovelAIImageTool.kt
8	0	app/src/main/java/me/rerere/rikkahub/data/ai/tools/WorkspaceTools.kt
1	1	app/src/main/java/me/rerere/rikkahub/data/ai/transformers/OcrTransformer.kt
6	1	app/src/main/java/me/rerere/rikkahub/data/ai/transformers/Transformer.kt
5	0	app/src/main/java/me/rerere/rikkahub/data/datastore/DefaultProviders.kt
2	0	app/src/main/java/me/rerere/rikkahub/data/datastore/Settings.kt
2	0	app/src/main/java/me/rerere/rikkahub/data/db/fts/MessageFtsManager.kt
20	0	app/src/main/java/me/rerere/rikkahub/data/model/CustomThoughtSettings.kt
32	6	app/src/main/java/me/rerere/rikkahub/data/repository/ConversationRepository.kt
2	1	app/src/main/java/me/rerere/rikkahub/data/repository/NodeFavoriteAdapter.kt
3	1	app/src/main/java/me/rerere/rikkahub/data/sync/importer/ChatboxImporter.kt
1	0	app/src/main/java/me/rerere/rikkahub/data/sync/importer/CherryStudioProviderImporter.kt
10	0	app/src/main/java/me/rerere/rikkahub/di/DataSourceModule.kt
9	2	app/src/main/java/me/rerere/rikkahub/plugin/loader/PluginLoader.kt
4	2	app/src/main/java/me/rerere/rikkahub/service/ChatService.kt
18	4	app/src/main/java/me/rerere/rikkahub/ui/components/message/ChatMessage.kt
23	3	app/src/main/java/me/rerere/rikkahub/ui/components/message/ChatMessageCot.kt
54	0	app/src/main/java/me/rerere/rikkahub/ui/components/message/CustomThoughtCard.kt
26	6	app/src/main/java/me/rerere/rikkahub/ui/components/message/tools/WorkspaceToolUIs.kt
122	0	app/src/main/java/me/rerere/rikkahub/ui/components/richtext/CodeTextField.kt
0	30	app/src/main/java/me/rerere/rikkahub/ui/components/richtext/HighlightCodeBlock.kt
10	22	app/src/main/java/me/rerere/rikkahub/ui/components/richtext/StRegexedText.kt
5	3	app/src/main/java/me/rerere/rikkahub/ui/pages/assistant/detail/AssistantBasicPage.kt
12	3	app/src/main/java/me/rerere/rikkahub/ui/pages/assistant/detail/AssistantLocalToolPage.kt
12	7	app/src/main/java/me/rerere/rikkahub/ui/pages/assistant/detail/AssistantPromptPage.kt
5	3	app/src/main/java/me/rerere/rikkahub/ui/pages/assistant/detail/AssistantRequestPage.kt
17	13	app/src/main/java/me/rerere/rikkahub/ui/pages/assistant/detail/PropertyEditor.kt
10	4	app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatList.kt
2	0	app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatSlashHost.kt
3	0	app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ConversationExport.kt
3	1	app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ConversationSystemPromptCard.kt
6	0	app/src/main/java/me/rerere/rikkahub/ui/pages/mediacreation/MediaCreationCommon.kt
109	0	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/CustomThoughtSettingsEditor.kt
7	1	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/SettingHuaDengPage.kt
1	0	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/SettingMediaPage.kt
23	0	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/SettingModelPage.kt
8	0	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/SettingPreferencesGeneralPage.kt
99	1	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/SettingProviderDetailPage.kt
2	0	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/SettingProviderPage.kt
54	23	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/SettingSearchDetailPage.kt
102	3	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/components/MediaGenerationProviderConfigure.kt
468	0	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/components/ProviderConfigure.kt
227	106	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/components/ProviderConnectionTester.kt
1	0	app/src/main/java/me/rerere/rikkahub/ui/pages/setting/components/QuotaQueryOption.kt
4	2	app/src/main/java/me/rerere/rikkahub/utils/AIIconMatcher.kt
46	0	app/src/main/java/me/rerere/rikkahub/utils/SurrogateUtils.kt
48	0	app/src/main/res/values-zh/strings.xml
48	0	app/src/main/res/values/strings.xml
173	0	app/src/test/java/me/rerere/rikkahub/data/ai/CustomThoughtTest.kt
6	1	app/src/test/java/me/rerere/rikkahub/data/model/LocalToolOptionSerializationTest.kt
169	0	common/src/main/java/me/rerere/common/novelai/NovelAIAnlasGuard.kt
456	0	common/src/main/java/me/rerere/common/novelai/NovelAIModels.kt
475	0	common/src/main/java/me/rerere/common/novelai/NovelAIProtocol.kt
172	0	common/src/main/java/me/rerere/common/novelai/NovelAIRequestPacer.kt
205	0	common/src/main/java/me/rerere/common/novelai/NovelAIResponseDecoder.kt
84	0	common/src/main/java/me/rerere/common/novelai/NovelAISubscription.kt
99	0	common/src/test/java/me/rerere/common/novelai/NovelAIAnlasGuardTest.kt
323	0	common/src/test/java/me/rerere/common/novelai/NovelAIProtocolTest.kt
187	0	common/src/test/java/me/rerere/common/novelai/NovelAIRequestPacerTest.kt
112	0	common/src/test/java/me/rerere/common/novelai/NovelAIResponseDecoderTest.kt
12	0	docs-site/extensions/mcp.md
16	0	mediagen/src/main/java/me/rerere/mediagen/provider/MediaGenerationCapabilities.kt
3	0	mediagen/src/main/java/me/rerere/mediagen/provider/MediaGenerationManager.kt
46	0	mediagen/src/main/java/me/rerere/mediagen/provider/MediaGenerationProviderSetting.kt
195	0	mediagen/src/main/java/me/rerere/mediagen/provider/providers/novelai/NovelAIMediaGenerationProvider.kt
5	0	mediagen/src/test/java/me/rerere/mediagen/provider/MediaGenerationCapabilitiesTest.kt
150	0	mediagen/src/test/java/me/rerere/mediagen/provider/providers/novelai/NovelAIMediaGenerationProviderTest.kt
253	0	search/src/main/java/me/rerere/search/KimiSearchService.kt
10	0	search/src/main/java/me/rerere/search/SearchService.kt
101	0	search/src/test/java/me/rerere/search/KimiSearchServiceTest.kt
71	4	speech/src/main/java/me/rerere/asr/providers/OpenAIRealtimeASRController.kt
33	0	speech/src/test/java/me/rerere/asr/providers/PendingTranscriptionTest.kt
26	5	web-ui/app/components/markdown/markdown.tsx
1	0	web-ui/app/types/settings.ts
```

</details>
