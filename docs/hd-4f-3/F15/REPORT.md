# HD-4F.3 第二阶段 · F15 正则执行语义预调查

**建议先处理三类会改变结果或状态的问题。** 显式 `/regex` 误切开关，缺失命名捕获会在前序变量已写入后抛错，同名预设重导空数组会沿用旧规则。常规保存、显示、请求分层与已有消息的只读回放通过本轮回归。未发现需要推翻 F08–F10 的证据。未修改业务代码，未将调查材料加入 APK。

## 证据范围

- 华灯使用 [0393c01](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/0393c01f194389b06683143b9ade45ad5f4baa81)，未使用打包提交作业务基线。下文 Kotlin 文件均在 [生产目录](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/0393c01f194389b06683143b9ade45ad5f4baa81/app/src/main/java/me/rerere/rikkahub)。
- 上游固定 [SillyTavern release 1.20.2](https://github.com/SillyTavern/SillyTavern/tree/ee4bd4fd7bcafc58e35bbad0df2af8b8498859e4)，对照 F08 的 1.20.1 提交 591f1ebe607ef8939317be695b4c6235b98ae4fc。两版 [engine.js](https://github.com/SillyTavern/SillyTavern/blob/ee4bd4fd7bcafc58e35bbad0df2af8b8498859e4/public/scripts/extensions/regex/engine.js) 同一 Git blob 2b6bdc235816542c6348a558665804388f71e73b。调用位置按 1.20.2 标示，未假定两个版本所有调用者相等。
- **源码**表示静态调用链。**复现**表示运行生产函数或提取的代码段，详见[方法与限制](README.md)、[原版引擎](upstream.txt)、[华灯 JVM 与 HTTP](jvm.txt)、[附加断言](extra.txt)、[整页 JS](web.txt)。**待真机**表示真实设备、完整进程或第三方宿主中的结果尚未证实。全部使用 A、B、Nova、P 等合成数据。

## 一、哪些行为已经成立

累计验收依据为 docs/HD_4F_2_2.md、HD_4C.md、HD_4B.md、HD_4D.md 与 HD_4D_1.md。F08 的来源镜像与阶段选择、F09 的历史宏身份和请求去重、F10 及 4D.1 的提交期变量、捕获隔离与取消边界列为回归约束。下列三份文本继续分离。

|markdownOnly / promptOnly|保存时|显示时|请求时|
|---|---|---|---|
|否 / 否|替换后保存|读取保存值|读取保存值|
|是 / 否|不变|显示副本替换|不变|
|否 / 是|不变|不变|请求副本替换|
|是 / 是|不变|显示副本替换|请求副本替换|

[原版引擎 L334–378](https://github.com/SillyTavern/SillyTavern/blob/ee4bd4fd7bcafc58e35bbad0df2af8b8498859e4/public/scripts/extensions/regex/engine.js#L334) 与华灯 RegexStage.kt:4–11、RegexScriptEngine.kt:732–765 一致。两端按列表把上一个结果交给下一条。阶段内可以级联，跨阶段不把显示结果喂回请求。双标志的两个副本各执行一次符合设计。编辑需要 runOnEdit。

**复现**　F08 原断言与四套相关 JUnit 均通过（JUnit 共 27 项）。四种来源 × 四种标志，正文和用户位置均检查。普通 `/A/g → AA` 落库投影为 AA，两次显示和回环请求仍为 AA。状态栏样本保存 BODY 加 status 标签，显示含 HP 7 的 HTML，请求只剩 BODY。流式和非流式、普通生成、重生成、续写、工具两步、深度、镜像与旧行恢复通过。这里的保存指消息对象和序列化回读。

## 二、调用链与作用域

|入口|原版|华灯基线与判定|
|---|---|---|
|用户|[script.js](https://github.com/SillyTavern/SillyTavern/blob/ee4bd4fd7bcafc58e35bbad0df2af8b8498859e4/public/script.js) 6130–6137，位置 1 后 substituteParams|ChatService:802–804、RegexOutputTransformer:113–174，提交规则后求值显式用户宏。位置 1 独立。|
|AI 与开场白|script.js:6737、8108–8113，位置 2。扮演用户选 1|ChatService:261–279、618–647，先清理标签、提取思考和图片，再完成正文 2。新开场白用专门求值器。已有开场白重看与重新创建需分开。|
|思考|[reasoning.js](https://github.com/SillyTavern/SillyTavern/blob/ee4bd4fd7bcafc58e35bbad0df2af8b8498859e4/public/scripts/reasoning.js) 430、1221，script.js:1927–1958、4752–4777，位置 6|已分离 Reasoning 部件走 6。实际混合输入 A/A 得 B/R。导入 ST 的仅 2 不扩到 6、3。原生 stSourceId=null 的助手规则按历史兼容同时映射 2、6、3，见 TavernRegexScriptMapping:18–42。勿一刀切删除兼容行为。|
|STscript|[slash-commands.js](https://github.com/SillyTavern/SillyTavern/blob/ee4bd4fd7bcafc58e35bbad0df2af8b8498859e4/public/scripts/slash-commands.js) 5275、5952、6179、6255，/send 走 1，/sendas 与 /sysgen 走 3，普通 /sys 创建 narrator|StSlashExecutor:300–347、508–525。ChatService:858–883、1034。先解析管道和参数，用户斜杠仍选 1，助手斜杠选 3，/sys 为 SYSTEM。实测 U、S。位置 3 不是所有命令输入的通用过滤器。显式 /regex 另见 D01。|
|显示|script.js:1927–1961，formatter 前后夹正则，narrator 为 3|ChatList:367、458 → ChatMessage:387–405 → StRegexedText:523–652，先只读显示宏再正则。ChatMessageReasoning:134–137 另走 6。ChatPage:695–711、1106、2125 的 CONVERSATION 用 RegexVisualTransformer 生成副本。整页助手显式 JS 方法是第三方可调用路径，不能据此推断自动消息被处理两次。|
|请求|script.js:4663–4778，形成 coreChat，首行先参数展开，正文后附文件，思考按限额另加。world-info.js:5448 为位置 5|GenerationLoop:758、1088 保留 limitContext 后历史 UUID。RegexRequestTransformer:221–249 先改副本，后续世界书激活内容按 5、PlaceholderTransformer:452–541、模板和钩子各司其职。推理是否最终发到网络受供应商序列化影响。|

**深度**　两端边界包含端点，数字 minDepth ≥ −1、maxDepth ≥ 0 才约束，未知深度不筛。提交一般无深度，编辑另看 runOnEdit。原版显示统计之后非 is_system 行，华灯 regexDepths:18–29 从尾行向前，只算非合成、非检查点的 USER/ASSISTANT。隐藏行可有显示深度，不占下一格且跳过请求正则。普通末行 0，续写末行 −1。合成两行 user A、assistant A 配置 REQUEST [0,0]，两端均得 [B,A]。原版 narrator、工具展开、隐藏行发送资格和宿主的 SYSTEM、工具部件并非一一对应。不得据此声称所有历史行的实际发包内容一致。

**宏时序**　原版 engine.js:391–465 在 findRegex 选择不展开、原样或转义宏，匹配后按引用取捕获、逐次展开 trimStrings 并字面删除，最后 substituteParams。上游探针只记录该回调输入，未执行完整酒馆变量系统。华灯 RegexScriptEngine:583–606、701–730 的普通替换与提交回调分开。MessageRegexes:86–128、MacroEngine:45–93 先识别配置模板，捕获只作为数据。显式可写变量表达式才执行。模型原文不是可执行模板。实测捕获 `{{incvar::injected}}` 可原样保存到 payload，injected 仍为空。单次 setvar 后可立即读到 A。显示和请求的变量读能力随渲染路径不同，历史正文的 PlaceholderTransformer:499–535 用来源身份、摘要及变量版本，并令 allowVarMutations=false。不得为了模拟原版而开放捕获内容二次执行。

## 三、生命周期与重复执行的判断

- **复现**　同一 UUID 已完成的内容再完成、显示和请求各 3 次，hits 保持 1。双标志替换含 incvar 重复三轮没有写入。旧消息改规则后读取仍是原保存值。工具循环和原两部件历史续写投影没有重放写宏。
- **源码与复现**　GenerationLoop:426、493–509 在完成写入前检查许可和取消，工具新步会再次进入完成阶段。RegexOutputTransformer:156–201 对同 UUID、同索引同类型的旧前缀只处理后缀，新部件另算。A 首次得 X1，续 A 后 X1X2，重新完成一个无旧前缀的原始输入得 X3。最后一次是新的完成调用，不能证明一次生成自动重放。跨前缀 `/AB/g → K`，旧 A 续 B 得 AB，新整段得 K。保留不重写历史的策略。
- **源码**　ChatService:1143–1174 重生成排除目标助手行。ChatSlashHost:519–563、ChatService:3595–3617 切到已有 Swipe 只选分支，右端越界才可能触发生成。原版 script.js:10419–10640 也区分加载已有分支和新生成。切回分支不会自动撤销历史会话级变量。真机应把选择、越界、新生成、强停回放分开计数。
- **风险**　同 UUID 的替换部件若不再以旧串开头，当前跳过。索引或类型改变时可能作为新部件处理。并未证明实际 provider 触发该情况。请求网络重试在 GenerationLoop:1125、1230–1409 内，不能等同于用户手动重试失败的完成阶段。D02 是有复现的后者。

## 四、缺陷清单

优先级是建议，D01–D08 已有确定性局部复现，D09 为源码差异。所有 Android 端到端表现待真机验证。用例编号对应 [cases.kt.in](cases.kt.in) 和 [Extra.kt](Extra.kt)。仅在隔离测试配置中复现。

|编号与建议级别|最短输入、观察结果|依据、影响和建议|
|---|---|---|
|D01 高 · 显式命令误写|建两个已启用脚本 r、A，r 令 A→B。执行 `/regex name=r A`。原版返回 B。华灯返回空，r 仍开，A 被关闭。不存在的 `/regex-state absent` 返回 true，`/regex-preset P` 也返回 true。|SLASH。上游 [regex/index.js](https://github.com/SillyTavern/SillyTavern/blob/ee4bd4fd7bcafc58e35bbad0df2af8b8498859e4/public/scripts/extensions/regex/index.js) 263–292、1445–1465、2075–2126。StSlashExecutor:767–772 把 /regex 和 /regex-toggle 合并，忽略 name，以正文作为开关目标。ChatSlashHost:855–877 对所有同名分组和当前助手匹配项写入，1707–1713 将查询与选择合并并缺省 true。内存已复现，实际持久化待真机验证。拆分四个命令，显式执行不得修改规则开关。原版 regex preset 是脚本开关组合，区别于聊天预设附带 regex_scripts。|
|D02 高 · 缺失命名组异常和重试重复写|规则 `/(?<ok>A)/ → L$<missing>R`，原版 LR，华灯 JVM 抛 IllegalArgumentException。另以 AB 依次执行 `/A/g → {{incvar::partial}}`、`/B/g → $<missing>`，两次均抛错，计数依次 1、2。|UNKNOWN、PARTIAL。RegexScriptEngine:683–689、717–729 对不存在的命名组直接 get，外层仅处理预算异常。先写后异常会留下部分效果。按缺组空串处理，命名访问统一保护，跨规则失败另测暂存提交。无需重新实现 F10 捕获隔离。|
|D03 高 · 空预设重导残留|同名 P 含 `/A/g → AA`，首次默认关闭，启用后为 AA。重导明确的 `regex_scripts: []` 报新增 0，旧组仍有一条，A 仍变 AA。|P1。StImportCompat:34–111 更新 raw 却保留旧组。PromptPage:739–765 也只处理非空列表。StPresetBundleCompat:66–93 的辅助路径同样如此。需区分明确清空、未提供、无有效项、解析失败。仅明确清空才可清除对应来源，保留本地自定义项须另定契约。|
|D04 高 · 整页显式 JS 格式化错用字段|给当前预设一个 disabled=true、仅位置 6、promptOnly=true 的原始 ST 脚本，调用 formatAsTavernRegexedString('A','ai_output','display') 得 undefinedAundefined。规范化全局脚本 find_regex 为 /A/g 得 A，裸 A 才得 X。|web.txt。WebChatSurface:453–472 直接给出原始预设，其他来源返回 TavernRegex 结构。assets/webui/app.js:2675–2699 读 enabled/source/destination 和蛇形键，字段缺失使空正则和 undefined 替换生效。ChatPage:1529–1555 又直接将传入数组存回原始字段。应先统一双向转换，以同一阶段过滤规则显式执行。限 CONVERSATION 中调用该助手的场景。|
|D05 中 · 批量导入有损|预设名字段换成 script_name，宽容解析 1、编辑组 0。正常项后追加 scriptName 为对象的坏行，编辑导入整批 0，原始解析产出 2（含空名项）。标准字段映射则往返相等。|P2–P4。ExportSerializer:493–537 在集合外捕获错误，严格依赖 scriptName。RegexScriptSources:152–242 宽容。StPresetBundleCompat:34–62 的注入未填 presetGroup。另行显式绑定后，别名原件无文件夹仍可生效，见 extra.txt。真实导入 UI 是否形成该绑定待真机验证。建议逐项报告、保存来源、禁止失败后隐性切换生效路径。|
|D06 中 · 思考显示宏不一致|位置 6、仅显示、A→{{char}}，角色 Nova。按 Compose 调用参数得字面 {{char}}，同一规则经 MessageRegexes DISPLAY 得 Nova。|REASON。ChatMessageReasoning:134–137 省略 substitute，remember 也不含角色或变量版本。与正文及整页路径不一致。复用只读上下文并核对最终渲染，不应赋予写权限。|
|D07 中 · 残留思考标签占位符泄漏|L&lt;think&gt;q&lt;/think&gt;R 对 `/RIKKA/g → X`，原版引擎无变化。华灯输出包含 NUL 与 __X_THINK_SHIELD_0__，原块丢失。|SHIELD。RegexScriptEngine:607–623、637–655、692–696 在同一字符串中插入可匹配标记，部分命中后无法复原。仅对进入引擎的未拆分块成立，正常分离的 Reasoning 已通过。建议用受保护区间，避免将占位标记送入匹配。|
|D08 中 · 扮演用户草稿走 AI 位置|1→U、2→B，模拟 ASSISTANT 返回 A，IMPERSONATE 草稿得到 B。原版 script.js:6737 选用户位置。|Extra.kt。ChatService:1455–1469、2605–2608 与 RegexOutputTransformer:204–218，draft 复用 finishTail。Transformer:183–209 未把生成类型交给完成上下文。应先明确草稿展示与后续提交的单次处理契约，保留无写入。尚未验证各模型输出角色。|
|D09 中 · narrator 没有独立标记|普通 /sys 不在插入时对全文执行位置 3。原版以 narrator 标注，显示和编辑可选 3。华灯 /sys、/nar、/comment 归 SYSTEM，通常不会进入聊天正则。|源码。script.js:1927–1942、8558–8578，slash-commands.js:6255–6278。StSlashExecutor:516–520、RegexOutputTransformer:18–28、148–154。需要独立建模时只标注新旁白，不能把所有系统指令纳入位置 3。|

### 已知兼容取舍和字段保真

- **归属**　上游 engine.js:11–16、98–130 从允许的全局、当前预设、角色读取。华灯 Settings:159–162 的 globalRegexes 汇集所有启用分组和插件。RegexScriptSources:20–81 仅对原始预设做激活筛选，编辑副本从全局取得。实测绑定关闭、绑定开启、解绑仍开、别名原始绑定无组分别为 A、AA、AA、AA。上游 P 切 Q 变回 A。华灯 PRESET 还承载全局 settings.json（StSettingsImport:264–282），不能直接按 PRESET 全部拦截。需给“全局导入”和“绑定预设”不同的来源标记，旧数据保持既有行为。
- **顺序与去重**　全局 B→C、角色 A→B，原版结果 B，华灯可编辑助手优先得 C。原始卡剩余项在后。HD_4C 与 candidate.kt.in:94–124 已固定该顺序和同源镜像消耗，故只列兼容选项。不同所有者同名不等于重复调用。同源无 ID 的改名或改内容后，旧镜像可能重新出现，需观察迁移样本。
- **标准字段**　P4 覆盖双标志、1/2/3/5/6、runOnEdit、trimStrings、substituteRegex=2、显式 0 深度。toRegexScriptJson → 预设导入 → 导出相等。外部 ID 经 stSourceId 保存，本地另有 UUID。缺省最小、最大深度分别编码 −2、−1。原生旧值 0 保持历史无限制语义。字段集合等价未证明任意未知字段都可以往返。
- **助手格式**　TavernRegex.kt:24–93 用 persist 区分普通和双标志。trim_strings 用换行连接再按行拆，P5 中两个元素（首个含换行）变为三个，空项也会丢。显式桥输入若无 st_source_id，映射时可能进入原生语义，应测新增、局部修改与回存。此处区别于标准 JSON 导入。
- **方言**　实测裸 A→x 作用于 AA，原版 xA，华灯 xx。`[$$][$&][$1][{{match}}]` 原版 `[$$][$&][A][A]`，华灯 `[$][A][A][A]`。GREEDY 无 g 的反引号跨两对，原版 X，华灯 X/X。见 utils.js:1376–1391、RegexScriptEngine:374–403、559–565、655–675。裸表达式、宿主模板与反引号保护已有兼容历史，先以 ST 来源开关验证，保留匹配步数、超时和风险跳过。

## 五、方案比较与顺序

|方案|收益|代价与边界|
|---|---|---|
|A 仅修确定性分支|先隔离显式命令、命名组读取、明确空数组及 JS 结构校验。改动最小，可独立回退。|不能自动消除多条规则部分提交、旧来源歧义或跨引擎差异。|
|B 在现有 Kotlin 管线前统一来源和执行上下文|统一导入、显式助手调用、只读显示、提交与请求的来源、位置、深度、可写性和命令种类。保留原生适配器。|需要版本化迁移与双路径差异测试。若引入写集合，须保留同轮后续规则可读前值、冲突与取消机制。|
|C 仅为 ST 来源引入独立 JS 正则执行|更接近 ECMAScript 的标志、边界和捕获。|增加运行时、内存、取消、线程、超时与移动端性能成本。不能修正阶段选择或预设归属。无必要先做全量替换。|

**建议先 A，再按证据选 B。** 第一步把本包的 D01–D05 失败样例固化成两侧断言，先防止误写与部分写入。第二步消除预设空数组、坏行与原始桥格式分歧，保持默认关闭和原归属。第三步处理思考只读宏、残留标签、草稿和 narrator。按设备记录决定是否调整。第四步再讨论来源顺序和裸表达式等兼容开关。只有方言缺口在真实验收样本中仍显著时再评估 C。没有实施任何一个方案。

## 六、后续验收矩阵

|组|输入与动作|通过条件|当前证据|
|---|---|---|---|
|M1 基本阶段|1/2 × 四标志 × 原始卡、编辑、全局、镜像 × 双渲染|保存、显示、wire 各自符合上表，重绘不写|JVM、回环通过，真机待测|
|M2 位置|同串用户、正文、Reasoning、/send、/sendas、/sysgen、/sys、编辑|1/2/6/1/3/3 按来源选择。旁白按确认契约，普通系统零匹配|混合及前两命令参数通过，D06、D09 待修验|
|M3 显式命令|/regex name=r A，再查缺失项、指定组合和同名规则|返回 B，开关零变更。只允许显式 toggle 写。找不到不能报成功|D01 失败，重启持久化待真机验证|
|M4 捕获与时序|缺命名组、可选组、trim、前条 incvar、后条失败再试、捕获含宏|缺组空串，未提交不遗留写，成功只写一次，捕获不执行|D02 失败，正常读写通过|
|M5 历史深度|0、−1、缺省、[1,2]，插入隐藏、系统、工具和检查点，限制上下文|同一保留行的深度可解释。历史不变。明确检查最终请求是否含隐藏行|普通及续写已验，特殊供应商待真机验证|
|M6 生命周期|流式/非流式、重生成、旧 Swipe 往返、新 Swipe、续写、强停|旧分支选择无新写。新完成仅消费新部件一次。历史快照不受污染|常规回环与旧对象通过，真机往返待测|
|M7 预设|P→Q→P、启用禁用、同名重导空/缺字段/坏行、镜像修改、重启|字段保真。明确清空不残留。错误逐项可见。全局和绑定规则按契约执行|D03、D05 失败，P4 通过|
|M8 视图|COMPAT、CONVERSATION、显式 JS 调用。切用户、角色及变量|只读宏随上下文更新。禁用/错位置不匹配。无 undefined 和占位符|D04、D06、D07 失败|
|M9 草稿|扮演用户、quiet、取消、提交与编辑|未提交无写，用户草稿不误用 AI 位置，最终无双替换|D08 局部复现，无写通过|
|M10 方言与成本|裸串、斜杠、g、命名、跨段、复杂模式|按来源固定预期，预算触发可诊断，不引入无限执行或丢正文|方言差异已记，设备耗时待真机验证|

真机只使用合成会话和本地测试端。记录规则来源、位置、深度、目标分支、输入与输出短标记、变量前后值和是否落库。按一次命中、一次完成、一次实际保存分别计数。没有真实用户规则或日志，不能据此认定某一私人场景的唯一根因。
