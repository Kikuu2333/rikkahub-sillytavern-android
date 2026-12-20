# HD-U2.2 · 前台提交与备份恢复

**两项缺陷的 Android 回归通过，等待独立审查。长历史性能仍阻塞正式迁移。**

## 固定范围

业务起点为 `review/hd-u2` 的 `a26fa60dc54f4b0b9c7683c2a9a438ed73dbc7e8`。测试环境沿用 `test/hd-u3a` 的 `8784701f0e0b977cdfc133ad340cfa642588b7a8`。正式分支保留 `13b315e61c533502fc975d476d227d34030471ef`，上游仍为 `0833c318216e4c52def96d7cdd1acb7376bd6684`。未动正式签名、原生安全机制、Room 版本和 schema。无 Release、真实用户数据、付费 API 或 F06 工作。

| 修订 | 文件和用途 |
|---|---|
| `0ec8b080b2f932931888050eb93b904bade8e231` | ChatService.kt、ConversationSession.kt、TavernEvents.kt、ConversationSessionTest.kt。原生编辑提交与回执 |
| `b00c81bf63f27a443d87200949a534180ca292f3` | DatabaseBackup.kt、BackupManager.kt、RestoreSchema.kt、RestoreShapes.kt、tools/generate_restore_shapes.py、tools/st-runtime/u2/restore.py。迁移前预检及最终 Room 校验 |
| `38fe50bf0ed2f8818e9d66bd2ac0e07e438eeedd` | U3IntegrationTest.kt、BackupManagerTest.kt。移植 U3A 故障探针，扩展失败矩阵与恢复隔离 |
| `a4109cea972897cfb139efb3e6fa99fbe02d4c58` | ChatService.kt、ConversationSession.kt 和对应 JVM、Android 测试。重发截断、摘要替换与提交期间冲突保护 |

## U3A-P01

[原始 Android 故障](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50513801285/job/155863703556) 在 `7b798d86d10714d71b64d5d4abe7f9a4dfa1ce42` 注入 FTS 写入错误。删除未选分支失败时 memoryRetained=false、diskRetained=true、indexRetained=true、events=0。独立切换第二节点后 firstRowIntact=false、indexIntact=false、events=2。事务正常回滚，下一次保存使用的会话已被提前更改。

- [ChatService](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt) 对删除、切换、编辑持有 session 引用和 saveMutex。按节点及分支 UUID 在最新状态上准备一次，保存前不发布、不推进 messageEpoch、不释放回执。编辑新增分支只分配一次 UUID。重发截断和压缩也可能主动缩短历史，因此要求提交准确的来源快照。去掉压缩路径独立的提前更新。失效的压缩或截断请求必须重新确认来源。
- Room 外层事务内复读磁盘节点与 updateAt，检查准备期间的库变更，复用仓库的严格完整性、归属、rescueEpoch、Unicode 和同线程 FTS 保护。最终检查或索引失败都回滚。调用方在事务最后一次取消检查之前取消会中止提交，跨过该点后允许提交完成，在 NonCancellable 内完成交接。不能根据调用者是否还在线推断磁盘回滚。
- [ConversationSession](../app/src/main/java/me/rerere/rikkahub/service/ConversationSession.kt) 的监视器不跨数据库 I/O。提交前校验目标结构、选择和被删分支。提交到发布之间的短窗口内拒绝冲突的桥接写入，finally 解除限制。没有并发变化就发布准备结果。否则按 UUID 合并已提交的差量，保留其他节点、追加、较新变量和当前选择变化。新变量仍由 F03 队列保存。原 owner 失效或救援代次改变时不向替代会话发布。
- 成功后只释放准备时捕获且仍在等待的回执，再按本次前后快照生成 F04 事件。失败意图不排队，不随下一次编辑重放。TavernInbox 入队后唤醒失败记录警告，事件仍可拉取，不能因此重试已经提交的编辑。未更改 F05、主动消息条件提交或流式生成的增量发布协议。没有把普通前台编辑的证据推广到所有生成、队列、工具审批和通知故障。

## U3A-P02

原故障中合成 v9999 库保留一行历史，却在未知列被删除后以 v34 进入 pending。原 ZIP 和当前库尚未受损。

[RestoreSchema](../app/src/main/java/me/rerere/rikkahub/data/sync/RestoreSchema.kt) 在暂存库合并 WAL、完整性检查后，任何迁移或结构对齐前执行。高版本、无迁移路径、未知表列、隐藏列、不支持的触发器和视图、身份冲突均停止。对数据库结构的判定使用表名、列名、声明类型、非空标记和主键序号，按规范顺序计算摘要。索引和列顺序不作为数据格式身份。Room 校验最终表结构，去掉失败后伪造当前 identity 强行重开的兜底。

- `python3 tools/generate_restore_shapes.py` 从仓库 v1–34 Room 导出及 verify_db_migrations 的上游 v26–30 分叉夹具生成清单。新增支持需要复核迁移的保全语义并更新清单。当前 v34 还必须带正确的 Room 身份。旧版无 master 表只允许已知布局。上游分叉没有固定本地身份哈希，按版本和精确结构识别，有身份则要求格式合法。这不是备份签名验证。
- 已知 Room、Android、SQLite 内部表及 FTS5 派生表单独处理。25→26 会移除旧知识库，检测到仍有记录时拒绝。保留既有迁移语义，例如 30→31 把旧记忆文本合入 profile。既有显式上游兼容导出本身会裁掉发行版专有内容，不能反向恢复已裁掉的信息。测试验证导入支持范围内的历史。没有扩展通用跨发行版转换。
- 仅对独立副本做转换，保留升级前后节点、楼层、选中分支、消息身份清单校验。stageRestore 在数据库、设置全部通过后才 publish。不覆盖已有 pending，异常时只清理本次 preparing 目录。测试的 WAL 标记改放在真正的 ConversationEntity 行，未在生产代码为测试表开例外。

## 本地回归

| 命令或套件 | 结果 |
|---|---|
| node --test --test-isolation=none tools/st-runtime/*.test.mjs | 118/118 |
| tools/st-runtime/f05/compile.sh 与 tools/st-runtime/u2/test.sh | 独立 Kotlin 60，DataLossPreventionTest 4，思考链与 Provider 190，会话与恢复 20，模型注册等 14，全部通过 |
| python3 tools/st-runtime/u2/database.py | 文件 SQLite 的 17 类错误、FTS 回滚、后台过期写、救援、Unicode、8 个写入者、关闭重开 67 节点和 134 分支通过 |
| python3 tools/st-runtime/u2/restore.py | 生产预检接入文件 SQLite，34 个本地结构和 5 个上游结构通过，10 个异常拒绝。仅验证结构准入，不代表全部旧版都完成了 Android 迁移 |
| node tools/st-runtime/mvu-browser.cjs --f05 | Chromium 与本地 HTTP/SSE 通过，含重试、工具、审批、Hook 失效、异常和中止零调用 |
| git diff --check | 通过 |

## Android 实测

仅测试分支使用已有模拟器配置。工作流在编译前比对本次业务 SHA 的生产代码、JVM 源文件、Room 导出和四组仪器测试，编译后再核查生产源码和 schema。候选不含测试分支的 ABI、Python 依赖裁剪、工作流、打包或签名配置。

| 阶段 | Android 测试提交 | Actions 日志 | 结果 |
|---|---|---|---|
| 首轮，业务 38fe50bf0 | `c7027d7e85463a90cd81bb5e8f4f406f3bdc1b9b` | [50569404933 / 156037570124](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50569404933/job/156037570124) | 21/21 |
| 最终，业务 a4109cea9 | `800bcd3fdf62e27e3e3e3f2bc44cb2c13b690cab` | [50570218515 / 156040189838](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50570218515/job/156040189838) | 22/22 |

两轮均成功。最终 Android API 35、x86_64、KVM、ranchu，生产 AppDatabaseFactory、Room/KSP、requery SQLite 3.50.4。日志确认加载 libsqlite3x.so、libsimple.so，simpleMatches=134。使用离线、一次性模拟器及隔离合成数据。仅构建 CI 测试所需的 Debug 与仪器测试包。

| 最终套件 | 结果 | 实测要点 |
|---|---:|---|
| HistoryIntegrityRoomTest | 2/2 | 损坏页拒写和拒绝暂存、稀疏索引显式整理、旧快照失效 |
| DatabaseBackupTest | 3/3 | WAL 合并、无 SHM、FTS 快照、坏库拒绝 |
| [BackupManagerTest](../app/src/androidTest/java/me/rerere/rikkahub/data/sync/BackupManagerTest.kt) | 11/11 | 正常 v34、v33 迁移、已支持的上游兼容 v25 导出再导入、异常 ZIP 隔离、设置和附件 |
| [U3IntegrationTest](../app/src/androidTest/java/me/rerere/rikkahub/data/repository/U3IntegrationTest.kt) | 6/6 | 真实 FTS 故障、分页、前台矩阵、取消与并发、截断压缩、变量交付 |

### 数据行与事件

`foregroundFailureMustNotLeakIntoNextSwipe` 的最终日志如下。

```text
failed deletion: memoryRetained=true diskRetained=true indexRetained=true events=0
after unrelated swipe: firstRowIntact=true indexIntact=true events=2
```

五种操作均在 message_fts_content 插入时触发 SQLiteConstraintException，堆栈到达生产 MessageFtsManager。失败时会话、原始行和索引不变，无成功事件。下一次独立操作只改变第二行 selectIndex，先 message_swiped，后 message_updated。明确重试后逐行核查节点 UUID、会话 UUID、顺序、含消息 UUID 和变量的完整分支序列化、选择及 FTS 消息 ID 和文本。通过 VACUUM INTO 生成独立副本，用新的 Room 实例重开再查原始行和索引。

| 重试成功的操作 | 观察到的事件顺序 |
|---|---|
| 删除未选分支 | message_swipe_deleted → message_updated |
| 删除已选分支 | message_swipe_deleted → message_swiped → message_updated |
| 删除整节点 | message_deleted |
| 切换 | message_swiped → message_updated |
| 编辑并注入唤醒异常 | message_edited → message_updated |

另在占用 Room 事务的条件下启动保存，等 saveMutex 已锁再取消或更新变量。取消时无泄漏。变量场景保留原分支的新值，收到 message_updated → message_swiped → message_updated，队列清空后没有重复事件。独立四次变量写入得到四个回执。截断和摘要替换各注入一次 FTS 失败，随后成功保存摘要，过期截断被拒绝。覆盖的是实际保存入口，没有调用模型生成摘要。准备后追加、失效、删除目标与桥接写入冲突等精确交错由独立 Kotlin 直接调用生产会话方法验证。未模拟断电、进程重启或任意线程交错。

### 暂存区与原件

原失败用例 unsupportedSchemaIsRejectedBeforePublishing 和 futurePayloadMustBePreservedOrRejected 都通过。v9999 在预检直接拒绝，额外载荷用例验证源 ZIP 字节和 live 标记不变。v34 带有效值的未知列、未知表、错误 Room 身份分别验证拒绝原因、无 pending、无遗留 preparing、源 ZIP 字节、当前库标记、当前设置和附件。已有有效 pending 时再尝试恢复，待恢复文件路径和字节完全一致。未对正在运行的整库文件做二进制静态比较。

v34 两轮实际 ZIP 备份、暂存、应用与重开各保留四个节点。损坏及稀疏历史拒绝后，显式整理再走第三轮，保留三个节点。核对设置、附件、收藏、原始行和分支。v33 经升级实际应用并复查索引，v25 使用生产兼容导出，复查升级后的待恢复库副本。没有把这两种验证视作所有异构发行版的互通保证。

## 结论及剩余阻塞

本轮 U3A-P01、U3A-P02 的复现用例和新增回归已通过，待独立审查。**不具备正式迁移或 Release 准入条件。** [U3A 记录](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/8784701f0e0b977cdfc133ad340cfa642588b7a8/docs/HD_U3A.md) 的长历史开销仍独立阻塞。此次前台编辑还增加了一次事务内复读，准备和归并也有开销，未重新量化。没有引入缓存、减少校验或启动性能优化。

未重跑整个 Android JVM 失败集及 Migration_30_31_Test 的已知检查时点问题，不据此宣布它们已解决。真实 arm64 手机、低内存、真实跨版本私人备份、升级安装、Release/R8 及进程被杀时的恢复仍未验收。本文档提交只追加报告，业务及套件以最终 Android 测试所核对的 a4109cea9 为准。
