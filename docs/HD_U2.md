# HD-U2 · 华灯 3.4.0（256）迁移候选

**最新修订见 [HD-U2.1](HD_U2_1.md)。** 旧版稀疏历史须经完整检查和用户确认方可整理。救援不再按正常返回判定删除成功。后台条件保存保留，修订版 DataLossPreventionTest 4/4 通过。已补文件 SQLite 故障回滚和长历史对照。Android、Room 及真实备份恢复仍待验，暂不批准正式升级。

## U2 原始候选记录

以下结果对应 `2da12e3bbf6702e0c7d4b4eae736966678da89b8`，保留修订前证据。

**2026-12-19，review/hd-u2，供独立源码审查。正式升级验收未通过。** 合并后可复现的坏行丢失和错层已在文件型 SQLite 夹具中阻断。Android 应用、Room 驱动、实际备份恢复及设备升级仍待验证。另有一项 P2H 已存在的源码断言失败。保持正式版 P2H，本轮未构建 APK、调度工作流、改密钥、创建 PR 或开始 F06。

## 历史及差异

|位置|实际提交|
|---|---|
|正式起点 fix/mvu-compat|`13b315e61c533502fc975d476d227d34030471ef`|
|共同祖先|`dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158`|
|快进纳入 [U1 文档](HD_U1.md)|`28763c43890439c5d85aa222b1b09c797cbf3841`|
|更正 P2G 人工记录，也是合并第一亲|`1645e45d17867b379dd9d0aeec8e8e6585038f6a`|
|MiaoWuNYA 固定目标，也是第二亲|`0833c318216e4c52def96d7cdd1acb7376bd6684`|
|正常双亲 merge|`50f4428c037510fad6dea9c01c518fe9553f5db8`|
|数据保护、Gemini 处理、测试、收紧删除授权|`0c8fb415f`、`448995ab6`、`1ae3a4a6a`、`95a7aee88`|

相对正式起点，合入上游 14 个提交，原始清单见 U1。以最终代码提交 `95a7aee880f5216ce339bf9f96b6d1957e8b78f3` 为准，不计末次交接文档，相对 P2H 为 133 文件 +8005/−523，含 94 个 src/main 文件。相对固定上游为 109 文件 +11796/−2377，含 48 个 src/main 文件，主要是既有 MVU、P2 修复与本次保护。未重放旧修复，未纳入构建分支。

**P2G 人工验收更正**　T01–T05、T07 通过，T06 未测试。主要修复结论不变。缓存恢复后的旧高度回调所有者继续暂缓，无需补测。P2F 自动化 T06 是独立的旧代次回调测试。

## 四个交集及行为

|生产文件|迁移处理|
|---|---|
|GenerationLoop.kt|唯一文本冲突在 generateText 参数区。保留 generationHooks、headless 默认 false、末位 onFinalReply。沿用前后台工具集、过滤空工具说明、去掉按工具存在性拼的提示行。后台 HITL 拒答优先于 Pending 和自动批准，拒绝结果送回模型继续。|
|ChatService.kt|自动合并后审查后台路径，显式传 headless=true、generationHooks 和 onFinalReply。普通生成仍传事件终结回调。前台 ask_user 等待用户，后台无需审批界面。另加会话来源、保存、失败处理。|
|ConversationRepository.kt|自动合并结果会丢行。用严格读取和事务内复查替代跳过，统一完整保存和分支保存的代理字符处理。|
|ChatMessage.kt|保留 node.id#message.id 和下游分段身份。相对目标仅 messageKey 一行不同。接纳思考卡分组及显示处理。ChatList 上游音量键监听改用 LocalActivity 和当前设置、边距。|

F01 初始化识别与 F02 RuntimeBinding 未改，继续覆盖 initvar、会话切换、过期绑定拒绝。F03 的楼层迁移仍要求会话、原快照摘要及节点和消息 UUID 对照，未获证明的旧变量保留。F04 沿用原生事件、去重和保存后交付。终止性完整性失败丢弃未提交事件，恢复后提升内存代次，拒绝旧快照。F05 保留组装和输入变换后的异步 Hook、可编辑字段白名单、受保护来源及元数据、超时和失效回退、中止与取消，工具轮次和最终回复语义不变。后台拒答与 Hook 中止分开验证。保留 P02 任意 Transformer 跨已有 UUID 传播插件内容的限制，未扩大 COMPAT 真机验收范围。

## 数据完整性

### 复现与修复

在 merge 提交中，ForeignBackupCompat.decodeMessages 可在底层反序列化失败后返回空列表或丢弃单个 Swipe。外层 catch 不一定能进入修复分支。转换 Conversation 时再过滤空节点，分页异常还会直接跳过一页。完整替换先删后插会永久固化压缩后的顺序。

1. ConversationRepository 在事务中查行数，按 64 行分页，核验每页长度、会话归属、从零连续的 node_index、节点及消息 UUID、分支非空、selectIndex 有效、最终数量一致。NodeIntegrity.kt 先检查原始 id，避免反序列化默认生成新身份。任一失败保留原行，抛 IncompleteHistory，携带会话、可定位的位置及节点身份。取消继续抛出。读者不会得到部分 Conversation。
2. 只有完整读取和确认新会话的路径授予内存 historyOwner。摘要、初始占位和反序列化对象不能凭消息数量取得覆盖权限。ChatVM 在不完整时报告保留备份和恢复提示，停止旧变量迁移和 ready 发布。ChatService 保留 session 锁、contentTrusted、messageEpoch、助手一致性和删除意图检查。正常更新禁止缩短，仅明确且实际缩短时传递权限。事务内再次完整校验原行，插入 UUID 冲突时回滚，避免 REPLACE 删除其他会话的节点。
3. saveBranchData 校验原会话及目标 Swipe 身份顺序，仅允许首楼 pending 开场白按原首消息展开。按会话和节点 UUID 更新，要求恰好一行。批次失败回滚，完整性错误停止自动重试，不释放未落库事件。后台 updateIfUnchanged 在同一事务比较来源、助手、时间、完整节点、原前缀身份及选择，单独变量变更即使未改 updateAt 也会拒绝旧提交。救援预览仍可宽松读取，单条删除回退重新严格读取，按双 UUID 删除并保持原选中项或选首项。用户明确清空整个会话的入口仍保留。
4. 完整与单分支写统一在序列化后将孤立代理字符转为 U+FFFD，保留正常代理对。发布前对受影响消息做同样规范化，避免每个流式块重复处理。仅当 JSON 解析失败时尝试拆回 SQLite 吞并的引号或反斜杠，多处候选或仍无法完整解码时拒绝。无法还原已丢的字符本身，也不能识别所有语法合法的历史损坏。
5. 默认备份继续以 VACUUM INTO 原样保全数据库，可用于保留损坏原件。恢复只在暂存库迁移及结构对齐，前后核对所属会话、节点、顺序、选择、Swipe ID 序列及总数，拒绝孤儿行，取消清洗后静默丢弃不可读消息。11→12 原迁移会生成新节点 ID，该路径比较其余身份。旧工具节点合并等改变身份的迁移可能被保守拒绝。兼容导出在降级前后核对清单，其格式原本就裁掉本地专有内容，不能用作无损备份。保留未转换的本地原件。

### 可复核结果

`tools/st-runtime/u2/database.py` 从 merge 与当前仓库提取实际读写方法、转换表达式、旧宽松解码及备份清单。编译生产模型和 NodeIntegrity，以 SQLite JDBC 3.49.1.0 落临时文件。DAO/事务改接 JDBC，元数据、收藏和 FTS 为夹具边界。测试按行比较会话 ID、节点 UUID、索引、select_index 和完整 messages JSON，包含两个消息 UUID、文本与各自变量。

|场景|实际结果|
|---|---|
|修复前，67 行中破坏第 2 行 B|读取 66 行，保存后 B 消失，C 的原两分支一起移到索引 1。第二页抛错时旧读者返回 64/67。|
|修复后，14 组故障|索引 0、1、63、64、66 损坏，第二页短读或异常，负及越界选择、错误索引、空数组、坏分支、缺失或重复身份。每组都拒绝读、全量替换、后台提交、分支写和救援回写，原始行逐项不变。|
|身份及并发|拒绝无来源、跨会话、缩短或重排后台快照和过期变量快照。拒绝 Swipe 乱序、缺失，第二目标失败时首目标回滚。8 个并发任务经生产 saveMutex 串行更新，正常全量写、后台提交通过。|
|Unicode 和持久化|中文、emoji 保留，孤立高低代理规范化，合成已吞引号序列修复，多处歧义拒绝。关闭并重开数据库后 67 行、134 个分支及变量逐项一致。|
|恢复及失败处理|VACUUM 副本清单与原行一致，坏暂存行及孤儿校验失败，源库不变。完整性故障停止 flush，未授权恢复及过期内存快照被拒。|

这证明的是文件 SQLite、实际仓库方法和 JVM 逻辑。分页异常由 DAO 适配器注入，损坏序列直接写入样本，未模拟 Android 的 CursorWindow、实际 UTF-16 驱动损坏或进程重启。新增 `HistoryIntegrityRoomTest` 连接 AppDatabaseFactory、Room DAO、FTS、备份和隔离副本，当前环境无 Android SDK、模拟器或设备，未编译、未执行。完整 ZIP、不同版本迁移、WAL、附件及生产设置联合恢复仍待验证。严格读取可能阻止打开旧版异构记录，超大行也会拒绝写回。分支保存增加整会话扫描与解析，备份清单占用随分支数增长，需实测大历史性能。

## 思考链、Provider 和渲染

- 上游默认关闭自定义思考。存在 InputMessageTransformer 且启用排除时，在折叠输入变换器之前，仅从发送副本里移除每条助手文本第一对完整非空字面标签。请求 Hook 在此之后。没有输入变换器或 Hook 再插入标签时没有二次过滤保证。TTTF、原生 Reasoning 和工具分支保持各自边界。
- 显示先分组，隐藏原生思考不吞自定义卡和工具。流式未闭合时正文保留，加载中只处理可见标签，完成后正文经 rememberStRegexedText 再处理标签。上游暂停残余思考块强制剥离。联合测试确认 Hook 看不到已排除的思考，仍见 HTML 和 UpdateVariable，MVU 监听清理占位符，历史原文、身份、变量和修订号不变。复杂嵌套、同名 HTML 标签及显示规则交错留给 F08，不增加正则功能。
- 上游 InteractionsAPI 将旧模型 XHIGH 也映射到 xhigh，首次上游组 189/190。原 InteractionsApiTest 要求 2.5 Pro 为 high。按发布说明及现有注册表限制扩展档位至 Gemini 3/4，补测 2.5 MAX、3.8 XHIGH、4 MAX，复跑 190/190。GoogleProvider 其余预算逻辑沿用上游。
- 保留 NovelAI 原生文本地址、SSE 聚合、额度保护与节流。测试使用拦截器、合成响应和环回 HTTP，无真实模型、账号或付费 API。Codex 实际 listModels 请求校验 client_version=0.177.4，模拟 gpt-6.1、sol 可见及隐藏项，不推断线上开放状态。强制 HTTP/1.1 仅核实生产偏好分支及本地客户端协议，未验证 Android 偏好重启。
- P2B、P2D、P2F 的视口、matchParentSize、注册和调度核心文件未改。Chromium 和独立测量代码不能证明 Android 实际像素。缓存旧回调、超长滚动、PERF-02、eventOnButton、第三方脚本及正则问题继续保留。

## 回归记录

|范围|结果|
|---|---|
|Node 全量|118/118。最终复跑前有一项保存顺序源码检查因普通写也传布尔参数而失败。仅实际删除使用显式缩短权限后通过，原断言未改。|
|独立 Kotlin|60/60，RuntimeBinding、TavernMessageData、TavernEvents、GenerationHooks。|
|上游及扩展 JVM 测试|190/190，含 CustomThought、NovelAI 协议与保护、OpenAI Chat/Responses、流式解码、Claude、Google、ChatGPT/Codex。另有 PendingRestore 和 Session 17/17，模型注册及新 Codex 请求 14/14。|
|浏览器与生产 F05|MVU 生成和重生成、B15 过期拒写、P02 回执通过。前台 Pending、后台 Denied 后两次调用结束，工具名及提示前缀一致。HTTP/1.1 JSON 和 SSE、重试、异步改写、工具与审批、监听失败及失效回退、取消和中止零调用通过。|
|P2B / P2D / P2F|DPR 1/2/3 逻辑高 800 均为 800 CSS px，中心 400，配置切换 360、480 后恢复。首次 220px，86→667 对应 237→1834px，932→931 对应 2563→2560px，超限 4095px。T01–T15 通过，含旧版预期失败及 T09 已知限制。Chromium 6 个样本各跑内嵌和全屏，脚本各一次。|
|额外 DataLossPreventionTest|**3/4，保留失败**。原测试按字符串要求 proactive 服务调用 `conversationRepository.updateConversation(updated)`。相同检查在上游 4/4，P2H、合并点及候选各 3/4。我方既有实现改用 `updateIfUnchanged(base, nodes)`。未删除原断言，未退回无条件写。上述文件数据库用例单独验证了新旧快照。U2.1 已按实际生产调用链修订四项契约并加入行为验证。|
|未执行|Android Gradle 全工程、Room 仪器测试、真实设备、正式签名和 APK 核验。独立夹具仅替代平台、媒体编解码和部分设置外壳，使用真实过滤、消息序列化及 Provider。未覆盖整个 Settings、媒体生成及搜索模块。|

在仓库根目录准备 JDK、Node、Playwright/Chromium、Python 及可写临时目录，按下列命令复核。P2D 需要既有 AndroidX 源码缓存或可访问 Google Maven。U2.1 起 u2/test.sh 一并执行修订后的 capability.DataLossPreventionTest。

```sh
export F05_LIB="$PWD/../lib" F05_OUT="$PWD/../u2.jar" COMPOSE_SOURCES="$PWD/../compose"
export MVU_TEST_CP="$F05_OUT:$F05_LIB/*"
mkdir -p "$COMPOSE_SOURCES"
bash tools/st-runtime/f05/fetch.sh
bash tools/st-runtime/f05/compile.sh
bash tools/st-runtime/u2/test.sh
python3 tools/st-runtime/u2/database.py
node --test --test-isolation=none tools/st-runtime/*.test.mjs
node tools/st-runtime/mvu-browser.cjs
node tools/st-runtime/mvu-browser.cjs --f05
python3 tools/st-runtime/p2b-viewport.py
python3 tools/st-runtime/p2d/layout.py
python3 tools/st-runtime/p2f/run.py
node tools/st-runtime/p2a-browser.cjs --layout
git diff --check 13b315e61c533502fc975d476d227d34030471ef HEAD
git diff --check 0833c318216e4c52def96d7cdd1acb7376bd6684 HEAD
```

## HD-U3 前置条件

1. 独立审查合并、完整性限制和旧断言结果。对两条基线的 git diff --check 均通过。相对固定上游，Gradle、Manifest、原生校验、Room schema、迁移和工作流无差异。Room 34，identityHash `22de108f89f9fcd4880cc27f032991cf`，本次无需新迁移。库名 rikka_hub、归档 rikka_hub.db、settings.json、附件目录及随 applicationId 解析的 .fileprovider、.documents、.androidx-startup 保持。新 Provider 和显示设置有新增字段，不能依赖旧版读新备份。
2. 具备 Android 环境后编译生产与测试代码，跑 HistoryIntegrityRoomTest、DatabaseBackupTest 和迁移测试，用脱敏 P2G 副本完成备份→恢复→再导出→再恢复。关闭重启后逐项核对原始行、分支、变量、附件、设置、插件及账号存储。坏行、分页失败或提交冲突必须保留原件。任何无法解释的缺行、错层、错误身份或旧写覆盖均阻止推进。
3. 仅另获授权后独立建 U3 测试构建分支。保留上游 Release 任务图签名校验和原生安全机制，测试签名与官方隔离。对实际 P2G 核验 254→256、同包同签、Provider、存储、R8、Baseline Profile、DEX、来源及升级保留。不以降级安装代替原始备份。
4. 后续真机复用既有角色卡和历史，检查冷启动、直接切换、两个单消息开场白、历史栏、滚动返回、动态展开、A→B→A、思考显示和请求隔离。用本地端点复验正常生成、重生成、Swipe、变量、事件次数、前后台审批、中止及重启。批量结束导出一次日志。U2 不要求补做 P2G T06。
