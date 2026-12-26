# HD-4F.2.2B-R2 持久化路径定向修订

## 基线与范围

从本地、远端一致的 `review/hd-4f-2-2b-r1`（`2cd00bdd490c9d1b32109f551538ad0d8285fa19`）直接创建 `review/hd-4f-2-2b-r2`。起始工作树、索引及未跟踪文件均干净，目标分支在本地及远端均不存在。核对 41 个原远端分支，并验证 R3 `b162d3c86451a5cd223282972c7145008ffbaad9` → B `9862394cc637d23f19b0dfdb46b9f1301a866e07` → R1 的祖先关系。

仅处理 P01 新分支保存、复制资源归属和 P02 生成准备阶段工具清理。没有修改解释器、GenerationPermit、会话管理器、Room 表结构、构建或发布配置。没有构建 APK、启动发布 Actions、合并或开展 C 阶段。

## R1 的可复现问题

在修改生产代码之前，使用中性会话、三个节点、中间节点两个 Swipe、末尾一个未完成工具、临时目录内一个文件复现两项问题。最终脚本通过 `git show` 从上述 R1 SHA 取源码，无需切换分支。测试用真实 Mutex 配合测试调度器的 runCurrent 和 CompletableDeferred 控制顺序，不靠延时。

- P01。原始资格一直有效。选中第二个节点创建分支，目标 UUID 对应的 Conversation.ofId 标题和节点均为空。R1 的 saveCurrent 把这个初始值传给 saveConversationLocked。空会话检查先执行，尚未进入 change 就返回 false。结果为 `Conversation change rejected`，仓储写尝试、提交、发布、导航、记忆调度均为 0，已经复制的文件剩 1 个。补查还发现读取源 URI 失败时，复制函数返回空列表，目标空文件留在目录内。
- P02。对 continue、sysgen、impersonate、regenerate 各自先持有真实 saveMutex，运行生成准备直到任务挂起，撤销原 attachment 后释放锁。四次分别出现 `attempt → edit → published`，每次历史提交 1、内存已清理、请求计数 0。原方法用锁前快照构造 updatedConversation，交给不携带 valid 的普通 saveConversation。该路径会在写入前发布快照。后置权限检查即使拦住模型请求，也挡不住已经发生的历史修改。

## 修订与复审位置

### P01

1. ChatSlashHost.branchCreate → ChatVM.forkMessage → ChatService.forkConversationAtMessage（3513 行）。保留创建时的源 StateFlow，脚本执行同时核对原 strict 及同 UUID 下的实例。仍按消息 UUID 找到包含它的节点，复制到该节点为止。会话和节点新建 UUID，保留分支消息 UUID、顺序和选择，沿用 createForkConversation 的助手、配置、世界书、模式注入、系统提示、目录、文件夹及标题递增规则。
2. 原生和脚本创建共用目标 withSession 和 saveMutex。原生没有 WebView 凭据。拿锁后要求目标仍是无属主、无已提交版本的空会话。把完整分支传给 saveConversationLocked（3215 行），只用空实例比对编辑前状态。保留空会话拒绝、contentTrusted、historyOwner、messageEpoch、rescueEpoch、存储版本和事务内查重。NativeEdit 在写入后、事务返回前核对目标实例、预留提交、复核原权限和调用 Job。没有提前将分支塞入 Session。
3. 复制时仅记录本次返回的新 URI，失败回退的源 URL 不进删除列表。事务未成功返回时由 finally 调用 deleteChatFiles。FilesManager.createChatFilesByContents（107 行）独占创建目标，复制失败时自行删除尚未交给调用方的半成品，重名不会覆盖或删除已有文件。保留原先仅复制顶层图片、文档、影音和失败回退的语义。
4. onEditStored（3380 行）在 Room 事务成功返回后、内存发布之前标记附件已归新会话。即使发布时会话已经消失，也不再按失败清理文件。失效后不安排记忆调度，导航仍由原 runOnUiThread 复核 strict。脚本本身继续返回异步受理结果，无自动重放。

### P02

- ChatService.finishInterruptedPendingTools（2162 行）接收调用方的实际 Session。无待处理工具直接返回。有待处理工具时锁前记录原末节点、选中消息及其 parts、两个 epoch。锁内 saveCurrent 用最新状态 prepareEdit，仅重算目标 Swipe 的清理，不把旧 Conversation 整体写回。在修改准备和 SQL 最终检查时再次核对原权限、会话实例和目标。原存储 proof、reserveCommit、调用方取消检查、提交后的 publishEdit 与收据释放保持生效。清理本身不新增消息事件。
- insertMessage、triggerGeneration、generateSystemNarration、continueGeneration、impersonateDraft 以及共用清理的 stopGeneration 传原 valid。原生队列发送与原生 quietGenerate 不需要 attachment。STscript 的静默生成使用 quietGenerateSync。已受理的 send、trigger 沿用消息资格，regenerate 经 startReply(false) 传 strict，仍由 GenerationPermit 约束后续生成。没有把例外扩展到其他命令。
- regenerateAtMessage（1107 行）中两处 persistConversation(shrinkFrom) 都要求 USER。携带 strict 的调用只有 ChatSlashHost 右滑越界，条件明确排除 USER。用户消息截断来自原生界面或 Web 路由，不走上述脚本权限。未发现从严格命令可达的无保护截断，未改此路径。将来若引入携带 valid 的 USER 重生成入口，必须先补齐截断事务校验。
- 新检查只针对尚未提交的编辑。已成功的事务继续按原 NonCancellable 交接。后续失效可阻止新的严格生成，不能撤销已提交清理。未改 F10 已完成步骤恢复、F17 草稿 CAS 与输入所有权、P04 监听限制、F14.3 结构选择或 R03 绑定。最终权限检查与 SQLite 物理 COMMIT 并非原子操作，沿用原事务的最后检查作为决定点，不承诺跨进程恰好一次。

## 专项矩阵

`tools/st-runtime/hd4f2/persistence.py` 每轮在临时目录重新编译，产物置于 F05 类路径之前。保留实际 branchCreate、主线程 strict 分支、VM 转发、分支和复制方法、生成入口至清理后第一次检查、GenerationPermit、saveCurrent、persistConversation、完整 saveConversationLocked、ConversationSession、管理器、TavernEvents、HistoryScan 和 EditBaseline。通过插桩在新 UUID 产生后占有目标保存锁。使用原 Conversation.ofId 和固定的 ConversationConfig，绑定查找在该探针中保持已有配置，另跑真实配置 JUnit。

替代范围包括 Android Looper、UI、权限来源、设置环境、文件名生成、ContentResolver、文件登记和删除接口、记忆调度、Room 与 Provider。临时文件真实读写，事务替身将写入暂存至事务块成功返回后才修改内存仓储。测试分别检查仓储和 Session 内容，记录调度点并验证事件收件箱为空。导航为调用打开会话回调的次数。请求列只统计通过生成准备后到达替身的次数，不能推断网络已送达。F14 的实际 GenerationLoop 由 messages.sh 另测。

最终 51/51 个场景（分支 14、六个入口各五种顺序 30、额外竞争 7）。同一格内按单个用例计数。a/c/p 分别为写尝试、成功提交和内存发布。所有新增场景均无额外消息事件。

| 场景 | a/c/p | 请求及其他观测 |
|---|---|---|
| T01.1–3 脚本、T01.4 原生 | 1/1/1 | 分支 1、记忆 1，脚本导航 1。新旧节点 UUID 分离，源会话和文件不变，复制两节点、两 Swipe、选中序号和配置相符，排除第三节点 |
| T02.1–2、T02.6 | 0/0/0 | 入队时失效、锁等待失效和普通空保存均无成功副作用。锁等待下删副本 1 |
| T02.3–4 | 1/0/0 | 事务内撤权或仅同 UUID 源实例替换。无分支、导航或调度，副本清除 |
| T02.5、提交后取消 | 1/1/1 | 文件和会话保留，失效后导航、记忆 0，不重复创建 |
| 不可信、复制时失效、事务报错、读取失败、目标重名 | 仅事务报错尝试 1，其余 0，均未提交或发布 | 无半成品，保留原文件与碰撞文件。后两项有预期异常日志 |
| T03.1–3 及 regenerate 锁等待 | 0/0/0 | 旧 attachment 失效后请求 0，原工具状态保留 |
| T03.4 事务内撤权 | 1/0/0 | 四个严格入口和 trigger 均拒绝真正的资格失效，请求 0 |
| T03.5 及额外竞争 | 0/0/0 或 1/0/0 | 会话替换、消息替换、同 ID 改 parts、节点替换、追加新尾、存储冲突均未覆盖，只有会话替换和追加在尝试后发生。另测无关标题变化，保留新标题后正常清理并请求一次 |
| T04.1–2 有待清理工具 | 1/1/1 | 所有入口均先清理再进入请求一次。核对取消输出、目标 UUID 和其余节点 |
| T04.3 工具已有结果 | 0/0/0 | 持锁时也能到达请求一次，无需等待保存 |
| T04.4 合法提交后撤销 attachment | 1/1/1 | 四个严格入口请求 0，已提交清理保留 |
| T04.5–6 | 有清理时 1/1/1 | trigger 消息资格仍有效以及普通原生 continue 均可请求一次。具体重挂载由 B04 与 R20 补测 |

## 命令与结果

在仓库根目录复用 R1 的 F05 独立类路径、Kotlin 2.4.21、Chromium 和 Playwright。下列命令中 `d=tools/st-runtime`。不同测试组有交集，不累加为端到端通过数。

| 命令 | 结果 |
|---|---|
| `python3 $d/hd4f2/persistence.py --r1` | 初版及两次扩展后均确认 R1 负对照，最终含未完成文件与四个清理入口 |
| `python3 $d/hd4f2/persistence.py` | 初版 49/49，增加文件异常、重名及实际 branchCreate 调用（模拟主线程）后 51/51 |
| `python3 $d/hd4f2/slash.py` | B01–B16 共 42/42，JS 回执组 1/1，R1 权限 78/78。B03、B04、B09 均提交 1、事件 1，生成分别 1、1、0。R20 重挂载后 regenerate 0、trigger 1 |
| `bash $d/hd4f2/messages.sh` | 退出 0。F17 CAS、M02–M10、V04、P02 交接通过。R20 5/5，含锁后拒绝预览及流式、非流式各两项。四种模式的两种流式设置合计 8 个正向组合 |
| `python3 $d/f06/macros.py --f08 --f10 --floors` | 退出 0。floors 草稿、正常及重开三次，D01–D10，保存、重启、模拟中断（预期退出 73）及恢复通过。V02 零写，V03–V05 各写 3，V06、V07 后继生成与工具交接通过。P01 预览取消 0 写 0 存，写中、完成、追加、正常各 3 写 1 存。P02 服务交接 8 项通过。保留故意非法正则及取消日志 |
| `node --test $d/*.test.mjs $d/hd4f2/draft.cjs` | 163/164，含 Chromium 草稿。唯一失败仍为 native-events.test.mjs:117，检查旧 insertConversation(toSave) 和 updateConversation(toSave) 形式。未改断言。其读取区间相对 R1 仅多出 onEditStored 参数、调用和注释 |
| `node --test $d/message-data.test.mjs` | 105/105，含 F14.3 38/38、F19 1/1、R03 2/2 |
| `node --test $d/hd4f1/browser.cjs` | 32/32，含 P04 初始化监听和双发布者。此组在负对照阶段运行，后续没有修改浏览器脚本 |
| `node $d/mvu-browser.cjs` | 默认、`--f19`、`--f07-panel`、`--f07-page` 四次均退出 0。默认组拒绝旧写，面板注册使用模拟 |
| `java -cp … org.junit.runner.JUnitCore`（独立类路径） | 87/87。RuntimeBindingTest、TavernMessageDataTest、TavernEventsTest、GenerationHooksTest、DynamicPromptsTest、ConversationSessionTest、ConversationSessionDraftTest。用 messages.sh 新产物重新编译 ConversationSessionTest |
| `java -cp … org.junit.runner.JUnitCore`（Debug 类优先） | 两次 58/58。ChatServiceTest 和 Conversation 的 Fork、Messages、Checkpoint、UpsertMessage、ToolCalls、RegenerateVersion、Config、ModelSnapshot 八个测试类。含独立模型 fork 帮助函数，服务分支另由专项覆盖 |
| `gradle --offline --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process -I <仓库外 skip.gradle> -x :web:buildWebUi :app:compileDebugKotlin` | 两次成功，最终 116 项中执行 3 项、113 项最新。核对两份 class 的生成时间及 javap 的 Session 和 valid 参数。Gradle 9.6.0、JDK 21、SDK 37.0，复用外部 init 禁用 CMake。缺 platform-tools、CI 生成 JS 引擎，签名因子为占位值。未验证网页打包、NDK、签名或 R8 |
| `node --check`、`python3 -m py_compile`、`git diff --check` | 5 个 test.mjs 与 draft、slash、browser、mvu-browser 共 9 个脚本，新增 Python 提取脚本及差异检查通过 |

首次编写专项时 F05 的空配置替身缺字段和 bindConfig，未进入测试。改为提取实际配置数据类并固定已有绑定。额外 Debug JUnit 初次只有 18/58，通过加入 speech 等模块类恢复到 41/58。加入 Compose 编译插件后仍为 41/58，缺 ColorKt。加入缓存的 Android 依赖 classes.jar 后 58/58，最终编译后再次 58/58。未删减测试、改变负载或延长超时。除既有 Node 失败，未发现新增的最终回归失败。

## 变更文件与限制

业务提交 `5d3b7b97f6e399ffb1b0f3ddabe083ce0ea3df46`，测试提交 `c8bb52fbe3a1926ae99443d925cf51ff1388dad5`。

- `app/src/main/java/me/rerere/rikkahub/service/ChatService.kt`
- `app/src/main/java/me/rerere/rikkahub/data/files/FilesManager.kt`
- `tools/st-runtime/hd4f2/persistence.py`
- `tools/st-runtime/hd4f2/persistence.kt.in`
- `tools/st-runtime/hd4f2/service.kt.in`
- `tools/st-runtime/hd4f2/slash.kt.in`
- `docs/HD_4F_2_2B_R2.md`

未在 Android WebView、真实 Room、真实 Provider 或真机文件系统上串联运行。文件删除按现有接口尽力完成，异步文件登记与删除的顺序、登记表孤儿记录的 syncFolder 对账、进程中断、删除失败、FTS 回滚等仍需实测。集中验收建议在带附件和多 Swipe 的会话上创建分支并冷启动，再分别阻塞工具清理时重挂载、切换会话、取消，核对磁盘、事件、导航、记忆调度和实际请求次数。

HD-4F.2.2B-R2 候选完成，等待独立复审。
