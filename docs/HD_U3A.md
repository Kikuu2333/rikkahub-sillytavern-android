# HD-U3A · Android 集成验收

**验收未通过，阻止 HD-U3B。** Android 编译及生产 Room、requery 与 libsimple 的运行环境已验证。故障注入发现两条独立的数据风险。前台失败删除可以在下一次无关操作中落盘。未来版备份可以在丢失未知列后仍被发布为待恢复库。仅在测试分支记录，未改业务实现。最后测试提交为 `7b798d86d10714d71b64d5d4abe7f9a4dfa1ce42`，之后仅追加报告。

## 基线及执行方式

测试分支 `test/hd-u3a` 从已审查的 `review/hd-u2`（`a26fa60dc54f4b0b9c7683c2a9a438ed73dbc7e8`）建立。正式分支 `fix/mvu-compat` 保持 `13b315e61c533502fc975d476d227d34030471ef`。固定上游 `0833c318216e4c52def96d7cdd1acb7376bd6684` 已在候选历史中。本阶段未改正式分支、候选、Room schema、官方签名和原生安全检查。没有 Release 任务、安装包分发、PR、付费 API 或 F06 工作。

- 公开仓库，标准 GitHub 托管 Ubuntu Linux 单机，未选大规格收费 runner。管理权限接口返回 403，工作流列表、实际排队和执行结果可核实。表中记录运行耗时，未读取账单。`.github/workflows/hd-u3a.yml` 只响应本仓库测试分支非纯文档推送，权限为 contents read。未读取签名 Secret。
- 沿用 P2G 的 Temurin 21、Python 3.12、项目原生安装 action、NDK 28.2.13676358、CMake 3.22.1、SDK 37.0 与 36.1、Build Tools 36.0.0。min/compile/target 为 26/37/37，Gradle 9.6.0、AGP 9.4.0、Room 2.8.5、KSP 2.3.10。使用 Debug，关闭可选 Firebase，未执行独立的网页前端打包。
- 当前 JitPack `com.github.rikkahub:sqlite-android:-SNAPSHOT` 的 AAR 同时包含 arm64-v8a 和 x86_64 的 `libsqlite3x.so`。仓库的 `libsimple.so` 两个 ABI 均为对应 ELF64。测试以 APK 内文件、进程映射、实际 SQL 和 FTS MATCH 结果为准。快照坐标可能漂移。
- 原项目使用 arm64-v8a。首次 x86_64 编译在安装 Python 的 `pypdfium2` 时失败。完整 arm64 编译保留该依赖，只有显式的模拟器 Debug 打包使用 x86_64 并排除这一个不可用的 PDF 渲染包。PDF 光栅化不在模拟器验收范围。保留 requery、libsimple 和 hdguard。
- 本地 `python3 tools/generate_db_schema.py --check` 与 `python3 tools/verify_db_migrations.py` 通过，覆盖 33 个本地和 8 个上游起点至 v34。目标 identityHash 为 `22de108f89f9fcd4880cc27f032991cf`。这组检查独立于 Android 仪器测试。

## 检查方法

仅使用全新 CI 模拟器和合成记录。测试代码在 `app/src/androidTest`，运行脚本在 `tools/hd-u3a`。应用进程图相关用例要求显式 fresh-avd 参数、模拟器硬件标识、x86_64 和 Debug 包名。

- `HistoryIntegrityRoomTest` 使用 AppDatabaseFactory、Room DAO 与生产仓库。检查旧式删除后 0、2、3，普通读取和错误整理拒绝，显式整理、过期快照、重复索引、损坏 JSON、分支、变量、收藏、FTS 及重开。67 行样本破坏 0、1、63、64、66 并比较原始行。另以 DAO 委托截掉第二页的最后一行，验证实际 Room 事务中的短读防护。此注入不等同于平台 CursorWindow 自发故障。
- `U3IntegrationTest` 用真实 FTS5 内容表的 BEFORE INSERT 触发器注入 ABORT，要求异常来自生产 MessageFtsManager。逐项验证全量替换、后台条件写和救援，核对消息原始行、标题及 FTS 消息 ID 与文本，关闭重开。前台经 Koin 取得 ChatService、RescueVM、仓库与应用 Room 实例，分别检查保存失败后内存、原始行、索引、事件以及下一次独立 Swipe。另用持有中的 Room 事务阻挡四次变量更新，观察提交回执。
- `DatabaseBackupTest` 使用生产 SQLiteConfiguration 验证 WAL、SHM、FTS 快照与损坏文件。`BackupManagerTest` 在临时目录走 createBackup、stageRestore、applyPendingRestore。检查 ZIP、旧 WAL、v33 暂存迁移、二次导出恢复、稀疏与坏行拒绝、整理后再恢复、设置标记、附件、收藏和完整分支。使用同一模拟器进程的测试 DataStore 和新 SettingsStore 实例，数据库关闭重开。没有跨设备安装或真实用户数据。11→12 和 30→31 的 MigrationTestHelper 改用生产 SQLiteConfiguration，保留既有断言。

## Android 编译及单元测试

记录时间为 2026-12-19 UTC。Run 链接列出每次调度，Job 链接打开对应分步日志。7 次 run 均为 failure，记录的运行时长合计 50m30s，包含排队与准备，不能当作计费金额。

|测试提交|Run|Job 日志|耗时及结果|
|---|---|---|---|
|`02a8c256ee4fd9dcdedaef23d6e9dddad3733128`|[50508555421](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50508555421)|[155847467307](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50508555421/job/155847467307)|2m55s，x86_64 的 installDebugPythonRequirements 无匹配 pypdfium2|
|`d5b315281128a906a8ab54cfaf35da96c703da5c`|[50508907792](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50508907792)|[155848562000](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50508907792/job/155848562000)|10m25s，arm64 编译通过，JVM 测试失败|
|`442971e015c65e3c645ef2fa329d2f3785ca87fc`|[50510111458](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50510111458)|[155852300013](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50510111458/job/155852300013)|9m22s，x86_64 应用成功。新增 v33 测试混合参数数组类型推断错误，随后显式使用 `arrayOf<Any>`。|
|`356048668495613c0075ee2ef73d806f0b06c7a4`|[50511156886](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50511156886)|[155855548610](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50511156886/job/155855548610)|11m53s，x86_64 应用和测试 APK 成功，核对三个原生库。Ubuntu 26.04 缺 libpulse.so.0，QEMU 退出 127，未跑仪器测试。|
|`e5805f245246000de257500142ce47403fa0c4d0`|[50512478497](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50512478497)|[155859612866](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50512478497/job/155859612866)|4m10s，补齐 QEMU 依赖，KVM 12 可用，AVD 默认目录不符。随后固定设备路径。|
|`9323ba595cf7039e15be6c7c7bbe0f080d8213f7`|[50512981039](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50512981039)|[155861171453](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50512981039/job/155861171453)|6m46s，执行七组仪器套件，性能通过。两项断言或查询失败，一组初始化失败。|
|`7b798d86d10714d71b64d5d4abe7f9a4dfa1ce42`|[50513801285](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50513801285)|[155863703556](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50513801285/job/155863703556)|4m59s，三组复测 14 项，10 通过、4 失败，阻塞。|

JDK 21.0.13.1。arm64 运行 `:app:compileDebugKotlin :app:compileDebugAndroidTestKotlin`，7m45s 成功。生产模块、Provider 与设置序列化、Room KSP、DAO 查询、RescueVM 注册、DataRescuePage Compose、资源和当次仪器测试 Kotlin 编译通过。此后新增的模拟器测试按其各自提交核算。编译只能验证静态接线，Koin 实例化与实际交互另计。

`testDebugUnitTest --continue` 统计所有模块 XML，1798 项中 1766 通过、31 失败、1 跳过。app 1236 项，28 失败、1 跳过。mediagen 53 项，3 失败。没有篡改或过滤失败测试。日志提供跳过总数，未逐项打印被跳过的方法。各失败测试文件均与固定上游同版本，未单独重跑纯上游，不能据此推断所有失败均为上游已有行为。

|测试类|失败数|证据与判断|
|---|---:|---|
|SaveGuardBehaviorTest、CardHeightMathTest|2|检查 `buildConversationAfterMessageDelete` 和 `PanelHeightCache.put(panelKey, …)`。P2H 与候选均已改用 `changeMessages` 和 `lease.key`。两项源码断言陈旧，删除安全仍需用实际故障测试判断。|
|ChubCardImportTest、JsonNullCardTest|7|依赖未跟踪的 `111.json`，文件缺失导致空指针或存在性断言失败，未导入私人角色卡。|
|AnnouncementTest、OnboardingTest、ProactiveMessageWiringTest|12|分别 1、7、4 项界面文案或源码接线检查失败。没有按失败提示改写 UI。|
|MacroEngineTest|1|timeMacros 期望“3小时”，实际为“3h”。|
|StatusTableTest|3|表格头、前后文及制表符案例未达预期。|
|CharacterBookBudgetTest、PromptInjectionTransformerTest|3|角色书豁免与世界信息预算限制，需要单独核定行为。|
|AliyunMediaGenerationProviderTest|3|工作区域名、工作区 ID 与路由测试遇到多个匹配项。|

## Room、FTS、迁移和备份

首次完整模拟器运行 `9323ba595`，Android Emulator 37.3.10，API 35 Google APIs x86_64，KVM，2 核，4096 MiB，离线执行。使用 Debug 测试 APK。以下按套件列出结果，不将 JUnit 初始化失败计作执行了测试。最后一次 `7b798d86d` 只复跑有改动的三个套件，其余结果来自前次。两次的生产代码、测试包 ABI 配置、数据库驱动配置均一致。

|套件|结果和证据|
|---|---|
|HistoryIntegrityRoomTest|2/2。严格读写、分页边界损坏、存活分支与选择、旧会话拒写、显式整理、收藏与索引、快照校验和重开通过。|
|DatabaseBackupTest|3/3。WAL 中独有的提交合并成功，忽略 SHM，快照与后续写隔离，simple 分词 FTS 搜索通过，损坏库被拒绝。|
|BackupManagerTest|首次 7/8。正常 ZIP 连续两轮各恢复 4 行，旧式稀疏索引整理后恢复 3 行。坏行和未整理缺口拒绝暂存。v33 归档经真实恢复到 v34，复核复合索引、原始分支与选择。设置标记、附件、收藏及旧 WAL 路径通过。`unsupportedSchemaIsRejectedBeforePublishing` 失败，版本 9999 没有被拒绝。|
|Migration_11_12_Test|7/7，含分支、空会话、多会话、索引及超长样本。沿用原测试断言，不推断任意超大行都能恢复。|
|Migration_30_31_Test|旧用例在 30→31 校验后查询 `usage_record` 失败。生产代码到 32→33 才建表。保留原断言并加同一份输入至 34 的完整链对照。|
|U3IntegrationTest|首次 JUnit 拒绝 Log.i 末尾推断的 Int 返回值，三项均未运行。补充显式 Unit 后另见下文。|
|U3PerformanceTest|1/1，完整 12 组对照和 6 组队列检查通过。耗时没有设定自动通过阈值。|

### 最后复测与去重结果

复测 `7b798d86d` 中 U3IntegrationTest 2/3，BackupManagerTest 7/9，Migration_30_31_Test 1/2。两次运行取各套件最后一次结果，**共 27 项，23 通过，4 失败**。此前的初始化错误不重复计入。以下结果可在 [最后一次 Job](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50513801285/job/155863703556) 的 Native Room 步骤按类名和 HD-U3A 标签核对。

- `nativeFtsRollbackAndPaging` 通过。连接为 `io.requery.android.database.sqlite.SQLiteDatabase`，SQLite 3.50.4。进程映射同时存在 `libsqlite3x.so` 和 `libsimple.so`，simple MATCH 找到 134 条预期分支。第二页少一行拒写。全量、后台、救援三次索引注入均在生产写入器抛 SQLiteConstraintException，事务回滚和关闭重开比较通过。
- `serviceFlushWaitsForDatabaseBeforeAcknowledging` 通过。阻塞 Room 写时，内存已到第 4 版，原始行保持旧值，收件箱为空。放行后 4 次提交收到 4 个更新事件，最终只改变目标分支。门控区间 11.545 ms，从开始到取齐事件 87.618 ms。只测一次，未推断所有并发顺序。
- `backfillsUsageAcrossProductionChainTo34` 通过。相同输入及断言，在完整的 30→31→32→33→34 迁移后得到两条预期记录。`backfillsUsageOfAssistantMessagesInAllBranches` 仍在 31 查询不存在的表而失败，属于测试检查时点错误。应在后续审查中分开 31 结构验证与用量回填验收。
- 其余三项失败对应以下两个阻塞问题。上述测试未由外部夹具替代生产过滤、数据库或索引实现。

### 阻塞一 · 前台删除失败后，下一次独立 Swipe 会提交旧删除

[前台用例](../app/src/androidTest/java/me/rerere/rikkahub/data/repository/U3IntegrationTest.kt) `foregroundFailureMustNotLeakIntoNextSwipe` 已通过 Koin 取得 RescueVM 与 ChatService。使用两个各有两条 Swipe 的节点，选中第一节点第一个分支。给 `message_fts_content` 装上测试触发器，删除第一节点的未选分支。只在这次保存期间触发错误，然后移除触发器，切换第二节点分支。

```text
failed deletion: memoryRetained=false diskRetained=true indexRetained=true events=0
after unrelated swipe: firstRowIntact=false indexIntact=false events=2
```

[ChatService.kt](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt) 的 `deleteMessage → changeMessages → saveCurrent → saveConversationLocked` 在 3237 行先调用 `publishSavedConversation`，随后写库，3258 行才执行提交回调。失败时历史和 FTS 一起回滚、没有成功事件，但会话内存已缺分支。下一次 `selectMessageBranch` 取该内存为基线，全量替换时把失败的删除一起提交。该例节点数未减少，缩短检查不覆盖丢失的 Swipe。第二次记录了两个事件，失败断言在事件名称检查之前，未据此推断两者的完整身份。

建议为原生编辑单独设计提交边界。优先在保存锁下准备快照、事务成功后再按代次发布和释放回执。若必须先发布，应在异常时按版本隔离未提交意图，阻止无关保存使用该快照，保留并发变量和新编辑。不能直接用旧对象覆盖当前会话。复测删除、选择、编辑、失败后重试和并发变量更新，并覆盖重启后原始行。

### 阻塞二 · 未知版本会在丢列后进入待恢复区

[BackupManagerTest](../app/src/androidTest/java/me/rerere/rikkahub/data/sync/BackupManagerTest.kt) 的 `unsupportedSchemaIsRejectedBeforePublishing` 与 `futurePayloadMustBePreservedOrRejected` 均失败。后者在隔离库给 `message_node` 增加有实际文本值的 `future_payload`，版本标记为 9999，经过 ZIP 解包与暂存，在待恢复库副本检查列。

```text
v9999 pending=true version=34 nodes=1 extraField=false liveAndArchiveIntact=true
```

[DatabaseBackup.upgradeToCurrent](../app/src/main/java/me/rerere/rikkahub/data/sync/DatabaseBackup.kt) 在 `from > target` 时只记警告，仍执行 [DatabaseSchemaReconciler](../app/src/main/java/me/rerere/rikkahub/data/db/DatabaseSchemaReconciler.kt) 的 `dropUnexpectedColumns`，随后写回版本 34。身份清单无法发现额外列的丢失，`stageRestore` 发布了不完整的副本。**原始 ZIP 与当前库探针未变，测试没有应用这份不安全副本。** v9999 是合成的未来结构，不代表当前 P2H v34 正常归档必然丢列。

建议在结构对齐前识别未知高版本并拒绝发布，保留源文件。确需支持的上游异构格式需先有明确映射及保全清单。回归覆盖同版本额外列、合法已知格式、未知高版本、已有待恢复状态和原件不变。

## 性能方法

`U3PerformanceTest` 在独立文件中分批准备节点并建立 FTS。每节点 3 个 Swipe，交替选择。普通样本为短消息和 64 字符变量值。大样本为 16,339 字符 HTML 和 32,768 字符变量值。对照取 P2H 原始 `saveBranchData`，CI 用 git show 与 diff 校对方法体，在同一候选的 Room 驱动和模型中运行，未重建 P2H 整包。没有给候选关闭校验。

每次提交末尾 1 或 10 个节点的选中分支变量，1 次预热，3 次计时，每次查回 JSON。us 为持锁后仓库事务调用的墙钟时间，包含 Room 调度、校验、序列化和提交。peakKiB 为 2ms 采样的 ART 已使用堆和结束时读数的最大值，含应用其他对象，可能漏掉瞬时峰值，不含原生分配。gc 是进程 ART GC 次数增量。不能与 U2.1 的线程累计分配直接比较。

队列探针在生产 Session 保存锁被持有时启动等待者，连续暂存四个版本并执行一笔在先的真实写入，再由 MessageFlush 合并、保存并释放四个回执。lockUs 为刻意构造的竞争等待，含提交准备时间。queueUs、commitUs、eventUs 从同一开始时刻算至进入合并写、仓库返回、回执交付，不能相加。该探针编排生产组件，另有 ChatService 实际端到端的 100 节点用例。模拟器数据仅用于本环境对比。

### Android 实测

取自 9323ba595 的性能日志，API 35、x86_64、ranchu，ART 报告进程最大堆 589824 KiB（576 MiB）。表中耗时为三轮中位数，堆为三轮最高采样读数，GC 为三轮总次数。P2H 列仅指原方法体对照。

|样本|节点|批次|P2H ms|候选 ms|P2H 堆 MiB|候选堆 MiB|P2H GC|候选 GC|
|---|---:|---:|---:|---:|---:|---:|---:|---:|
|普通|100|1|2.02|81.09|11.62|21.36|0|0|
|普通|100|10|8.61|56.61|12.25|29.80|0|0|
|普通|500|1|1.61|173.01|38.04|13.31|0|5|
|普通|500|10|6.99|161.92|38.60|13.41|0|5|
|普通|1000|1|1.46|283.85|9.14|15.68|0|8|
|普通|1000|10|6.09|273.77|9.70|15.70|0|8|
|大|100|1|3.03|426.93|10.00|51.51|0|6|
|大|100|10|24.73|478.03|17.43|52.78|1|6|
|大|500|1|3.33|2125.58|8.32|110.00|0|24|
|大|500|10|25.45|2137.05|17.86|112.38|1|26|
|大|1000|1|3.03|4194.71|8.84|186.30|0|48|
|大|1000|10|25.11|4243.63|18.67|187.25|1|48|

|样本|节点|锁等待 ms|开始合并写 ms|提交返回 ms|交付四个回执 ms|
|---|---:|---:|---:|---:|---:|
|普通|100|53.06|53.84|98.08|98.25|
|普通|500|166.02|166.41|327.76|327.82|
|普通|1000|276.78|277.11|539.95|540.03|
|大|100|413.08|413.50|838.94|838.99|
|大|500|2063.18|2063.58|4125.00|4125.09|
|大|1000|4122.35|4122.61|8292.57|8292.64|

### 性能结论

1000 个大节点中单分支中位数约 4.19 秒，批量 10 个约 4.24 秒。候选单轮 GC 达 16 次，队列实验中等锁约 4.12 秒，交付约 8.29 秒。没有发现该样本中回执早于事务返回。不同样本间进程堆起点不同，P2H 单次未触发 GC 时的堆占用也包含此前对象。这些是有界合成对照，不能当成真机耗时、峰值 RSS 或持续负载下的分位数。当前证据支持全量反序列化和扫描是主要优化方向，无法仅凭总耗时拆分每个子步骤。

建议先在同一事务内逐页验证，保留全局身份集合和目标节点，避免整份历史常驻及重复集合分配。保持逐页长度、完整分支解码、所有权、重复 UUID、选择、受影响行数和提交代次检查。对连续写入优先合并同一会话同一代次已排队的变量变化，保留所有必要事件及顺序。逐页方案仍有 O(N) 成本，需用同一矩阵、故障注入和低内存实体机复验。未新增缓存或关闭校验。

## 后续准入与验收边界

- 两条阻塞用例必须在真实 Room 上转绿，原有高版本拒绝断言也要通过。保留此次故障证据和完整迁移链对照。另需归类解决 JVM 的 31 项失败和 1 项跳过，确认性能处理方案及低内存边界。此阶段不进入构建。
- 只验证了 Android 15 x86_64 模拟器和 arm64 Debug 编译。尚未验证 arm64 实体机、API 37 运行时、低内存设备、应用进程被杀后的恢复、真实覆盖安装、Release/R8、签名或最终界面绘制。没有对真实用户库、跨版本私人备份或现有账号执行操作。
- 相对 `a26fa60dc` 的 `git diff --check` 通过。所有模块 `src/main`、`src/test` 和 `app/schemas` 保持不变。变更限 CI、Debug 模拟器 ABI 与 Python 依赖选择、Android 仪器测试和本文档。等待独立审查。
