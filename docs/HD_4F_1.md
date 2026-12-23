# HD-4F.1 · MVU 初始化与脚本生命周期

候选分支 [review/hd-4f-1](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/review/hd-4f-1)。仅涉及 F12、F13。没有构建 APK、修改发布配置、合并或推送正式分支。

## 版本与审查顺序

启动时工作区没有已有检出。新克隆的业务分支干净，远端三个 SHA 完全匹配。正式分支是业务基线的祖先。业务与测试构建分支的共同祖先为 `bd84052fd9996b09cd9476eafadc4ceab56fd453`，业务侧多一份 HD-4E.1 交接文档。

| 引用 | SHA |
|---|---|
| fix/mvu-compat | `1b214b1e2c05ecb26d0f7808e1125d62dc495af2` |
| review/hd-4e-1，创建分支的起点 | `2a2c9324324a930dd2ed750335e55761f2677e4a` |
| test/hd-4e-1-release，仅核对 | `c3bc79bc089f021e2269acea3500827f85f189a3` |
| F12 身份、认领、世界书与初始化 | `0daacda2dbf36a76c743d937a173dbdeed156357` |
| F13 合并、释放与日志 | `a7dcde07e1a9ad29dc91f08e9bf38785c35f2528` |
| F12 固定 beta 与已提交数据回退测试 | `910dcdb3a6a99acb4f3a6880fc5229646a7d5f2b` |
| F12 最后一个 jQuery ready 消费者 | `638563a3afc4736c8ba3eebb7e9a395c8c11a515` |
| 最终代码与测试，含静态依赖装载 | `3a5601dfe564ab3c43922ab96e085f05c534beea` |

最后一笔仅添加本记录。文档提交本身的 SHA 见交付报告，亦可用 `git log -1 --format=%H -- docs/HD_4F_1.md` 核对。

## 复现、依据和改动

- 基线用相同的仓库 MVU 走卡载入口。模块执行、发出 unique 事件后，在子文档中查询到的脚本列表为 `[]`，随后内置接管。内置初始化还出现过先 commit 再注册 Schema，两个 Swipe 都留下字符串。最后一个消费者通过 jQuery ready 注册时，单等 iframe load 也复现了这个问题。
- [JS-Slash-Runner 49d19ce](https://github.com/N0VI028/JS-Slash-Runner/tree/49d19ce4d63118a8dc77de104063bc6ccd83ae05/src) 的 `panel/script/iframe.ts` 先装载第三方库、parent_jquery、predefine，再运行模块。脚本使用父窗口 jQuery，predefine 在 pagehide 清事件。宿主仍使用每帧独立监听表和同一事件总线，保留 stop、解绑和快照失效检查。消息 HTML 面板未改用父窗口 jQuery。
- `panel/Script.vue` 依次显示全局、角色、预设，`ScriptItem.vue` 输出 data-script-id。另一路 `store/iframe_runtimes/script.ts` 汇集全局、预设、角色后按 ID 排运行时。MVU 取的是前者的 DOM 顺序。上游没有给畸形重复 ID 定义统一胜者。宿主继续按原合并和 F11 的最后一条启用记录选取，在分离候选前处理，记录前后来源。三来源同 ID 曾产生三个 iframe，修订后只有一个。同名不同 ID 保留。无 ID 或与内置保留 ID 冲突时分配来源、序号组成的临时 ID，不承诺跨重排稳定。禁用文件夹仅在运行时展开阶段过滤。
- [MagVarUpdate 008f155](https://github.com/MagicalAstrogy/MagVarUpdate/tree/008f155167284a2201dd68c700199eef195845cb) 的实际实现位于 `util/script.ts`。共享 Set 中仍在首个 helper 清单的最后一个 ID 优先。`src/store.ts` 由此设置 should_enable。`src/function/global/index.ts` 通过 lodash 直接向 parent 发布，再发 global_Mvu_initialized。脚本启动前建立清单，兼容多个容器及重建，只移除宿主创建的节点。回退时才添加内置身份。销毁清理注册、按钮及监听器。实测同步 pagehide 重入 remove 曾触发 NotFoundError，现先失效，再通过微任务移除。
- 宿主按 MVU 对象的原型链识别创建它的 iframe realm，直接发布与受管发布都要通过当前代次、候选、连接和已失效对象检查。后位候选仍在加载时，前位已注册实例可暂存发布请求。按实际 DOM 和注册集合决定，输家退出后再开放消息投递。对没有 unique 注册的旧受管脚本延续首次认领规则。未伪造初始化事件。已有外部宿主对象仍按 HD-4E.1 处理，识别原型来源不构成同源脚本防恶意篡改的安全边界。
- `src/function/initvar/{index,variable_init}.ts` 读取全局、主书及附加书，不把 chat 书加入该列表。禁用的 [initvar] 也可被主动读取。上游先写 initialized_lorebooks 再读，空书也会记账，读取或解析抛错可能被吞。宿主区分有效空 entries 和缺失或无效数据，对观测到的读取失败拒绝该轮不完整的消息写回。未修改框架算法。脚本内部自行吞掉的 YAML 解析错误仍可能留下标记。
- JSR 的 `function/lorebook.ts` 按 avatar 去扩展名关联 charLore。宿主保留桥原有 selected 汇总，新增分域投影。ChatVM 的当前助手已有会话视角，另从 Settings 按 ID 读存储的助手。启用且实际绑定的外置书与角色绑定相交时算附加，只有当前会话绑定的单本书投影给 chat，未绑定的启用普通全局书进入 globalSelect。主书按 extensions.world，缺省时回退有名内嵌书。显式 chatMetadata.world_info 优先。多本会话独有书没有单值对应，不猜选。会话快照与后来编辑的助手可能有差异，这个映射需要独立审查。未改提示词扫描或启用位。将相关读 API 纳入扩展加载后宿主重绑，并对发布帧绑定宿主读取函数。
- [registerMvuSchema 源码](https://github.com/StageDog/tavern_resource/blob/6ff2180f52dbfce804b683df9fce40a51adfbc73/util/mvu_zod.ts) 的初始化监听按 mag_variable_initialized 接收数据和 Swipe 序号，解析后合并。中性夹具使用真实 Zod、异步 safeParseAsync 和真实 MVU 事件，额外验证等待异步处理。未复刻完整命令校验器。
- 单次 console 调用同时走两个转发通道，基线三次调用收到六条。修订后优先直接投递，访问失败才用 postMessage。未按文本去重。挂载和卸载日志记录 ID、来源、代次和原因。没有证据支持所有脚本普遍执行两次，也未复现或推断特定真实角色卡的最终变量与状态栏表现。

## 等待、取消和状态

1. `scripts_loaded` 仍表示宿主发起挂载，iframe load 与模块执行另行观测。认领后即唤醒 `waitGlobalInitialized('Mvu')`，保留 `mvu_ready` 的发布语义。
2. 卡载发布探测保持 2500 ms。实测延迟静态依赖 2700 ms 时，旧实现约在 2502 ms 拆帧。仅已完成 predefine、文档仍处于 interactive、尚未进入模块且装载未完成时沿用既有 30 s 装载上限。装载成功后给一次 2500 ms 发布机会，合计至多约 32.5 s。已执行未发布仍按原期限回退。内置发布上限 30 s，既有失效恢复仍至多一次，延后 4 s。
3. 所有者枚举后第一次初始化读书，等待普通模块装载并排到 jQuery ready 队列末尾，最多 2500 ms。超时警告后继续，避免等待消费者自身依赖的初始化。可能错过更迟的异步订阅。此处不阻塞实例发布。
4. 观察到初始读取后，消息投递前等待对应写回至多 5 s，区分 `mvu_init start/committed/read_failed/rejected/timeout`。超时开放会话并记录风险，不宣称初始化成功。没有可读书或已初始化时不强求新的写回。提交指桥接受，未证实设备持久化。切换、重载通过 run 的 AbortController 取消，失效写入继续由帧和 F07 身份、版本检查拦截。未改生成前 300 ms 等待。

## 文件清单

- `app/src/main/assets/st-runtime/runtime.js` 处理脚本环境、身份、认领、初始化等待、日志和释放。
- `app/src/main/assets/st-runtime/shims/lorebook-shims.js` 处理分域查询与失败语义。
- `app/src/main/assets/st-runtime/shims/button-shims.js` 按 ID 释放按钮。
- `app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernScripts.kt` 生成脚本来源、运行时启用清单和世界书投影。
- `tools/st-runtime/hd4f1/browser.cjs` 使用 Chromium、真实 runtime 和 MVU、记录式桥。桥验证 chat、token、node、选中项、Swipe ID 及 revision，记录在内存中。
- `tools/st-runtime/hd4f1/bridge.py`、`tools/st-runtime/hd4f1/BridgeProbe.kt.in` 使用独立 JVM 编译完整 TavernScripts、TavernCard、TavernScriptCompat、TavernScriptStore 及相关模型，以精简 Assistant、Settings 提供输入。
- `docs/HD_4F_1.md` 为本记录。未改 MVU、JSR、消息数据写入算法、数据库、包名、签名、依赖及工作流。

## 专项矩阵

离线 14 个浏览器测试全过。默认卡载和内置均使用仓库内真实 bundle，分别从不同入口执行。另以固定 beta 运行 5 个浏览器测试。表中结果仅指列明的实验条件，尚未进行 Android 正式验收。

| 编号 | 结果 | 证据及边界 |
|---|---|---|
| R01 | 通过 | 卡载可见原清单顺序，普通脚本 ready 正常，插入第二个首位容器后身份恢复。2700 ms 静态依赖也能按 script 认领 |
| R02 | 限定通过 | 双候选中后位延迟 300 ms 注册，保留后位、一个提交。高负载的时限风险见下 |
| R03 | 通过 | 实际 lodash 父窗口发布，实例原型来自获选窗口 |
| R04 | 通过 | 模块执行但未发布，内置接管。已写回的 7、8 和版本不被覆盖 |
| R05 | 通过 | 旧闭包持有 parent 引用，回退后再次直接赋值无效 |
| R06 | 通过 | 移除直接发布者后实例和 ready 撤销，已有 Node 另测 error、pagehide、恢复 |
| R07 | 通过 | 切到新代次后，旧 realm 发布和旧函数写入均被挡住 |
| R08 | 通过 | JVM 输出 disable=true 与原 comment，JS 主动读取 enabled=false，真实初始化消费数据。未对真机请求抓包 |
| R09 | 限定通过 | JVM 与 JS 分别核对 global、primary、extra、chat，禁用书与其他角色书隔离。真实多本聊天绑定缺少无歧义单值映射 |
| R10 | 通过 | 空 entries 返回空数组，缺失拒绝。全局与附加可读而主书失败时无部分楼层提交 |
| R11 | 通过 | 真实 MVU 等待异步 Schema，字符串转数值，写入 Swipe 序号。覆盖最后一个 ready 回调 |
| R12 | 桥级通过 | 单批消息 0，分支 a、b 分别携带版本 0、4，回读两个独立结果。Room 重启未验证 |
| R13 | 通过 | 处理过程中 b 的 revision 变为 5，整批拒绝。正常组一次提交，F07 原检查保留 |
| R14 | 桥级通过 | 触发 generation_started 后读选中楼层 7，真实 parseMessage 处理 JSONPatch，replaceMvuData 写成 8。未连接真实模型 |
| R15 | 桥级通过 | 显式重载后数值 7、8 和版本 1、6 保留，再切内置不增加版本。真实杀进程重开待验 |
| R16 | 通过 | 中性计数脚本创建、顶层执行、监听注册、按钮注册均为 1 |
| R17 | 通过 | 单条 console、合成错误、predefine-ok、module-start 均一次，移除直接通道后 fallback 一次 |
| R18 | 通过 | 同文连续调用两次保留两条 |
| R19 | 通过 | 三次同代次通知及刷新后，创建和注册数不变 |
| R20 | 通过 | 显式重载后累计两次创建、两次执行、两次注册、一次卸载，原因 reload |
| R21 | 通过 | 禁用并切换后第二次卸载，原因 switch，旧按钮、身份、回调及变量写入无效 |
| R22 | 通过 | JVM 验证三源、禁用文件夹和 F11，浏览器验证三条同 ID 仅一次创建、两条来源诊断、不同 ID 同名保留 |
| R23 | 通过 | 独立 HD-4E Counter 走 JVM 按钮命令，0 → 1，重载后增量 1，旧命令拒绝 |

### 固定版本补验

- 参考提交 `008f155167284a2201dd68c700199eef195845cb` 为构建提交，父提交 `82ec094c04bc7a050d9aacddda23ec162ef6de79`。前者的 artifact/bundle.js 自报 82ec094，后者树中已有的产物仍报 cdf8630。内置产物自报 42753fd。源码对比 `42753fd5e1035971c6c31b230962f85b1d292f36`，unique 实现相同，global、initvar、main、store 有差异，且外部 pi-ai 依赖版本不同。构建标记一致无法证明与当时设备 CDN 响应逐字节相同。
- 初版补验在并发编译时出现双 beta 回退。另一次离线 R01 也曾得到 bundle。用慢静态依赖夹具确定复现提前拆帧后单独修订。最终固定版 R01、R02/R03、R06/R07、卡载 R11–R15 和慢静态依赖 5/5。没有证据证明两次高负载现象均只有这一原因，特别是模块已经执行后再动态 import 的场景仍受原时限约束。
- 可选 `MVU_BETA_DIR` 根目录放上述构建提交的 `artifact/bundle.js`，文件名为 `bundle.js`，测试校验 SHA-256。其 `npm/` 子树按原 URL 路径放本地缺少的 `@earendil-works/pi-ai@1.3.0` 主模块及 providers 和 `typebox@1.3.27` 主模块、compile、value 的 +esm。其余请求复用仓库 vendor。本次在临时目录准备依赖，未提交第三方产物，测试期间拦截所有网络请求。

## 回归与复跑

沿用 [HD-4D 的独立测试环境](HD_4D.md) 和 [HD-4E.1](HD_4E_1.md)。Node 24、Playwright、系统 Chromium、F05 临时 JVM 类路径。F10 首轮缺少 TypeScript，在仓库外按 HD-4D 固定版本补齐四个包，使用上述固定 JSR 源码。下列命令独立执行。

```sh
node --test tools/st-runtime/hd4f1/browser.cjs
MVU_BETA_DIR=/path/to/local-assets node --test --test-name-pattern 'R01|card=true|R02|R06' tools/st-runtime/hd4f1/browser.cjs
python3 tools/st-runtime/hd4f1/bridge.py
node --test tools/st-runtime/{chat-lifecycle,generation-hooks,message-data,lorebook-shims}.test.mjs
node --test tools/st-runtime/*.test.mjs tools/st-runtime/f06/*.test.mjs
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore me.rerere.rikkahub.data.st.runtime.{RuntimeBinding,TavernMessageData,TavernEvents,GenerationHooks,DynamicPrompts}Test
python3 tools/st-runtime/f06/macros.py --f07 --f09
python3 tools/st-runtime/f06/macros.py --f08
python3 tools/st-runtime/f06/macros.py --f08 --f10 --floors
node tools/st-runtime/mvu-browser.cjs --buttons
node tools/st-runtime/mvu-browser.cjs --f07
node tools/st-runtime/mvu-browser.cjs --f07-panel
```

| 回归 | 结果 |
|---|---|
| Node 定向四组 | 113/113，零跳过 |
| Node 顶层和 F06 全组 | 基线和候选均 134/135。唯一失败为 native-events.test.mjs 第 108 行 B06/B07/B08/B16 静态检查，仍匹配不带 expectedStamp 的 updateConversation(toSave)。未改断言 |
| JVM 运行时五组 | 69/69。独立桥探针 R08–R10、R22 另行通过 |
| F06、F07、F09 | late 6/6，JUnit 59/59 和 25/25，扫描与生成隔离、跨进程桥与 HTTP、M01–M08 通过 |
| F08 | JVM 27/27，持久化、展示与请求、Chromium HTML 片段重载通过 |
| F10、F11 | 楼层草稿、回环、恢复、F11 作用域探针、HD-4E 替换通过。F10 完整命令失败，见下。没有重新编译 Compose 查看器 |
| Chromium + JVM | mvu-browser.cjs 默认流程、--f05、--f07、--f07-panel、--buttons 均退出 0，包括过期写拒绝。面板为模拟注册 |
| 变更检查 | git diff --check 通过，未删旧测试 |

F10 的候选运行在独立 JVM save 阶段失败。生成的 F08.kt 第 387 行对应 `tools/st-runtime/f10/lifecycle.kt.in` 第 137 行。收集 AAA 中间帧时已读到 4，断言期望 1，最终帧 N2N3N4 为 4。另从原始基线归档提取相同代码，用同一 F05 类路径执行 `--f08 --f10` 对照，save 也失败，但 AAA 为 1，失败发生在第 396 行，对应取消后的 EXP 应为 0。两者都涉及流式时序，失败点不同，不能推断为同一根因。该 JVM 流程未走本次 WebView 初始化，仍需独立排查。后续 restart、interrupt、recover 未执行，未记为通过。

## 审查和真机验证

- 在同一 Android WebView 版本记录冷启动、热启动及网络慢加载，分别用本地脚本、仅内置、双候选和合法持有的两张报告卡验证。记录实际构建标记、脚本 ID、代次、卸载原因、mvu_ready 来源、初始化读写结果与提交次数。不要收集卡正文、密钥、会话原文。
- 新建会话保留多个开场白，预先记下预期值、数据类型和分支。用只读查看器逐 Swipe 核对，验证禁用条目未参与普通上下文，再检查首轮请求和一次真实回复更新。切换过程中做一次并发编辑，检查错误版本拒绝。重载、A → B → A、杀进程再开后核对持久化、单次更新和按钮计数。面板应在本地文档渲染，仍需真机核对状态栏。
- 重点复核真实扩展覆盖顺序及多个 helper、缓存和动态 import、迟到的异步 Schema、已有错误初始化标记、更新失败后的人工重载。对主动构造父 realm 对象、替换不可配置属性或绕开宿主 API 的第三方代码没有普遍归属保证。不同设备和 CDN 时序可能造成回退，单看 toast、字段存在或 mvu_ready 无法验收。
- HD-4F.2 仍负责复杂开场白、原生输入框和 Compose 崩溃。HD-4F.3 仍负责正则作用域与脚本管理，可复用本次来源和 ID 诊断。没有提前修改这些业务路径。

**HD-4F.1 候选完成，等待独立审查。**
