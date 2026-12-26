# HD-4F.2.2B-R1　STscript 命令权限边界

## 基线和范围

R3 为 `b162d3c86451a5cd223282972c7145008ffbaad9`。修订分支 `review/hd-4f-2-2b-r1` 直接创建于 `review/hd-4f-2-2b` 的 `9862394cc637d23f19b0dfdb46b9f1301a866e07`。创建前工作树、索引和未跟踪文件均为空，核对了远端分支、祖先关系和目标不存在。只修订 F14.1 的解释器权限，保留 2.2A 结构判断、R03、F17 和 B 的消息事务。未修改角色卡、WebView 缓存、JS 生产资产、发布配置或构建脚本。

## 可重复的负对照

仓库根目录使用 F05 独立 JVM 类路径，设置 `MVU_TEST_CP`、`F05_OUT`、`F05_LIB`。执行 `python3 tools/st-runtime/hd4f2/slash.py --before-r1`。脚本用 `git show` 读取上述 2.2B 提交，使用与候选相同的中性消息和调度门。`/send choice|/continue|/trigger` 在第一条消息的事务替身完成写入后、返回原调用前，把同一文档的 attachment 从 A 换到 B。保留原 VM、会话实例、运行代次、文档键和有效期限。

| 版本 | 插入提交 | 消息事件 | continue 进入 VM | trigger 进入生成处理 | 输入写入 | 回执 |
|---|---:|---:|---:|---:|---:|---|
| 2.2B | 1 | 1 | 1 | 1 | 0 | ok |
| R1 同一 R4 用例 | 1 | 1 | 0 | 0 | 0 | expired document |

旧版 `ChatPage` 在解释器入口完成受理，`SlashAccess` 已分为 attached、messages、ownsInput。逐段循环未复查，`continueGen` 直接调用 VM。探针在 VM 边界计数，未让真实续写抢占生成任务，因此旧版的两次进入不能换算成两次网络请求。这个反例证明了越权派发，无法据此确定历史真机日志中的具体异常堆栈。

另一个复核发现涉及无键旧桥。即使禁止访问 TavernVariableStore，闭包赋值仍可能直接通过 chatKey 写入 StClosureStore。修订过程中新增的 R19 无键闭包用例在补齐该检查前失败。最终在获取闭包键、调用变量存储与宿主宏求值时检查原变量凭据，并向外传播拒绝。

## 执行与提交边界

1. `TavernRuntimeManager.panelCommand` 固定原 lease、绑定和键，`dispatchPanelCommand` 与 `ChatPage` 保留 IO 准入、runner、inbox/epoch、会话实例、Job 取消及原 deadline 检查。异步任务继承原调用闭包。成功返回调度结果不会为任务领取新凭据，超时上限未变。回执保持原请求与文档路由。同步桥、直连安静生成也固定入口身份，无键调用没有变量、消息或输入权限。原生输入没有面板 lease，以原 Compose 草稿所有者及原运行身份为界。
2. `StSlashExecutor.execute` 在各段宏处理前、实际派发前和返回后复查。`ChatSlashHost.checkCommand` 的默认分支要求原 attachment，涵盖只读、变量、控制流、扩展命令、未识别命令。仅 send、sendas、sys、nar、comment 对应的 insertMessage 及 trigger 使用 messages。带 `{{…}}` 的参数求值另需原 attachment，包括显式 `{{pipe}}`，避免消息命令借宏获得变量或宿主权限。普通文本和已存在的管道字符串仍按原语法注入。
3. `SlashDenied` 向外穿过嵌套执行，在公开入口转为错误回执。循环、闭包、注册工具、回退实现和快捷回复沿用原宿主。实际内置快捷回复名为 `/qr`，`/quick-reply` 仍走默认分派。子脚本借回调保留 startupHost，不能绕开 P04 插入限制。纯文本快捷回复在原生队列接收前复查，一经合法入队按原生发送契约处理。
4. `/fill` 和 `/setinput` 在 Main 复核所有权与编辑态，仍为明确覆盖。`/impersonate` 在 Main 取得原 PanelDraft 的版本，分块回调逐次检查所有者、编辑态、原 attachment 并做 CAS。冲突后停止该流的回填，文本恢复也不会重放。沿用 F17 按观测文本产生版本的机制。ChatInput 内置 /gen 与 /impersonate 可直接回填，ChatPage.guardSlashDraft 对这两条回调在 Main 比较原输入所有者、会话实例和版本后再执行原格式化写入。
5. `ChatSlashHost` 的设置变换在实际更新时复查。会话状态在 VM 的同步更新回调内核验。已合法发布的状态仍按原流程保存。Swipe 在协程入口和等待解锁后复查。主线程回调、分支导航、JS 投递、注入与表情写入有各自检查。`/stop` 在取消锁内复查。`/del`、分支写入和 `/sysgen` 复用 saveCurrent 的原事务末端校验。删除整段会话在 Room 事务内复查，受保护的删除在提交后处理独立搜索索引。
6. 普通生成通过协程上下文 `GenerationPermit` 传递原资格，检查等待后的继续执行、请求变换、钩子、Provider 首次请求及重试、流式块、工具执行和完成变换前的资格。`/regenerate` 虽共享启动函数，也必须持有该资格。`/trigger` 保留 B 的合法启动语义。`ConversationSession.publishChunk` 在实际合并前复查，包括等待 saveMutex 后。F10 已完成步骤仍按既有取消交接处理，未在完成变换和记录完成步骤之间切断交接。
7. 入队、生成启动、持久化和回执送达是不同观察点。普通异步命令可能先收到调度成功，之后因失效放弃执行。事务已提交后不会因回执丢失回滚或重放。已经发出的网络请求、已交给 JS 执行的代码和已受理的原生发送不能靠后续撤销收回。未提供跨系统原子撤销或跨进程恰好一次保证。

## 专项测试与观测

`python3 tools/st-runtime/hd4f2/slash.py` 编译原解析器、解释器、PanelDraft、TavernEvents、ConversationSession，提取桥、接线、权限、相关宿主方法、部分 VM 和服务代码、事务末端检查。使用独立调度器、Deferred、回调和提交屏障。Android UI、WebView、配置、部分宿主端点、Room 与模型使用替身。拒绝路径检查提交、事件、生成入口、输入写入及额外宿主调用。已提交事件按聊天、节点、分支 UUID 检查，且必须没有多余事件。JS 回执另用 Node 检查。不存在 Android WebView 到 Room 再到真实 Provider 的端到端结论。

下表是最终脚本输出的逐组计数。相同行每个变体分别满足所列数字。提交与事件包含合法的前序 `/send`。生成列记录各探针实际跨入的 VM 生成接口或 trigger 处理入口，sysgen 和 impersonate 的异步接口以替身记录。R20 的实际 Provider 请求边界另见下文。

| 项目 | 变体数 | 提交 | 消息事件 | 生成 | 输入写入 | 关键观察 |
|---|---:|---:|---:|---:|---:|---|
| R1 | 1 | 0 | 0 | 1 | 0 | 挂载下 echo 后 continue 一次 |
| R2 | 1 | 0 | 0 | 0 | 0 | 桥接收后、执行前 detach |
| R3、R4、R5 | 各 1 | 1 | 1 | 0 | 0 | pass、continue、sysgen 被拒，尾部 trigger 不执行 |
| R6 | 2 | 1 | 1 | 0 | 0 | gen、genraw 未进入安静生成 |
| R7、R8、R9 | 1、2、1 | 1 | 1 | 0 | 0 | swipe、del、hide、stop 均不执行 |
| R10 | 3 | 1 | 1 | 0 | 0 | fill、setinput、impersonate 不动输入 |
| R11 | 4 | 0 | 0 | 1 | 1 | 首块已写，重挂载、编辑态、手改、换主后两次回调均不写 |
| R11 正向 | 1 | 0 | 0 | 1 | 3 | 连续三块正常，版本递进 |
| R11 原生内置回填 | 5 | 0 | 0 | 0 | 1 或 3 | 直接注入回调，不发模型请求。手改、换主、编辑、换实例只保留首块，正向三块 |
| R12 | 3 | 1 | 1 | 0 | 0 | qr、quick-reply 入口及 QR 子脚本内重挂载 |
| R12 初始化 | 1 | 0 | 0 | 0 | 0 | startupHost 在 QR 子脚本内拒绝插入 |
| R13 | 2 | 1 | 1 | 0 | 0 | run、times 闭包内重挂载 |
| R14、R15 | 4、12 | 0 | 0 | 0 | 0 | 在 pass 与下一段之间替换同 UUID 会话、文档、epoch 或绑定，各测 continue、send、trigger、fill |
| R14 提交后 | 1 | 1 | 0 | 0 | 0 | SQL 已提交，发布前实例被替换，旧状态不覆盖新实例 |
| R16 | 1 | 1 | 1 | 0 | 0 | 初始化等待期 detach，单独发送完成 |
| R17、R18 | 各 1 | 1 | 1 | 1 | 0 | 提交后重挂载与常规发送均按序启动一次 |
| R19 | 12 | 1 | 1 | 0 | 0 | 宏、变量、regenerate、delay、剪贴板、角色、主题、JS、未知命令拒绝，管线中止 |
| R19 其他 | 4 | 0 | 0 | 0 | 0 | QR 编辑态、delay 后失效、无键闭包写与变量读，后续管线中止 |
| R20 宏与排队 | 4 | 0 | 0 | 0 | 0 | 宏求值期间失效，swipe、del、stop 入队后失效，原忙碌任务仍存活 |
| R20 sysgen | 2 | 1 或 0 | 1 或 0 | 1 | 0 | 已启动，事务内失效时尝试一次、提交与事件为零 |
| R20 其他 | 4 | 0 | 0 | 0 | 0 | 两次设置排队对照，只有有效者改主题。同步桥与原生所有者过期后拒绝 |
| R20 共用启动器 | 2 | 1 | 1 | 0 或 1 | 0 | 等待后重挂载，regenerate 取消，trigger 进入处理一次 |

共 78 个权限用例，另有 B01–B16 共 42 个 JVM 用例和一组 JS 回执验证。`messages.sh` 再补 5 项 R20。真实 GenerationLoop 与记录请求的 Provider 替身验证流式、非流式各两项。请求前失效均为零请求，首次请求后失效均为一个请求、零后续请求，四项均零输出帧、零步骤完成。另一个用例在提交锁后撤销预览权限，会话保持原样。后五项未接入输入框或消息事件总线。

`--r3` 仍得到三项原负对照。B03 和 B04 均零提交，B09 提交一次却回报失败。候选 B03、B04 均提交、事件、生成各一次，B09 提交和事件各一次，生成零，三者回执成功。

## 文件索引

生产路径相对 `app/src/main/java/me/rerere/rikkahub/`。

| 文件 | 复审入口 |
|---|---|
| `data/st/runtime/TavernRuntimeManager.kt` | SlashAccess、nativeSlashAccess、dispatchPanelCommand、bridgeSlashAccess、postBound |
| `data/st/script/StSlashExecutor.kt` | execute 两层、startupHost、宏与参数求值、qr、runClosure、注册工具与 fallback |
| `ui/pages/chat/ChatPage.kt` | slashRunner、quietGenerator、guardSlashDraft、原生输入入口与导航 |
| `ui/pages/chat/ChatSlashHost.kt` | checkCommand、startReply、impersonate、commitSettings、swipe、quickReply、扩展命令 |
| `ui/pages/chat/ChatVM.kt` | 会话回调、异步删除和停止、生成与分支委托 |
| `service/ChatService.kt` | triggerGeneration、generateSystemNarration、continueGeneration、regenerateAtMessage、impersonateDraft、changeMessages、forkConversationAtMessage |
| `service/ConversationSession.kt` | publishChunk 实际合并点 |
| `data/ai/GenerationLoop.kt` | GenerationPermit、Provider 与步骤边界 |
| `data/repository/ConversationRepository.kt` | deleteConversation 的受保护路径 |

测试路径相对 `tools/st-runtime/`。`hd4f2/slash.py` 提取生产源码，`hd4f2/slash.kt.in` 记录调度与事务，`hd4f2/permissions.kt.in` 新增权限矩阵，`hd4f2/messages.kt.in` 增加预览及请求竞争。`hd4f2/service.kt.in` 适配带资格的生成启动器，`f06/positive.py` 和 `f07/cross.kt.in` 适配提取宿主和代理。未删除或放宽旧断言。记录文件为 `docs/HD_4F_2_2B_R1.md`。

## 回归与环境

以下命令在仓库根目录运行。Node 24.22.3，独立 JVM 使用 F05 类路径和 `JAVA_TOOL_OPTIONS=-XX:TieredStopAtLevel=1`。表中各行存在用例重叠，不合并为总通过率。

| 命令或检查 | 观测 |
|---|---|
| `node --test tools/st-runtime/*.test.mjs tools/st-runtime/hd4f2/draft.cjs` | 163/164，含 Chromium 草稿。唯一失败 `native-events.test.mjs:117` 期待旧的 insertConversation(toSave) 和 updateConversation(toSave) 调用。与 R3 留存输出从 AssertionError 起的 24137 字节完全相同，未改断言 |
| `node --test tools/st-runtime/message-data.test.mjs` | 105/105，含 F14.3 38、F19 1、R03 2 |
| `bash tools/st-runtime/hd4f2/messages.sh` | F17 CAS、M02–M10、V04、P02 交接及上述 R20 通过。初始化失败、过期、SQL 失败写入均为零，成功一条消息一次请求。四种模式各测流式和非流式，重试场景每种三次请求 |
| `python3 tools/st-runtime/f06/positive.py` | 退出 0，15 个 passed 标记，含只读扫描、HTTP 请求、重试、工具和回退。仅注入操作的提取宿主用已绑定聊天模拟挂载 |
| `python3 tools/st-runtime/f06/macros.py --f07 --f09` | 晚绑定 6/6，JUnit 59/59 和 25/25，跨入口变量、M01–M04、I03、F09 M01–M08 通过 |
| `python3 tools/st-runtime/f06/macros.py --f08 --f10 --floors` | 两次退出 0。楼层重开、V01–V07、P01/P02、保存、重启、中断恢复通过。P01 预览取消写入/保存 0/0，写中、完成、追加及正常各 3/1。V02 版本不变，V03–V05 各增加 3。保留非法正则、主动取消和模拟中断的预期输出 |
| `python3 tools/st-runtime/hd4f1/bridge.py` | R08–R10、R22 和 F11 通过 |
| JUnitCore | 87/87。RuntimeBinding、TavernMessageData、TavernEvents、GenerationHooks、DynamicPrompts、ConversationSession、ConversationSessionDraft。更新 publishChunk 后重新编译 ConversationSessionTest，优先加载 messages.sh 新产物复核 |
| `node --test tools/st-runtime/hd4f1/browser.cjs` | 修订前、修订后各 32/32，包含 P03、P04 和 R02 竞争，两轮均无失败或跳过 |
| `node tools/st-runtime/mvu-browser.cjs` | 默认、`--f19`、`--f07-panel`、`--f07-page` 四次退出 0。默认组拒绝 B15 旧写。面板注册为模拟 |
| 语法与差异 | `node --check` 14 个 JS 文件通过，`python3 -m py_compile` 检查两个变更的 Python 文件通过。Kotlin 模板随所属探针编译。业务、专项测试和记录均执行 `git diff --check` |

### 过程中的失败与复跑

- 首次扩展提取脚本时换行转义有误，修正后运行通过。首次 R14 用例将 SQL 提交等同于一定发布，碰到提交后原会话被替换。现分开测量段间替换与 SQL 提交后发布前替换，后者同时核验已落盘一条、旧新会话状态未改、旧事件为零。另有上文的无键闭包负对照。最终权限组 78/78、B 组 42/42 和 JS 回执组均通过。
- 5 次 Node 全组均 163/164，唯一失败的断言输出已逐次同 R3 做字节比较。两次 message-data 均 105/105。未通过调低并行度、修改超时或排除失败用例改变结果。未发现新增的最终回归失败。
- Kotlin 首次编译缺少 CoroutineScope 导入。补齐后，第二次编译期间新增了 publishChunk 的校验参数，编译器仍解析到旧二参签名并报参数过多。固定源码后再编译成功，随后无键保护及原生输入回填修改各再编译一次，均成功。最终 116 项任务中 3 项执行、113 项为最新。

### Kotlin Debug 编译范围

运行 Gradle 9.6.0 的 `--offline --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process -x :web:buildWebUi :app:compileDebugKotlin`，沿用仓库外 init 脚本在 finalizeDsl 禁用 CMake 路径。Corretto 21、Android SDK Platform 37.0、Build Tools 36.0.0。环境缺 platform-tools 和 12 个 CI 生成的 JS 引擎，签名因子使用占位值，保留 Kotlin 与 Gradle 警告。本轮未构建 APK，未验证 NDK、网页产物、R8、优化 Release 或 instrumentation，未运行发布 Actions。

## 复审重点与未验证范围

业务提交 `d1ae35fc1f2181b480b591b75b87c6b4a410583b`，测试提交 `dbdf64ed087bd8f5c95a7931455896fa5e80ee7d`。建议独立复审优先沿逐段授权、宏读取、QR 嵌套、原生回填、生成资格传递和最后事务检查逐项核对。已审查的 STscript 派发路径中未发现仍可复现的越权入口。测试未穷举所有命令参数、任意第三方 JS 的内部行为或所有调度顺序。

真机建议分别观察 WebView 停放、重挂载、换键、同 UUID 会话替换、Room 事务和索引清理、Provider 在途取消、流式输入与手工编辑竞争。对照原始调用和事件 UUID，确认先前提交保留、旧回执隔离、原生输入冲突后不重放。复杂开场、真实状态栏和跨会话集中真机验收仍待安排。

R1 候选完成，等待独立复审。
