# 华灯 MVU 兼容层修复开发记录

## 交接摘要

**HD-4F.2.2 已按范围接受。** [累计验收与遗留项](HD_4F_2_2.md)记录正式线快进到 C-R2 的依据、用户真机反馈和自动化边界。F14.2 与 F14.1b 继续开放。以下为历史交接。

**HD-4C 候选完成，等待独立审查。** review/hd-4c 从 F09 固定提交 697f854 创建。5ea1d00 单独补录 F09 审查、F07 完整 cross 和 F09-R02，d04fa90 为 F08 业务与专项。[三阶段契约及证据](HD_4C.md) 记录了内存消息、生产显示和回环 Provider 的区别。正式基线及前两条审查分支未动。F08 未正式接受，F10 未独立开发。以下保留历史交接。

**F09 阶段性独立审查通过。** review/hd-4b 固定于 `697f8544e39935e624ee5d3f4213675460549c22`，F07 完整 cross [同版本补验](HD_4B.md#同版本补验)已完成。F07、F09 待联合 Android 正式验收。

**HD-4B 候选完成，等待独立审查。** review/hd-4b 从 review/hd-4a 的 ee52b5b 创建，f837246 单独补录 F07 审查结论。F09 业务与回归 7e20f67，见 [HD-4B](HD_4B.md)。正式分支仍为 `1b214b1e2c05ecb26d0f7808e1125d62dc495af2`。F07 和 F09 待联合 Android 正式验收，F08、F10 未启动。

**F07 阶段性独立审查通过。** review/hd-4a 固定在 `ee52b5b21066449371e66dcea097fcb9a5a418b6`，单项开发结束，仍待联合 Android 正式验收。未快进 fix/mvu-compat。以下为历史交接。

**HD-4A.2 修订完成，等待独立复审。** 基于 7cb25ef 修订 ST context 外部赋值和 frame 草稿归属，业务与专项 d6d35a2。上轮基于 f8bf7e8 修订有效 frame、ST 持有引用和独立设置页 global，业务与测试 5929345。 [F07 记录](HD_4A.md) 对应 review/hd-4a，固定基线 `1b214b1e2c05ecb26d0f7808e1125d62dc495af2`。T06 补录 a24281a，业务 4756e0f，专项 9dbedaf。正式分支保持不变。F07 未正式接受，F08–F10 未启动，Android 构建和真机留待联合验收。

**HD-3B.5 · F01–F06 已按各自范围接受，HD-3A、HD-3B 正式结案。** 正式分支从 HD-U5 的 `41b3d137c94f299cc9adb3aeeecc606d7f81b586` 快进至 `8f0ab58516a7509d483af9ff717755ad385515e8`，随后仅追加验收文档。该结案提交作为 HD-4A 固定基线。

[正式验收记录](HD_3B_5.md) 汇总 Android、签名产物和真机证据。T01–T05 通过，T06 已审查日志，用户补充真机确认通过，重启后聊天记录正常保留。本次仅补录，未重跑 T06，其他验收范围不变。保留重复脚本日志、切换会话时的宿主异常、脚本管理入口疑问及既有遗留事项。以下历史记录按当时阶段阅读。

### 历史交接记录

**HD-U5 · 华灯 3.4.0（256）正式结案。** 固定上游 `0833c318216e4c52def96d7cdd1acb7376bd6684`。fix/mvu-compat 已由 P2H 快进至 review/hd-u2 的 `bc5efce019042d1b7ae75f9d6960871dc55af860`，随后只追加结案文档。F01–F05 已按原范围接受，HD-P2B/D/F 保留。F06 待开发，F07–F10 待开发。下一阶段 HD-3B 从 HD-U5 正式提交起步，尚未启动。

[正式记录及证据](HD_U5.md) 汇总 U1–U4、签名和版本。Android 仪器 37/37，JVM 1800 通过、1 失败、1 跳过。真机覆盖升级 T01–T06 通过，T07 部分验证，T08 长历史和 T09 实际导出文件未核实。保留 U-R01 极端历史、U-R02 外置世界书预算、U-R03 备份范围、Q01 开场白提前持久化及渲染脚本遗留问题。后续以本条为准。

**2026-12-19 · HD-U2 独立迁移候选**　review/hd-u2 合并固定华灯 3.4.0（256），合并提交 50f4428c0。修复损坏节点跳过后覆盖历史的风险，文件 SQLite 已验证故障拒写和原行保留。Node 118、独立 Kotlin 60、扩展 JVM 221、F05 及面板专项通过。旧后台调用源码断言另有 1 项既有失败。Android Room、应用编译和真实升级尚未验证。正式分支仍为 P2H，等待独立审查，未批准正式升级。详见 [HD-U2](HD_U2.md)。

**2026-12-19 · HD-P2H 正式结案**　正式分支快进至 `4587c27f0d1be733c536c97fdd8ba8772fbcde15`。P2B 视口、P2D 首次测量、P2F 调度隔离通过独立审查及 HD-P2G 真机 T01–T05、T07。用户更正 T06 未测试，主要验收结论不变，历史变量完整。未覆盖缓存 take 或新生成。缓存回调归属、超长滚动性能、PERF-02、eventOnButton、第三方脚本和正则兼容继续跟踪。详见 [正式验收记录](HD_P2F.md#hd-p2h-正式结案)。

**2026-12-19 · HD-P2D 候选**　HD-P2B/C 已通过审查，真机 CSS 视口已正确，复杂内嵌面板仍有异常。仅修首次无界测量并追踪原生与 JS 尺寸，详见 [HD-P2D](HD_P2D.md)。实际显示待复验。

**2026-12-19 · HD-P2B 候选**　HD-P2A 已审查。从调查提交 ffa1a869a 建立 review/hd-p2b，仅修内嵌视口单位和同内容配置更新，附有界诊断。详见 [HD-P2B](HD_P2B.md)。HD-G4C 和 F05 结论不变。待独立审查及真机复核。

**2026-12-19 · HD-G4C 正式收尾**　F05 在第 5 节记录的范围内正式接受，HD-G4 结束。业务提交 `9310d86d8882564f7f1a7219f7fe62b421dd5793`。G4-T02 普通生成通过，渲染及性能仅部分通过。内嵌面板及 PERF-02 转 HD-P2A 独立调查。以下按阶段保留当时的结论。

**HD-3A.1 · 第一轮审查修订**　在 `73d34b5a5` 上追加，等待第二轮独立审查。[复现、修订及边界](HD_3A.md)。并发快照中的 once 从执行两次降至一次。合成插件宏替换后原先会在 JS 包中暴露，现按来源 UUID 同步保护 Hook 和调试缓存。两种 HTTP 请求均保留插件语义。来源失效时整步遮蔽，无法识别将变形片段移至其他既有 UUID 并保留原来源的转换器。

**2026-12-18 · HD-3A 候选**　只修 F05，待独立审查。[专项记录、验收矩阵及复跑方法](HD_3A.md)。本地 OpenAI 兼容端点已捕获流式和非流式改写。Android 工程编译受既有签名检查阻断，未构建 APK，未开始 F06。

**2026-12-18 · HD-P1C 正式收尾**　HD-P1 的 Release 构建和 MVU 核心真机复验通过，独立审查已确认实际 Actions 日志及分支差异；PERF-01 在 Release 显著缓解，停止主动调查，PERF-02 保留观察。后续个人验收默认使用同包同证 Release 覆盖安装。固定业务基线不变，下一阶段 HD-3A / F05，详见第 5、6、8 节。本次仅更新开发记录，不构建 APK、不改业务代码。

**HD-G3D 正式收尾**　HD-G3C 独立人工审查通过。F04 在 COMPAT 核心功能及已验证的原生事件范围内通过验收。正式分支快进保留 HD-2B.2 和调查历史，仅追加验收记录。T06、T07、T11、T12 部分通过，详见第 5 节。保留以下各轮交接时的原始结论。

**HD-G3C**　用户确认 HD-2B.2 独立审查及 COMPAT 真机 G3-P01 复验通过。G3-P04 的输入栏 /js 指向离屏 Host，三版都没有正确的整页路由。建议不阻塞 F04 合并审查，整页内置 MVU 自动更新不能宣称通过。见[专项调查与复验步骤](HD_G3C_INVESTIGATION.md)。仅提交调查与测试，等待独立审查。

**HD-2B.2 候选**　HD-G3B 的 T03、T03.1 阻断 F04 真机验收。已在真实 MVU 与 JVM 联合夹具复现并修订编辑后正文换行不一致，详见第 5 节。仅在 `review/hd-2b` 追加，独立审查起点为 `20fc145f01cdc443e89c3d0a938f2e5114be29bc`。

**HD-2B 候选原记录**　仅修 F04。Node 96/96、独立 Kotlin 47/47，Chromium 真实 MVU 与 JVM 内存会话联合测试通过。Android 集成仍待验证。独立人工审查请从 `792411cc986983ae03a731560ceae5b54a8bbfc4` 比较至 `review/hd-2b`，详见第 5 节。

**HD-G2**　F01–F03 已通过人工源码审查、自动化回归及 Android 真机核心功能验收，范围与例外见第 5 节。正式分支已快进纳入 HD-2A.3。

**此前交接**　截至 **2026-12-14 · R02.1**，第三轮独立审查确认 R01、R03 可结束源码修订，P02、R02 此前主要复现已通过。仅剩的本地提交后旧匿名数组覆盖问题已修订，Node 89/89 通过，等待独立复核。详见第 5 节。

**HD-2A.2 交接原文**　截至 **2026-12-14 · HD-2A.2**，第二轮独立审查暂未通过。R01—R03 已修订，Node 83/83、独立 Kotlin 33/33 通过。工程配置受原签名检查阻断。详见第 5 节。等待第三轮独立审查。

**HD-2A.1 交接原文**　截至 **2026-12-14 · HD-2A.1**，HD-2A 第一轮独立审查暂未通过。P01—P07 已修订，Node 67/67、独立 Kotlin 27/27 通过。工程编译仍受既有签名检查阻断。详见第 5 节。交接至 `review/hd-2a` 等待第二轮独立人工审查。

**HD-2A 交接原文**　截至 **2026-12-14 · HD-2A**，人工 HD-G1A/B 在已测范围内通过，确认 F01 初始化识别、F02 自动监听及切换行为，旧构建仍有 F03。F03 业务与回归已在本地提交 `9c08b26dfd718739064312c2697ddcc7bced6913`。Node 54 项和独立 Kotlin 16 项通过，Android 工程被既有签名检查阻断，持久化仍待真机验证。**停在独立人工代码审查**。未推送、未提 PR、未进入 HD-2B、未构建 APK。

**此前交接**　截至 **2026-12-13 · HD-1B.2 独立人工代码审查**，F01、F02 均已通过代码审查，F02 源码开发获准结束。F02 待 Android 联合验收，完整 Android 工程编译、WebView 和真机验收尚未执行。F03、F04 的稳定消息及 Swipe 身份、启动期间事件交付和持久化顺序仍待解决。

## 1. 背景、基线与范围

- 上游为 `MiaoWuNYA/rikkahub-sillytavern-android`，开发 Fork 为 `Kikuu2333/rikkahub-sillytavern-android`。Issue #31 收录华灯 **3.3.1 / Android 15** 的实验报告和最小角色卡。临时诊断干预及其结果属于历史证据。 [上游][branch] · [Fork][fork] · [Issue #31][issue] · [实验报告][labReport]
- HD-0 审查基线为官方 `huadeng` 的 `dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158`，源码 **3.3.2 / versionCode 254**。HD-0.1 创建文档前，GitHub 读取到 Fork 的 `huadeng` 同样指向该提交。3.3.1 正式发布标签 `v3.3.1-huadeng` 对应 `2b93fe6ce1899b3ae83a304a367bf4dc08c3e219`，距该基线 20 个提交。 [基线提交][head] · [版本声明][buildVersion] · [版本差异][compare]
- 项目目标是修复宿主的 MVU、SillyTavern 与酒馆助手兼容路径，通过自动化和 Android 真机回归，再向上游提交小范围 PR。范围限 F01–F10。MVU 算法、bundle、无关功能重构和新增依赖不在开发范围内。
- Android 主链路为 `ChatVM → ChatService → GenerationLoop → Provider`，Room 持久化消息节点和 Swipe，DataStore 保存设置。离屏运行时、逐条卡片与整页 WebView 有不同的事件与数据入口。阅读源码时分别核对 `COMPAT`、`CONVERSATION` 和 `NATIVE`。 [生成链][complete] · [渲染模式][modes] · [整页事件][webEvents]

## 2. 问题追踪

**证据口径**　「历史」指 3.3.1 真机观察，包括临时诊断。「源码」指对固定 3.3.2 基线的静态核查。「Node」指使用真实 ESM 和模拟桥的隔离探针或回归。历史症状的完整归因、尚未实测的推断及修复后的验收各自记录。HD-1A 已执行 F01 的 Node 回归，HD-1B 已执行 F02 的 Node 和独立 Kotlin 回归，F01–F03 的后续验收见 HD-G2，当时 F04–F10 仍待验。原审查源码链接固定于该次基线，供后续任务复核。

| 编号 | 核查状态 | 关键依赖 |
| --- | --- | --- |
| F01 | HD-G1 人工确认 comment、name 与 [initvar] 识别 | 持久化见 F03 |
| F02 | 代码审查通过，HD-G1 人工确认监听及常规切换，极端场景待补测 | 为 F04 提供会话就绪约定 |
| F03 | HD-G2 在已测范围内通过，极端竞争和异常恢复待综合验收 | F04 自动更新依赖可靠写回 |
| F04 | HD-G3D 正式通过，限 COMPAT 核心功能及已验证原生事件，未验项见第 5 节 | F02、F03 |
| F05 | [HD-G4C 已正式接受，范围见第 5 节及专项记录](HD_3A.md) | F02 会话校验与 F04 接收端 |
| F06 | [HD-3B.5 已正式接受](HD_3B_5.md) | 扫描阶段早于 F05 |
| F07 | [阶段性独立审查通过，待联合验收](HD_4A.md) | 为 F09、F10 明确读写行为 |
| F08 | [HD-4C 候选待独立审查](HD_4C.md) | F10 需确认规则的执行层 |
| F09 | [阶段性独立审查通过，待联合验收](HD_4B.md) | F07 |
| F10 | 源码中存在时序风险，旧真机根因待复现 | F07–F09 |

### F01 · 世界书 comment 字段兼容

- **历史**　旧世界书条目仅有 `name` 时 MVU 跳过 `[initvar]`。临时补充 `comment` 后解析成功。
- **源码证据**　`TavernScripts.kt::entryToStJson` 将内嵌和外置条目统一导出为 ST 的 `comment`。基线 shim 只将其投影为 `name`，而 bundle 按 `comment` 寻找 `[initvar]`，JSR 旧接口要求 `comment: string`。 [Kotlin 导出][loreKotlin] · [shim L75][loreShim] · [JSR 契约][jsrLore] · [bundle L2][bundle]
- **修复与字段语义**　`getLorebookEntries` 在投影后、API 过滤前补上 `comment`。宿主的字符串 `comment` 原样返回，保留空字符串、空白和大小写。缺失、`null` 或非字符串值返回 `''`。旧接口的 `name` 仍按宿主 `comment ?? ''` 投影，宿主原始的 `name` 不参与回退。`uid`、已有字段和禁用状态处理沿用原路径。结构化 `getWorldbook` 继续使用共享投影。此处只涉及读契约，世界书写入接口、原生扫描、原生过滤、注入和 MVU bundle 均不涉及改动。
- **验收**　模拟宿主桥的 Node 回归覆盖内嵌和外置书、`[initvar]` 匹配、普通和空注释、缺失和异常值、旧接口过滤及禁用状态、既有字段和新版结构。HD-G1 已确认自动识别并进入初始化。第 0 楼初值与 Schema 持久化待 HD-2A 真机验证。

### F02 · 会话事件参数及生命周期

- **历史**　补发字符串 ID 后监听数由 `[0,1,0]` 恢复到 `[2,3,1]`，正常游玩中后来再次失效。
- **HD-0 源码证据**　 `ChatPage` 绑定 supplier，`setActiveConversation` 发切换事件，`__rikkaEmit` 刷新后强制重装脚本，MVU 还有冷启动、重载及 WebView 恢复入口。`runtime.js::notifyChatReady` 给两个事件均传对象，Node 已验证。官方 `chat_id_changed` 传会话 ID，bundle 严格比较 ID 以保留或清理订阅。DOM 消费者可回读聊天，现有定时通知和投递时的会话变化仍可能影响订阅。再次掉监听的完整原因待真机验证。 [会话绑定][pageBind] · [切换][runtimeActive] · [宿主恢复][runtimeRestart] · [JS 切换][jsEmit] · [事件 L4110][chatReady] · [ST 契约][stChat] · [iframe 清理][scriptTeardown] · [bundle][bundle]
- **HD-1B 根因**　bundle 的 `CHAT_CHANGED` 处理器收到与当前 ID 不同的对象时，会进入重初始化、清理旧订阅，再因 `getCurrentChatId() !== 参数` 退出。另有几条独立竞争路径。DOM 完成与 ESM 冷启分别发就绪，多个定时通知读取执行时的全局状态，宿主排队后才查 WebView，卡脚本自己的代次无法覆盖 MVU 等待与恢复。iframe 内联引导曾在父窗口补注前暴露共享事件 API，同名窗口卸载也可能清掉其他实例的 Mvu。上述机制能解释风险，历史真机后续失效的完整触发顺序仍未证实。
- **契约和消费者**　主运行时每次有效初始化只向 `chat_changed` 发送一次 `{chatId, messages}`，向 `event_types.CHAT_CHANGED`（`chat_id_changed`）发送一次字符串 ID。`chat-dom.js` 可用对象消息或回读聊天，状态宏只订阅变化。扩展设置独立页面原本就发送字符串，整页 webui 使用自己的总线。未修改 bundle。
- **HD-1B 初版绑定与恢复**　ChatVM 在 `initializeConversation` 返回后标记就绪。ChatPage 等前台页面恢复、设置和会话加载完成、助手一致后绑定 COMPAT supplier，其他模式解除离屏绑定。宿主按会话和助手变更产生不可变快照，主线程投递、结果回调检查快照及 WebView 身份，JS 再核对桥代次。冷启和重建均由扩展就绪后读取最新绑定，DOM 完成不再补发。无会话时不生成默认 ID。未就绪的会话切换由启动读取最新值合并，普通会话事件不缓存回放。
- **HD-1B 初版去重和清理**　同一绑定复用挂载任务。真实切换和显式重载重建卡与内置 MVU iframe，取消旧等待，按实例检查回调和消息来源。内联引导在模块执行前安装私有事件 API，卸载时只释放该实例，已被事件总线复制的回调及旧 API 后续注册也受保护。使用脚本 load、MVU 发布信号及外部卡自有属性决定就绪。保留重卡分帧挂载间隔，超时只处理失败与外部回退，取消轮询认领、定时偏好广播和延迟聊天通知。
- **待验收**　核对冷启、同卡双会话、不同角色、快速往返、显式重载、渲染器恢复及非 MVU 卡。观察订阅行为和归属，不以历史数量作固定断言。尤其检查重建成本、外部加载器超时、第三方直接操作父窗口或绕过 shim 的监听器，以及已开始执行的第三方异步任务。F04 仍待单独接线。

#### HD-1B.1 独立审查修订

下列实现位于 `app/src/main/assets/st-runtime/runtime.js`，除非另注明。回归使用真实运行时片段和 ST 事件总线，WebView、DOM、计时与 bridge 数据由夹具模拟。

| 项目 | 确认的问题与修订 | 回归及限制 |
| --- | --- | --- |
| R01 | `waitForMvu` 先检查信号和已发布属性，再于单次加载窗口每 100ms 探测候选 iframe 和父窗口。内置候选也可以通过 iframe 自有属性认领。外部窗口为 2.5 秒，内置窗口为 30 秒，命中、失败、拆除或换代时停止。bundle 当前路径是写 `parent.Mvu` 并发 `global_Mvu_initialized`。 | 静默写父窗口、`defineProperty` 静默发布、内置自有属性均通过 Node 用例。超过认领窗口的第三方静默发布仍无法归属。 |
| R02 | `guardChildGlobals` 保留内联优先、load 补注和最多 25 次短窗检查，替换事件 API 或 `_bind` 时补齐，合并取消旧的多组延迟注入。| 模拟 API 被替换并在卸载后清理定时器，通过。内联初始注入、load 补注与短窗修复在实际 WebView 导航中的时机待验。 |
| R02 | `keepBundleIdentity` 用 30 秒内可取消的 DOM 观察修补替换后的 `#tavern_helper`。`announceBundlePreference` 在身份实际修复或内置模块加载后仍无发布时重发偏好。bundle 的 `listenPreferenceState` 注册时也主动计算并发出当前偏好。加载失败保留一次同绑定延迟恢复，详见 R06。 | DOM 替换、偏好重发、模块加载信号和释放后断开观察均通过。未恢复旧的多个固定延迟偏好广播。 |
| R03 | `initializeChat` 先启动候选外部及其认领等待，再挂载普通脚本。外部回退与普通 iframe `load` 解耦，区分 load、error、仍挂起及取消。普通脚本达到等待期限仍保持挂载。扩展启动以 30 秒为限，`APP_READY` 先开始分发，聊天初始化不等待其回调完成。 | 普通脚本未完成时外部认领、普通超时不拆除、`APP_READY` 反向等待聊天及取消用例通过。浏览器对顶层 await、模块内部异常和窗口销毁的实际行为仍待验。 |
| R04 | `claimMvu` 只接受当前任务中首个有效实例，宿主管理的发布必须来自仍连接的候选。所有识别候选超时后先拆除再回退，已知所有者胜出后拆除其它识别候选。私有 waiter 同时覆盖裸函数、`TavernHelper` 和 `_bind`，发布唤醒一次，卸载或最终不可用时以 `undefined` 结算。释放只清理仍等于本任务认领值的父实例，保留既有合法父实例和后续替换。 | 多候选、重复通知、回退期间旧 setter、已销毁 waiter 和外部父实例保留用例通过。直接写父窗口无法可靠识别来源，可能在窗口内被认领，也可能晚到覆盖裸父属性。未知加载器和绕过 shim 的全局操作仍需真机复核。 |
| R05（初版方案，重放部分由 P01 撤除） | `TavernRuntimeManager.postEvent` 区分全局与会话事件，两者都核对 WebView。设置、预设、世界书设置和扩展变更按全局投递。会话启动中的消息编辑、删除、更新和 Swipe 通知按代次暂存，最多 64 条、保留 30 秒、按序尽力交付，相同载荷可以来自不同操作。实时、生成和扫描通知不回放。刷新最新聊天快照后依次等待本地和标准事件，每次等待至多 5 秒，再用最多 5 秒处理已暂存通知。 | 顺序、容量、过期、同载荷、旧代次、旧渲染器及全局投递用例通过。队列从 JS 入口安装后生效，不提供冷启动前的持久交付。旧楼层索引可能因后续结构变更失效，队列不能替代稳定消息身份。监听超时后底层第三方 Promise 仍可能继续。 |
| R06 | `bindChat` 区分加载中、成功、降级、失败与取消。失败清理当前资源，允许重新绑定，且每条自动恢复链最多重试一次。取消时清理加载等待、短窗探测和计时器。显式重载始终创建新任务，JS 入口已安装但扩展未就绪时按绑定保留一个重载请求。 | 同代次异常后恢复、降级后单次恢复、显式重载、换代取消测试通过。真实 Android 页面销毁和重建仍待验。 |
| R07 | `event-shims.js` 取消 HD-1B 的 `eventOnce` 注册去重，各次注册的包装和停止句柄独立，实例释放和分发快照校验继续有效。旧华灯和 ST 总线均允许再次注册。固定 JSR 的公开声明规定一次触发和 `stop`，其内部包装缓存不作为华灯的重复注册契约。全仓核对 Kotlin 调用后恢复旧单参数 `setActiveConversation` 和 `setActiveAssistantId` 入口，双参数原子绑定及桥的无参辅助视图入口仍可用。 | 重复 once 与原有监听器归属用例通过。独立 Kotlin 核对了全局和会话投递守卫，Android 调用方编译待验。 [JSR 事件声明](https://github.com/N0VI028/JS-Slash-Runner/blob/49d19ce4d63118a8dc77de104063bc6ccd83ae05/@types/iframe/event.d.ts#L80) |

HD-1B.1 经第二次独立代码审查，整体修订方向获认可，审查发现的 P01、P02 由 HD-1B.2 修复。F04 的正常生成事件仍需在真实持久化边界接线并定义稳定身份。RikkaST 分支的复杂卡、悬浮窗和 MVUbeta 现象未作为华灯证据。

#### HD-1B.2 聚焦修订

- **P01**　审查复现暂存的 `message_edited(1)` 在第 0 楼删除后被重放到另一条消息。删除 `queueHostEvent()`、`drainHostEvents()` 和对应队列。启动时仍从宿主刷新最新聊天快照，再依次发出 `chat_changed` 和 `chat_id_changed`。快照反映读取时的状态，其后在监听器等待期间发生的变化没有单独的通知交付保证。就绪前的会话事件不补发，全局事件即时投递、已就绪的当前会话事件仍即时投递、旧代次拒绝逻辑继续有效。
- **P02**　审查复现已发布实例的 iframe 收到加载失败并被拆除后，任务及父窗口仍持有该实例。`claimMvu()` 认领可确认的 iframe 所有者时绑定失效观察。宿主拆除、所有者 iframe 错误或 `pagehide`、从宿主 DOM 摘除，以及来源匹配的内置 bundle 加载错误会撤销认领。仅当父窗口仍持有相同的失效对象时清理父属性，不覆盖另一合法实例。已失效对象即使被再次写入父窗口也不会重新认领。状态返回未就绪，并向当前宿主发送 `mvu_error`。根据失效时机继续既有回退或使用同绑定单次恢复。
- **边界**　系统可以撤销宿主的认领和就绪状态，无法收回已经交给第三方等待者的对象引用。后续通过受管 API 读不到该失效实例。绕过宿主并直接写 `parent.Mvu` 的代码可能无从确定来源，也可能拦截或锁定属性，仍需 Android 集成验证。楼层删除、插入、截断复用及已发布所有者失效均已通过真实生产函数的模拟回归。

#### 审查结论

| 阶段 | 审查与修订结果 |
| --- | --- |
| HD-1B | 初步报告验收通过。独立人工代码审查认可总体设计方向，提出 R01–R07，暂缓推送。 |
| HD-1B.1 | 修订 R01–R07。第二次独立代码审查认可整体修订方向，留下 P01 楼层索引重放和 P02 MVU 所有者失效两项缺陷。 |
| HD-1B.2 | 撤除仅依赖楼层索引的延迟重放，修复已认领 MVU 所有者失效后的撤销与有限恢复。独立人工代码审查通过，批准结束 F02 源码开发并推送至 Fork。 |

HD-1B.2 审查时 F02 仍待 Android 联合验收。2026-12-14 的 HD-G1 人工结果及范围见第 5 节。F03 需按会话、稳定消息节点及 Swipe 身份提交或拒绝异步读写。F04 需在真实持久化边界确定事件产生与投递顺序，并明确启动期间的交付、换代取消和去重语义。

### F03 · 消息变量及 Swipe 读写

- **历史**　第 0 楼初始化变量和 Schema 已计算，`setChatMessages` 未持久化。单 Swipe 临时改用 `Mvu.replaceMvuData` 后保存成功。
- **HD-0 至 HD-G1 源码及状态**　**当时已确认，待修。** `runtime.js::pullChat` 已把宿主数组叠到 `raw.variables`，`chat-shims.js::toJsrChatMessage` 却依赖未装配的 getter，补入 getter 也只投影选中 Swipe。`setChatMessages` 对 `swipes_data` 只告警，`data` 所需 setter 也未装配。Node 确认两条变量写路径未入桥。直接变量 API 写选中 Swipe 后以整数组去抖保存到 `st_runtime/vars.json`；可见卡片的 `UIMessage.mvuData` 是按消息 UUID 保存的另一条路径。 [消息形状][chatJson] · [读 L76][chatShimRead] · [写 L231][chatShimWrite] · [Kotlin 消息补丁][chatPatch] · [变量 API][varShim] · [桥][bridgeVars] · [落盘][diskVars] · [面板快照][panelMvu]
- **依赖与拟修**　F04 自动更新需可靠变量写回。按来源会话及稳定节点/分支身份处理定向补丁，兼容旧数组和第 0 楼备选开场白投影，区分省略与清空。涵盖原生和脚本的增删、重新生成、索引复用与去抖写入。
- **验收**　单/多 Swipe 独立读写，选中与未选中项、切换/重启、编辑删除和重生成后变量匹配。两个会话或多个 WebView 并发写入时无错位与覆盖。

- **HD-2A 身份要求**　异步读写必须由会话绑定、稳定消息节点及对应 Swipe 身份定位。编辑、删除、插入、截断、切换 Swipe 或重生成后，旧楼层索引不得作为写回目标。提交前复核目标仍存在且身份匹配。

#### HD-2A · 修复前复现与契约

2026-12-14 从干净的 `fix/mvu-compat` 续接。origin 为 `https://github.com/Kikuu2333/rikkahub-sillytavern-android.git`，本地 HEAD、远端跟踪引用与 `git ls-remote` 均为 `4e40fcc6b338eeb84f25fccae00de4be6430c37a`。`git merge-base --is-ancestor` 确认包含已审查的 `e061b6bb02daaa16659b1f1b395a768c885c4a41`，其后至基线只有文档变更。已读 AGENTS、CONTRIBUTING 和本记录。开发未使用测试分支。

- 在基线以 Node 导入生产 `chat-shims.js`，提供原始消息 `{swipe_id:1,swipes:['one','two'],variables:[{a:1},{b:2}]}` 和记录调用的桥。普通读取返回 `data:{}`，展开返回 `swipes_data:[{},{}]`、`data:[{},{}]`。依次写 `data:{x:1}` 和 `swipes_data:[{stat_data:{},schema:{}},{z:2}]`，桥调用为 0，原变量未变，出现 HD-G1 相同警告。
- `runtime.js` 的 `__rikkaSt` 只装了扩展等上下文，消息 shim 寻找的 getter/setter 并无实现。旧 pullChat 还会分两次取聊天与数组再按下标拼接。直接变量 API 延迟约 1 秒重新获取上下文，随后 saveChat 再去抖约 800 ms，原生整数组写入又用当前会话选文件键。旧 Panel 用未投影的节点 ID 查找，失败会复用楼层或末条。整页卡片另读写 UIMessage.mvuData。多窗口交错、切换会话与楼层复用都可能导致覆盖。
- 复核 [ST 选中分支][stChat]、JSR 的 [类型](https://github.com/N0VI028/JS-Slash-Runner/blob/49d19ce4d63118a8dc77de104063bc6ccd83ae05/@types/function/chat_message.d.ts)、[消息实现](https://github.com/N0VI028/JS-Slash-Runner/blob/49d19ce4d63118a8dc77de104063bc6ccd83ae05/src/function/chat_message.ts) 和 [变量实现](https://github.com/N0VI028/JS-Slash-Runner/blob/49d19ce4d63118a8dc77de104063bc6ccd83ae05/src/function/variables.ts)。内置 [bundle][bundle] 展开读取第 0 楼，对各 Swipe 克隆、合并初始化变量与 schema，等待 Promise.all 后调用 `setChatMessages([{message_id:0,swipes_data:…}])`。本轮静态核查并重放该调用形状，未运行完整 bundle。

#### HD-2A · 数据和身份

每条分支以 `Conversation.id / MessageNode.id / UIMessage.id` 三个 UUID 定位。`MessageNode.selectIndex` 选择当前 Swipe。Room v34 已将节点 UUID 存入 `message_node.id`，分支列表以 `JsonInstant` 写入 `messages`，由 `ForeignBackupCompat.decodeMessages` 解码。沿用每个 UIMessage 的 `mvuData` 保存完整 JSON 对象，包括 stat_data、schema 及其它字段。新增可序列化的 `mvuRevision`，历史缺省 0。无新表、列或依赖。

离屏、Panel 及整页卡片 → `message-data.js` → `readMessageRows` 或 `commitMessageRows` → `TavernMessagePort` → ChatVM → ChatService 的 ConversationSession → ConversationRepository → Room。读操作直接投影该会话内存快照。普通读取的 `message/data` 对应当前选中项，同时兼容返回分支数组。展开模式返回 `swipe_id/swipes/swipes_data/swipes_info`，不把数组塞入 data。各对象深拷贝，缺值读作 `{}`。整页按压缩前缀转换索引，Panel 绑定节点及选中消息，整页卡片绑定当前消息 UUID。离屏无指定目标时使用最新非隐藏消息，卡片默认取自身。旧整页专用 YAML 回退已撤下，避免把未写入的初值和显式清空混为一谈。仅依赖该回退的状态栏在首次写入前可能显示空值，需对照验收。

| 调用或变化 | 处理 |
| --- | --- |
| 省略、undefined、稀疏孔、短数组 | 变量未指定的分支不动。仅写 swipes_data 不裁掉尾部。按 JSR 正常分支优先，提供 message、mes 或 data 时走选中分支，忽略同时给出的 swipe_id、swipes、swipes_data。同楼层按输入顺序合并字段，后值优先，拒绝混合过期快照。 |
| data 或分支值 | 对象整份替换，含 `{}`。兼容扩展允许单个值为 null 时清空，空数组 `swipes_data:[]` 清空所有分支。非数组 swipes_data、非对象分支和越界目标拒绝。无有效数字 ID 的条目跳过。新增 Swipe 须在同一补丁给出 swipes。 |
| 多分支数组与 ST 原始对象 | 返回的数组和显式 saveChat 对原快照做差异比较。新数组按显式提供的项提交，每项携带原版本。同一批中一处校验失败则不发布整批。普通脚本原地改文字沿用 ID，原生编辑新增分支时沿用应用原逻辑，新 ID 从空变量开始。重新生成保留旧分支。旋转移动节点，插入按稳定锚点定位。 |
| 第 0 楼 | 单分支助手节点按首条消息 ID、节点 ID、备选文本和同文出现次序派生确定性 UUID。主开场白保留原 ID。读时投影，写入或选择时按同一算法实体化，变量独立，选择器异步处理宏后按已捕获 ID 提交。历史生成快照仍引用原始未展开节点时保留已展开结果。卡片变更导致未实体化的投影变化时旧写入被拒绝。 |

#### HD-2A · 旧数据恢复

旧 `filesDir/st_runtime/vars.json` 的 `messageVars[chatId][floor][swipe]` 为对象，历史插入路径也有楼层直接存对象的情形。它没有随当年消息保存的 UUID 或结构版本。当前楼层数量、文本相似度和 Swipe 数量均不能证明归属。裸数组留在原处并告警，禁止自动套到现在的消息。旧原生 mvuData 优先，包括显式空对象，非零版本也不会被再次导入。旧 ST JSONL 可随分支读取 variables，导出不泄露内部 UUID 和修订号。

有独立历史快照可核实时，支持在应用私有目录提供 `st_runtime/message-bindings/<chat UUID>.json`。这是本次新增的可选恢复映射，旧版没有自动生成它。以下占位值须由同一历史快照核实，不能按当前索引反推。

```json
{"chat":"<chat UUID>","sha256":"<digest>","bindings":[{"floor":0,"swipe":0,"node":"<node UUID>","message":"<UIMessage UUID>"}]}
```

digest 为旧会话数组经 Kotlin JsonArray.toString() 紧凑序列化后 UTF-8 字节的 SHA-256 小写十六进制。摘要只绑定内容，映射本身需可信。会话加载时在 IO 线程检查会话、摘要、源和目标唯一性，再按现存 UUID 对导入空缺项。历史扁平对象只接受已证实的 Swipe 0。无匹配、格式不明或已有原生值的项保留原状。映射解析失败不提交，合法导入使用同一写队列，重复执行不覆盖，旧文件和证据不因迁移而删除。无证据的历史变量仍需人工恢复。

#### HD-2A · 提交、保存及兼容边界

- JS 按窗口保存读取快照和返回对象来源。异步 updater 开始时即绑定目标。离屏桥核对运行时代次、绑定、具体 WebView 和端口，Panel 还校验注册状态，整页使用独立 WebView 令牌。受管 iframe 在卸载、解绑或换代后拒写。会话锁内核对来源、节点所在位置、选中项、分支 ID 序列与目标修订号，发布前再查上下文。A→B→A 不能复用 A 的旧绑定。
- 同一目标同版本先提交者成功，后者报冲突，需要重读后重新计算。不同分支只比较各自修改的版本。生成与原生保存重新发布旧消息时，按存活 UUID 对保留较新版本。后台主动消息是单独的整段写入方，变量更新不改变 updateAt，因此把它已有的末次读取和替换合入事务，节点或时间变化则跳过本次后台保存。未改生成触发和事件。
- 返回成功表示内存已接受、可立即读取。去掉消息变量的 JS 双重去抖。每会话单消费者持有会话引用，在应用 IO 作用域和原生保存互斥锁下合并待存节点，保存最新状态。失效脚本无法新提交，已接受工作可跨页面销毁或切换继续。已移除目标不重建。事务按 chat 和 node 更新整行分支 JSON，要求命中 1 行，失败回滚、记日志、重新排队，退避从 250 ms 到 30 s。普通结构更新复用原保存，未落库新会话首次写入需插入会话。
- 没有额外持久化日志。正常页面退出不取消保存，系统强杀、崩溃或持续存储故障发生在 Room 提交前时，内存中的变更仍可能丢失。重启一致性以事务成功为界。第三方脚本自行保存裸数字、丢弃对象来源后重新读取、直接绕过受管别名调用父窗口等情况，宿主无法还原其历史意图。对已经回到相同选择及相同版本的分支不追溯每一次中间切换。
- 常规读按请求楼层投影。按 UUID 找面板、结构变化后校对位置可能线性查找，写时浅拷贝节点列表。同步桥增加身份和版本、JSON 编解码、有效性检查。单节点保存需序列化该节点全部 Swipe，长 Schema 会增加桥流量、缓存占用及 SQLite 单行大小。显式全量读取、原始 ST 聊天刷新、首次插入和结构编辑仍有全量成本。无每次变量读写全库扫描或重写 vars.json。后台保存事务内的节点比较可能增加锁持有时间。未测帧耗时。

#### HD-2A · 修改文件与必要性

| 模块及文件 | F03 用途 |
| --- | --- |
| ai 的 `Message.kt` | 为已有分支数据加向后兼容的版本。 |
| st-runtime 的 `runtime.js`、`shims/message-data.js`、`chat-shims.js`、`variable-shims.js`、`util-shims.js` | 统一投影、定向补丁、原始 ST 保存、iframe 生命周期和 Panel 自身目标。 |
| webui 的 `index.html`、`app.js` | 以 ESM 共用消息协议，按卡片 UUID 定位，隔离旧 iframe。 |
| data/st/runtime 的 `TavernChatJson.kt`、`TavernMessageData.kt`、`TavernRuntimeManager.kt` | 节点缓存、JSONL、分支和开场白身份、补丁校验与桥绑定。 |
| 同目录 `TavernVariableStore.kt`、`LegacyMessageData.kt`、`MessageFlush.kt` | 保留旧树并校验恢复映射，移除无身份数组写入，合批重试。 |
| `ChatService.kt`、`ConversationSession.kt` | 原子发布、保留较新分支版本、保存互斥和会话存活。 |
| `MessageNodeDAO.kt`、`ConversationRepository.kt`、`ProactiveMessageTriggerService.kt` | 定向事务更新，防止后台整段保存覆盖变量。 |
| `ChatMessage.kt`、`HtmlWebViewBlock.kt`、`ChatPage.kt`、`ChatVM.kt` | 传递节点、分支和 Panel 身份，绑定会话、启动恢复和选择开场白。 |
| `WebCardShared.kt`、`WebChatSurface.kt` | 整页独立桥令牌、销毁撤销，替换旧的分散写入入口。 |
| `tools/st-runtime/message-data.test.mjs`、`TavernMessageDataTest.kt` | 生产 JS、Kotlin 与会话回归。开发记录单独提交。 |

### F04 · 原生消息事件分发

- **历史**　正常生成时 `message_sent`、`message_received`、`mag_variable_update_ended` 均为 0。手动补发 `message_received` 后 MVU 更新成功。世界书事件可达。
- **起点源码**　`ChatService.sendQueuedMessage` 保存用户消息后进入生成，`GenerationLoop` 的流式 chunk 合并进会话，成功后保存。整页 `ChatPage.webEvents → WebChatSurface` 只发给可见页面，且由列表与 Job 推断。原生正常发送/结束缺少离屏事件分发。编辑/移除/Swipe 与世界书已有 `fireConversationEvent` 出口。 [发送][send] · [生成与保存][complete] · [流式与终态][loopOutput] · [整页产出][pageEvents] · [整页消费][webEvents] · [现有离屏出口][vmEvents] · [世界书对照][promptWorld]
- **依赖与拟修**　使用 F02 的就绪与会话标识，配合 F03 的定向写回。由真实的用户消息保存和助手结果提交边界产生事件，按会话与运行时版本拒绝旧投递，从相应快照映射楼层。定义取消、错误、工具中间步与终态。
- **验收**　普通发送、流式/非流式、重新生成、取消、失败、工具恢复与跨会话切换均有正确的事件/消息身份。MVU 对成功回复只更新一次，无需手动补发。

- **HD-2B 交付要求**　在真实持久化边界产生事件并携带会话、稳定消息与必要的 Swipe 身份。在该身份仍能映射到当前状态时生成楼层参数。为删除、截断等身份已不存在的事件明确独立语义，定义就绪前交付、换代取消、排序与去重策略。P01 撤除的仅按楼层重放队列不作为交付基础。

### F05 · 生成前 Hook

- **历史**　离屏监听器未收到 `chat_completion_settings_ready`。
- **起点源码**　 `TavernRuntimeManager.runGenerationHooks`、JS 回调及默认 15 秒超时均存在，普通 `GenerationLoop` 未调用，也未消费返回。JS `sendOpenAIRequest` 另有事件链，事件收到它实际发送的 `generate_data`。现有宿主 Hook 回传的扁平文本形状不能完整表达原生多模态/工具消息。 [Kotlin 桥 L2251][hookKotlin] · [JS Hook L2769][hookJS] · [原生最终请求][loopInput] · [JS OpenAI][jsOpenAI]
- **原计划**　复用 F02 的就绪及会话校验。置于最终请求发送前，保持工具和非文本 parts，明确等待、低开销直通、返回改写与取消语义。可与 F06 分开验证。
- **验收**　捕获请求，确认事件改写被 Provider 消费。验证无监听、错误、超时、迟到回调、取消、工具多步及非文本内容。

- **HD-3A 实现，HD-G4C 已验收**　生成所属的 Host 和代次在操作开始时绑定。每个模型步骤完成输入转换后等待三阶段监听，按临时身份校验有效改写，再转义、遮蔽调试快照并交给 Provider。扫描前拦截器不在此处补发。详见[支持边界与测试证据](HD_3A.md)。

### F06 · 动态提示词注入

- **正式结论**　[HD-3B.5](HD_3B_5.md) 接受前台动态注入。按操作认领一次性登记，分开处理扫描与发送，重试和工具步骤复用快照。详见[实现与支持边界](HD_3B.md)。

- **历史**　`injectPrompts()` 和 `/inject` 的校验码均未被模型复述。旧请求与实际宿主登记结果无记录。
- **修复前证据**　 两个入口均能登记到按会话内存隔离的 `InjectedPromptStore`，Node 验证了 JS 侧桥载荷。列表能读 `snapshot`，生成没有该读取，`evaluateActiveInjectFilters` 和 `consumeOnce` 无实际调用者。`PromptInjectionTransformer` 的模式和世界书收集未纳入动态条目。 [JS 登记][injectJS] · [桥][injectBridge] · [原生登记][injectHost] · [存储][injectStore] · [原生收集][promptCollect]
- **原方案**　动态扫描在 F05 最终请求 Hook 之前。按会话读取动态快照，将 scan 输入及请求插入分开处理。对齐 `chat`/`in_chat`/`none` 和深度、角色，明确 filter 与一次性条目在重试、停止、同 ID 覆盖时的生命周期。
- **验收**　确定性 Provider 记录插入深度和角色，scan-only 不直接进请求，filter/覆盖/移除正常，一次性条目符合约定，跨会话无泄漏。 [JSR once 语义][jsrInject]

### F07 · 会话宏变量同步

- **历史**　JSR 写会话变量后原生 `/getvar` 未取到预期值，旧实验中桥 JSON 偶尔也为空。
- **源码及状态**　**固定基线已复现存储分裂。** JSR 的 `replaceChatVariables` 和完整 STscript 的 `ChatSlashHost.varOp` 用 `TavernVariableStore`。输入框内置命令及请求宏 `SettingsMacroVars` 读写 DataStore 持久设置。应用启动时会补入缺键，运行中的 JSR 写入也有去抖。旧实验中桥 JSON 为空的直接原因仍未确认。 [JSR 与桥][bridgeVars] · [脚本命令][slashHostVars] · [输入框][pageVar] · [请求宏][promptVars] · [迁移][varMigration]
- **候选**　[HD-4A](HD_4A.md) 统一 chat/global 到 TavernVariableStore，同步内存提交，按文档和版本拒绝过期更新。v2 同文件迁移及原子保存。消息分支和独立域保留。F06 仍只读，F09 门控不变。
- **验收**　JSR、输入框命令、脚本命令及请求宏的同作用域双向可见。覆盖去抖、重启、旧数据、删除后不复活、同名不同 scope 以及跨会话。

### F08 · 正则作用范围

- **历史**　「仅提示词」疑似未按预期生效，旧案例的具体规则来源待复现。
- **源码及状态**　**修复前调查。** 总开关及导入预设默认关闭已由上游修复。 `9ca20af048da12f9ce095babafa989ffc81e08b7` 修复了开关范围。旧导入映射会丢失双标志中的显示位，原始脚本保留 `markdownOnly`/`promptOnly`。`AssistantRegex` 的 prompt-only 可经入库前预处理或输出转换污染保存文本，原始 `RegexScript` 在普通生成缺真正的 prompt 阶段。显示层与入库层的深度和宏展开亦不同。 [上游修订][regexCommit] · [导入][importRegex] · [规则合并][regexSources] · [用户预处理][preprocess] · [输出转换][regexOutput] · [显示][regexRender] · [ST 参考][stRegex]
- **候选**　[HD-4C](HD_4C.md) 复现导入脚本污染、原始脚本请求缺失、双标志压缩和重复执行。普通规则只处理新内容，显示和请求各自取持久副本。保持总开关和预设默认关闭，不迁移历史。F10 保留独立时序与缓存调查。
- **验收**　分别比较 Room、屏幕和 Provider 请求。覆盖全局/预设/角色、导入与重启、深度、编辑、宏、非幂等规则和流式/非流式输出。

### F09 · 宏变量定义与读取

- **F09-R02** 变量已持久化，宏执行记录仅在进程内，重启后存在历史宏重新执行风险。联合验收前专项处理，本轮不改实现。

- **历史**　部分定义语法无预期结果，`{{.A=1}}` 可用。失败语法和执行入口未完整记录。
- **源码及状态**　**修复前已复现命名宏首步门控错误。** `PlaceholderTransformer` 以 `reusedFrozen` 直接设置 `allowVarMutations`，首步为 false，复用为 true。命名 `setvar` 等在首步被跳过，简写走另一分支。简写键大小写、斜杠命令与请求宏解析也有入口差异，不能据此归因所有旧写法。 [快照][macroFreeze] · [门控][macroGate] · [命名宏][macroNamed] · [简写][macroShorthand] · [斜杠解析][slashParse]
- **候选**　[HD-4B](HD_4B.md) 分开用户轮时间快照、文本渲染和变量执行记录。按原消息部件或本轮组装文本去重，统一两种语法的只读策略，保留 F06。历史失败写法仍无法完整还原。
- **验收**　`setvar/getvar`、简写、会话与全局、大小写、嵌套、空值和引号。首步写入后可读，重复展开和工具多步时副作用按约定执行。

### F10 · 变量更新滞后一轮

- **历史**　正则改变量后，最新消息前的模式注入显示上一轮的值。
- **源码及状态**　**时序风险已确认，真机根因待复现。** 普通链路先预处理用户消息，再做模式注入/世界书扫描，随后按消息顺序展开宏。前置注入若排在写变量的消息前，本轮先读后写。显示写入与请求读取还可能走不同存储，且宏缓存不以变量版本失效。旧规则命中哪条路径、为何恰好迟一轮，均待验证。 [转换器顺序][transformers] · [注入位置][injectPosition] · [宏展开/缓存][macroRender] · [请求宏存储][promptVars]
- **依赖与拟修**　先验证 F07–F09 的真实触发面。让该轮所需的一次性变量写入有可验证的执行时机，令扫描/注入读取对应会话状态，按实际依赖缩小失效范围。只在定位到独立根因后开独立修复。
- **验收**　以递增值捕获本轮和次轮的实际请求，对照 USER、上轮 AI、显示正则与模式注入的写读顺序。覆盖相同 USER 重生成、工具多步与 A/B 隔离。

## 3. 开发阶段与依赖

阶段编号与范围按 HD-0.1 最终检查采用的人工指定顺序。单项修改附对应回归，具体提交与 PR 边界在最终审查时确认。

| 阶段 | 范围 | 阶段退出条件 |
| --- | --- | --- |
| HD-0 / HD-0.1 | 固定基线、审查源码、整理开发记录 | 文档和工作树已核对，人工验收通过，开发分支已创建 |
| HD-1A | F01 世界书 `comment` 字段兼容 | 旧接口输出字段符合约定，现有 `name` 消费者与结构化世界书行为稳定 |
| HD-1B | F02 会话事件参数及生命周期 | 冷启、切换、重载后事件载荷正确，监听无重复或跨会话遗留 |
| HD-2A | F03 消息变量及 Swipe 读写 | 第 0 楼及各 Swipe 独立读写并持久化，联合验证 F01/F02 初始化 |
| HD-2B | F04 原生消息事件分发 | 复用 F02 就绪机制与 F03 写回，正常生成自动更新且只触发一次 |
| HD-3A（已结案） | F05 生成前 Hook | 捕获 Provider 请求，验证 Hook 结果实际被消费及异常退路 |
| HD-3B（已结案） | F06 动态提示词注入 | 分别验证世界书扫描与最终请求。运行时扫描阶段仍早于 F05 的最终请求 Hook |
| HD-4A.2（阶段审查通过） | F07 变量作用域与会话宏变量同步 | 同作用域双向读写、迁移、重启与隔离通过 |
| HD-4B | F09 宏变量定义与读取 | 命名与简写的语法、副作用及工具多步回归通过 |
| HD-4C | F08 正则作用范围 | 入库、显示、请求分层通过，保留已修复的总开关行为 |
| HD-4D | F10 变量更新滞后一轮 | 在 F07–F09 后复核。证实独立根因再修复，否则在对应阶段保留场景回归 |
| HD-5 | 综合测试、编译及真机验收 | 汇总自动化结果，构建 APK，执行 Android 真机验收并记录实测 |
| HD-6 | 最终审查与上游 PR | 人工确认提交边界和内部记录的处理，审查通过后向上游提交 PR |

## 4. 开发约束

- 修改现有宿主兼容层，保留 MVU bundle 和核心算法。
- 正式修复使用真实宿主事件和既有持久化入口。持续轮询、人工补发事件、硬编码变量仅属于历史诊断证据。
- 避免无关重构和不必要依赖。保持普通非 MVU 角色卡与既有 ST、JSR 接口兼容。
- 以活跃会话状态及稳定的消息/Swipe 身份验证异步写回，覆盖并发、去抖、失败后的数据一致性及长会话性能。
- 遵循仓库指南，保持 PR 聚焦、关联 Issue 并说明验证情况。F08–F10 是否沿用 #31 由维护者确认。 [仓库指南][agents] · [贡献指南][contrib]

## 5. 测试与验收记录

### HD-4C · F08 三阶段正则

[复现、请求和限制](HD_4C.md) 覆盖 R01–R09、16 组来源与标志、HTTP/SSE、两路 HTML 刷新。正则 JUnit 27/27，F05、F06 positive、late 6/6、宏与作者注 59/59、F09 M01–M08 通过。Node 全组保留 130/131 旧基线。持久副本为内存与 JSON，真实 Room、Android 编译与真机 UI 待联合验收。

### HD-4B · F09 请求宏及 F07 补验

[请求、版本、复现及边界](HD_4B.md)。M01–M08、JVM 77/77、59/59、25/25、F06 late 6/6 通过。F07 原版 cross 两项旧失败在同版本源码重编后均通过，回环请求通过。未做 Android 正式验收。

### HD-4A.2 · ST context 可变引用

[P04、P05 实测与限制](HD_4A.md) 覆盖 chat/global 外部 JSON 引用、刷新、交错修改、失效 frame 以及主页面保存。COMPAT、设置页及 JS 检查通过。完整 cross 在修订前后均受旧缓存命令执行器阻塞，仓库外略过两项命令检查后其余用例通过。未重编 Kotlin，完整 cross 待同版本夹具复跑。

### HD-4A.1 · F07 独立审查修订

[P01–P03 与 R01](HD_4A.md) 在初版复现后修订。独立编译、late 6/6、JUnit 57/57 和 25/25、F07 cross、回环请求及四个浏览器专项通过。坏文件会阻止有效待恢复包应用，保留原件与证据，详见恢复说明。未找到独立设置页 Android UI 启动路由，真机可达性留联合核查。本次没有重跑下列 Node 全组或 T06。

### HD-4A · F07 初版候选

[V01–V08 的命令、实测结果和限制](HD_4A.md)。独立 JVM 57/57、24/24、77/77，跨语言读写、F06 真实回环请求、Chromium 和 MVU 专项通过。Node 固定基线与候选均 130/131，唯一失败为 F04 的既有源码匹配。未执行 Android 构建、仪器或真机。

| 执行层 | 已有记录 | 后续执行 |
| --- | --- | --- |
| 隔离 Node | **HD-0 已执行。** 5 个 Runtime/shim 文件通过 `node --check`，探针确认 F01、F02、F03 及 F06 的相关行为。**HD-1A 已执行。** F01 的 5 个 ESM 回归用例通过。**HD-1B 已执行。** F02 10 项与 F01 5 项合跑通过。 | 后续改动补充相应契约回归，包括事件注销、过期回调、Swipe 写回与注入载荷。 |
| JVM | **HD-1B 独立运行 RuntimeBindingTest 两项通过。** Gradle 工程测试未执行到用例。 可沿用 `MacroEngineTest`、`MacroVarSlashOpsTest`、`CardMvuPerFloorTest`、`RegexDisplayLayerTest`、`RegexStreamingTailTest` 和 `PromptInjectionTransformerTest`。 | 先运行受影响用例，再执行全量 JVM 单测与相关迁移校验。 |
| 构建与 Android 仪器测试 | **未执行。** HD-0 的 wrapper 工具探测在下载步骤失败，未编译 APK。 | 后续按 HD-P1C 默认构建独立 Release APK，再用 Android WebView 验证生命周期、会话隔离及进程重启；Debug 仅用于专项诊断。确定性 OpenAI 兼容测试 Provider 捕获最终请求，不依赖模型自行复述校验码。 |
| Android 15 真机 | **历史 3.3.1 已有实验。** 3.3.2 HD-G1 人工结果见下，具体设备系统版本未提供。HD-2A 待测。 | 记录 APK 提交、版本号、模式、系统及 Android System WebView 版本，再按各问题验收条件逐项记录。 |

HD-0 云端有 OpenJDK **运行时** 21.0.13、Node 24.22.3、npm 11.19.1、pnpm 11.25.0。缺 `javac`、Gradle 下载缓存、Android SDK、ADB、模拟器和 `/dev/kvm`。普通沙箱中 `./gradlew --version` 下载被拒，另外的只读探测中 Gradle 镜像与 SDK 索引返回 HTTP 200。项目固定 Gradle 9.6.0、AGP 9.4.0、`compileSdk/targetSdk=37`、`minSdk=26`、NDK 28.2.13676358、CMake 3.22.1，CI 使用完整 JDK 21。后续任务需复核自己的工具链与设备。 [Wrapper][wrapper] · [版本目录][versions] · [Android 配置][buildVersion] · [构建 CI][ci]

仓库命令及本轮状态如下。核心 Runtime 为 ESM。HD-1A 新增可独立运行的 F01 回归。`tools/trace` 的 Bun 套件与本次兼容修复无关。 [构建与测试指南][agents] · [Runtime 包][runtimePackage] · [Trace 测试][tracePackage]

| 命令 | 状态 |
| --- | --- |
| `node --check app/src/main/assets/st-runtime/runtime.js`，以及对 chat、lorebook、variable、inject shims 分别执行 `node --check` | HD-0 已执行。HD-0.1 只核验文档。 |
| `node --test --test-isolation=none tools/st-runtime/lorebook-shims.test.mjs` | HD-1A 使用 Node 24.22.3。修复前 4 失败、1 通过，失败均与旧接口缺失 `comment` 有关。修复后 5 通过。 |
| 对 `runtime.js`、`lorebook-shims.js`、`clone-util.js`、`tools/st-runtime/lorebook-shims.test.mjs` 分别执行 `node --check` | HD-1A 全部通过。 |
| `./gradlew test` | 未执行 |
| `./gradlew :app:assembleDebug` | 未执行 |
| `./gradlew lint`、`./gradlew spotlessCheck` | 未执行 |
| `python3 tools/generate_db_schema.py --check`、`python3 tools/verify_db_migrations.py` | 未执行 |

F01 回归运行真实 shim，通过模拟 `SillyTavern.getContext().loadWorldInfo` 和 `RikkaBridge.getLorebookJson` 供数。Android 原生导入、扫描、过滤和注入、真实 WebView 桥、世界书写入与完整 MVU 初始化未纳入该回归。HD-1A 云环境缺少 `javac`、Android SDK、ADB、模拟器和 `/dev/kvm`，APK 构建、仪器测试和 Android 真机验收均未执行。

### HD-1B 验证记录

- Node 24.22.3。修复前用 `node --input-type=module` 从基线 `runtime.js` 截取真实 `notifyChatReady`，设 `state.chatId = 'A'`，连续调用两次。两个事件均收到两次对象，标准参数与 ID 严格比较为 false。
- `node --test --test-isolation=none tools/st-runtime/lorebook-shims.test.mjs` 基线 5/5。`node --test --test-isolation=none tools/st-runtime/chat-lifecycle.test.mjs` 首轮 6/6。合跑时曾发现测试清理删除 F01 的模拟 window，改为恢复原状态后执行 `node --test --test-isolation=none tools/st-runtime/*.test.mjs` 最终 15/15。对 `app/src/main/assets/st-runtime/runtime.js`、同目录 `shims/event-shims.js` 和 `tools/st-runtime/chat-lifecycle.test.mjs` 分别执行 `node --check` 均通过。
- 测试提取真实运行时函数、启动片段和两种生成的 iframe 引导脚本，使用真实 ST 事件总线和事件 shim。桥、DOM、时间和发布信号受控。覆盖双契约、未就绪、重复通知、切换与迟到投递、同名重载、卸载隔离、外部认领与回退、失败和模拟恢复。未执行完整 bundle、真实第三方卡、Compose 导航或 WebView 渲染进程。
- `GRADLE_USER_HOME=/tmp/hd1b-gradle ./gradlew :app:testDebugUnitTest --tests '*RuntimeBindingTest' --offline` 未执行到测试。Wrapper 下载先后遭沙箱拒绝和连接拒绝。按仓库镜像下载 Gradle 9.6.0 并比对官网 SHA-256 后，沙箱内文件锁服务无法获得通配 IP，放行重试在 `build-logic/build.gradle.kts:1` 因离线缺少 Kotlin DSL 插件 6.6.4 停止。环境无 javac、Android SDK 和 ADB，未编译 App、未运行仪器与真机测试。
- 独立验证使用上述 Gradle 的 Kotlin 2.3.21 编译器（项目声明 2.4.21）、JUnit 4.13.2 和 Hamcrest 1.3，仅编译纯 Kotlin 快照与测试，2/2 通过。以下临时目录和依赖均在仓库外。

```sh
D=/tmp/hd1b-gradle
L=$D/gradle-9.6.0/lib
P=me/rerere/rikkahub/data/st/runtime
java -cp "$L/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$L/kotlin-stdlib-2.3.21.jar:$D/junit-4.13.2.jar" -d "$D/classes" app/src/main/java/$P/RuntimeBinding.kt app/src/test/java/$P/RuntimeBindingTest.kt && java -cp "$D/classes:$D/*:$L/kotlin-stdlib-2.3.21.jar" org.junit.runner.JUnitCore me.rerere.rikkahub.data.st.runtime.RuntimeBindingTest
```

- `git diff --cached --check` 通过。对基线与工作区 `app/src/main/assets/st-runtime/mvu/bundle.js` 执行 `sha256sum` 均为 `14e34d03df13567b8d1f5a4fb80c0ebb6cac5fe2fab057b5164912b598407df3`。

### HD-1B.1 验证记录

- 基线 `12a3e87dfa5286066f262edcfc25a9eac044663c`，原 HD-1B 业务提交 `7ec48a3603d55a200cfbd04b0b250194ac95d597` 已核验。先加入 4 项回归，执行 `node --test --test-isolation=none tools/st-runtime/*.test.mjs`，基线 15 通过、4 失败。复现普通脚本阻塞静默认领、内置自有属性无法认领、通知交付顺序以及重复 once 注册丢失。
- 同一命令最终 **31/31 通过**，包括 F01 5 项及 F02 26 项。在三个修改的 JS 文件分别执行 `node --check` 通过。保留 HD-1B 测试与断言，WebView 替换夹具显式重置模拟全局对象。
- 独立 Kotlin **3/3 通过**。编译器、JAR 和源码路径沿用 HD-1B 命令，输出目录改为 `/tmp/hd1b1-classes`。新增测试核对全局投递可跨会话绑定但不能跨渲染器。
- `GRADLE_USER_HOME=/tmp/hd1b-gradle ./gradlew :app:testDebugUnitTest --tests '*RuntimeBindingTest' --offline` 在沙箱内因文件锁服务无法取得通配 IP 失败，放行重试后停在 `build-logic/build.gradle.kts:1`，缺 Kotlin DSL 插件 6.6.4，未执行到用例。完整 Android 工程编译、WebView、APK、仪器及真机测试均未执行。
- `git diff --check` 通过。bundle 的 SHA-256 仍为 `14e34d03df13567b8d1f5a4fb80c0ebb6cac5fe2fab057b5164912b598407df3`。构建校验、签名、CI 和 F03–F10 保持原状。

### HD-1B.2 验证记录

- 两个 HD-1B.1 提交均核验，基础工作树干净。先新增 4 项回归，`node --test --test-isolation=none tools/st-runtime/*.test.mjs` 得到 31 通过、4 失败。重现删除、插入、截断复用楼层和已发布所有者加载失败。
- 同一命令最终 **37/37 通过**，包括 F01 5 项、F02 32 项。新增测试还覆盖其它父实例保留、已就绪所有者被摘除、内置错误来源过滤、旧对象再次发布拒绝和有界恢复。对两个修改的 JS 文件执行 `node --check`，均通过。
- 按 HD-1B 的独立 Kotlin 命令编译并运行 `RuntimeBindingTest`，输出目录为 `/tmp/hd1b2-classes`，JUnit **3/3 通过**。本轮未运行 Android 工程 Gradle 测试、完整编译、APK、WebView、仪器或真机测试。
- `git diff --check` 通过。MVU bundle 的 SHA-256 仍为 `14e34d03df13567b8d1f5a4fb80c0ebb6cac5fe2fab057b5164912b598407df3`。构建配置、校验和 CI 无差异。

**HD-1B.2 时的构建限制**　`app/build.gradle.kts` 在 Gradle 配置阶段检查 `local.properties` 中 `keyPassword`（缺省时取 `storePassword`）派生出的因子是否匹配 `HD_GUARD_EXPECTED_FACTOR`。该检查也适用于 `assembleDebug`。只读核对确认缺省值和现有工作流公开的 `android` 回退值均无法通过。AGP 默认 Debug 签名仍需满足这项独立校验。现有华灯构建工作流受上游仓库条件限制，无法在 Fork 的 `fix/mvu-compat` 直接产出 Debug APK。Android 编译和真机验收仍为 **未执行**。 [Gradle 配置](../app/build.gradle.kts#L204-L238) · [构建工作流](../.github/workflows/build.yml#L3-L20)

最小复现卡是 #31 的 `HuaDeng-MVU-Lab.json`，卡内世界书的 `[initvar] 测试变量` 声明 `计数器: 0`、`好感度: 50`、`事件发生: false`，原卡没有备选开场白。以下均为 **计划，未执行**。 [最小角色卡][labCard] · [实验报告][labReport]

1. 在 `COMPAT` 冷启导入卡，确认第 0 楼初始数据及 Schema，重开 App 后仍可读。另造多开场白夹具验证各 Swipe 独立持久化。
2. 正常发送一轮符合卡契约的 JSONPatch 响应，核对目标消息只更新一次。覆盖流式与非流式、重生成、工具恢复、中止、错误、后台切换及 A/B 会话。
3. 用确定性 Provider 记录 F05/F06 的最终请求，按 F08/F10 验收核对正则、宏和变量写入次序。同时检查模型附件与工具内容、消息原文和持久化状态。
4. 用普通非 MVU 卡在三种渲染模式作对照，核对常规发送、长会话桥调用、请求延迟和重启后历史。

后续测试记录应包含日期、基线或构建 SHA、设备和模式、执行命令/用例、实际结果、日志位置及复现条件。失败、跳过和未执行分开标记。

### HD-G1A / HD-G1B · 2026-12-14 人工真机验收补录

以下全部来自人工提供的验收结果，由 Codex 补录。构建早于 HD-2A。Android 应用 3.3.2（versionCode 254），`test/mvu-debug` 的 `32df75ab58bbfbc8520a2d2a831549f37d97fc53`，[Actions Run 49208345548](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/49208345548)，包名 `me.rerere.rikkahub.huadeng.debug`，已与正式版并行安装。使用原 Issue #31 的 HuaDeng-MVU-Lab、内置 MVU 和 COMPAT。此次未提供设备系统及 WebView 版本。

- **T01—T12 在实际测试范围内全部通过**。F01 返回 comment 并保留 name，MVU 自动识别 [initvar] 并进入初始化。F02 无须手动补发事件。按 `message_sent`、`message_received`、`generation_started`、`chat_id_changed`、`chat_changed` 排列，监听数稳定在 `[2,3,1,2,1]`。
- 同角色多会话、跨角色、常规快速切换、主动重载三次、切后台恢复及 App 进程重启均通过。双向切换时 `chat_changed` 传对象 `{chatId,messages}`，`chat_id_changed` 传字符串 ID，每次切换各一次。
- 默认助手发送、重新生成、Swipe 切换、编辑、删除和记录保存正常。返回实验卡，MVU 三个状态均为 true，监听数回到基准。默认助手无开场白，T12 未覆盖普通角色卡开场白。
- **F03 在该构建仍可复现**。多次出现 `setChatMessages: swipes_data 未被写入（写路径暂不支持多 swipe 变量）`。初始化成功 Toast 只说明流程走到提示处，变量和 Schema 的持久化尚无真机证据。
- **PERF-01** 人工反复观察到测试版界面卡顿，缺同版本同构建类型对照，原因未知。**PERF-02（暂定）** HD-Compat-Probe 多次出现两组启动诊断，尚未证实重复执行或是否为上游既有行为。两项均未在本轮修复。渲染进程异常恢复、外置 MVU、初始化未完成时极端切换仍需真机补测。

### HD-2A · 2026-12-14 自动化验证

基线见第 2 节，业务与测试提交 `9c08b26dfd718739064312c2697ddcc7bced6913`。以下为本轮隔离执行结果。

| 结果 | 执行与边界 |
| --- | --- |
| 通过 | 修复前原 37 项 Node、3 项 Kotlin 通过。修复后 `node --test --test-isolation=none tools/st-runtime/*.test.mjs` **54/54**，含 F01 5 项、F02 32 项、F03 17 项。7 个变更的 JS/MJS 文件逐个 `node --check` 通过。 |
| 通过 | Kotlin 2.4.21、serialization 插件、JUnit 4.13.2 独立编译运行 **16/16**，RuntimeBindingTest 3 项和 TavernMessageDataTest 13 项。实际编入 UIMessage、Conversation、ConversationSession、MessageQueue、RuntimeBinding、消息投影、补丁、迁移、保存队列、变量文件及相关宏代码。Android Context、Uri、设置和部分模型依赖使用隔离夹具，未编入完整 ChatService、Compose、WebView 或 Room 生成代码。早期 JSONL 往返测试暴露缺值变为空对象，已改为保留缺值并复测。 |
| 通过 | 仓库外探针用生产 JS 经标准输入调用 Kotlin 端口，每次请求新建 JVM 并重读序列化 Conversation，验证双 Swipe 初始化、交错写、切换后旧提交拒绝及旋转。文件探针用实际 TavernVariableStore 读取临时 v1 文件并核对映射、重复导入和原文。Python 从 DAO 提取 SQL，在文件型 SQLite 上检查跨会话、零命中、回滚和重开。均未经过 Android Room。 |
| 通过 | `python3 tools/generate_db_schema.py --check` 确认 v34 一致。`python3 tools/verify_db_migrations.py` 的 33 个起点和 8 个上游起点通过。未改 schema、签名、包名、构建约束、CI 和 bundle。bundle SHA-256 仍为 `14e34d03df13567b8d1f5a4fb80c0ebb6cac5fe2fab057b5164912b598407df3`。 |
| 部分执行 | 额外 CardMvuPerFloorTest 的 JUnit 输出 4 项无失败，其中 1 项因缺 `/tmp/initvar_chara.txt` 提前返回，实际 3 项通过、1 项未覆盖。未计入 16 项。 |
| 失败 | 使用 JDK 21、Gradle 9.6.0 请求 `:app:compileDebugKotlin :app:testDebugUnitTest --tests '*RuntimeBindingTest' --tests '*TavernMessage*'`。build-logic 完成后在 `app/build.gradle.kts:234` 配置阶段被签名口令派生因子校验拦截。未放宽检查。 |
| 未执行 | app Kotlin 编译任务和 Gradle 工程单测均未进入执行阶段。当前环境还缺 Android SDK、ADB 和设备。未启动 APK 构建、仪器测试、Android 进程重启或 HD-2A 真机验收。 |

#### A01—A24 覆盖与待验计划

下表左侧为隔离测试已覆盖的生产逻辑。Node 使用记录请求的桥和受控窗口，Kotlin 直接运行生产模型、端口、会话和队列。每行右侧均为待独立审查并另获授权后执行的 Android 验收。

| 编号 | 隔离断言 | Android 集成或真机待验 |
| --- | --- | --- |
| A01、A02、A03 | 单分支读写、选中 data、展开数组完整读写和深拷贝 | 三入口分别写入带嵌套值的对象，交叉读取并核对 Room JSON。 |
| A04、A05 | 未选中分支局部写、切换后重读、旧选择拒绝 | 在两个有不同值的 Swipe 间连续切换和重开页面。 |
| A06、A07 | 省略、空值、空数组、孔、越界、重复楼层与字段优先级 | 清空后重开，核对未指定项未变、未恢复初始值。 |
| A08、A09 | bundle 调用形状、Schema、第 0 楼、同文备选、先读后选择及旧快照 | 用 #31 原卡确认计数器 0、好感度 50、事件发生 false 及 schema。另用多开场白卡测试宏替换、先选或先写、重启后逐分支核对。 |
| A10、A11、A12、A13 | 原位编辑及 ID、删除/插入/截断复用编号、稳定插入和旋转 | 挂起更新，分别执行四种操作后释放，核对新对象及保留项。 |
| A14 | upsert 和新增分支不继承旧数据，原分支保留 | 真实重新生成与变量并发写，覆盖中止、继续和保存。 |
| A15、A16、A17 | 错会话、A→B→A、异步 updater、旧代次、失效窗口/iframe 拒绝 | 双会话同楼层同文，强制重载和渲染进程恢复，分别验证已接受与未提交任务。 |
| A18、A19 | 不同节点/分支交错、版本冲突、过期快照与混合来源拒绝 | 离屏、Panel、整页交叉写，含后台主动消息保存。核对冲突报错及重读重试。 |
| A20 | 原始 saveChat 定向提交，队列在 IO 异常后合并新工作并重试 | Room 注入事务失败、页面退出后解除故障，再核对实际行和重试日志。 |
| A21 | 序列化重读、JSONL 及跨 JVM 探针 | 分别在事务前后终止进程，区分未提交窗口与持久化数据。测大变量单行、长会话及桥耗时。 |
| A22、A23 | v1 嵌套和扁平数据、显式清空优先、幂等、无证据、摘要错误和目标不存在 | 用备份副本测试部分可核实、导入中断、再次启动和原文件可恢复性。 |
| A24 | 普通文字修改不合成变量，空值和 JSONL 读写 | 默认助手及普通有开场白卡在三种模式复查发送、编辑、删除、切换和历史。 |


### HD-2A.1 · 2026-12-14 第一轮独立审查与修订

第一轮独立审查暂未通过，认可 UIMessage.mvuData、Room、三层 UUID、mvuRevision 和会话级保存队列的总体架构。续接时本地 `fix/mvu-compat` 工作树干净，HEAD 和远程 `review/hd-2a` 均为 `d33b28ffa30d34d858913887dc0086a847307e1d`，远程 `fix/mvu-compat` 为 `4e40fcc6b338eeb84f25fccae00de4be6430c37a`。本节修订前文 HD-2A 的行为说明，保留原始报告和当时的证据。

| 项目 | 修复前核查 | 本轮修订及验证 |
| --- | --- | --- |
| P01 来源与目标 | Node 实跑。第 0 楼对象复制到 1 抛 Unknown message，复制到 -1 沿用源 UUID。Promise.all 重建 swipes_data 时换楼重读，新数组被接受。 | `message-data.js` 分开处理值和目标。仅同址读取可提供写入戳，跨楼复制采用目标 ID 和修订号。负数写入在 Kotlin 提交时复核相对位置。记录同一上下文内冲突的读取，拒绝来源已丢失的歧义数组，覆盖自行删除后返回的旧初始化及带原对象的过期提交。 |
| P02 原始 ST 修改 | Node 执行 runtime.js 的实际函数。未选中分支的修改被另一分支 API 成功回写吞掉，保存失败后刷新也丢失待存值。 | 逐分支确认成功值及版本。刷新按同一绑定、节点、分支合并待存项，保留原修订号及未提交的内容字段。验证 API 写入、内容刷新、保存拒绝后再保存。冲突保持可见，禁止给旧值换上新版本重试。 |
| P03 开场白 | Kotlin 实跑。实体化并删至一条、普通助手消息移到第 0 楼后，序列化重读均从 1 条错误展开为 2 条。 | 创建会话时仅对匹配卡片主开场白的首条助手预设保存 pendingGreetingNode，指向原节点 UUID。投影须匹配该标记，实体化时消费，删除后不再生成。覆盖旧补丁、整楼删除、普通助手、同文备选及重启。已有实体分支照常读写。历史单条消息缺标记时无法判断是否曾删过备选，保守保留现状。 |
| P04 已接受写入 | Kotlin 用生产 ConversationSession 与 MessageFlush 确定性复现。先读取旧副本，再发布带变量插入，再发布旧副本，排空队列时找不到目标。标题、建议和流式调用链另据源码核对。 | ChatService、ChatVM、Web 标题及置顶路由使用最新会话和现有列更新。桥内容变更、开场白展开和允许缩短的原生保存推进会话内版本，迟到的旧整段保存采用当前状态。后台追加核对当前前缀。流式生成按启动时的节点 UUID 和分支 UUID 合并，已删分支不恢复。协程测试用保存锁与两个显式同步点交错旧保存、新 Swipe、元数据、队列和真实删除。另测流式期间插入移位和分支删除。 |
| P05 删除 | 静态核查。原离屏桥按当前 chatDeleter 解释下标，整页异步请求在接收时查可见楼层。 | 删除改走同一带令牌的补丁入口，先校验页面、iframe、会话、节点位置、分支列表和选中项，整批发布。离屏和 Panel 删节点，整页沿用删除可见分支的语义。保存队列保留真实删除标记，最后一楼被删仍执行结构保存。测试失效页面、旧代次、负数、复用、重复请求、可见分支保留和最后一楼删除。 |
| P06 Panel | 静态核查。轻量启动没有填充本地聊天，旧计数和旋转、删除读本地数组。 | getLastMessageId 通过 count 读取数量和末节点 ID，自身定位、删除及旋转按需读取目标身份。补齐受管 rotateChatMessages 入口。用空本地数组验证启动、写前写后、切换和旋转，Kotlin 检查压缩前缀和返回字段。无新增全量轮询。 |
| P07 整页初值 | 静态核查。CONVERSATION 整页使用独立卡片桥，首次显示无法依赖 COMPAT 离屏初始化。HD-2A 移除了原 YAML 回退。 | WebChatSurface 复用 MvuStore 解析绑定世界书，在页面载入前提供初值。仅卡片 Mvu.getMvuData 对 mvuData 缺失且版本为 0 的分支返回初值副本。普通变量读、显式空对象及已有值沿用权威存储。验证显示后零写入、显式清空、已写值、重读和序列化重启。 |

**自动化结果**

- 修订前先跑 Node，原 54 项通过，新增 P01、P02 共 5 项按预期失败。随后独立 Kotlin 原 16 项通过，新增 P03、P04 三项失败。复现使用生产代码及受控桥或会话，未在 Android 上重现。
- 修订后 `node --test --test-isolation=none tools/st-runtime/*.test.mjs` **67/67**，原 54 和新增 13 全部通过。6 个涉及的 JS/MJS 文件均通过 `node --check`。
- 沿用 HD-2A 独立 Kotlin 2.4.21 与 JUnit 4.13.2 夹具编译运行，**27/27**，原 16 和新增 11 全部通过。另跑 CardMvuPerFloorTest，JUnit 显示 4 项无失败，其中一项缺 /tmp/initvar_chara.txt 提前返回，实际覆盖 3 项。
- 跨进程探针在每次桥调用时启动 JVM 重读序列化 Conversation。中途曾发现变量版本冲突误拦节点旋转，已将结构操作校验限定于绑定和结构身份。复测原探针与扩展探针通过，覆盖双 Swipe 初始化、交错写、切换、旋转、正负目标复制、计数、过期删除及删至空会话。旧 vars.json 文件导入及重复执行探针通过。
- `gradle :app:compileDebugKotlin --offline --no-daemon` 于 `app/build.gradle.kts:234` 签名因子检查失败。应用 Kotlin 编译任务、Android Room、真实 WebView、设备重启和 APK 验收均未执行。沿用 HD-2A 的 A01—A24 Android 计划，重点补测标题与流式任务并发、删空后重开、Panel 初载和 CONVERSATION 状态栏。
- 业务提交 `9f212fd89ba34fbf46ec94dcd843c9c6e6f7656c`，回归提交 `1da50e38c15c98e728565253f222dee42e2c9799`。开发记录独立提交。审查比较基线为 d33b28ffa。bundle SHA-256 与 HD-2A 一致。

**边界与成本**

- 受管上下文无法还原第三方脚本只保留裸数字且缺乏读取证据的历史意图。发生有歧义的交错读取后，应保留新读出的消息对象或数组本身提交，重建的匿名数组可能持续被拒绝。过期整段快照不会重新应用到已变化的消息结构，其独有编辑可能需要重新操作。内存接受到 Room 成功提交之间仍有进程强杀窗口。
- 旧索引数组没有自动生成的历史 UUID 对应表。保留 HD-2A 的可信映射导入策略，无法核实的历史数据留存待恢复。
- PERF-01 与暂定 PERF-02 继续独立追踪。计数只返回小型元数据，身份查询按目标分支数返回 UUID。原始 ST 全量刷新需比对本地修改，生成期间保留初始身份，节点移位时按需建立位置索引。整页 YAML 按助手和设置缓存。帧耗时和大聊天成本待实测。


### HD-2A.2 · 2026-12-14 第二轮独立审查与修订

第二轮独立审查暂未通过。本轮仅收尾 R01—R03。开始时本地 `fix/mvu-compat` 工作树干净，HEAD 和远程 `review/hd-2a` 均为 `478554510812682ce5bed1ac38e673a709d73285`，正式远程 `fix/mvu-compat` 仍在 `4e40fcc6b338eeb84f25fccae00de4be6430c37a`。沿用 HD-2A 的 Room 权威数据、三层 UUID、分支修订号和保存队列。此前两轮的报告保留为历史记录。

**修订前复现**

- R01 在 Node 中执行生产 runtime.js 函数和 message-data.js，受控桥将选中项从 A 切到 B。原始 ST 留下的 `edited A` 出现在选中项为 1 的后续提交中。
- R02 在同一生产 shim 上分别触发跨窗口修订后重读和换楼后带来源写入。前者对新构造的初始化数组报 Ambiguous message snapshot，后者在删除时仍报 Stale message structure。以上三项新增测试在原版均失败，原 67 项通过。
- R03 用两个明确的协程同步点，先捕获旧编辑，再发布脚本插入，最后提交旧编辑。原 27 项 Kotlin 通过，新增用例实际收到 Unit，调用方无法分辨失败。另在隔离 JVM 中分别抽取基线和修订版 ChatService 的生产保存及消息操作方法，配合对应 ConversationSession，在预处理暂停时插入携带变量的新节点。原版编辑返回时存储为 `[new, base]`，再次保存旧快照仍被接受，累计写入和调度各两次。修订后存储为 `[new, edit]`，再次提交旧快照失败，写入和调度各一次。该对照使用内存仓库、配置和预处理夹具，未运行 Android 服务或真实 Room。

**修订结果**

| 项目 | 实现与验证 |
| --- | --- |
| R01 正文身份 | runtime.js 保存独立的字段基线、节点和有序分支 UUID。拉取和成功回读均按原选中项、分支序列及待改字段比对。切换、删增、重排、远端同字段变化或节点消失时，对不能合并的内容发出 Rejected 警告并舍弃冲突字段。原始 ST 同时切分支并修改 mes、name 或 is_system 时拒绝有歧义的字段。P02 变量仍按 UUID 和原版本逐分支确认。TavernChatJson 额外区分实际存储名与显示名，排除内部字段导出。TavernMessageData 在发布前复核原始 ST 补丁携带的字段旧值，覆盖尚未刷新的竞争。 |
| R02 重读与重新绑定 | message-data.js 分开记录结构地址和已脱离来源的数组。仅已成功提交且匹配最近观察的目标才能解除对应地址冲突，清理失效的末楼记录，保留轻量结构身份供下次删除校验。失败不解除限制。普通连续读写、负数目标、换楼后合法删除、二次换楼拒绝均有回归。跨进程探针中曾误拦同节点切换后旋转，已收窄结构拦截并补测。 |
| R03 保存结果 | ConversationSession 对过期整份快照返回 false，ChatService 在写库和调度前终止，具体保存调用向上报告失败。编辑、删除和切换在保存锁内按节点与分支 UUID 应用，准备期间会话再变化时在会话锁内按最新状态重新执行。编辑仍追加新分支，检查点原地改写。目标消失、原正文变化或批量删除缺项时明确失败。ChatVM 在启动切换前捕获分支 UUID，通过既有错误通道报告失败。生成、翻译、页面及 GroupChatPage 两处收尾只请求保存最新状态。未恢复已删消息，未增加生成事件。 |

**兼容边界及成本**

- 对照内置 MVU 的 `getChatMessages(0, {include_swipes:true})`、逐分支克隆合并、`Promise.all` 和新建 `swipes_data` 数组的调用形状测试。只发生变量版本变化且新值有可区分的字段变化、无旧键删除时，重读后允许保留各分支现有字段的完整匿名数组扩展。比较按字段 JSON 序列化值进行。换楼、改分支结构、显式清空、同值改版或来源无法区分时，匿名结果仍可能被拒绝。保留新读取的消息对象并修改其 swipes_data 后提交，或使用 updateVariablesWith，可为明确目标重新写入。成功不授权仍在途的旧匿名数组。无法由裸数字或重建对象反推任意脚本的历史意图。未改动或整包执行 MVU。
- 正文刷新保留分支列表副本，原始 ST 保存仅附加待覆盖字段的旧值，修改 swipes 时需比对该楼全部文本。冲突读取和匿名合并增加受影响楼层的字段比较。保存准备通常在会话监视器外完成，竞争时可能在锁内重做。没有新增轮询、迁移、数据库结构或依赖。旧索引数组仍无自动历史 UUID 映射。PERF-01、PERF-02 保留独立追踪。

**验证与交接**

- Node `node --test --test-isolation=none tools/st-runtime/*.test.mjs` **83/83**，原 67 加新增 16。三个 JS/MJS 文件通过语法检查。独立 Kotlin 2.4.21 和 JUnit 4.13.2 核心 **33/33**，原 27 加新增 6。两套核心均无失败、无跳过。附加 CardMvuPerFloorTest 显示 4 项无失败，其中 1 项因缺 /tmp/initvar_chara.txt 提前返回，实际覆盖 3 项。序列化 Conversation 的跨进程 JS/JVM 基础及扩展探针、旧格式重复导入探针均通过。
- Gradle 离线执行 `:app:compileDebugKotlin` 时在 app/build.gradle.kts 第 234 行被既有签名因子检查阻断，未进入应用 Kotlin 编译。Android 集成、真实 Room/WebView 和设备重启未测。待真机复核跨窗口正文冲突提示、真实 MVU 初始化后重读及清空、原生编辑预处理期间插入或删除、持久化重启与群聊收尾。内存接受至 Room 成功之间仍有强杀窗口。
- 业务 `79d24b77fc535cbe76b30541cc7291f80ae3fe13`，测试 `2dfaa5dd46e01fe27415b2229b536ba90845fa69`。开发记录单独提交。仅授权快进审查分支，停于第三轮独立人工审查。未修改签名、包名、CI、构建检查或 bundle，未构建 APK。

### R02.1 · 2026-12-14 第三轮独立审查收尾

- 从 `67f532e1e1951dc8488746a1197b587abd9bb6b5` 续接。本地与远程审查分支基线一致，工作树干净。仅在本地 review/hd-2a 上提交。
- 基线使用生产 message-data.js 与按分支执行修订号校验和递增的模拟桥。原 83 项通过，首批 4 项新增用例失败。第 0 楼两个分支由 x=1、y=2 起步，复制数组后将 x 改成 999，显式或隐式重读均可能把修订号 1 赋给旧数组。成功提交只留下结构戳，remember 跳过已确认行的变量比较，setChatMessages 又在隐式读取之前决定是否校验数组。
- commit 保留读取时的变量和修订号引用供下一次比较。acknowledged 仍使旧地址不能直接供下次写入使用。重读时独立更新数组保护，允许连续本地初始化写回相同值。完整匿名数组先解析目标，再检查地址和绝对楼层的保护状态。修复后旧数组未到达提交桥，x 保持 999，修订号保持 1。
- 检测到修订差异后，完整匿名数组须保留各分支当前字段，删除旧键或结构身份失效时保守拒绝。需要覆盖字段时可修改新读出的带来源消息对象再提交。显式稀疏更新与清空按其 API 语义处理。宿主无法区分字段完全相容的旧克隆和合法扩展，也无法还原只保留裸索引的历史意图。额外成本为保留上一份变量基线引用和版本变化时的字段比较，无新增轮询。
- `node --test --test-isolation=none tools/st-runtime/*.test.mjs` 原 83 加新增 6，共 **89/89**，失败及跳过均为 0。新增覆盖有无显式重读、连续提交、远端交错、清空、相对地址，兼验连续 MVU 初始化调用形状、带来源更新及删除。两文件 node --check 和 git diff --check 通过。Kotlin 与桥协议未变，未重跑 Kotlin 或 Android 编译，未构建 APK。
- 业务 `249e9bc97fd2bb1316e548df3938657388885c05`，回归 `36b73b4ffa048c05cf1d7cd0c592a8fdd2927c42`，开发记录单独提交。

### HD-G2 · HD-2A.3 正式收尾

- 核对固定上游、正式分支 `4e40fcc6b338eeb84f25fccae00de4be6430c37a` 和 `review/hd-2a` 的祖先关系后，正式分支仅快进至 `3286fa5a827ece19006c0ff9ad4ae7603babf3d6` 并单独补录本记录。保留两个独立构建分支。
- **HD-G2A.2 用户真机报告**　实验卡初始化正常，可读完整 MVU 对象和 Schema，主动写入成功，已持久化会话在进程重启后保留变量。多 Swipe 独立读写、清空和切换通过。编辑、重新生成和删除分支未破坏已验证数据。跨会话隔离通过。同目标拒绝过期快照，重读后写入成功。普通非 MVU 回归通过。第三方卡片 Panel 能读第 0 楼 MVU。T11 前端兼容**部分通过**，复杂开场白仍异常。
- **HD-G2A.3 对照**　`test/mvu-baseline` 准备提交 `67b7c791e8cabb87c98b9f314bf0466343844c32` 直接基于固定上游独立构建。用户报告未修订版也缺动态捏人组件且明显卡顿。群内 APK 流畅且界面正常，其准确源码和构建参数未知，无法归因于 Debug。官方版本另有前端提示已推送至输入框但实际未成功的现象。
- **结论**　F03 在上述范围通过。UI-01、UI-02、PERF-01、PERF-02 独立保留，均不阻断。跨 WebView 并发、数据库异常恢复等仍待最终综合验收。第三方卡手动改好感度能按楼层存储，后续助手楼层缺相应 stat_data，Panel 显示「无」，重新生成状态栏及要求 AI 修改仍无效。转 F04 分段诊断，尚不能把全部现象归因于事件缺失。

### HD-2B · F04 修复前取证与协议

**起点**　`792411cc986983ae03a731560ceae5b54a8bbfc4` 与 HD-2A.3 仅差 HD-G2 记录。工作树原先干净。Node 89/89、独立 Kotlin 33/33。上游问题沿用 #31，未开 PR。

**可重复负例**　用候选的 `tools/st-runtime/mvu-browser.cjs --before` 对起点资产运行（从候选复制测试脚本到起点检出，工作目录为仓库根）。外部已有的 Playwright 驱动 headless Chromium，路由只读本地资产，模拟 RikkaBridge 的会话、行投影和提交。真实 index.html → runtime.js → blob iframe → bundle，boot_complete.mvuReady=true。第 0 楼 count=0 和 schema，在桥中追加用户、含 JSONPatch delta 的助手消息，等 3.3 秒。实测 `listeners: 3, events: [], first: 0, last: {}`。监听表含宿主日志及 bundle 监听；本次没有触发前序读取、指令解析或 F03 提交。此负例仅重现快照改变而无投递的后果。Android 产出端证据来自下列源码审查，历史人工补发和第三方卡现象分别见第 2 节与 HD-G2。

**版本**　资产 UPSTREAM.json 指向 [ST 1.19.0](https://github.com/SillyTavern/SillyTavern/blob/7e8663cd9c184a550b37238218bdd32c6efc68e9/public/script.js)，与 HD-0 [固定参考](https://github.com/SillyTavern/SillyTavern/blob/82b64a45c34facbc98ff4b9f33c067d3ccab6a17/public/script.js) 逐处比对下列调用。[JSR 事件声明](https://github.com/N0VI028/JS-Slash-Runner/blob/49d19ce4d63118a8dc77de104063bc6ccd83ae05/@types/iframe/event.d.ts#L295-L361) 结合 [消息实现](https://github.com/N0VI028/JS-Slash-Runner/blob/49d19ce4d63118a8dc77de104063bc6ccd83ae05/src/function/chat_message.ts) 核对。下表行号指 public/script.js，楼层为从零开始的 number。资产 vendor/st/eventemitter.js 的 emit 拷贝监听表并逐个 await，捕获单个错误，event-shims 保留返回值并将字符串楼层转整数。

| ST 事件及公开参数 | 产生条件及调用顺序 |
| --- | --- |
| generation_started(type: string, options: object, dryRun: boolean) | 4299 进入 Generate 时 await，可早于内置发送。允许 automatic_trigger 等可选项。与 iframe js_generation_started(id) 分开。 |
| message_sent(index) | 5910/5917 用户插入后 await。slash-commands.js 的 /send 同样发送，/sendas 用 received(index, 'command')。JSR createChatMessages 386/404 对 user 和其他角色均额外传 'extension'。 |
| message_received(index, type: string) | 3799 流式完成、6691–6781 非流式保存分支 await，排除流式双发。type 含 normal/regenerate/swipe/continue 等。3828 流错误也可能非等待发送，排除 swipe、impersonate、continue。不能据此证明持久化成功。 |
| generation_stopped()、generation_ended(length) | 5618 停止、3536 隐藏停止按钮分别发出，不等待；后者用 chat.length，非成功标记。 |
| message_edited(index)、message_updated(index) | 8405/8431 编辑、更新显示依次 await，8337 也可单独 updated。JSR setChatMessages 依 refresh 刷新，不能把变量写回当作新回复。 |
| message_swiped(index)、message_swipe_deleted({messageId, swipeId, newSwipeId}) | 10315 切换分支 await；删除单个分支使用三个数字组成的对象，和整楼删除分开。 |
| message_deleted(length) | 1611/1699/4411/11734 删除或截断后 await，取剩余长度。JSR 声明里的 message_id 参数名不能替代实际取值。 |

**原始来源**　ChatVM → ChatService.sendQueuedMessage:788 先保存后按 answer 补全，语音和普通发送共用。/send、/sendas、/sys 可经 insertMessage，/trigger、重生成、审批恢复、续写回退共用 handleMessageComplete。GenerationLoop:404/462/566/647 分别可输出流、模型步结束、审批等待、工具结果。onCompletion 的 AppEvent 也在异常时通知，saveLatestConversation 捕获保存错误，均不足以确认成功。ConversationSession 先发布内存，ConversationRepository 后插入/更新，F03 脚本补丁由 MessageFlush 异步保存。独立主动消息在 ProactiveMessageTriggerService 比较基线后写库再发布。草稿、quiet、系统旁白及传输层生成不等价于保存助手答复。

起点 ChatService 未向离屏发送成功事件。ChatVM 部分编辑、删除、切换提前发或给旧索引，message-data 本地 updated/swiped，runtime.stopGeneration 与 abort 可能各发 stopped。ChatPage:665–708 由 Job/列表猜测并经 WebChatSurface 单发给整页，甚至将 UUID 当楼层或把取消当 received。F02 __rikkaEmit 初始化期间丢弃楼层事件。不能靠补发旧位置解决。

**真实 bundle**　SHA-256 `14e34d03df13567b8d1f5a4fb80c0ebb6cac5fe2fab057b5164912b598407df3`，标记 42753fd。kt 依 should_enable 门控，Zt 监听 started/sent，Yt 监听 sent，received 经 3000 ms throttle → jo → 随 AI 输出时 Yt。检查名称、助手长度至少 5、更新模式。Ct/At 从当前楼之前逆查所选分支同时含 stat_data 和 schema 的变量并克隆。$t 解析后可改正文追加占位符，updateVariablesWith 写目标楼，再请求 affected 刷新。mag_* 属于 bundle，更新结束本身不足以证明写回。整页和独立 Panel 属不同 JS 环境。

### HD-2B · F04 候选实现与验证

以 `fix/mvu-compat` 的 HD-G2 记录 `792411cc986983ae03a731560ceae5b54a8bbfc4` 为起点。先提交契约 `ce2b5523141b26cda57d45199d697210e9e9fba0`，再提交业务 `ae7305fa1a3b61f3ff96a2e76f6eab2d4dd8b81c`、测试 `dadbba0de422bb31c399aaabfea14438c81689ef` 和本节记录。仅供 `review/hd-2b` 独立人工源码审查。

#### 产生与消费

| 操作 | 宿主行为与有意保留的差异 |
| --- | --- |
| 普通发送、语音、排队 | 每条出队时捕获操作和接收者。会话保存锁内，仓库 insert/update 成功返回后发 sent。answer=false 到此为止。正常生成随后 started(type, {}, false)。宿主先保存用户消息再发起独立生成，因此顺序有别于 ST 单次 Generate 内置发送。没有 dry run、伪造 signal 或等待脚本修改请求。 |
| 流式、非流式、/trigger、重新生成 | 在 GenerationLoop 处理完输出变换、识别完工具（含 DSML）后，仅在无待执行调用、确有本步新增或变化的有效助手内容时标记最终候选。chunk、通知、Job 消失不能提交候选。成功收集并保存后，对照所选 UUID 与正文发 received(index, type)，再发 ended(保存时长度)。重生成沿用 regenerate 和 F03 新分支，同楼产生新回复不额外模拟用户切换。重发用户截断时只在确实缩短且保存成功后发 deleted。 |
| 工具与多步 | 同一循环内的工具结果、重试和中间 chunk 不发 received。等待审批、保护性中断或到步数上限如正常返回并保存，可结束该次调用（ended），无最终候选则无 received。审批恢复为新操作，仅真实最终回复可触发接收。 |
| 取消、Provider/保存失败 | 已启动操作被取消发无参 stopped，替换任务导致的取消也可能走这里。保留原生部分文本处理，不走 ST 流错误的宽松接收分支。异常、拒存、未成功返回均无成功接收或正常结束。取消与提交相撞以先确认的终态为准。已提交的用户 sent 不撤回。 |
| 其他入口 | /send 用 sent，/sendas 用 received(index,'command')。ST slash-commands.js:5717、6020–6063、6144–6149 的 /sys、/sysgen、comment 旁白在保存后也走 sent。/continue 按原节点、分支和原文追加后保存，非助手末楼回退普通生成。主动消息使用独立 updateIfUnchanged 及内存发布，跳过、空回复或基线冲突不接收。内部触发提示、子代理系统记录、草稿、quiet、标题、建议、独立补全 API、群聊及归档保存不虚构普通收发。 |
| 原生编辑、Swipe、删除 | 操作意图在锁内的实际前后快照上比较。编辑 edited → updated；选中变更 swiped → updated。删除分支用 swipe_deleted 的原分支序号及当前楼与选择，选中目标变化另发 swiped。整楼删除、批量删除、截断用一次 deleted(剩余长度)，不把旧索引映射给新消息。 |
| JSR 与脚本 | createChatMessages 按角色发 sent/received 并带 extension。setChatMessages 的内容、选择和显式变量刷新等保存成功后通知，遵守 refresh:none。单纯请求刷新且无写入时保留本地 updated。纯变量 API 不制造新一轮收发。整楼、整页选中分支删除各沿用原有删除范围。移动楼层不伪装为新生成。 |

#### 身份、顺序与保证范围

- 原生操作以 UUID 标识，创建时捕获与会话匹配的离屏和整页接收者。消息携带节点、所选分支 UUID、正文，sent/received 另带变量版本。保存回调在仓库返回后、下一次队列调度前执行。F03 脚本同步发布仍可立即读回，延后的通知只释放本次快照覆盖的保存回执，失败不释放，重试或后来的全量保存只释放一次。每个操作只接受一次终态，同一插入节点去重。
- 每个接收端独立 FIFO，最多 64 项，满时淘汰最早项，超过 90 秒取出时丢弃。脚本待保存回执另限 64 项、90 秒。排队对象没有目标楼层。首次打开可接收本代启动期间的事件，F02 run 在两个会话通知完成后开始取，整页等 setPlugins。原生唤醒只调用 drain，JS 持有本轮令牌并同步取走一项，按顺序等待 emit，重复唤醒不重投。绑定切换、同会话重载、再次 open 和视图销毁使旧令牌和操作捕获失效。A→B→A 不重用旧 A。未建对应 WebView、未绑定、后台失去目标的操作不补投，重新进入只读最新持久化状态。
- 投递前读取 F03 当前快照并核对会话、节点、选中分支、正文和适用版本。整页用可见投影的相对位置，长度扣除隐藏前缀。目标删除、索引复用、改写或切换时丢弃过期消息。事件总线对外只暴露标准参数。带 MVU 的离屏接收者在前次 received 监听完成后至少间隔 3050 ms 再分发下一次 received，覆盖真实 bundle 的 3000 ms 节流。原生生成不等待这段间隔。延迟后重新校验。
- 已启动的第三方 JS 无法强制撤销。沿用 F02 owner、iframe、run、绑定和 WebView 守卫。等待中的监听器再次按同楼读写时，核验原节点、分支、正文与版本，并在 Kotlin 提交处复核 expected。自身已确认的写入才推进该次目标。异步任务若脱离监听器返回的 Promise，或扩展直接操作全局对象，无法普遍跟踪。挂起不返回的监听器会阻塞该接收端，后续队列有界。进程退出、渲染器丢失、过期或消费后失败均不重放；保证范围是有效运行时内同一生成操作至多分发一次，未承诺端到端 exactly-once。

#### 文件与兼容影响

以下 Kotlin 业务路径相对 `app/src/main/java/me/rerere/rikkahub/`，资产路径相对 `app/src/main/assets/`。

| 变更 | 必要性 |
| --- | --- |
| data/ai/GenerationLoop.kt、service/ChatService.kt、data/service/ProactiveMessageTriggerService.kt | 增加默认空的最终回复观察回调。区分真实成功保存、工具暂停、取消和异常，在共同入口及独立主动消息保存点接线。保留仓库和生成算法。 |
| data/st/runtime/TavernEvents.kt、service/ConversationSession.kt | 新增操作、按接收端隔离的有限收件队列和会话内脚本保存回执。只增加内存状态，保持 F03 同步发布、MessageFlush 和 Room 格式。 |
| data/st/runtime/TavernRuntimeManager.kt、st-runtime/runtime.js | 复用 F02 绑定，增加打开与取事件的桥方法、初始化完成唤醒及文档失效。移除两条抢先发 stopped 的路径和 Panel 从变量非空推断 mag_* 的 DOM 通知，保留既有 Panel 重挂。依赖旧非标准通知的脚本需实机检查。 |
| st-runtime/shims/native-events.js、st-runtime/shims/message-data.js、data/st/runtime/TavernMessageData.kt | 新增按稳定目标投递和异步串行处理。F03 添加可选目标及 expected.revision、静默/变量刷新意图，原校验保留。MVU 发布候选 iframe 在一次收发监听内独立保存读标记，避免沿用旧 Swipe 地址。既有独立读写继续使用原有快照防护。 |
| ui/pages/chat/ChatVM.kt、ui/pages/chat/ChatPage.kt | 移除按旧楼层、列表和 Job 推断的事件。原生分支按钮走已有 UUID 定向选择。 |
| ui/pages/chat/WebCardShared.kt、ui/pages/chat/WebChatSurface.kt、webui/app.js | 整页桥使用独立文档令牌、可见快照和同一业务事件。等待页面监听器，保留页面大写入口与渲染别名，停止把 ST 生成事件错误别名成 iframe 的 js_generation_*。 |
| app/src/test/java/me/rerere/rikkahub/data/st/runtime/{TavernEventsTest,TavernBrowserFixture}.kt、tools/st-runtime/{native-events.test.mjs,mvu-browser.cjs} | 独立 JVM、Node 和 Chromium 联合夹具。文档仅 docs/MVU_COMPAT_REPAIR.md。无新增项目依赖，bundle、F01、event-shims、数据库、签名和构建配置不变。 |

#### 实测与复现

- Node 24.22.3，`node --test --test-isolation=none tools/st-runtime/*.test.mjs` **96/96**，既有 89 + 新增 7。独立 Kotlin 2.4.21、JDK 21、JUnit 4.13.2 **47/47**，既有 33 + 新增 14。两组无失败、无跳过。独立编译沿用 HD-2A 范围和隔离方式，加入 TavernEvents、TavernEventsTest、TavernBrowserFixture，使用 serialization 插件与仓库版本的序列化、datetime、coroutines。Context、Uri、Settings 和外围模型使用仓库外夹具。未编译完整 Android 工程。另用 Kotlin PSI 2.2.21 解析 11 个改动的业务 Kotlin 文件，4 个业务 JS 文件语法和 git diff --check 通过。语法检查不验证 Android 类型或链接。
- 外部预装 Playwright 1.62.1 + Chromium 156.0.8078.79。将 `MVU_TEST_CP` 指向含上述 JVM 测试及生产类、Kotlin 标准库和运行依赖的 classpath，根目录执行 `node tools/st-runtime/mvu-browser.cjs`（可用 CHROMIUM 指定浏览器）。测试在模拟同步桥后运行真实 Kotlin ConversationSession、GenerationMessageTargets、TavernOperation、TavernInbox、TavernMessagePort、messageRows、patchMessages。以内存提交代替 Room，以确定性 chunk 和终态回调代替 Provider，Kotlin 发出唤醒才执行 drain，未调用脚本补发收发事件。用同一候选 JVM 夹具对起点资产执行 --before，关闭新桥，复测输出 `listeners=3, events=[], reads=[], rounds=[[[0],[null],[null]]]`。
- 真实 bundle 联合测试初值 0，第 2、4 楼依次为 1、2。重生成第 4 楼用 +5，基于第 3 楼的 1 得到新分支 6，旧分支仍为 2。收到的参数依次为 [2,normal]、[4,normal]、[4,regenerate]。包括两次用户消息在内，真实 mag_command_parsed 和 mag_variable_update_ended 各 5 次。初版探针曾出现已解析但新分支仍空，Yt 的 setChatMessages 被旧地址的 Ambiguous message snapshot 拒绝。隔离本次监听的读标记后通过，未放开版本检查。另一次在真实 mag_before_message_update 异步切回旧分支，预期出现 Stale or invalid message update，结果 [2,6,null]，无误投。

| 场景 | 实际覆盖 |
| --- | --- |
| B01–B05、B09 | JVM 插入、重复回调、流式合并、一次性最终候选、按序出队、重生成 UUID，Node 参数和快照，Chromium 联合读写。未运行实际 Provider、语音或原生发送队列。 |
| B06–B08 | 取消、已记录候选后中断、没有提交确认、重试、工具等待与恢复操作的状态测试。Provider 异常、Room 失败及工具判断位置另用生产源码接线断言检查，未执行完整 ChatService 或真实工具。 |
| B10–B16 | 冷启动、过期、容量、A/B/A、重载销毁、无接收者、重排删除、分支切换、异步读写及两端独立消费。结合既有 F02 生命周期测试、整页实际别名函数和真实 MVU 竞态。未执行 Android 渲染器销毁。 |
| B17–B18 | 上述真实本地 bundle 和生产 F03 JVM 验证，不含 Room 落盘与重启。 |
| B19–B20 | 既有 F01–F03 全部核心回归，普通无变量消息、命令/脚本角色、编辑删除、整页入口和无运行时路径。未验真实模式切换和第三方完整卡。 |

#### HD-G3 建议

1. 独立审查通过后，分别用 COMPAT、整页、NATIVE，检查冷启、普通非 MVU、仅插入、排队、/send、/sendas、/sys、/trigger、主动消息、续写及脚本增删改。记录原生保存结果、接收端代次、事件名、实参和每个消费者次数。
2. 实验卡确认第 0 楼 count=0 与 schema。测试 Provider 分别流式、非流式原样返回 `reply <UpdateVariable><JSONPatch>[{"op":"delta","path":"/count","value":1}]</JSONPatch></UpdateVariable>`。连续两轮，含小于 3 秒间隔。核对监听、前序变量、解析、写回、重启后的 1、2。重生成用 value=5，要求旧 2、新 6。检查 F03 拒绝过期写入及重读恢复。
3. 在流中取消、断网、Provider 抛错、保存拒绝、工具审批暂停/恢复及多步上限处分别检查事件。穿插删除截断、选择其他 Swipe、A→B→A、重载销毁、后台继续生成与双 WebView 竞争。检查长会话刷新成本、队列积压、脚本永久挂起、Room 故障恢复和旧版 Panel 行为。
4. 第三方卡逐段对照原始回复是否包含有效指令、角色和长度门控、前序所选 Swipe 的 stat_data/schema、真实 mag_*、F03 版本及落盘、Panel 最终读取。提示词缺指令、额外模型模式和卡自身渲染仍可独立失败。未补 F05–F10、UI 或性能问题，未构建 APK，未进入 HD-3A。

### HD-2B.1 · 第一次独立审查修订

**复现**　审查起点 `e56abd118f0d34aacd74eed79eca7ef2b4003b86`。先在原资产上运行新增探针。最终可在起点临时检出中仅覆盖本次的 `tools/st-runtime/message-data.test.mjs`，执行 `node --test --test-name-pattern='publisher entry|old event array|pending updater|native receipts' tools/st-runtime/message-data.test.mjs`。原资产 12 项中 11 项失败，只有已捕获旧事件 API 的异步 updater 正确过期。

- P01 使用生产 `__rikkaFrameMessages`、`currentApi()`、JSR shim 与模拟桥。将楼层 0 的数组用 map 拆离来源，外部写入或本地写入确认后把读投影从版本 0 更新为 1、nested.a 从 1 改为 999。原 API 重读后拒绝旧值，进入 publisher 事件重读却放行。替换节点、替换 Swipe 及跨事件改用 -1 也未拒绝。事件目标只能校验当前行，无法证明匿名数组来自该行。
- P02 执行生产 `stSwipeFacade.to`、`stUpdateMessageBlock` 和 `pushChatContent`。桥接受、拒绝、无差异三种情况均立即发事件。旧 updated 还使用了对象参数。ST 1.19.0 script.js:2033 的 updateMessageBlock 本身只刷新 DOM。

**P01**　runtime.js 给同一 iframe 的常驻 API 和事件 API 传入同一份数组保护记录。shims/message-data.js 的可选末参保存每地址的保护规则和最后读取的作用域标识、身份与版本指纹，不共享可写行。跨作用域首次发现身份或版本变化时拒绝无来源完整数组；同快照切换保留已经形成的 F03 限制，包括仅允许保留所有当前字段的扩展。相对寻址继续检查绝对楼层。各事件仍独立持有 seen、来源和有效性检查，旧来源、已捕获旧事件的异步 updater 不能借新事件写入。新读取的带来源数组仍可定向提交，原生 expected 正文和 revision 校验不变。未改 bundle。

**P02**　只删除 runtime.js 两处即时 emit。原链路经 commitMessageRows → ChatService.commitMessageData → TavernReceipts.stage → TavernOperation.changes，完整保存确认后才交付。拒绝或保存未确认时不发成功事件。无差异不生成补丁，仍允许 DOM 刷新。复查 runtime、shims 的同名出口，保留 setChatMessages 无变量和内容差异时的本地 refresh、面板转发和第三方主动发送，不做全局去重。

**回归**　Node 全量 108/108（原 96 加上述 12），独立 Kotlin 47/47。沿用上节命令。扩展 TavernBrowserFixture.kt 和 mvu-browser.cjs，真实 Chromium、MVU、JVM 会话与收件箱联合验证通过。

- P01-D/E 连续 0→1→2，重生成旧 Swipe 2、新 Swipe 6。真实 mag_before_message_update 异步切换后预期拒绝过期写入，选中 0，值为 [2,6,null]。
- P02 在上述流程后启用脚本回执，分别操作 ctx.swipe.to 和 ctx.updateMessageBlock。确认前均无事件，模拟同批保存重复确认，切换依次收到一次 message_swiped(4)、一次 message_updated(4)，编辑仅一次 message_updated(4)。原值重设零回执。eventEmit 和 eventEmitAndWait 主动发送相同 updated 各收到一次。

**边界**　同一 iframe 内跨作用域发现冲突后，合法但无来源的整数组替换也可能被拒绝，应使用新返回的带来源数组。无法判定第三方完全重建的数据最初来自哪个异步任务。联合夹具以手动确认模拟保存完成，未运行 Android WebView、Room 或完整 ChatService。脚本即时返回值和 DOM 不代表持久化成功。HD-G3 应补验真实保存失败、重试、双 WebView 及第三方卡重新生成。

### HD-G3B / HD-2B.2 · G3-P01 事件内正文编辑后的目标校验

**真机与起点**　HD-2B.1 第二轮独立源码审查通过。HD-G3A 从 `3fb7d4870432751854db773c139aecb0413650a0` 构建安装，业务树与 `20fc145f01cdc443e89c3d0a938f2e5114be29bc` 相同。用户在华灯兼容模式、内置 MVU 和 HuaDeng-MVU-Lab 上确认 T01 覆盖升级、T02 新会话初始化通过，T03、T03.1 失败。暂停真机验收，从审查分支原候选修订。

- 用户附件 `tavern-runtime(2).log` L866–874、884 首次收到第 2 楼事件，16 ms 后拒绝。用户消息包含可执行块，三楼层计数为 [0,1,null]。L886–900 换会话后内置 bundle 就绪，初始化成功。
- L918–924 Panel 挂载时助手变量为空，早于 L931–939 的接收事件。12:11:25.214 收到事件，12 ms 后在 commit → finish → updateVariablesWith → owned → Yt 栈上报 Expired event target。L968 自然语言提示下为 [0,0,null]，用户楼层已继承初值。两次事后读取的助手正文均为 135 个字符，首尾各有一个换行，含中文 JSONPatch、空行及状态栏占位符。

**定位与对照**　同一份原候选业务代码，用扩展后的 TavernBrowserFixture.kt 和 mvu-browser.cjs 执行真实 bundle，保留第 0 楼初值，助手变量为空。单文本直接带占位符时通过。改为推理段加正文段、让 MVU 补占位符后，首轮复现 [0,0,null] 和同一错误栈，读回正文逐字符匹配 L884、L968。只加字段诊断时三轮均为 `text(length=134->135)`，节点、分支、revision 均匹配。原英文夹具只有一个文本段，无法触发该差异。日志没有记录编辑前的原始分段，无法仅据此确定真机非文本段类型和占位符来源。

1. __rikkaOpenEvents 在 pullChat(true) 后用 resolveTavernEvent 核验原生事件和选中分支，随后绑定事件目标。mergeFreshRow 会保留部分本地脏字段。此复现不需要本地脏数据。
2. bundle 的 Yt 从 getChatMessages 读取正文，At 取得前序变量，解析 JSONPatch 后重读，等待 mag_before_message_update。占位符缺失时先 setChatMessages 写正文（refresh 为 none），再 updateVariablesWith 写消息变量，最后刷新。此路径经 __rikkaFrameMessages 和 F03 定向桥，未经过 pushChatContent。reflectMessageWrites 会回读原生行，后续 target 也从桥读新行。
3. TavernChatJson.replaceTextParts 保留非文本段并置于新正文后。UIMessage.toText() 按换行连接各段，非文本段贡献空串。原 JS 在成功后只记了提交的 134 字符，原生重读多一个尾部换行。变量提交因此在 JS 端被拒绝，尚未进入原生变量写入。Android ChatVM 读取 session.state，ChatService 在会话锁内校验并同步发布，Room 保存与通知在后。联合夹具也同步发布，未模拟 Android 调度或真实落盘。该失败在没有保存延迟时即可复现。

**修订约束**　TavernChatJson.kt 用相同的正文替换和 toText 路径投影空文本，得到保留分段产生的精确后缀。TavernEvents.kt 在收发事件内部携带 editSuffix，native-events.js 只将其带入目标，公开参数不变。message-data.js 提交该目标的正文编辑时带上后缀预期，TavernMessageData.kt 在原有校验处核对原生投影，防止正文相同但分段投影不同。桥确认成功后只按本次提交文本加已校验后缀推进目标。没有从刷新后的行重新授权，没有 trim 或放宽相等判断。保留 F02 代次、F03 版本和跨事件数组保护。出现异常时报告 node、branch、text 长度与 revision 中的失配项，不记录正文或变量。runtime.js、MVU bundle 未改。

**自动化与复测**

- Node `node --test --test-isolation=none tools/st-runtime/*.test.mjs` 110/110（保留 108）。native-events.test.mjs 追加拒绝后目标不变、连续合法编辑与变量写入、额外换行拒绝、四字段诊断及隐私检查。独立 Kotlin 48/48（保留 47），TavernMessageDataTest.kt 增加可见正文相同、保留分段数不同的拒绝测试，并验证两个非文本段均保留及版本递增。
- 沿用第 5 节 JVM classpath 和 Chromium 环境，分别执行 `node tools/st-runtime/mvu-browser.cjs`、追加 `--lab`、追加 `--lab --reason`。在修订前复现时，仅将本轮 TavernBrowserFixture.kt 和 mvu-browser.cjs 放入起点检出，重新编译夹具及起点 JVM 类，运行第三条。不要使用修订后的 JVM 生产类做负例。
- 三组均保留真实监听器、连续 0→1→2、重新生成旧 2 新 6、异步切换拒绝和 P02 回执断言。中文两组用简化的自然语言提示与三个中文字段，首轮验证 [0,0,1] 和 L968 助手正文完全一致。没有预填助手变量、手工发接收事件或替代 MVU 计算。
- 推理分段组额外在原生接受正文编辑、监听器恢复前插入竞争。外部增加一个换行、同分支变量更新、切换 Swipe、删除当前分支、截断整楼、模拟更换会话与代次均未发起后续旧写入，竞争后的行维持不变。该组预期记录冲突异常。
- 未运行完整 ChatService、Android WebView、Room、实际 Provider 或实验卡完整脚本。联合验证使用内存会话、模拟桥和固定首楼数据，换代由桥返回新身份模拟。待独立审查后另行授权构建，优先重测 T03.1、两轮及重新生成，对照有无推理段和占位符，检查进程重启后的变量。若仍失败，采集新增失配字段与版本、长度。F04 真机验收仍暂停。

### HD-G3C · 整页上下文调查

- 用户确认 HD-G3A.1 覆盖后的 COMPAT 初始化、自动更新、多轮继承、Swipe 及会话隔离、事件与脚本编辑去重、正常保存及删除完整性通过，G3-P01 已通过真机复验。主会话九楼计数 [0,0,1,1,2,2,3,3,4]，第 4 楼两个 Swipe 都为 2。
- [调查报告](HD_G3C_INVESTIGATION.md)记录三版源码行号、浏览器证据、运行方法、分类、可选 HD-2B.3 方案和最小真机步骤。输入栏 /js 在整页模式仍调 Host。上游冷启动空、热切换可读旧会话。F02/F03 后显式拒绝，正式分支与候选相同。独立整页页面和真实 JVM 端口可读写所选分支，正常接收事件，但默认无内置 MVU 自动更新。整页验收与 Host 诊断分开记录。
- Node 110/110，独立 Kotlin 48/48，增加两项后 50/50。三版 Chromium 探针、整页联合夹具及 COMPAT 真实 bundle 中文推理分段对照通过。重叠接收端各收一次，换代不重放。Android 整页、Room、真实模式过渡、同视图导航、后台异步竞争及第三方插件仍待验证。
- G3-P02 取消后未完成正文重启丢失（用户已在 Baseline 复现）、G3-P03 MyGO 继承正常但好感度更新失败（未定因）、PERF-01（Baseline 同样卡顿）、PERF-02（疑似脚本重复加载和 WebView 开销）均未修订。性能留待 HD-P1，未开展 F05–F10 或 HD-3A。

### HD-G3D · F04 正式验收与业务分支收尾

**判定**　按用户提供的 HD-G3 真机结果及 HD-G3C 独立人工审查意见，F04 在 COMPAT 核心功能及已验证的原生事件范围内通过。认可 G3-P04 归类，不实施 HD-2B.3。各项结论限定于下表范围。

| 项目 | 结论与证据边界 |
| --- | --- |
| T01–T05 | 通过或在已测范围内通过。覆盖升级、初始化、首轮自动更新、多轮继承与 Swipe 隔离已验证。主实验会话九楼计数为 [0,0,1,1,2,2,3,3,4]，第 4 楼两个独立 Swipe 均为 2。 |
| T06 | 部分通过。常规连续生成正常。保留此前自动化连续更新和节流验证，真机极短间隔压力未完成。 |
| T07 | 部分通过。取消未造成错误变量更新。停止事件精确次数及真实 Provider 失败路径未完整验收。 |
| T08 | 常规会话隔离通过。 |
| T09 | 已测原生 Swipe、脚本编辑、重复提交及删除事件通过。脚本 Swipe 和单独删除 Swipe 主要依靠自动化覆盖。 |
| T10 | 正常生成的变量及 Swipe 数据重启后持久化通过。取消后的部分正文另见 G3-P02。 |
| T11 | 部分通过。第三方 MyGO 卡初始化、状态栏初始读取、助手楼层变量继承和消息事件正常，好感度未按预期更新。 |
| T12 | 部分通过。已确认恢复 COMPAT 及历史变量完整性。整页诊断异常已归类，普通聊天界面细项和整页完整真机验证未完成。 |

**问题登记**

| 编号 | 处理状态 |
| --- | --- |
| G3-P01 | HD-2B.2 已修复合法正文编辑后的事件目标失效，真机复验通过。 |
| G3-P02 | 取消生成后部分正文重启消失，Baseline 同样复现，另行处理。 |
| G3-P03 | MyGO 好感度自动更新失败，保留至 F05–F10 及 HD-5 集成验收，具体根因未定。 |
| G3-P04 | 非 COMPAT 模式原生 /js 仍指向离屏 Host，与实际运行时不一致。原有架构缺口，保留失效拒绝。 |
| G3-P05 | CONVERSATION 默认未加载完整内置 MVU 更新机制，独立功能缺口。整页可收事件不代表会自动计算，未归为 F04 回归。 |
| PERF-01 | Debug 版严重卡顿，Baseline 亦有表现，成因未定。 |
| PERF-02 | 疑似脚本重复加载及额外 WebView 开销。两项性能问题留给 HD-P1。 |

**保留边界**　[HD-G3C 专项报告](HD_G3C_INVESTIGATION.md)中的旧 getChatJson supplier、runScript 排队后才确定 WebView、同一会话双接收端重叠时各自投递、生成中换代不重放、同页导航仅重置收件箱而消息令牌未必换代，均继续跟踪。跨 WebView 并发、旧页释放前异步任务、后台切换、队列容量和时限、数据库异常恢复仍需综合验证。保留绑定代次、WebView 生命周期、稳定节点和 Swipe UUID、修订版本、过期快照拒绝、跨 API 数组历史、事件目标及正文投影精确校验、提交回执和去重约束。

**正式历史**　从 `792411cc986983ae03a731560ceae5b54a8bbfc4` 快进至 `f0d47268d8ca45b191d0b148798dc71e53486e09`，保留 12 个提交。真机复验候选 `69ed62051018e60bce5a6ee99154d24ff519036a` 后依次为调查测试 367019a27 和报告 f0d47268d。与 HD-G3A.1 测试分支 87cc20f15 的 app/src/main 相同，未纳入构建基础设施。HD-G3D 仅追加本记录。

**收尾回归**　快进后重跑 Node 全量（`node --test --test-isolation=none tools/st-runtime/*.test.mjs`）110/110，无失败或跳过。按 HD-G3C 独立编译方式重跑 Kotlin 的 RuntimeBindingTest、TavernMessageDataTest、TavernEventsTest，JUnit 50/50。沿用此前浏览器联合测试及用户真机结果，本轮未重跑 Chromium 或 Android 集成。

### HD-P1C · 2026-12-18 性能专项正式验收

**判定**　接受 HD-P1A 构建验证及 HD-P1B 在已测范围内的核心真机复验，结束本次性能专项。构建细节见 [HD_P1.md（固定构建提交）](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/7e493c62cd76483f212c98c23e6e48f1cf7456f0/docs/HD_P1.md)。正式业务父提交为 `243d5c708ec894932943b8d8c82ad94c25d46560`。

| 组 | 业务基线 | 构建提交 | Actions |
| --- | --- | --- | --- |
| MVU Release | 243d5c708ec894932943b8d8c82ad94c25d46560 | 7e493c62cd76483f212c98c23e6e48f1cf7456f0 | [50220831702](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50220831702) |
| Baseline Release | dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158 | 4d24f2cf2d4ba4287324e51946174ed0255faa6f | [50220838451](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50220838451) |

- 独立审查通过 GitHub 核对上述两组 Job 154887697503 / 154887742897 的实际步骤和日志：R8、ART Profile 编译、签名、原 Debug 身份认证、Room v34 标识、APK 验证及上传成功。两组分别较各自业务基线新增三个提交、七个构建/验证/文档文件，无 app/src/main 业务差异。MVU APK 118780805 字节，SHA-256 为 `ddfcbf398ae6c15d67e2d26368735e32e2c84412c8a8dad5d1125f80174d8bf9`。本次未重新下载 APK 独立检验二进制，也未重跑自动化、Chromium 或 Android 测试。
- 用户真机报告（HD-P1B）：MVU Release 覆盖安装保留历史会话和变量；COMPAT /js 正常读取；原生 message_received 正常投递；MVU 自动更新；强制结束进程再启动后持久化正常。实验卡主会话 f0e32abb-3883-45bf-b1c8-ca53fc962b29 的计数器序列为 [0,0,1,1,2,2,3,3,4,4,5]，此前第 4 楼的两个 Swipe 均为 2（沿用 HD-G3 证据，不宣称本轮再次测过 Swipe）。设备和 WebView 具体版本未补录。沿用既有 Node 110/110、独立 Kotlin 50/50 及相关联合夹具证据。
- PERF-01：两组 Debug 曾卡顿；用户报告 Release 性能显著改善。没有完成完整四组定量对照，未确定唯一根因、实际 ART 安装后编译程度或全部性能问题是否消失。暂不继续性能重构。
- PERF-02：保留观察；重复脚本加载、辅助 WebView 开销尚未定因，没有证据证明监听器重复注册或内存泄漏。G3-P02 至 P05 及此前生命周期风险继续保留，不因本次构建验收而关闭。
- 后续默认在独立测试分支构建优化 Release（debuggable=false），沿用个人包名 `me.rerere.rikkahub.huadeng.debug`、固定签名 Secret 名 `MVU_DEBUG_KEYSTORE_BASE64`、证书 SHA-256 `6247e10e1094084090c4b7f8cd5285cfc3815d602cae9b18266fc6543d113774`。默认同 Android 用户正常覆盖更新，保留 API 设置、角色卡、世界书、历史及变量；若要求卸载或清数据则停止。Baseline 使用 `me.rerere.rikkahub.huadeng.baseline`，仅专项对照使用。保留原 Debug 和 Release 分支；不将构建专用改动合入正式业务分支，不改变官方构建安全检查、插件解密算法或签名机制。后续构建继续校验来源、证书、版本代码、DEX、资源及升级兼容条件；独立签名不保证官方加密插件兼容。
- 上游观察：2026-12-18 核对 huadeng HEAD `f21971d54c7ecdc100e05f8b823d46f1be01118d`，较固定基线新增 12 提交，含 NovelAI、自定义思考标签、构建校验和主动消息缓存修复；原生 GenerationLoop 仍未接入 F05。按用户授权保持固定基线，不合并上游；HD-3 完成后评估同步必要性，HD-6 前核查届时上游。未执行合并试验。

### HD-3A · 2026-12-18 F05 候选

- 从 `6697d9d41170969ee858492ea4856b7b2e00f128` 建立 [review/hd-3a](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/review/hd-3a)。旧版探针 `950ea346605ecd64bfd4889ec11e5d3381f954a1`，业务 `7e6dccdee8a889c5e72a1bc8500bf3fbec405068`，测试及验证 HEAD `fdae29f92eff0d50b15c9cc061c11f3eb09e8a26`。交付 HEAD 仅再追加本次文档，见 `git log -1 --format=%H -- docs/HD_3A.md`。
- Node 116/116、独立 Kotlin 60/60、Chromium 真实 MVU 及本地 HTTP 请求捕获通过。生产生成循环验证改写、重试、工具和取消。桥接替身及外围隔离范围详见[HD-3A 专项记录](HD_3A.md)。Gradle 在签名因子检查失败，完整应用、WebView 和真机未验收。

### HD-G4C · 2026-12-19 F05 正式验收

HD-3A.1 已通过两轮独立代码审查，HD-G4A 已通过独立产物审查。根据用户提供的 HD-G4B 真机结果及收尾授权，在以下范围正式接受 F05，HD-G4 结束。`fix/mvu-compat` 从 `6697d9d41170969ee858492ea4856b7b2e00f128` 快进至 `review/hd-3a` 的 `9310d86d8882564f7f1a7219f7fe62b421dd5793`，再单独登记验收。构建提交不进入正式分支，保留候选、构建和对照分支。固定上游仍为 `dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158`。

- [HD-G4A Release](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/06c62a9e32b82ef63871d205edaaf9abb81a44c1/docs/HD_G4A.md) · [Run 50316680186 / Job 155208481324](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50316680186/job/155208481324) · APK SHA-256 `9fad1b66fbeb35a10087cb7400b84d638d42bfc1d290ac9d57fc1b4548bd24d7`。
- 2026-12-19 覆盖安装成功，关于页标识正确，原有数据及变量保留。实验会话 `f0e32abb-3883-45bf-b1c8-ca53fc962b29`。用户真机日志摘录如下。

```text
00:19:08.081 js_result counts=[0,0,1,1,2,2,3,3,4,4,5]
00:21:51.905 js_result installed=true
00:22:22.154 [G4] SYNC beforePlaceholders=5
00:22:22.459 [G4] ASYNC afterPlaceholders=0
00:22:23.183 [event] message_received id=12
00:23:09.755 js_result counts=[0,0,1,1,2,2,3,3,4,4,5,5,6]
00:23:23.152 [G4] ABORT
00:23:57.581 [G4] CANCEL_WAIT_START
00:24:01.083 [G4] CANCEL_WAIT_END
00:24:16.251 js_result cleaned=true counts=[0,0,1,1,2,2,3,3,4,4,5,5,6,6,6]
00:24:47.081 js_result counts=[0,0,1,1,2,2,3,3,4,4,5,5,6,6,6]
```

| 验收项 | 证据与边界 |
| --- | --- |
| 同步及异步 Hook、请求改写、真实 MVU 历史占位符清理、历史保护 | 占位符 5 → 0，用户确认提示词查看器出现 `G4_ASYNC_731`，原始聊天保留 `G4_INPUT_731`。真机未抓 HTTP，流式及非流式请求改写由 [HD-3A 本地 HTTP 夹具](HD_3A.md) 验证。 |
| 变量更新与重启持久化、扩展主动中止、用户手动取消 | 用户确认通过。计数 5 → 6，清理后及重启复查末值保持 6。真机未直接计数 Provider 调用，中止零调用依据此前自动化验证。 |
| G4-T02 | 普通角色卡生成通过。复杂开场白、状态栏等内嵌面板显示异常，全屏可见，退出仍异常。其余未见明显新增性能问题。渲染及性能回归仅部分通过，另行调查，HD-P1 是否已有同症未知。 |

仅接受已验证的生命周期和并发场景。保留 HD-3A.1 P02 限制，任意 Transformer 保留原来源却将变形插件内容传播到另一已有 UUID 时，现有保护无法可靠识别。普通会话两条 `message_received id=1` 相隔约 3 秒，缺完整事件身份与操作对应关系，仅记观察项，不能据此判为 F04 去重回归。PERF-02 仍开放。

### HD-P2B · 内嵌视口专项

[调查](HD_P2A_INVESTIGATION.md)确认三版共有的单位问题。[修订和复跑](HD_P2B.md)经生产 Kotlin 取值与挂载状态机连接 Chromium，DPR 3、逻辑高 800 的居中位置从 1200 回到 400。未断定为 F05 回归。G4-T02 仍为部分通过，PERF-02、缓存所有者和事件转发另案。

## 6. 技术决策记录

「用户已明确」表示项目任务中明确授权的约束。「待确认」为尚未选定的设计提议。各阶段的人工批准及证据边界见第 5、7 节。

| 议题 | 状态与选择 | 理由及替代方案 |
| --- | --- | --- |
| 兼容边界 | 用户已明确，优先在宿主适配，保留 bundle | 修改 bundle 或常态化补发事件会增加上游审查和卡片兼容成本。保留在历史诊断中。 |
| 事件来源与载荷 | HD-1B 已按要求保留本地对象事件并使用标准字符串 ID。HD-2B 的保存和生成边界见第 5 节 | 仅观察 UI 重组或流式文本无法可靠表达并发、取消、终态与跨会话身份。 |
| Swipe 写回 | HD-G2 核心验收通过，原生分支对象为权威，按会话、节点和分支 UUID 定向提交，版本冲突拒绝 | 全量替换易覆盖其他分支。消息与独立会话变量保留现有作用域。 |
| 同作用域变量 | 用户明确 chat/global 共用现有权威存储，HD-4A.2 待复审 | 每会话隔离，global 共享。按键校验冲突，旧 Settings 仅供迁移和备份兼容 |
| 生成 Hook 与注入 | [HD-3A](HD_3A.md) 在输入转换后、XML 转义前处理 F05，[F06](HD_3B_5.md) 已分开处理扫描和插入 | 只在发送前插入无法影响世界书扫描。用扁平文本替换整份请求可能丢失附件和工具数据。 |
| 个人验收构建 | HD-P1C 已确认，默认独立优化 Release、同包同证覆盖安装 | 保留正式业务分支及官方安全机制，Debug/Baseline 用于专项诊断。 |
| PR 与内部文档 | 用户已明确，阶段变更保持便于审查，由人工决定文档是否进入上游 PR | 避免在业务修复 PR 默认带入内部交接记录。 |

## 7. 开发日志

日志按日期追加。每阶段记录实际修改、文件、提交 SHA、测试、遗留问题与下一步。阶段发现新证据时同步更新问题条目，并在日志保留旧结论及更改依据。

| 日期与阶段 | 实际工作与涉及文件 | 提交及验证 | 遗留与下一步 |
| --- | --- | --- | --- |
| 2026-12-13 · HD-0 | 审查固定基线、历史差异与 F01–F10 调用链，生成独立工作区的 `HD-0-源码审查报告.md` | 无项目提交。执行 Node 语法检查与有限探针，探测 Java/Gradle/SDK。JVM、APK、Android 回归未执行。 | 等待人工核阅，建议建立开发记录后优先 F01。 |
| 2026-12-13 · HD-0.1 | 根据原始 HD-0 报告创建 `docs/MVU_COMPAT_REPAIR.md`。原报告保留在工作区。 | 文档工作树新增，未提交。核对 10 项条目、源码锚点及单文件差异。未执行修复测试。 | 等待人工审查文档与范围，开发尚未启动。 |
| 2026-12-13 · HD-0.1 最终检查 | 核对 Fork 根目录、remote、分支、完整 HEAD 和原报告，按人工指定顺序更新阶段与续接说明。仅更新本文件。 | 未提交。基线、工作树和文档已核验。本次未执行业务测试。 | HD-1A 技术条件具备，等待人工确认。 |
| 2026-12-13 · HD-0.1 Git 交接 | 人工验收通过。从 Fork 的 `huadeng` 创建 `fix/mvu-compat`，更新并独立提交本文件。 | 提交 SHA 以分支上的文档提交为准。本轮只核验文档与 Git 状态。 | 从开发分支续接 HD-1A。 |
| 2026-12-13 · HD-1A | 从干净的 `fix/mvu-compat` 检出 `8831368bef2669757f9980f9a37542eeb9b95482` 续接，Fork 与上游 `huadeng` 均对应 HD-0 基线。在 `lorebook-shims.js` 恢复旧读接口的 `comment`，新增 `tools/st-runtime/lorebook-shims.test.mjs`。 | 修复与回归提交 `1836f7c474467b196a8e182e8aeac46dd4250c42`。旧缺陷已复现，修复后 5 项 Node 回归及 4 个文件的语法检查通过。开发记录单独提交。 | APK、仪器和真机测试未执行，F02、F03 及后续阶段仍待处理。本轮停在 HD-1A，等待人工审查。 |
| 2026-12-13 · HD-1A 人工审查 | 人工代码审查通过，授权将 `1836f7c`、`f0ddd57` 和本次文档补记推送到 Fork 的 `fix/mvu-compat`。 | 本次仅补记审查结论和 `HD_GUARD_EXPECTED_FACTOR` 构建限制。 | Android 编译、仪器测试和真机验收未执行。交接点停在 HD-1A。 |
| 2026-12-13 · HD-1B | 基线 `71b266d06b5a7e2632a32f71116c023af1d9050b`，工作树干净，Fork 和上游 huadeng 仍为 HD-0 基线。修改 runtime.js、event-shims.js、ChatPage.kt、ChatVM.kt、TavernRuntimeManager.kt，新增 RuntimeBinding.kt、RuntimeBindingTest.kt 和 chat-lifecycle.test.mjs。 | 业务及回归 `7ec48a3603d55a200cfbd04b0b250194ac95d597`，开发记录单独提交。Node 15 项、独立 JVM 2 项通过，详见第 5 节。 | 待人工代码审查。Android 编译、仪器及真机验收未完成。未推送、未提 PR，未进入 HD-2A。 |
| 2026-12-13 · HD-1B.1 | 按独立审查 R01–R07 修订 F02，保留 HD-1B 历史。修改 runtime.js、event-shims.js、RuntimeBinding.kt、TavernRuntimeManager.kt 及两套回归测试。 | 业务及测试 `e21df4b7faa46f9230a4cd2db7a44e9900ed51e7`，开发记录独立提交。Node 31 项和独立 Kotlin 3 项通过。 | 待第二次独立审查。Android 相关验证未执行，未推送、未创建 PR，未进入 HD-2A。 |
| 2026-12-13 · HD-1B.2 | 仅修订 P01、P02，涉及 runtime.js、chat-lifecycle.test.mjs 及本记录。 | 业务及测试 `e061b6bb02daaa16659b1f1b395a768c885c4a41`。Node 37 项及独立 Kotlin 3 项通过。 | 等待人工审查，Android 验收待执行。未推送，未进入 HD-2A。 |
| 2026-12-13 · HD-1B.2 独立人工代码审查 | F02 代码审查通过，获准结束源码开发并将当前开发分支推送至 Fork。保留 F03、F04 的待解决事项。 | 本次仅更新开发记录并单独提交，沿用 HD-1B.2 的回归结果。 | 待 Android 联合验收，HD-2A 尚未开始。 |
| 2026-12-14 · HD-G1A/B 人工验收补录 | 人工使用测试分支 3.3.2，构建与范围详见第 5 节。 | T01—T12 在实测范围内通过，F01/F02 有效，F03 仍可复现。 | 保留 PERF-01、PERF-02（暂定）、普通卡开场白与极端生命周期待验项。 |
| 2026-12-14 · HD-2A | 从 4e40fcc6b 仅修复 F03。跨模块文件、读写契约和恢复策略详见第 2 节。 | 业务与回归 `9c08b26dfd718739064312c2697ddcc7bced6913`，本记录单独提交。Node 54、独立 Kotlin 16 通过。Gradle 配置失败，详见第 5 节。 | 待独立人工代码审查，未推送、未提 PR、未进入 HD-2B、未启动 APK。 |
| 2026-12-14 · HD-2A.1 | 第一轮独立审查暂未通过。从审查分支 d33b28ffa 修订 P01—P07，逐项证据见第 5 节。 | 业务 9f212fd89、测试 1da50e38c、开发记录独立提交。Node 67、独立 Kotlin 27 通过。 | 仅授权快进审查分支。等待二审，Android 工程和真机验收待完成。 |
| 2026-12-14 · HD-2A.2 | 从 478554510 修订二审 R01—R03，复现、恢复条件和验证边界见第 5 节。 | 业务 79d24b77f、测试 2dfaa5dd4、开发记录独立提交。Node 83、独立 Kotlin 33 通过。 | 仅快进 review/hd-2a，待三审，Android 编译与真机仍待验。 |
| 2026-12-14 · R02.1 | 三审后仅修订匿名数组版本保护。 | 业务 249e9bc97、回归 36b73b4ff，Node 89 项通过。 | 仅快进审查分支，待独立复核。 |
| HD-G2 | HD-2A.3 人工审查及核心真机验收收尾 | F03 在已测范围通过，T11 部分通过 | 正式分支快进，下一阶段仅 F04 |
| HD-2B | F04 原生提交事件、真实 MVU、两端失效与分支保护 | 契约 ce2b55231、业务 ae7305fa1、测试 dadbba0de，联合夹具结果见第 5 节 | 仅推送 review/hd-2b，待独立审查 |
| HD-2B.1 | 第一次独立审查未通过，聚焦修订 P01、P02 | 业务 edbfba8d1、测试 2fb8a404c，复现及结果见第 5 节 | 仅追加至 review/hd-2b，待第二次独立审查 |
| HD-G3B / HD-2B.2 | T01、T02 通过，T03、T03.1 失败。修订事件内正文编辑凭据 | 业务 dc6ae1e1d、测试 d4bbf8a3c。Node 110、独立 Kotlin 48、三组联合测试通过 | 仅追加审查分支，真机验收暂停 |
| HD-G3C | G3-P04 整页脚本上下文调查 | 从 69ed62051 建立 review/hd-g3c，测试 367019a27，详见专项调查 | 仅推送调查分支，等待独立审查 |
| HD-G3D | HD-G3C 人工审查通过，F04 在限定范围内正式验收 | 正式分支快进至 f0d47268d，验收记录单独提交 | 保留部分通过项与遗留问题，等待人工审查 |
| 2026-12-18 · HD-P1C | 用户授权纯文档收尾；独立核查两组 Release 构建日志、分支差异并登记用户真机结果 | 本次提交仅修改 docs/MVU_COMPAT_REPAIR.md，沿用既有回归；未重新构建或执行测试 | HD-P1 结束，PERF-02 保留观察；下一阶段 HD-3A/F05，保持固定上游基线 |
| 2026-12-18 · HD-3A | F05 生成前 Hook 候选 | 旧探针 950ea3466、业务 7e6dccdee、测试 fdae29f92，见第 5 节 | 仅 review/hd-3a，等待独立审查 |
| HD-3A.1 | P01 并发 once、P02 插件遮蔽 | 探针 c428b72a2，业务 e36987c71。Node 118/118、独立 Kotlin 60/60、F05 Chromium + HTTP 和三组 MVU 回归通过 | 仅 review/hd-3a，待第二轮审查 |
| 2026-12-19 · HD-G4C | F05 两轮审查、独立产物审查及核心真机验收通过 | 正式快进至 9310d86d8 后仅补验收文档，沿用既有自动化和 Release，不重建 | HD-G4 结束，G4-T02 部分通过，详见第 5 节 |
| 2026-12-19 · HD-P2B | 业务及探针 4c77aac19，保留调查 | Node 118/118、独立 Kotlin 60/60、P2A、视口专项、MVU 与 F05 HTTP 通过 | 仅候选，独立 HD-P2C 构建，待审查和真机验收 |
| 2026-12-22 · HD-4A | T06 用户补证、F07 同源存储、迁移、同步与专项 | a24281a、4756e0f、9dbedaf，见 [HD-4A](HD_4A.md) | 待独立审查与联合 Android 验收 |
| HD-4A.1 | F07 独立审查 P01–P03 修订，R01 恢复边界 | f8bf7e8 → 5929345，[复测记录](HD_4A.md) | 等待独立复审和联合 Android 验收 |
| HD-4A.2 | P04 外部赋值、P05 旧 frame | 7cb25ef → d6d35a2，[测试与限制](HD_4A.md) | 待独立复审及同版本 cross |
| HD-4B | F07 阶段审查通过，F09 门控、语法、请求回归 | ee52b5b → f837246 → 7e20f67，[证据](HD_4B.md) | F09 阶段性独立审查通过，完整 cross 已补验，登记 F09-R02，联合验收未进行 |
| HD-4C | F09 阶段审查、F07 cross 补验、F08 三阶段正则 | 697f854 → 5ea1d00 → d04fa90，[证据](HD_4C.md) | 候选待独立审查，F09-R02 留联合验收前专项 |

## 8. 维护与续接

- 后续每次开发、代码审查、编译、自动化测试或真机验收后，更新对应 F 编号、验证记录和开发日志。原实验与新测试记录分别注明版本。
- 结论变化时保留理由、源码位置、提交 SHA 或实测记录。源链接指向具体提交，沿用原编号。
- 新任务先读本文件、对应源码与仓库指南。若基线已变，核对上游是否已修及受影响范围，再继续获得授权的阶段。
- 开发仓库为 `Kikuu2333/rikkahub-sillytavern-android`，分支为 `fix/mvu-compat`，从 Fork 的 `huadeng` 基线 `dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158` 创建。续接时读取本文件，核对 `git status --short --branch` 和 `git rev-parse HEAD`，再按任务授权继续。 [开发分支][devBranch]
- HD-1B 本地检出位于 `/workspace/rikkahub-sillytavern-android`。HD-0 的原始报告及官方审查副本位于此前的工作区。
- 后续任务记录工作分支、已验证的提交 SHA 和当前状态。全新检出可取得已推送的提交。未提交改动需另行交接，或保留在同一工作区继续使用。
- 上游 PR 前由人工决定本记录的处理方式。HD-G3、HD-P1、HD-G4 已收尾。保留审查及构建分支。HD-P2、HD-U、HD-3A 与 HD-3B 已结案。阶段性独立审查通过，待联合验收，正式分支未快进。

[branch]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/tree/huadeng
[devBranch]: https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/fix/mvu-compat
[fork]: https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/huadeng
[issue]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/issues/31
[labReport]: https://github.com/user-attachments/files/36180054/writing-block.md
[head]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/commit/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158
[buildVersion]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/build.gradle.kts#L190-L203
[compare]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/compare/v3.3.1-huadeng...dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158
[complete]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L1642-L1748
[modes]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/model/Assistant.kt#L24-L43
[webEvents]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/ui/pages/chat/WebChatSurface.kt#L553-L576
[loreKotlin]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernScripts.kt#L1011-L1032
[loreShim]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/shims/lorebook-shims.js#L75-L153
[jsrLore]: https://github.com/N0VI028/JS-Slash-Runner/blob/49d19ce4d63118a8dc77de104063bc6ccd83ae05/@types/function/lorebook_entry.d.ts#L1-L47
[bundle]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/mvu/bundle.js#L2
[pageBind]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatPage.kt#L481-L576
[runtimeActive]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernRuntimeManager.kt#L2305-L2319
[runtimeRestart]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernRuntimeManager.kt#L1553-L1607
[jsEmit]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/runtime.js#L2962-L3030
[chatReady]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/runtime.js#L4107-L4117
[stChat]: https://github.com/SillyTavern/SillyTavern/blob/82b64a45c34facbc98ff4b9f33c067d3ccab6a17/public/script.js#L1707-L1724
[scriptTeardown]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/runtime.js#L3470-L3509
[chatJson]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernChatJson.kt#L78-L128
[chatShimRead]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/shims/chat-shims.js#L76-L120
[chatShimWrite]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/shims/chat-shims.js#L231-L275
[chatPatch]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernChatJson.kt#L194-L318
[varShim]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/shims/variable-shims.js#L75-L209
[bridgeVars]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernRuntimeManager.kt#L3134-L3168
[diskVars]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernVariableStore.kt#L333-L375
[panelMvu]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatVM.kt#L289-L305
[send]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L687-L787
[loopOutput]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/GenerationLoop.kt#L383-L464
[pageEvents]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatPage.kt#L665-L706
[vmEvents]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatVM.kt#L578-L593
[promptWorld]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PromptInjectionTransformer.kt#L151-L161
[hookKotlin]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernRuntimeManager.kt#L2243-L2295
[hookJS]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/runtime.js#L2766-L2958
[loopInput]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/GenerationLoop.kt#L988-L1028
[jsOpenAI]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/st-compat/openai.js#L257-L283
[injectJS]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/shims/inject-shims.js#L44-L154
[injectBridge]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernRuntimeManager.kt#L3297-L3365
[injectHost]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatSlashHost.kt#L588-L645
[injectStore]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/runtime/InjectedPromptStore.kt#L41-L95
[promptCollect]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PromptInjectionTransformer.kt#L547-L623
[jsrInject]: https://github.com/N0VI028/JS-Slash-Runner/blob/49d19ce4d63118a8dc77de104063bc6ccd83ae05/src/function/inject.ts#L13-L50
[slashHostVars]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatSlashHost.kt#L127-L151
[pageVar]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatPage.kt#L956-L969
[promptVars]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PlaceholderTransformer.kt#L583-L685
[varMigration]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/RikkaHubApp.kt#L202-L214
[regexCommit]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/commit/9ca20af048da12f9ce095babafa989ffc81e08b7
[importRegex]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/export/ExportSerializer.kt#L491-L550
[regexSources]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/regex/RegexScriptSources.kt#L16-L205
[preprocess]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L1087-L1119
[regexOutput]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/transformers/RegexOutputTransformer.kt#L17-L86
[regexRender]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/ui/components/richtext/StRegexedText.kt#L554-L641
[stRegex]: https://github.com/SillyTavern/SillyTavern/blob/82b64a45c34facbc98ff4b9f33c067d3ccab6a17/public/scripts/extensions/regex/engine.js#L334-L378
[macroFreeze]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PlaceholderTransformer.kt#L427-L461
[macroGate]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PlaceholderTransformer.kt#L545-L568
[macroNamed]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/transformers/MacroEngine.kt#L790-L825
[macroShorthand]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/transformers/MacroEngine.kt#L404-L500
[slashParse]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/st/script/StSlashExecutor.kt#L419-L453
[transformers]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L239-L259
[injectPosition]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PromptInjectionTransformer.kt#L1202-L1247
[macroRender]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PlaceholderTransformer.kt#L463-L512
[agents]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/AGENTS.md
[contrib]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/CONTRIBUTING.md
[wrapper]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/gradle/wrapper/gradle-wrapper.properties
[versions]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/gradle/libs.versions.toml#L1-L10
[ci]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/.github/workflows/build.yml
[runtimePackage]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/app/src/main/assets/st-runtime/package.json
[tracePackage]: https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/blob/dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158/tools/trace/package.json
[labCard]: https://github.com/user-attachments/files/36180063/HuaDeng-MVU-Lab.json
