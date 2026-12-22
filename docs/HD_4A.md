# HD-4A · F07 变量作用域与同源存储

**HD-4A 候选完成，等待独立审查。** F01–F06 沿用既有验收范围。未正式接受 F07，未更新上游或正式分支，未修改签名、官方安全机制或工作流。

| 审查点 | 提交 |
| --- | --- |
| fix/mvu-compat 固定基线 | `1b214b1e2c05ecb26d0f7808e1125d62dc495af2` |
| T06 补录 | [a24281a1756b62268751f3f075ba8415acbe242f](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/a24281a1756b62268751f3f075ba8415acbe242f) |
| F07 业务 | [4756e0fdf0bd3b9000c8073386c3337be8d42805](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/4756e0fdf0bd3b9000c8073386c3337be8d42805) |
| 回归与夹具 | [9dbedaf626b313b24a10fc7e9c8d81c41afae32a](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/9dbedaf626b313b24a10fc7e9c8d81c41afae32a) |

[基线到 review/hd-4a 的完整差异](https://github.com/Kikuu2333/rikkahub-sillytavern-android/compare/1b214b1e2c05ecb26d0f7808e1125d62dc495af2...review/hd-4a)。T06 由用户补充真机确认，重启后聊天记录正常保留。本轮未重跑 T06，未扩大其他测试结论。

## 依据与修复前复现

核对固定 [ST variables.js](https://github.com/SillyTavern/SillyTavern/blob/82b64a45c34facbc98ff4b9f33c067d3ccab6a17/public/scripts/variables.js)、[JSR variables.ts](https://github.com/N0VI028/JS-Slash-Runner/blob/49d19ce4d63118a8dc77de104063bc6ccd83ae05/src/function/variables.ts) 和 [STscript 文档](https://docs.sillytavern.app/usage/st-script/)。local 与 chat 对应 `chat_metadata.variables`，global 对应 `extension_settings.variables.global`。沿用已有语法和调用面。

以下在修改业务前用固定基线执行，均为合成数据。JVM 用生产存储和输入框函数，替身只提供 Android 依赖、资源与设置形状。Node 用生产 shim 与 runtime 保存、刷新函数，桥和时钟可控。

| 操作 | 基线实测 | 候选实测 |
| --- | --- | --- |
| 在 A 的原生存储写 x，立即从输入框 GET | 原生为 native，输入框显示（未设置） | JSR 写 first，输入框立即返回 first。脚本写 second，JSR 立即返回 second |
| 导入旧 A.x=legacy，删除，再执行旧导入 | 重新出现 legacy | 真实文件保存并重开，删除键、清空作用域、移除聊天均保持删除 |
| JSR 在 A 写 x=1，立即原生读并刷新 | 两次均为空对象 | 同步提交，刷新不丢值 |
| A 写 x=2，切 B 后驱动旧保存计时器 | B 收到 A 的 x=2 | A/B/C 同名值分别为 A/B/C，旧回调与同键冲突被拒绝 |

仅复现了上述分裂、补入和延迟归属问题。旧实验中桥偶发空 JSON 的全部成因仍无从确定。

## 读写入口

[存储与提交协议](../app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernVariableStore.kt) 的生产实例只有 TavernVariableStore。VariableStorage 提供同一实现的独立文件测试实例。chat 以会话 UUID 为键，global 共用一棵树。调用方显式选择 local 或 global。缺少会话时本地宏不读写全局，不借用活动聊天。

| 入口与关键文件 | 数据流 |
| --- | --- |
| ChatPage、MacroVarSlashOps、ChatSlashHost、StSlashExecutor | 输入框本地命令、快速回复、完整脚本和 triggerSlash 共用原生操作。列表只读。缺键提示限于命令输出，条件查找保留空值。拒写中止该变量命令的管道。输入框 /reroll-pick 保留数值键 `__pick_reroll_seed`，脚本原有 UUID 键 `__pick_reroll_seed__` 独立 |
| [PlaceholderTransformer](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PlaceholderTransformer.kt)、MacroEngine | 普通请求、开场白、动态注入共用 TavernVars。ChatService、ChatPage 和 GroupChatPage 传入所属会话。DynamicReads 拒绝副作用。保留 `allowVarMutations = reusedFrozen`，未变更冻结缓存 |
| StRegexedText、ChatSlashHost.expandMacros、TavernRuntimeManager.evaluateMacrosFromJs | 显示层、脚本展开和 JS substituteParams 使用同源适配器。未改变正则执行层或显示副作用时机 |
| [runtime.js](../app/src/main/assets/st-runtime/runtime.js)、[variable-port.js](../app/src/main/assets/st-runtime/shims/variable-port.js)、variable-shims.js、st-compat、EJS | JSR、ST 变量函数、ctx.variables、直接改 context 后保存、变量编辑器及列表均由同步请求读写。旧 getLocalVariableJson/getGlobalVariableJson 和元数据只提供投影，移除两条无凭据整表写桥。编辑器用加载时的版本提交 |
| [webui/app.js](../app/src/main/assets/webui/app.js)、WebCardShared、WebChatSurface | CONVERSATION 页面和卡片通过本页 inbox 凭据读写。旧匿名设置消息不能写 local/global。其余域沿用原有处理。整页宏请求在调度后核对文档身份 |
| StSettingsImporter、SettingsControlTool、SettingsStore、BackupManager、ConversationRepository | ST 导入直接替换 global。设置工具通过原路径访问当前 JSON，写入限定一个作用域。Settings 旧字段仅供迁移和备份兼容。成功删除会话后移除对应聊天变量，保留历史消息证据 |

消息和 Swipe 仍以 Room 会话分支为权威。character、preset、script、extension 不参与合并。普通宏读取只做输出转换。缺键的 has 为假，空串和 JSON null 的 has 均为真。JS 读回原类型，宏可把 null 显示为空。命令 set 写字符串，数值运算返回数值，数组追加保留数组，原本用字符串编码的容器保留字符串。索引修改只动目标项。每域 5000 个顶层键，超限拒绝整次提交，已有超量数据可保留和缩减。

## 同步、冲突和身份

1. JS 每次 getVariables 从权威内存取得独立 JSON 副本。修改副本不自动提交。成功响应表示原生已发布。内存版本随作用域变化，磁盘和 UI 重绘不参与读取。
2. replace 是全量替换。用原读出对象提交时校验原版本和来源，全新对象按调用时取得的版本替换。自行序列化、展开或深拷贝会丢失来源，跨异步操作应使用 updateVariablesWith。它与 insert、delete 按读时基线提交顶层差异，返回原接口结果。不同键允许交错，同键即使改回原值也拒绝。嵌套路径按所属顶层键冲突。整表替换及变更索引达到上限时使旧版本失效，失败后需重读再计算。
3. 直接编辑 ST context 时保留未提交草稿。saveMetadataDebounced / saveSettingsDebounced 同步提交差异，冲突抛错并丢弃失败草稿。刷新不会把旧镜像回灌。仅第三方设置仍有独立计时器，保存排除 variables.global，保留其同级字段。第三方设置回调接受与 DataStore 实际持久化分别发生。
4. 主运行时核对 F02 绑定、宿主 WebView 及现有文档凭据。旧 frame 方法和异步 updater 失效。Panel 必须在创建时已匹配路由会话，还需注册、端口和有效文档键。整页用独立 F04 inbox。旧页、无所属文档和切换后回调不得向新会话提交。凭据用于生命周期校验，不向脚本授予原生注入权限，也不提供同源脚本间的安全隔离。

## 迁移和恢复

- SettingsStore 首次读取真实设置后、发布前初始化。未初始化不接受写入。接受既有 v1 的 global、chats、scoped、messageVars 和早期导入器的单 global 对象。结构未知、解析或读取失败时保留原文件，禁写，不以空文件覆盖。日志不输出迁移值。修复或恢复文件后重启再试。
- `files/st_runtime/vars.json` 的 version 2 与完整数据同次原子替换。保留 scoped、messageVars 和原独立 message-bindings 证据。已有 JSON 优先，其次为旧整页具名 global 的类型化值，再补旧 Settings 字符串。冲突旧值按来源保留在 legacyConflicts，旧设置不清空。旧整页 local 缺少会话归属，保留原证据，不猜测分配。
- v2 不再按缺键补入。旧版本没有可靠的删除记录或修改时间，首次合并可能带回历史已删键，也无法推断真实先后顺序。迁移写盘前中断，下次从原始文件重新计算。移除聊天后本进程拒绝旧会话写入。Room 删除和变量文件保存不构成跨文件事务。
- 内存变更约 800 ms 后集中保存。写者串行，在取得写锁后再取快照，唯一同目录临时文件写入、fd.sync 和原子替换完成才推进已保存版本。写入中新增的版本仍待保存。后台失败约 1600 ms 后再试一次，持续失败保留脏状态，后续修改或显式 flush 可重试。显式 flushNow 与 /forcesave 只保证所取版本，失败返回错误。突然杀进程可丢失尚未落盘的变更，不承诺断电时目录元数据持久性。
- 普通备份的 settings.json 附加 `tavernVariables`，其中 snapshot.version 为 1，global 和 chats 保留 JSON。旧阅读器用字符串投影，投影不会写回运行中的 Settings。显式恢复沿 PendingRestore 暂存 `files/st_runtime/variable-restore.json`，新快照替换两域，旧备份按提供的字符串键覆盖。restoreId 随 v2 一起持久化，重复暂存不会重复应用。上游兼容导出仍按上游字段过滤。完整运行时目录、冲突历史和所有独立域的跨设备备份仍属 U-R03。

## 可重复验证

在仓库根目录执行。使用 Java 21、项目固定独立 Kotlin 依赖、Node、Playwright 和 Chromium。下列路径为本次工作区缓存。

```bash
export F05_LIB=/workspace/lib F05_OUT=/workspace/f05.jar
bash tools/st-runtime/f05/fetch.sh
bash tools/st-runtime/f05/compile.sh
export MVU_TEST_CP="$F05_OUT:$F05_LIB/*"
python3 tools/st-runtime/f06/macros.py --f07
python3 tools/st-runtime/f06/positive.py
node tools/st-runtime/mvu-browser.cjs
node tools/st-runtime/mvu-browser.cjs --f07
node tools/st-runtime/mvu-browser.cjs --f07-page
node tools/st-runtime/mvu-browser.cjs --f07-panel
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{RuntimeBinding,TavernMessageData,TavernEvents,GenerationHooks,DynamicPrompts}Test \
  me.rerere.rikkahub.data.sync.PendingRestoreTest
node --test tools/st-runtime/*.test.mjs tools/st-runtime/f06/*.test.mjs
```

| 范围 | 实际结果 |
| --- | --- |
| V01、V04 | [跨语言测试](../tools/st-runtime/f07/cross.mjs) 通过。脚本、输入框、显示、请求、开场白与 JS 宏读到 input / world。交换读写、删除、索引、对象、数组、数字、数字字符串、布尔、空串、null、缺键及超限管道均通过 |
| V02 | [回环 Provider](../tools/st-runtime/f07/cross.kt.in) 通过。真实 ChatCompletionsAPI 发送的 messages 依次含 HIT07、REQUEST-wireA-wireG、SEND-wireA/wireA/wireA/wireG。SCAN-wireA/wireA/wireA/wireG 只触发扫描，未进入请求。命名 set/inc 和简写自增未改变存储版本 |
| V03、V05 | 同角色 A/B 与另一角色 C、共享 global、无会话、切换、刷新、旧镜像、异步冲突、桥拒写和第三方设置通过。[浏览器专项](../tools/st-runtime/f07/browser.cjs) 的 COMPAT 和 CONVERSATION 回读正确，销毁 frame 与换文档均拒写，消息行不变。模拟 Panel 注册换键后 3 种旧调用均失败 |
| V06、V07 | [VariableStorageTest](../app/src/test/java/me/rerere/rikkahub/VariableStorageTest.kt) 用真实目录和 v1 JSON、旧字段映射、重开文件、显式恢复、坏文件、故障写者和锁存器通过。旧快照被阻塞时新保存不能抢跑，最终重读为新值 |
| V08 通过 | 独立编译通过。宏与作者注 57/57，变量与脚本组 24/24，F02/F03/F04/F05/F06 与 PendingRestore 组 77/77。F06 late 6/6、positive.py 和既有 MVU 浏览器通过。初次浏览器运行发现夹具缺少新桥及未装载 ST 对象时的代理异常，补接真实存储并修正初始化后重跑通过。变更 JS 语法和 git diff --check 通过 |
| V08 既有失败 | Node 全组含 F01 世界书、生命周期、消息、事件、Hook 和 F06。固定基线与候选均 130/131。唯一失败为 [native-events.test.mjs](../tools/st-runtime/native-events.test.mjs#L108) 的 B06/B07/B08/B16 源码检查，仍匹配 insertConversation(toSave) 等旧序列，基线已使用 insertSession 及带附加参数的更新。未修改该断言 |
| 未运行 | 无 Android SDK、系统 Gradle 和本地 Gradle 缓存。未运行 Android 模块编译、仪器、真机、完整备份恢复或杀进程矩阵，未制作 APK、未触发 CI |

独立 JVM 通过替身提供 Android、Compose、Koin 依赖，提取生产显示和 JS 宏求值函数，脚本宿主由代理接到真实存储。浏览器运行生产资产，用同步 RPC 模拟 JavascriptInterface。以上不证明 Android 接线、系统 WebView 或 Room 生命周期已经通过。

## 联合验收交接

在联合 Android 构建上用 A/B/C 复做 V01–V05，核对真实请求、切页、刷新、旧 Panel、编辑器和插件设置。导入有冲突的旧设置和 v1 文件，执行删除、替换、删除会话，显式保存再冷启动。另测保存前强杀、IO 失败重试和新旧备份恢复，核对消息各 Swipe 与独立域。F08 留正则作用范围，F09 留首步门控、宏语法与副作用，F10 留当轮更新次序和真机根因。HD-3B.5 其他观察继续原样保留。
