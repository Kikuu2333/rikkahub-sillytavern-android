# HD-4A · F07 变量作用域与同源存储

F07 完整 cross 已补验。HD-4B 用同版本源码重编后，原版 cross 无跳过通过，含缺键、超限管道与 V02 回环。见 [同版本补验](HD_4B.md#同版本补验)。

**阶段性独立审查通过。** review/hd-4a 的 `ee52b5b21066449371e66dcea097fcb9a5a418b6` 完成 F07 单项开发，联合 Android 正式验收仍待进行。以下为各次提交时的记录。

**HD-4A.2 修订完成，等待独立复审。** 正式基线 `1b214b1e2c05ecb26d0f7808e1125d62dc495af2`，修订起点 `7cb25efd8ae45273886e3b8b9acf3f0abab17e8f`，业务与测试 [d6d35a2a9589c3c250a52440fca8efc5ad6bf30e](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/d6d35a2a9589c3c250a52440fca8efc5ad6bf30e)。[本轮差异](https://github.com/Kikuu2333/rikkahub-sillytavern-android/compare/7cb25efd8ae45273886e3b8b9acf3f0abab17e8f...review/hd-4a)。未正式接受 F07。

## HD-4A.2 · 直接操作 ST context 的引用

在 7cb25ef 上先以 Node 运行生产 mirror 和 guardVariableContext，使用同一可控同步桥读取提交后的状态。修改后重跑同一探针，并用 Chromium、生产资产和缓存 JVM 存储验证 chat 及 global。

| 场景 | 修订前 | 修订后 |
| --- | --- | --- |
| P04 顶层赋值 | 赋值后用原引用增加 y，保存仅得 `{"x":7}` | 得 `{"x":7,"y":3}`，原引用再次保存可更新 y |
| P04 嵌套赋值 | 已保存的 n.v 通过外部引用从 2 改到 3，再保存仍为 2 | 读回 3。外部数组及元素修改、跨刷新与不同键合并、连续保存通过。同键冲突拒绝，权威值保留 8。修改 JSR 副本不提交 |
| P05 旧 frame | 主文档仍有效，失效 frame 持有的引用写 y=99，主页面保存后实际读到 99 | 顶层、嵌套、数组、数组项和删除均明确报 Expired variable reference。再改原始赋值对象并由主页面保存，权威树仅增加主页面的 valid 键 |

[variable-port.js](../app/src/main/assets/st-runtime/shims/variable-port.js) 保留普通 JSON 赋值对象，在读取和显式保存边界检查外部引用的修改，沿原版本协议提交顶层差异。每个镜像只保留最近一份有外部对象赋值的已保存草稿。刷新或无外部对象赋值的代理保存不会让其丢失。跨多个版本重新赋入其他外部对象后，不承诺持续追踪过去所有原始别名，建议从当前 context 重新取得引用。无定时复制，不支持循环引用或自定义对象语义。

[runtime.js](../app/src/main/assets/st-runtime/runtime.js) 让 frame 独立持有未提交草稿，读取、修改和保存均校验生命周期。frame 应在有效期内调用自身 context 的保存函数。普通原始对象的直接修改无法由 Proxy 拦截，主页面保存不会读取 frame 草稿。第三方设置仍沿用原有调度。未修改 Kotlin、持久化或迁移协议。

### 本轮测试范围

- 使用缓存 `MVU_TEST_CP=/workspace/f05.jar:/workspace/lib/*` 分别运行 `node tools/st-runtime/mvu-browser.cjs --f07` 和 `--f07-settings`，通过。[浏览器专项](../tools/st-runtime/f07/browser.cjs) 包含 P01、P04、P05 和设置页 global 校验。三个变更 JS 文件的 node --check 及 git diff --check 通过。
- **完整 cross 未通过**。上轮临时编译产物未保留。现有 /workspace/out/probe.jar 的存储早于 add 协议。优先装载缓存 f05.jar 中的 VariableStorage 后，修订前后均在 cross.mjs 第 81 行失败。缓存 StSlashExecutor 对缺键返回“命令不可用：/getvar”，当前预期为“（未设置）”。仓库原断言保持不变。
- 仓库外临时副本仅略过依赖新版命令执行器的缺键提示和超限管道两项检查，其余 cross 用例通过，包括 P02、跨会话拒写、冲突和回环请求。此结果仅代表子集。待联合构建使用同版本夹具复跑完整 cross。
- 未重编 Kotlin，未执行完整 Kotlin 或 Node 矩阵。原 Node 130/131 记录保留。未构建 APK、触发 CI 或执行 Android 仪器、真机、T06。P03 入口与生命周期留联合验收，R01 留 U-R03，F08–F10 未启动。

## HD-4A.1 历史记录

固定正式基线 `1b214b1e2c05ecb26d0f7808e1125d62dc495af2`，修订起点 `f8bf7e8447b128bd6149ca859dc450455d267c77`，业务与测试 [59293454516d908b6dcff29debd26ece5a9cfd20](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/59293454516d908b6dcff29debd26ece5a9cfd20)。[仅本轮差异](https://github.com/Kikuu2333/rikkahub-sillytavern-android/compare/f8bf7e8447b128bd6149ca859dc450455d267c77...review/hd-4a)。F07 尚未接受。

## HD-4A.1 独立审查修订

先在未修改的修订起点用 Node 执行生产函数，桥和文档由夹具控制。P03 还对照了正式基线的同名函数。以下结果替代初版对相关入口的覆盖结论。

| 项目 | 修订前复现 | 修改与实际复测 |
| --- | --- | --- |
| P01 有效 frame | valid 恒真，读取自身端口抛出 `ReferenceError: check is not defined`。初版走父窗口别名，漏测此入口 | runtime.js 将同一个 check 闭包交给端口代理。Chromium 子帧通过自身端口写读 1，直接导入 st-compat/variables.js 后读取 1、写入 2，父页即时读到 2。移除后异步 updater 返回 Expired variable source，端口读写、捕获的写方法及模块读写共五项返回 Expired variable frame。逐项核对异常类型和消息 |
| P02 持有的引用 | 持有 x=1，其他入口改为 2，重新读取后用原引用写 y=3，保存无异常，权威值只剩 x=2 | variable-port.js 跟踪实际修改的对象、数组及其原始版本，提交顶层差异。chat 和 global 均保留 x=2 与 y=3。保存和交错合并后仍可用原顶层、嵌套及数组引用继续写入。同键冲突拒绝并保留 9，数组冲突保留 [22]。失效引用和跨会话写入明确报错 |
| P03 独立设置页 | 正式基线无聊天端口时 pushGlobalVars 调用 replaceGlobalVariables，初版同条件抛出 No active variable document | TavernRuntimeManager 在匹配本地 extension-settings.html 的主 WebView 顶层导航时签发独立键。VariableStorage 仅允许该无会话来源请求 global。真实 HTML 在 Chromium 中通过 context 写 1、JSR 写 2，插件设置保留且载荷不含 global。chat 读写、关闭后调用、已关闭和已换代的原生凭据均被拒绝。无所属 Panel 仍拒写 |

P02 的代理只用于直接可变的 ST context。JSR getVariables 仍返回独立副本。干净视图可刷新，旧引用写入时使用自己的版本。提交后仅重置权威结果不同的键，保留未替换的嵌套引用。若同一作用域已有另一份未提交草稿，第二份写入会明确报错，需先保存再读。失效、被替换的子树或冲突后的对象应重新获取。没有增加定时复制或整表回灌。

P03 的仓库核查只找到主运行时和 Panel 两处 TavernJsBridge 装配。主运行时默认加载 index.html，另有独立设置页资产和启动分支。未找到单独启动该 HTML 的 Android UI 路由，本轮未新增路由。页面模式标志本身不能授权，Panel 不签发设置键。换页轮换凭据，pagehide 清理后关闭，宿主更换使旧桥失效。浏览器使用生产 HTML、JS、Kotlin 凭据对象及存储，模拟 Android 导航和 JavascriptInterface。实际设备上的入口可达性、导航回调与销毁顺序留作联合核查。

### R01 损坏文件与待恢复包

新增 `corruptFileBlocksEvenValidPendingRestore`。截断带 scoped 和 messageVars 的 v1 文件，放入有效 variable-restore.json，初始化失败，两个文件内容均保持原样。换回已验证的同一安装的完整 v1 后重试，恢复快照生效，两个独立证据域保持不变，成功保存后才清理待恢复包。保留先校验原文件的顺序。

安全恢复时先停止应用，保留普通备份和原设备数据。不要清除应用数据、卸载、删除损坏文件或用空对象占位。有受支持的应用私有数据访问途径时，先离线复制整个 st_runtime 目录和待恢复文件，再在副本上核对同一安装的完整旧文件及独立域证据。只有确认可恢复全部需保留内容后，才在保留原件的前提下恢复完整文件、冷启动并核对各域。普通备份单独无法重建 scoped、旧 messageVars 和绑定证据。无完整副本或无合法访问途径时保留现场，交由维护者离线恢复，完整处理留 U-R03。

### 本轮运行范围

复用下文的 F05_LIB、F05_OUT 和 MVU_TEST_CP。执行下列命令。

```bash
bash tools/st-runtime/f05/compile.sh
python3 tools/st-runtime/f06/macros.py --f07
for mode in --f07 --f07-page --f07-panel --f07-settings; do
  node tools/st-runtime/mvu-browser.cjs "$mode"
done
git diff --check
```

独立编译通过，late 6/6，JUnit 57/57、25/25，F07 cross、回环请求和四个浏览器专项通过。首次设置页运行与夹具 jar 写入重叠，报 NoClassDefFoundError，编译结束后完整重跑通过。变更 JS 均通过 node --check。未重跑原 Node 全组，保留下文 130/131 的基线说明和原断言。未运行大型矩阵、Android 编译、仪器、真机或 T06，未制作 APK 或触发 CI。F08、F09、F10 均未启动。

## HD-4A 初版记录

初版提交时等待独立审查。 F01–F06 沿用既有验收范围。未正式接受 F07，未更新上游或正式分支，未修改签名、官方安全机制或工作流。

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
