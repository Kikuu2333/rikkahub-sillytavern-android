# HD-4F.2.2A 消息操作与变量读取契约

本候选等待独立复审。只修改消息选择、变量读取及直接关联的失效检查。未改测试构建和正式分支，未构建 APK。测试使用中性数据。

## 起点与审查顺序

初始工作区没有检出。先用 git ls-remote 核对远端，目标分支尚不存在。克隆后工作树干净，从业务候选精确 SHA 创建 review/hd-4f-2-2a。原始提交关系如下。

| 分支 | SHA | 与业务候选的关系 |
|---|---|---|
| fix/mvu-compat | `1b214b1e2c05ecb26d0f7808e1125d62dc495af2` | 祖先，落后 68 个提交 |
| review/hd-4f-2 | `7dba7da722892d8c96b36acff6a393ec9e70a989` | 本次基线 |
| test/hd-4f-2-1-release | `0621b75a362ed99cf9615c8d384ab933e7385cd2` | 另有 2 个后续提交，未继承 |

[审查全部差异](https://github.com/Kikuu2333/rikkahub-sillytavern-android/compare/7dba7da722892d8c96b36acff6a393ec9e70a989...review/hd-4f-2-2a)。前置记录见 [F07](HD_4A.md)、[F09](HD_4B.md)、[HD-4F.1.1](HD_4F_1_1.md)、[HD-4F.2](HD_4F_2.md) 与 [HD-4F.2.1](HD_4F_2_1.md)。

| 提交 | 关注点 |
|---|---|
| `dce8f73ae939441e0272e528ce3afc9dcd15fb23` | F14.3 纯选择分类、冲突和原生提交测试 |
| `5a5152dc3de9da4e22bac5edf9e953a302a23688` | F19 只读聚合、Panel 与脚本身份、状态栏 |
| `44512137a0ff1609355f85de3946d5b0fbd2f6a4` | R03 固定文档、作用域请求和切换测试 |
| `77c55e38eb59b12e9210edbc4ffeadef71a0d9e6` | F14.3 补查仅查询末层的地址复用，增加 Chromium 与 JVM 联合用例 |

## F14.3 选择与变量写入

基线 `shims/message-data.js:89–126,154–164,293–340` 的 remember 把未确认读之间的 revision 差异记入 ambiguous。只给 message_id、swipe_id 也会经过 previousTarget，尚未到达原生结构校验就抛出 Ambiguous message snapshot。生产 JS 加记录型桥复现了下面的差异。历史设备上的具体第二次读取来源仍未知。

| 对同一节点的操作 | 基线 | 候选 |
|---|---|---|
| 更新变量修订，不再读，选择 Swipe | 成功 | 成功 |
| 更新修订，普通重读或经 getMvuData 重读 | 两者均抛歧义异常 | 两者均能连续选择 |
| 已观察替换，再以负数别名选择 | 模拟桥观察到请求可越过绝对地址的拒绝 | 两种地址均拒绝 |
| 只查末层，再插入、删除或截断并复用 | 第一次修复后追加的三个用例仍可误提交 | 三项均拒绝，有来源的新对象可提交 |

候选 `message-data.js:77–140,201–226,288–331,362–396` 把纯选择限制为整批无来源、只有地址字段和整数 swipe_id 的输入。先复制字段再分类和合并，混合批次、正文、变量、返回对象保持原路径。选择按当前地址读一次，先记录变化，再检查绝对和相对地址、会话、代次、节点、选中项、有序分支 UUID 及历史冲突。counted 保留仅计数时交出的节点地址。插入锚点、删除和轮转也会留下冲突证据。合法切换只推进选中项，不消除变量歧义，不把旧数组重新授权。原有带来源写入仍需在成功提交后匹配最近快照才能确认。异步更新器、事件目标的正文和修订校验、重建数组保留全部字段的限制均保留。

原生链路已逐段检查。TavernMessagePort.write 核对 token、chat。ChatVM.messagePort 向 ChatService.commitMessageData 传入当前文档有效性检查。后者在会话锁内检查可信历史、会话所有权和提交前有效性。候选 `TavernMessageData.kt:128–200` 的 patchMessages 核对 owner、楼层、相对位置、节点、选中项、分支序列及目标范围。changes 中每个变量覆盖按分支 UUID 和 revision 校验。纯选择没有 changes，保留并发写入的各分支变量。未放宽原生提交逻辑。JVM 验证切换、并发变量保留、重排、替换、截断、插入及异会话拒绝。

## F19 只读快照

基线 `shims/variable-shims.js:103–110` 只读 global 和 chat。中性状态栏直接执行 `const state = getAllVariables(); const stat = _.get(state, 'stat_data', {})`。楼层内有 count=0，修复前初次显示、恢复显示及 TavernHelper 调用均得到 undefined。修复后三者均得到 0。修改返回对象不会改变下一次结果。

对照固定 [JS-Slash-Runner variables.ts L87–107](https://github.com/N0VI028/JS-Slash-Runner/blob/c73b9b497d46eaa704b95159f20a9c4cea611667/src/function/variables.ts#L87-L107) 的 assign 与 klona 语义。

| 调用位置 | 从左到右覆盖同名顶层键 |
|---|---|
| 消息 Panel | global → 当前 character → chat → 从可见起点到当前楼层的各选中 Swipe |
| 非消息脚本 | global → 当前 character → 本脚本 → chat |

- `HtmlWebViewBlock.kt:336,625` 将实际创建键交给桥。Inline、子片段和 Fullscreen 共用前两段节点与选中消息 UUID。TavernJsBridge.readAllVariables 使用原生持有的键，脚本参数不能改变 Panel 的楼层。过期选中项和不可见边界拒绝请求。
- `runtime.js:2472–2491,3652–3667,4752` 在脚本装载时保存显式 ID，帧入口检查有效性。角色使用 RuntimeBinding 的助手 UUID，避开宿主固定为 0 的展示下标。无可归属身份时跳过对应桶。预设、其他脚本、生成的临时 ID、default、未来楼层和 YAML 预览都不参与。
- `TavernMessageData.kt:59–76,297–315` 复用同一不可变 Conversation、ownerIndex 和 offset。variablesThrough 只投影已选中消息的 mvuData。未物化的 pendingGreetingNode 只有主分支有存储，物化后按实际选中 UUID 读取。需求边界之外的正文和未选中分支无需传过桥。历史扫描成本随可见前缀增长，聚合数据只跨桥一次，文档有效性另有检查。
- `TavernVariableStore.kt:214` 在存储锁内浅覆盖。后一个 stat_data 整体替换前一个。缺失键沿用前值，空对象不会删除其他顶层字段。读取前后确认绑定、消息端口、会话、助手和文档。会话投影与变量存储各读一次，没有跨存储事务。
- `variable-shims.js:71` 与 `variable-port.js:175` 返回新解析的 JSON，不走普通消息 read、remember、变量 mirror 或来源注册。不碰 seen、ambiguous、replaced、origins、arrayGuards、mutationVersion，不初始化、不保存、不发事件。缺文档、未初始化存储或桥拒绝时报错，不重试其他会话。已初始化的空会话仍可读非消息作用域。

## R03 定向核查

ChatPage.kt:510–605 在页面恢复且会话就绪后设置供应器和 messagePort，再调用 setActiveConversation 并发布 panelRoute。TavernRuntimeManager.kt:2261 起先使旧 PanelSession 失效，切换不可变 RuntimeBinding，再重建事件收件箱、发送切换事件。脚本 isCurrent 校验运行实例和代次，初始化回执经过 hooks(key)。供应器逐项更新与 WebView 异步退场之间存在观察窗口。未证明原始两套世界书来自该窗口，也未重做发布者调查。

发现两个可确定复现的 JS 问题。作用域桥失败后可取回旧内存值，旧异步作用域更新器可经替换后的窗口提交。新增 Node 用例修复前 0/2，修复后 2/2。另发现面板消息访问原来在首次调用才记住 binding，退场后迟到的首次调用理论上可能取得新身份。是否存在仍注册且可调用的真机窗口未证实。

- `TavernRuntimeManager.kt:3106,3245–3293,3380` 改为复用构造时的 panelOwner，消息读取返回前再检查。Panel 端消息 API 与变量端口都验证原始文档键。相同文档停放不自动改绑，导航换键后旧调用拒绝。
- 托管的 character、script、preset 通过 scopedVariableRequest 携带原文档键，在 VariableStorage.scopedRequest 锁内复核。移除 JS 失败缓存，异步更新器固定原端口、帧和作用域。隐式角色与脚本使用可归属的 UUID 与脚本 ID。存储文件和已有键格式不变，未迁移 char:0 等不明归属值。显式复用同一脚本 ID 仍共享既有桶。未给同作用域并发覆盖新增版本事务。

| 要区分的现象 | 确定性验证及界限 |
|---|---|
| 旧面板读本会话 | A 有效时得到 A 的标记 |
| 旧面板读新会话 | A 投影后切到 B、已切换、A→B→A、持 A 身份访问 B 端口均无快照。新 B 读取只有 B |
| 旧操作拒绝 | 文档换键后普通消息读、聚合、旧 Promise 均拒绝。模拟提交切换后未发布消息 |
| 暂态混合 | 夹具保留已经显示的 A 值并同时取得 B 值，可观察两份结果共存。没有证明真机出现同一快照混合或实际 UI 时序 |
| 跨会话落盘 | 在 scoped 与 chat 提交检查之间切换，版本不动。flushNow 后重开实际变量文件，A、B 与角色桶均保持原值。未连接 Room，无法判断历史设备是否发生污染 |

ChatService 的消息发布和后续 messageFlush 使用原 session、会话 ID 及历史戳，写盘前还检查会话管理器中的实例。已被 A 接受的写入可在切换后保存到 A。变量文件与 Room 的原子性、旧层渲染残留、供应器交接期间的世界书来源需另行验证。最小设备复查可在两套中性标记下暂停 A 的异步更新，切至 B，再放行 A 并重开两会话，分开记录代次、文档键、助手、节点与分支、版本及两种存储结果。

## 回归记录

命令从仓库根运行。以下分组有交集，不相加。Node 24.22.3，Chromium 156，Playwright。独立 JVM 沿用 F05 的 fetch.sh、compile.sh、F05_LIB、F05_OUT 与 MVU_TEST_CP。使用 JDK 21、Kotlin 2.4.21。MessageQueueTest 在 F05 脚本之外单独作为 friend 模块编译。

| 命令或分组 | 结果 |
|---|---|
| 变更的 JS、CJS、MJS 执行 node --check，git diff --check | 通过 |
| `node --test tools/st-runtime/*.test.mjs tools/st-runtime/hd4f2/draft.cjs` | **141/142**，含消息 **83/83**、F17 Chromium 草稿和失效检查。唯一失败见下文 |
| `node --test tools/st-runtime/hd4f1/browser.cjs` | 仓库 MVU **32/32**，保留原初始化和 R02 回归，新增脚本身份用例。未重做双实例调查或外部 beta 矩阵 |
| `node tools/st-runtime/mvu-browser.cjs --f19` | 中性状态栏、三种挂载键、重复读取、换键后旧读和异步写拒绝通过。封面 → 菜单 → 信件每次切换前由第二写入者更新，再聚合并经 MVU 接口重读。三分支数值依次为 [0,1,2]、[10,1,2]、[10,11,2]，旧选中 UUID 的聚合失败 |
| 同一 mvu-browser.cjs 默认与 --f05、--f07、--f07-panel、--f07-page、--f07-settings、--buttons | 七条命令均退出 0，含事件、变量镜像、过期帧、两类页面与设置页、生成和按钮 |
| JUnitCore 的 TavernMessageData、RuntimeBinding、TavernEvents、GenerationHooks、DynamicPrompts、ConversationSession、ConversationSessionDraft、MessageQueue 八组 | **101/101**，包括本轮三项原生回归。最终在空输出目录重编 F05 后再次运行八组及 --f19，结果一致 |
| `python3 tools/st-runtime/f06/macros.py --f07 --f09` | 晚绑定 6/6，JUnit 59/59 和 25/25，变量跨入口、M01–M04、I03 与 M01–M08 通过 |
| `python3 tools/st-runtime/f06/macros.py --f08 --f10 --floors` | 首次缺 TypeScript。依照 HD-4D 在仓库外补齐固定 Node 依赖及原 MacroLike 夹具需要的 49d19ce4 源文件，整条命令重跑通过。含草稿、楼层重开、V01–V07、取消交接及 save、restart、interrupt（预期退出 73）、recover。非法正则为原负例 |
| `bash tools/st-runtime/hd4f2/messages.sh` 与 `python3 tools/st-runtime/hd4f1/bridge.py` | 草稿 CAS、M02–M10、V04、P02、原生世界书和脚本身份探针通过 |

已登记的 `tools/st-runtime/native-events.test.mjs:108` 仍失败。静态检查查找 insertConversation(toSave)、updateConversation(toSave)、committed?.invoke 的旧字面顺序。生产保存已使用 insertSession、expectedStamp 等路径。未修改断言或保存逻辑，不能将全组记为全绿。

Chromium 经同步 RPC 使用生产 JS、TavernMessagePort、Conversation 与 VariableStorage，桥注册、文档键和面板宿主由夹具提供。停放以 DOM 摘下和重新挂载模拟，重建使用新文档。独立 JVM 不包含 Android WebView、实际 Compose 缓存和 Room。

### Android 编译与待验证范围

Gradle 9.6.0、JDK 21、SDK Platform 37.0、Build Tools 36.0.0。当前工作区起初没有 Gradle 和 SDK 缓存。在仓库外临时安装工具，按官方仓库元数据登记解压后的平台。沿用 HD-4F.2 的外部 Gradle init 脚本方式，在 application、library 的 finalizeDsl 中将 externalNativeBuild.cmake.path 置空，Firebase 保持默认关闭，排除 `:web:buildWebUi`。未改仓库构建文件。运行 `:app:compileDebugKotlin :app:compileDebugAndroidTestKotlin` 成功，198 项中执行 194 项。最终代码再以 --offline 复核成功，198 项中执行 3 项，其余 195 项为最新。仍有 platform-tools 缺失、Navigation3 实验注解、createComposeRule 和 Gradle 弃用警告。未配置签名，Debug 插件因子使用构建系统的占位值。

没有验证 NDK、Web UI 资源、签名插件、R8 或 APK。未运行 instrumentation 或真机。后续设备端需分别核对 Inline/Fullscreen 的实际创建、停放和恢复，开场白切换后的 UUID 与变量、历史面板的显示范围，以及快速跨角色切换后重开 Room 和变量文件的结果。历史真机故障的完整触发序列仍待证实。

### 后续接口边界

- F14.1 仍需独立处理斜杠命令受理、attachment lease 和提交回执。消息选择获准只代表当次结构变更通过校验，不提供后续命令的授权或落盘回执。
- F20 需按其上游契约单独设计提示词上下文和缓存。现有 ejs-render.js 已有对 shim 的调用，调用结果会受本轮语义变化影响。本轮没有新增 EJS 缓存或把此 API 指定为未来默认来源。

**HD-4F.2.2A 候选完成，等待独立复审。**

## HD-4F.2.2A-R1 结构地址保护复审修订

启动时本地和远端 review/hd-4f-2-2a 均为 `f3bef4d2ba718fb633af1e20068b6fec28b6b506`，工作区及暂存区干净。该候选在业务基线 `7dba7da722892d8c96b36acff6a393ec9e70a989` 上追加了 5 个提交。本次在原审查分支追加一次修订。

### 根因与变更

候选 `shims/message-data.js:225–243` 的 structuralRows 从原生取得当前身份后，只校验 replaced、seen 和 lastAddress。仅查末层时地址保存在 counted。插入会清掉 lastAddress，删除和轮转还会移除部分 seen。完整重读也可能已将 counted 的旧身份差异转记到 structureConflicts。这两种证据原来都未参与删除和轮转的检查，导致以新节点的有效 UUID 提交旧请求。原生端只能核验收到的当前凭据，无法还原调用者此前看到的地址。

- 生产变更限于 `message-data.js`。按展示索引扣除 offset，复用 observeAddress 核对尚存的 counted 凭据，不消费它。结构操作与纯 Swipe 选择共用 checkStructure 拒绝 structureConflicts 和 replaced。对 seen 使用 identity 比较会话、代次、节点、选中分支和有序 Swipe UUID，保留 lastAddress 检查。变量 revision 不参与此比较。
- 删除和轮转在整批校验完成后才进入 commit。删除的负数地址及区间端点、轮转范围内的负数起点和分界点也检查已记录的冲突，防止删除清除 seen 后相对地址被复用。未改 remember、commit、变量修订校验、旧 Promise 或数组保护。身份投影和普通重读均不能自行解锁，成功提交与最近完整快照匹配的带来源写入后才可重新操作。
- `tools/st-runtime/message-data.test.mjs` 复用原记录桥补充 10 项。原 R02 中一项直接相关的旧预期允许外部切换 Swipe 后仅重读就轮转，与 R1 要求冲突。保留轮转成功检查，并在它之前验证重读仍拒绝、无原生提交、带来源写入成功后可轮转。原 16 项 F14.3 用例和 native-events 断言未改。
- `tools/st-runtime/hd4f2/variables.cjs` 仅在已有联合用例后追加 T1 的 Chromium/JVM 实测。未改 F19 聚合、R03、Kotlin 或存储实现。

### 复现与回归

在仓库外展开起点提交的生产资产，使用同一份新增测试对照。10 项专项由 **1/10** 变为 **10/10**。修复前只有稳定身份对照通过。

| 场景 | 预期 | 修订后实测 |
|---|---|---|
| T1a 在末层地址插入 | 拒绝旧删除，保留新消息 | 记录桥只有插入提交。JVM 会话快照在拒绝前后完全一致 |
| T1b 在更早位置插入 | 保护未被插入锚点直接标记的旧末层 | 带隐藏前缀 offset=3，重读前后均拒绝 |
| T2a 删除后复用 | 不可再次删除新节点 | 只提交首次合法删除 |
| T2b 旧相对地址 | 不得改指前一层 | -1、-1--1 和负数轮转分界点均拒绝，确认新身份后允许删除 |
| T3 截断后再计数 | 拒绝同序号新节点 | 重查末层后仍拒绝，零提交 |
| T4 轮转后复用 | 首次正常轮转，随后拒绝旧地址 | 只提交首次轮转，删除和再次轮转均拒绝 |
| T5a 批量删除 | 中间一层过期即整体拒绝 | 三层批次零提交 |
| T5b 批量轮转 | 中间一层过期即整体拒绝 | 三层批次零提交 |
| T6a 重新认领 | 纯选择、重读、提交失败均不能解锁 | 成功写入新鲜对象后可有意删除替换节点 |
| T6b 变量修订变化 | 合法 Swipe 及删除不受影响 | 两次操作均成功，删除不含变量覆盖 |

Chromium/JVM 对照中，修复前插入后用原地址删除，快照变化，原地址已经读到 letter。修复后旧删除被拒，原地址仍为 inserted，完整读取并带来源写入后有意删除 inserted，最终仅保留 letter。验证使用内存 Conversation 和测试 RPC，未覆盖 Android 真机或 Room。

| 检查 | 结果 |
|---|---|
| `node --test --test-name-pattern='F14.3 R1' tools/st-runtime/message-data.test.mjs` | 10/10 |
| `node --test tools/st-runtime/message-data.test.mjs` | 93/93，含原 F14.3 16/16、F19 1/1、R03 2/2 |
| `node --test tools/st-runtime/*.test.mjs tools/st-runtime/hd4f2/draft.cjs` | 修订前 141/142，修订后 151/152。唯一失败仍是 native-events.test.mjs:117 的旧保存形式断言，测试定义位于第 108 行。对比失败位置和正则相同 |
| `node tools/st-runtime/mvu-browser.cjs` 默认及 --f19、--f07-panel、--f07-page | 4 条命令均退出 0。复用上轮 JVM 编译类，三分支最终值仍为 [10,11,2] |
| 生产 shim 与两个测试文件的 node --check、git diff --check | 通过 |

本次未构建 APK、未修改其他分支。HD-4F.2.2A-R1 等待独立复审。

## HD-4F.2.2A-R2 轮转的负数相对地址

起点为 `review/hd-4f-2-2a` 上的 R1 提交 `9763b0cda7a0271382aeeaaac81899cc3f807696`。开始时本地、跟踪分支与远端 HEAD 一致，工作区和暂存区干净。

`message-data.js` 的 read 会在 seen 中同时记录负数地址和绝对楼层。外部追加消息后，原绝对楼层仍然有效，负数地址却可能已指向另一节点。R1 的 rotate 只对负数地址检查已知冲突，structuralRows 只按绝对楼层核对身份，因而会用当前凭据提交错误轮转。

本次仅改 rotate。负数 begin 和 middle 仍先接受 checkStructure 检查。取得原有区间快照后，用解析出的展示索引减去区间起点定位行，核对行索引，并通过 identity 比较 seen 中该负数地址的历史身份。比较包括会话、运行时代次、节点、选中 Swipe 和有序 Swipe UUID，不含变量 revision。保留排他 end 语义，不增加桥读取，不覆盖历史，也不改变带来源写入的重新认领流程。

### 生产 shim 对照测试

在 `tools/st-runtime/message-data.test.mjs` 的 R1 用例后追加三项，复用记录桥。对照时只更换生产实现，R1 通过 1/3，R2 通过 3/3。以下楼层从 0 开始计数。

| 用例 | R1 实测 | R2 预期与实测 |
|---|---|---|
| T1 读取 -1 后外部追加，调用 rotate(0, -1, 6) | 分界点从 4 移到 5，错误提交 1 次，rotate=5 | 请求 0-5，抛出 Stale relative message，零提交 |
| T2 读取 -3 后外部追加，调用 rotate(-3, 4, 6) | 起点从 2 移到 3，错误提交 1 次，rotate=1 | 请求 3-5，桥只返回对应三行，抛出 Stale relative message，零提交 |
| T3 读取 -1 后同一分支变量 revision 从 4 变为 5，调用 rotate(0, -1, 5) | 正常提交 1 次 | 仍只提交 1 次，rotate=4，逐项核对五个节点的顺序、分支及空 changes 和 edits，无变量覆盖 |

### 回归结果

- `node --test tools/st-runtime/message-data.test.mjs` 通过 96/96。F14.3 通过 29/29，含原有 16 项、R1 10 项和 R2 3 项。F19 通过 1/1，R03 通过 2/2。
- `node --test tools/st-runtime/*.test.mjs tools/st-runtime/hd4f2/draft.cjs` 从 151/152 变为 154/155。唯一失败仍在 `native-events.test.mjs:117`，与本次实跑的 R1 基线比较，旧保存调用正则、实际输入和断言堆栈一致。未修改该测试。
- `node tools/st-runtime/mvu-browser.cjs --f19` 复用已有 JVM 测试类，Chromium 联合回归退出 0，覆盖状态栏、过期访问拒绝、Swipe 切换和 R1 地址复用。
- 生产文件和测试文件的 `node --check`、`git diff --check` 通过。未改 Kotlin、Room、F19 或 R03 生产逻辑，未构建 APK 或执行真机测试。

**HD-4F.2.2A-R2 候选完成，等待独立复审。**

## HD-4F.2.2A-R3 负数删除区间端点身份校验

起点为 `review/hd-4f-2-2a` 的 R2 提交 `5b4f3cb60eaa5659339d4e10c3c1492817670e24`，父节点为 R1 提交 `9763b0cda7a0271382aeeaaac81899cc3f807696`。开始时本地、跟踪分支及远端一致，工作区和暂存区干净。

### 复现和根因

修改生产代码前，先在 R2 上用现有记录桥运行新增 T1。对 A 至 E 调用 `getChatMessages(-1)`，外部追加 F 后调用 `deleteChatMessages("-2--1")`。记录桥收到一次带有 `delete: true` 的请求，目标为索引 4 的 E 和索引 5 的 F。R2 的 `message-data.js:444–454` 用 rows.some 查找旧节点。E 仍在结果中，绝对地址 4 也未被替换，因此这两项检查都放行了已经改指 F 的 -1。仅记录过末层的 lastAddress 检查也有相同缺口。

### 快照和提交契约

- `TavernRuntimeManager.kt:3244–3250` 在 readMessageRows 前后校验绑定，`TavernMessageData.kt:317–319` 包装 token 和原生投影。JS snapshot 保留调用前后的有效性检查。原生 messageRows 在同一个 Conversation 上按展示坐标解析范围，数组取并集、去重并升序排列。只有 count 查询返回展示总数，身份查询仅返回 chat、offset 和 rows，见 `TavernMessageData.kt:59–117`。
- `message-data.js:227–258` 在删除含负数端点且未指定 -1 时，将 -1 加入同一次身份查询。用末行的 `message_id - offset + 1` 得到展示总数。原请求用正数明确包含末层时保留它，否则在冲突校验前移除额外查询的末层。没有额外的计数读取，也没有重读或覆盖 seen。
- `message-data.js:445–480` 按 `count + key` 定位每一个负数端点。先检查 checkStructure，再核对该位置的 lastAddress 或 seen 记录。identity 包含会话、运行时代次、节点、当前 Swipe 和有序 Swipe UUID，排除变量 revision。整批通过后才提交。端点借用既有 commit 的 relative 字段，使原生 patchMessages 在提交时再次检查位置及身份，见 `TavernMessageData.kt:159–167`。隐藏前缀同时计入原生索引和原生总数，故 relative 无需再加 offset。
- rotate 仅在第 491 行解构取得 rows，R2 的相对地址检查及排他 end 均未变化。未修改历史测试、Kotlin、Room、F19 或 R03 生产逻辑。

### 回归结果

`tools/st-runtime/message-data.test.mjs:1213–1335` 新增 9 项。记录桥模拟原生身份投影，不附带 count、变量或 revision。

| 场景 | R3 实测 |
|---|---|
| T1 旧末层仍在删除范围内 | Stale relative message，零提交，JVM 快照确认 E、F 均保留 |
| T2 未预读负数地址 | 按 D、E 顺序提交一次，端点分别为 -2、-1 |
| T3 两端稳定，offset=3 | 展示索引 3、4 正确提交为原生索引 6、7 |
| T4 变量 revision 从 4 变为 5 | 提交一次，所有 changes 和 edits 为空 |
| 混合批次的非末层端点过期 | 整批拒绝，零提交 |
| 额外读取的末层已有冲突 | 有效的多区间删除通过，未包含末层 |
| 正数明确包含末层 | 原生去重后仍保留该目标且只提交一次 |
| 单独删除 -2 | 只删除 D，保留末层 E |
| 仅计数得到的旧末层仍在范围中 | Stale last message，零提交 |

同环境 Node v24.22.3 对照，生产 JS 和测试文件的 node --check、git diff --check 均通过。

- R1 10/10，R2 3/3，R3 9/9，含最早 16 项的 F14.3 共 38/38。完整 message-data 105/105，其中 F19 1/1，R03 2/2。
- `node --test tools/st-runtime/*.test.mjs tools/st-runtime/hd4f2/draft.cjs` 在 R2 上为 154/155，在 R3 上为 163/164。两次唯一失败均为 `native-events.test.mjs:117` 的旧保存调用断言。对比 AssertionError 起的完整输出无差异。
- `node tools/st-runtime/mvu-browser.cjs` 默认及 --f19、--f07-panel、--f07-page 四组均退出 0。默认组的 B15 按预期拒绝过期写入。
- 在仓库外临时扩展同一 Chromium/JVM 运行器，复用已编译的 TavernBrowserFixture 和两份生产资产对照。首条由夹具提供 Welcome，其后为 B 至 E。外部追加 F 后，R2 实际删除 E、F，R3 零提交且内存会话逐字节不变。再删除混合范围后只剩 Welcome、F。在新的删除读取与提交之间注入追加 G，原生拒绝旧请求，保留 Welcome、F、G。新上下文正常删除末两条后只剩 Welcome。

验证范围限于生产 shim、记录桥及 JVM 内存会话。未构建 APK，未执行 Android 真机或 Room 持久化验证。本轮不代表 HD-4F.2.2A 整体正式验收通过。

**HD-4F.2.2A-R3 候选完成，等待独立复审。**
