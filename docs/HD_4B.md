# HD-4B · F09 请求宏变量与副作用

**F09 阶段性独立审查通过。** review/hd-4b 的 `697f8544e39935e624ee5d3f4213675460549c22` 已完成 F07 完整 cross 补验。F07、F09 等待联合 Android 正式验收。

**F09-R02** 变量持久化与进程内宏执行记录寿命不一致，重启后历史宏可能重新执行。留联合验收前专项处理，本次仅登记风险。

**HD-4B 候选完成，等待独立审查。** F07 单项开发已通过阶段性独立审查，F07、F09 的联合 Android 正式验收未进行。正式分支未快进。

| 位置 | 提交 |
| --- | --- |
| fix/mvu-compat 固定基线 | `1b214b1e2c05ecb26d0f7808e1125d62dc495af2` |
| review/hd-4a，HD-4B 起点 | `ee52b5b21066449371e66dcea097fcb9a5a418b6` |
| [F07 结论补录](HD_4A.md) | `f83724664db53168c5ba93c36dbf3c5b25ad0c4b` |
| review/hd-4b | [候选差异](https://github.com/Kikuu2333/rikkahub-sillytavern-android/compare/ee52b5b21066449371e66dcea097fcb9a5a418b6...review/hd-4b) |

## 契约与取证

只读核查 SillyTavern release **1.20.1**，提交 [591f1ebe607ef8939317be695b4c6235b98ae4fc](https://github.com/SillyTavern/SillyTavern/tree/591f1ebe607ef8939317be695b4c6235b98ae4fc)。没有更新项目上游。依据 Macro 2.0 源码，未运行官方前端。

- [命名宏](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/macros/definitions/variable-macros.js)和[注册校验](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/macros/engine/MacroRegistry.js)规定 setvar、addvar 各取键和值，返回空串。getvar、incvar、decvar、hasvar、deletevar（别名 flushvar）各取一个键，依次返回值、加一后值、减一后值、true/false、空串。global 对应形式为 setglobalvar、addglobalvar、getglobalvar、incglobalvar、decglobalvar、hasglobalvar、deleteglobalvar / flushglobalvar。保留既有 varexists / globalvarexists。
- 宏名不分大小写，[变量键](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/variables.js)保留大小写。顶层 `::` 分参，嵌套内部的分隔符不计，引号按字面保留。显式空值算一个参数，缺键读取为空，has 可区分二者。参数数量不对时本实现保留原宏，不执行其写入。未实现完整类型验证或所有异常输入的容错。
- [Lexer](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/macros/engine/MacroLexer.js) 与 [Walker](https://github.com/SillyTavern/SillyTavern/blob/591f1ebe607ef8939317be695b4c6235b98ae4fc/public/scripts/macros/engine/MacroCstWalker.js) 区分 `.` 本地和 `$` 全局。官方简写标识符以 ASCII 字母开头，可含数字、下划线及内部连字符。保留本项目中文键兼容，不全面收紧语法。右侧为单个延迟表达式。`=`、`+=`、数值 `-=` 输出空，`++`、`--` 返回新值。`||` 按假值、`??` 按缺键选回退，带等号时仅在选中回退时赋值，返回所选值。块内容作为末参数只算一次。
- 本轮只修改 [请求及开场白引擎](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/MacroEngine.kt)。已有 [ST 引擎](../app/src/main/java/me/rerere/rikkahub/data/st/macro/MacroEngine.kt) 的 evalVariableExpr 已独立处理延迟取值。JS evaluateMacrosFromJs、显示 buildMacroSubstitutor、输入框及 STscript 都不经过请求门控。StRegexedText 在调用 ST 引擎前已替换 getvar，PromptInjectionTransformer 在普通请求宏前准备动态扫描。不能从请求内的先写后读推导跨层当轮可见性。F08、F10 保留待查。

下表为合成输入。旧报告只保留了部分定义无效、`{{.A=1}}` 可用，无法还原历史失败语法与全部入口。修复前在 F07 业务源码运行开场白 substituteGreetingMacros，使用真实 TavernVariableStore。末行在本轮修正作用域求值前另行复现。

| 输入 | 修复前 | 修复后 |
| --- | --- | --- |
| `{{.A=1}}{{getvar::A}}/{{getvar::a}}` | `/1` | `1/` |
| `{{.n=5}}{{.n-=2}}{{.n}}` | 5 | 3 |
| 接上，依次执行 `{{.n??={{incvar::unused}}}}/{{getvar::unused}}` 和换成 `||=` 的版本 | `5/1`、`5/2` | 均为 `3/`，unused 缺键 |
| `{{setvar::q::a::b}}{{getvar::q}}` | a | 原样保留 `{{setvar::q::a::b}}`，q 缺键 |
| `{{.v=a::b}}{{.v}}` | a | a::b |
| 接上，`{{.n -= 0.5}}{{.n}}` | 5 | 2.5 |
| `{{reverse}}{{incvar::rev}}{{/reverse}}/{{.rev}}` | 1/2 | 1/1 |

## 执行单位

[ChatService](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt) → [GenerationLoop](../app/src/main/java/me/rerere/rikkahub/data/ai/GenerationLoop.kt) → [TransformerContext](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/Transformer.kt) → [PlaceholderTransformer](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PlaceholderTransformer.kt)。以下是宿主去重策略，SillyTavern 的单次宏语义没有规定 Android 工具循环如何去重。

1. 生成开始取裁剪前最后真实用户 UUID，缺失时用末消息或本次生成 UUID。时间、位置与末助手快照按助手、会话及此锚点冻结。不会因为工具步或注入 USER 重建而改变写权限。
2. 对话正文按助手、会话、原消息 UUID、Text 序号及当前文本 SHA-256 判定。首见可写，未改历史命中渲染缓存直接沿用旧输出。相同用户输入换 UUID、编辑文本或追加新 Text 可执行，非文本工具结果不会触发旧部件。新组装的系统、作者注或注入行按本轮锚点、角色、文本摘要及同内容出现序号区分，重建 UUID 不重复计数。
3. 时间快照和渲染缓存仍分别有 64、128 的清理阈值。变量执行记录独立于两者。首次访问变量宏时原子登记，同一 substitute 中包括嵌套参数共用决定。重复展开走 DynamicReads，inc/dec 只回读。渲染被淘汰后读到的是当前值，无法保证旧输出逐字不变。F06 scan-only 和 send 额外直接使用只读后端，插入后不再进入请求宏。开场白直接求值后存入正文，每次显式调用独立执行。
4. 重生成按 ChatService 现有范围截断，保留的原文不重写。续写以新 UUID 组装历史和助手预填。仅向宏传原 ID 和 toText 投影边界，不改变 Hook、F06 的请求 UUID 或持久消息。只传原 ID 时，工具部件留下的换行曾使 `T1` 重放成 `T2\n`。现在按原部件展开并保留换行，追加的 extraPrompt 独立处理。未处理 Q02 预填重复。

## 请求证据与回归

[业务与测试 7e20f671ca493160455f761b2ff2ffb4c14fa4d6](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/7e20f671ca493160455f761b2ff2ffb4c14fa4d6)。[M01–M08 夹具](../tools/st-runtime/f09/requests.kt.in) 用生产 PlaceholderTransformer、TavernVariableStore 和 ChatCompletionsAPI。HTTP/1.1 回环服务解析收到的 /chat/completions 请求。下表为 messages 的 content，版本号来自同一 JVM 的 mutationVersion，含之前的语法检查。工具步骤、重生成的保留范围、续写的重建消息和身份参数由夹具提供。没有运行 Android ChatService 或自动工具调度。

- SYSTEM 每次新建 UUID，文本为 `S{{incvar::sys}}/{{.short++}}`。USER 为 `U{{setvar::Name::ok}}{{getvar::Name}}/{{incvar::count}}/{{.count++}}`。
- 修复前首步收到 `S/1`、`U//1`，sys 缺键、count=1。第二次加助手文本收到 `S1/2`、`U//1`、`T1`，第三次只发系统和原用户收到 `S2/3`、`U//1`。历史缓存掩盖了用户门控，重建系统行暴露了两路累加。旧版第二步只模拟新增助手文本，候选再加实际 Tool 部件。

| 候选请求 | 按序收到的内容 | count / sys / 版本 |
| --- | --- | --- |
| 首步 | S1/1 · Uok/1/2 | 2 / 1 / 32 |
| 工具及完全重复一次 | S1/1 · Uok/1/2 · T1（tool_calls 中 call、calc、{}）· tool 42（tool_call_id=call） | 两次均 2 / 1 / 33 |
| REGENERATE | S1/1 · Uok/1/2 | 2 / 1 / 33 |
| CONTINUE，原工具行投影 | S1/1 · Uok/1/2 · `T1\n` | 2 / 1 / 33 |
| CONTINUE 加 extraPrompt | Uok/1/2 · `T1\n\nX1` | 2 / 1 / 34 |
| 新用户 | S2/2 · Uok/1/2 · N3/3 | 3 / 2 / 37 |
| 同 UUID 编辑 | S2/2 · Uok/1/2 · E2/1 | 1 / 2 / 39 |

- M01–M04 通过。首步权威 Name=ok，工具新文本 new=1，追加 extra=1。编辑后再追加部件仅加 4，count=5。混合命名和简写赋值、加减、条件赋值结果 `4/3/4/first/first/5`，m=5。
- M05–M06 通过。相同助手、消息 UUID、不同会话分别读 2/2 和 1/1，A、a、全局 A 分离。无会话本地宏未改变版本或全局值，显式全局仍走全局域。检查两域增减、删除、has、嵌套键和值、缺键、空串、字面引号、分隔、未选中 if 与回退分支。另有 [JVM 单测](../app/src/test/java/me/rerere/rikkahub/MacroEngineTest.kt) 覆盖无时间快照的拒写和嵌套执行次数。
- M07 通过。仅扫描 `none-2/false`，发送 `chat-2/false`，命名与简写相互嵌套且含全局写入。展开、插入后 mutationVersion 不变。F06 既有扫描、发送和三步复用断言保留。
- M08 通过。时间、随机、范围和历史渲染在缓存命中时稳定。另建 130 个会话触发两种缓存清理，重读 `Uok/5/5`、`5/5/5/first/first/5`，版本不变。

## 同版本补验

仓库根目录，Java 21、Node，使用项目固定 Kotlin 2.4.21 等依赖。工作区起初无上轮 jar，下载后复用依赖。一次中间探针和 f05.jar 写入重叠报 DataFormatException，未采信该次。最终依次执行以下命令，通过。

```bash
export F05_LIB=/workspace/lib F05_OUT=/workspace/f05.jar
bash tools/st-runtime/f05/fetch.sh
bash tools/st-runtime/f05/compile.sh
export MVU_TEST_CP="$F05_OUT:$F05_LIB/*"
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{RuntimeBinding,TavernMessageData,TavernEvents,GenerationHooks,DynamicPrompts}Test \
  me.rerere.rikkahub.data.sync.PendingRestoreTest
python3 tools/st-runtime/f06/macros.py --f07 --f09
git diff --check
```

运行时与 PendingRestore 77/77，宏与作者注 59/59（原 57 加 2），变量与脚本 25/25，F06 late 6/6，M01–M08 通过。编译包含 GenerationLoop 与 TransformerContext，宏探针重新编译生产解析器、StSlashExecutor、存储与宏，Android、Compose、Koin、设置等依赖使用独立 JVM 替身。

F07 业务源码修改前和本候选都通过[原版 cross](../tools/st-runtime/f07/cross.mjs)及[回环](../tools/st-runtime/f07/cross.kt.in)，无跳过。第 81 行缺键返回“（未设置）”，第 203–205 行超限管道拒绝且 overflow 未写入。V01/V04、P02、V03/V05 全部完成。V02 请求收到 SYSTEM HIT07、USER REQUEST-wireA-wireG、USER SEND-wireA/wireA/wireA/wireG，SCAN 只命中扫描，版本不变。两项旧失败均随同版本重编消失，支持 HD-4A.2 的缓存不匹配判断。旧 jar 不在本工作区，无法逐个替换旧类证明唯一原因。

## 限制与联合验收交接

- 执行记录在进程内保留，独立于渲染缓存，随见过的变量来源增加，没有写入 F07 存储。首次遇到的历史仍按首次展开处理，不保证杀进程后去重。记录按展开认领，发送失败不回滚。并发不同修订、极长历史内存成本、剪裁后跨进程审批恢复留待验证。
- 文本身份取宏阶段看到的内容。若上游模板、正则或拼接改变文本，按新文本处理。续写只在原投影完整匹配时复用部件边界。未处理跨层时序、显示预替换、正则范围或其他 JS 外部别名边界。
- 未运行 Android 模块编译、仪器、大型 CI、APK、真机、完整浏览器及迁移矩阵。原 Node 全组 130/131 的基线说明和断言不变。未改上游、签名、安全机制、工作流、权威存储、迁移、持久化或 JS 镜像。
- 联合验收应核查真实 ChatService 普通发送、工具循环、编辑、重生成、续写含多部件及额外提示的 UUID 对应关系，对照 Provider、变量版本、Room 历史及 F06 注入。连同 F07 核验 JS / 原生命令双向读写、切换会话、重启与迁移。F09 未正式接受，未启动 F08、F10。
