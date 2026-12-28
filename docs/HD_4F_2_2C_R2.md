# HD-4F.2.2C-R2 · 当前 Swipe 首次继承持久化

## 变更目的与基线

[审查分支 review/hd-4f-2-2c-r2](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/review/hd-4f-2-2c-r2) 从 [R1 fcde91452a27494a23a4481099b66b91909b7638](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/fcde91452a27494a23a4481099b66b91909b7638) 派生。开发前 git ls-remote 与本地 R1 HEAD 一致，工作区干净，远端没有 R2，C 是 R1 的祖先。正式分支 fix/mvu-compat 为 1b214b1e2c05ecb26d0f7808e1125d62dc495af2，B-R2 为 a02b7384834a34431d5bd11bd03a064a906149da，C 为 b08f915173779bc2159509bd876c197d8ac3f589。

R1 的 app/src/main/assets/st-runtime/prompt-ejs.js:3–14 只在本次 QuickJS 的 floors 中复制。比如新楼初次得到 10，下一轮历史变为 20 时，真实新楼仍然没有变量对象，临时环境会再选一次。R2 复用消息分支的完整变量对象与版本，使首次继承成为该分支的持久状态。没有修改 JS、输出转义、扩展所有权、默认开关、变量存储格式、数据库、UI 或 MVU。

[指定上游 49bc7ed 的 variables.ts](https://github.com/zonde306/ST-Prompt-Template/blob/49bc7edb87fa41f2283d5eec31c91a73ce9338dd/src/function/variables.ts#L798) 中 precacheVariables:36、clonePreviousMessage:798、ensureVariable:820 附近与 [handler.ts 的 handleMessageCreated:863](https://github.com/zonde306/ST-Prompt-Template/blob/49bc7edb87fa41f2283d5eec31c91a73ce9338dd/src/modules/handler.ts#L863) 共同实现初始化。华灯仅在真实宿主渲染时按需提交。UIMessage.mvuData 为 null 才是未初始化，空对象和非空对象都已有权威状态。旧消息缺失 mvuRevision 时默认为 0，这个值只参与并发比较。

## 调用链与文件清单

以下文件相对 app/src/main/java/me/rerere/rikkahub，R 表示 data/st/runtime。行号按本次业务提交。

1. service/ChatService.kt:1348–1355、1687–1696、3090–3100 在两处 DynamicPrompts.start 传入原始消息范围和绑定会话的回调。正常发送先保存用户消息（809–820 行）再取当前输入末层。重新生成取实际输入范围的末层，替换指定回复时截到该回复之前（1149–1172、1672–1678 行）。continue 和 swipe 沿用 R1 的倒数第二层。无可选层时不写。现有 messageRange 均从 0 开始。审批恢复沿用原操作。
2. R/DynamicPrompts.kt:74–102 将回调交给启用的宿主渲染器。R/PromptEjs.kt:17–39、63–119 记录目标身份。仅在宿主选中的模板首次进入 evaluate 时请求保存。扫描、capture、纯预览、无模板、关闭开关、第三方持有处理权均不会调用。渲染输入用最终保存的目标数据替换原目标槽位，其他楼层仍是原冻结输入。重试和重复构造沿用原结果缓存。
3. R/TavernMessageData.kt:130–197、270 中 EjsSnapshot 在 commitMessageData 的会话锁内取最新状态。按索引、节点 UUID、选中 Swipe 索引和消息 UUID 精确匹配，校验会话 ID、原会话实例、历史归属、可信状态、恢复代次、协程和 GenerationPermit。只有捕获和提交时均为 null 且修订号一致才写。已被其他操作初始化的对象直接采用，哪怕修订号未变。仍为 null 但版本冲突时直接报错，不盲重试。
4. 在锁内按倒序只看各历史节点的选中分支，跳过缺失、损坏和非对象 JSON。第一个有效对象即使为空也停止搜索。没有则写入空对象。通过解析后完整序列化复制嵌套值，仅替换目标分支。和现有 patchMessages 共用 withMessageVariables，每次实际初始化只增加一次修订。发布使用 MessageChange，content=false、notify=false，不模拟用户编辑。
5. 既有 ChatService.commitMessageData:3103–3170 调用 ConversationSession.publishMessageChange:97–108 更新会话和变量保护索引，交给 MessageFlush。常规变量写在 saveMutex 下走 ConversationRepository.saveBranchData:382–418，保留原有历史证明、事务和分支校验。合并内容更新或新会话沿用原保存路径。ConversationSession.kt:528–536 仍保留已发布的变量及版本。
6. R/MessageFlush.kt:12–27、46–75 记录正在写入的节点，并在成功或终止时通知等待方。只有目标既不在待写集合也不在写入中才能继续。保存期间再次更新同节点会等到下一批也完成。等待时不持有会话锁，返回后在锁内再次核对身份、可信状态、待写状态与最终数据。新增写入抢先或无法确认时停止生成。等待上限为 10 秒，超时不会撤销已受理的写入，也不会把旧值交给模型。

测试相对 tools/st-runtime。f08/fixtures.py 抽取生产 ejsResolver 与 commitMessageData。f20/snapshot.kt.in 使用真实 ConversationSession、MessageFlush、encodeBranches、JsonInstant，使用内存中的序列化消息行替代 Room，并提供暂停写入与存储冲突控制。f20/requests.kt.in 通过原 GenerationLoop、QuickJS 和本地 OpenAI 兼容端点验证输出。hd4f2/service.kt.in 同步 F10 独立夹具的回调签名，若未开启 EJS 却调用则报错。

## 专项测试与对照

R1 负对照直接加载 fcde91452 中的 JS 和内置依赖。两个独立输入均省略当前层 vars，仅替换历史 score，依次返回 10、20。该对照只证明临时 JS 的行为。R2 正向测试从生产 ConversationSession 实例读数据，并用服务器解析的 JSON 断言最终消息。输入只使用中性合成数据。

| 编号 | 测试与观测 |
| --- | --- |
| T01 | 首次从最近有效的选中层继承 score=10 与完整嵌套数组，中间 null 和无效 JSON 被跳过。原消息 UUID、其他层均未变 |
| T02 | 会话当前消息 mvuData 与来源完整对象相同，revision 从 0 到 1，序列化行读取后消息相等 |
| T03 | 上一有效层改为 20，连续两次 regenerate 仍发送 10，当前层仍只写过一次。另测同一轮 Recording Provider 共尝试三次，每次收到 10，只执行一次模板和一次写入 |
| T04 | 显式空对象且版本为 0 不继承，零写入。历史最近的空对象也会截断对更早层的查找 |
| T05 | 现有非空对象保留 7，零写入 |
| T06 | 前层都无变量时保存空对象，null 且版本为 8 的目标更新到 9 |
| T07 | 当前层两独立分支按 continue、swipe、continue 依次得到 10、99、10，各只初始化一次，预填层保持 null |
| T08 | 两个协程持有同一 null 快照，在首次写入挂起时启动第二次初始化，两者均等待。最终值相同，目标只写一次，版本为 1 |
| T09 | 先到的 55 和同版本空对象均胜出。仍为 null 的版本冲突、节点替换、消息替换、选择变化及会话失效拒绝写入。注入 StaleHistory 后会话失去可信状态，请求数为 0。首次保存时并发发布 77，等第二批保存后才发送 77。保存期间切换 Swipe 时，只有原分支写入，生成中止，Provider 调用为 0 |
| T10 | 缺 mvuRevision 的旧记录经真实消息序列化恢复默认 0，空和非空快照均得到保留 |
| T11 | 只登记来源、dry-run、普通内容、关闭选项及第三方接管均不产生初始化写入 |
| T12 | 生产分支序列化往返，再通过 exportConversationToStJsonl 与 importConversationFromStJsonl 恢复两个 Swipe 及选中索引，继续生成仍读 10，零新增写入 |

## 验证结果

以各组的独立计数记录，重叠用例不累加。无统一计数的脚本按命令退出结果记录。

| 检查 | 通过数 / 总数 | 失败及说明 |
| --- | --- | --- |
| F20 生成链路 | C01–C09 9/9，R1 3/3，R2 12/12 | 0。R1 覆盖扩展处理权与失效、删除与分支隔离、两种原样输出及标准 EJS 对照 |
| ST Runtime Node 含 draft | 170/171 | 1。与 R1 同一静态断言，包含 F14.3、F19、R03 的回归通过 |
| 运行时和会话 JUnit | 88/88 | 0 |
| OpenAI ChatCompletions 六类 JUnit | 25/25 | 0 |
| Android Debug 类独立 JUnit | 58/58 | 0。ChatService 和 Conversation 的 Checkpoint、Messages、RegenerateVersion、ToolCalls、UpsertMessage、Fork、Config、ModelSnapshot |
| F06 positive | 1/1 | 0。输出 15 条通过记录 |
| F07、F09 | 1/1 | 0。含只读扫描、世界书、宏、作用域、冻结与工具步骤，late 6/6，JUnit 59/59 和 25/25 |
| F08 | 1/1 | 0。16 个正则组合、Chromium 渲染、JUnit 27/27 |
| F10 与楼层 | 1/1 | 0。含 V06、V07、D01–D10 重启恢复 |
| B-R2 persistence | 51/51 | 0 |
| B、B-R1 slash | 1/1 | 0。42、78 个场景及 JS 回执检查 |
| messages | 1/1 | 0。含 R20、M02–M10、V04、P02 |
| Chromium hd4f1 | 32/32 | 0。串行运行，含 R02-03b |
| Chromium F19 和 MVU | 2/2 条命令 | 0。覆盖 F14.3、失效文档与 B15 过期写入拒绝、P02 回执 |

最终 F20 命令在本地 OpenAI 兼容端点捕获 40 份 JSON（流式 1、非流式 39），其中 R2 新增 16 份。T11 关闭开关、有效扩展声明接管并原样返回的两条负对照按设计保留模板文本，宿主不写入。R1 另测真实替换与接管失效，失效后未发出原始模板。重试、拒绝发送等场景另用 Recording Provider 计数。两类结果分开统计。真实 GenerationLoop、QuickJS JNI 与 ChatCompletionsAPI 运行于 JVM 夹具中，配置、工具及文档响应使用替身。R2 的会话回调从 ChatService 原文提取，未启动完整 Android 服务。

首次编译新增夹具时，局部变量 swipes、stale 与 R1 同名，Kotlin 编译失败，用例未运行。修正命名后全组通过，补入网络重试和保存中切换的断言后再次全组通过。Node 唯一失败位于 tools/st-runtime/native-events.test.mjs:117，B06/B07/B08/B16 静态检查要求 saveConversationLocked 依次出现 insertConversation(toSave)、updateConversation(toSave) 和 committed 回调。R1 记录同为 170/171，本次没有改动该函数或断言。F08 的错误正则、F10 模拟中断、请求取消及 T09 的拒绝路径均为有断言的预期分支。

F05 全新输出目录编译、fixtures.py 语法检查、git diff --check 通过。Android Kotlin 离线编译通过，Gradle 9.6.0、JDK 21、SDK 37.0，3 分 50 秒，116 项中 3 项执行、113 项最新。保留 Navigation opt-in、协程预览及 Gradle 弃用警告。沿用 R1 的仓库外 init，仅在 app、workspace 的 finalizeDsl 中将 externalNativeBuild.cmake.path 置空，跳过 Web UI 打包。Debug JUnit 用编译后的真实类和 Compose 编译插件独立运行。

## 复跑说明

在仓库根目录使用 C-R1 的独立 JDK 21、F05_LIB、全新 F05_OUT、Node、Chromium 和 Playwright 环境。楼层测试按 docs/HD_4D.md 准备酒馆助手源码与 JS 依赖。各命令独立执行。

```bash
d=tools/st-runtime
bash "$d/f05/fetch.sh"
bash "$d/f05/compile.sh"
export MVU_TEST_CP="$F05_OUT:$(echo "$F05_LIB"/*.jar | tr ' ' :)"
python3 "$d/f06/macros.py" --f08 --f20
python3 "$d/f06/macros.py" --f07 --f09
python3 "$d/f06/macros.py" --f08 --f10 --floors
python3 "$d/f06/macros.py" --f08
python3 "$d/f06/positive.py"
python3 "$d/hd4f2/persistence.py"
python3 "$d/hd4f2/slash.py"
bash "$d/hd4f2/messages.sh"
node --test "$d"/*.test.mjs "$d/hd4f2/draft.cjs"
node --test "$d/hd4f1/browser.cjs"
node "$d/mvu-browser.cjs" --f19
node "$d/mvu-browser.cjs"
```

补充复跑命令。下列 Gradle 命令依赖上文的本地 init 与已缓存依赖。

```bash
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{RuntimeBinding,TavernMessageData,TavernEvents,GenerationHooks,DynamicPrompts}Test \
  me.rerere.rikkahub.service.{ConversationSession,ConversationSessionDraft}Test
bash gradlew --offline -I /workspace/skip.gradle --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx2350m -XX:MaxMetaspaceSize=768m" \
  -Pkotlin.compiler.execution.strategy=in-process -Pandroid.builder.sdkDownload=false \
  -x :web:buildWebUi :app:compileDebugKotlin
```

## 边界及后续真机验收

- 快照在首次宿主求值前提交。已受理的写入独立完成，随后取消、模板报错或 Provider 失败不会回滚。模板重试继续使用同轮冻结结果。超时和版本冲突会中止本轮，等待上限 10 秒是本次实现选择，未实测超长 I/O 与极大变量对象。
- 目前传入的消息范围都从 0 开始。将来若增加非零起点，需要同步提供绝对楼层映射，当前身份检查会拒绝不匹配的目标。原地生成没有上一目标层时不写。
- 尚未进行 Android Room 冷启动、强杀中断、真机扩展与审批暂停恢复的组合验证。建议真机生成后只读检查目标行及版本，冷启动后改变上层变量、重生成、切换两个 Swipe 再切回，复核实际请求和每个分支的快照。另测存储延迟、取消和历史冲突时的错误提示及发送次数。
- 未运行完整 Gradle 单测、NDK、R8 或 APK 构建，未签名、发布或合并。后续验收包仍须保持包名与证书，versionCode 高于 259，优先既有优化构建及 GitHub Actions Artifact，覆盖安装保留数据。

## 独立提交

- 业务修复 [b52df355d37ea53fdadc00481ce32bace140d1da](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/b52df355d37ea53fdadc00481ce32bace140d1da)
- 自动化测试 [b03b7c4fc3b0b093ffa6fe38390dcfa6b1ff06c2](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/b03b7c4fc3b0b093ffa6fe38390dcfa6b1ff06c2)
- 开发记录仅增加 docs/HD_4F_2_2C_R2.md，供独立审查。最终 HEAD 和远端核对结果随交付报告附上。
