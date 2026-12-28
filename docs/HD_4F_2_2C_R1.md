# HD-4F.2.2C-R1 定向修复与验证

[候选分支](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/review/hd-4f-2-2c-r1) · [相对 C 的差异](https://github.com/Kikuu2333/rikkahub-sillytavern-android/compare/review/hd-4f-2-2c...review/hd-4f-2-2c-r1)

本轮修复了扩展失效后的请求回退和已初始化 Swipe 重复继承。按用户复核后的要求，保留指定上游两种输出标签的原值语义，增加标准 EJS 对照。默认关闭设置、文档权限、MVU、持久化格式和 UI 均未变更。

## 基线与提交

操作前远端 C 与本地 HEAD 相同，工作区干净，R1 分支不存在。两次 merge-base 依次为正式 HEAD、B-R2。按下列历史从 C 的完整 SHA 创建 review/hd-4f-2-2c-r1。

| 分支 | SHA |
| --- | --- |
| fix/mvu-compat | 1b214b1e2c05ecb26d0f7808e1125d62dc495af2 |
| review/hd-4f-2-2b-r2 | a02b7384834a34431d5bd11bd03a064a906149da |
| review/hd-4f-2-2c | b08f915173779bc2159509bd876c197d8ac3f589 |

以下 K 指 app/src/main/java/me/rerere/rikkahub，R 指 K/data/st/runtime，A 指 app/src/main/assets/st-runtime，T 指 tools/st-runtime。行号按 R1，除非注明 C 或上游。

- [业务 7a6828b2d31a291d03e26f56cc68f1c2f3d4bd5d](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/7a6828b2d31a291d03e26f56cc68f1c2f3d4bd5d) 修改 K/data/ai/GenerationLoop.kt、R/GenerationHooks.kt、A/prompt-ejs.js。
- [测试 d242a804eb26b047df8841b39bb04c05af0ff95a](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/d242a804eb26b047df8841b39bb04c05af0ff95a) 修改 T/f20/requests.kt.in、T/prompt-ejs.test.mjs、app/src/test/java/me/rerere/rikkahub/data/st/runtime/TavernMessageDataTest.kt。
- 文档独立提交仅包含 docs/HD_4F_2_2C_R1.md。文档提交 SHA、推送前后远端值和工作区状态在交付副本末尾。

## 一、扩展所有权与请求必须一起失效

A/generation-hooks.js:115–118 在派发后通过 EjsTemplate.evalTemplate 声明处理权。R/GenerationHookProjection.kt:37、73–78 解码，R/GenerationHooks.kt:19–21、65–126 传递给 HookResult。K/service/ChatService.kt:1347–1352、1685–1692、2497–2505 将本次操作和钩子交给生成循环。R/DynamicPrompts.kt:45–56、81–101 的文档检查依赖动态注入来源。即使没有这种注入，第三方仍可持有模板处理权。

C 的 GenerationLoop.kt:1153–1202 发现 modified 文档失效时会丢弃修改和 prepared 缓存，退回 original，prepare 却继续根据旧 extensionEjs 跳过宿主渲染。UNCHANGED 也没有修改标志可用于检查。另一个窗口在 complete 成功与等待协程恢复之间，旧逻辑可能在解析回执前丢失所有权声明。

R1 在回执已到达时保留可解码的处理权，即使随后失效或投影验证拒绝，也不会应用失效编辑。GenerationLoop.kt:1155–1212 的 checkEjsOwner 在每次 attempt 选用或重用 prepared 之前检查，1251–1253、1331–1333 在最终许可检查后、流式和非流式调用前再次检查。只有 MODIFIED 或 UNCHANGED 且原文档仍有效的已声明处理权才能继续。失效会抛出带中文说明的非 I/O 错误，网络重试逻辑不会重跑模板。已发出的请求无法撤回。

未声明处理权的普通 MODIFIED 仍可在失效时清缓存、回退。UNAVAILABLE、NO_LISTENERS 保留原宿主决策。无有效声明的 STALE、INVALID、LISTENER_ERROR、BRIDGE_ERROR、TIMEOUT 保留原错误策略，存在合格宿主模板时由 R/PromptEjs.kt:54–80 拒绝渲染。ABORTED 或协程取消仍按取消处理。不会在失效后重新运行第三方或宿主模板。

### 负对照和请求证据

从 C 导出独立源码目录，使用 C 的 F05 类路径，以同样的生成许可同步点关闭钩子。首次请求前失效时，本地端点确实收到含 `<% if (getvar('flag'))` 的 JSON。重试的 Recording Provider 共记录 3 次调用，其中存在源码。此为故意复现缺陷的负对照。

R1 的 T/f20/requests.kt.in:137–200 让真实 GenerationPermit 一直返回 true，只关闭 GenerationHooks。prepared 场景等到调试缓存出现本次唯一标记才关闭。重试场景在首个模拟 I/O 失败后关闭。每例只有一次扩展回执。

| 场景 | Provider 观测 | 宿主批次 |
| --- | --- | --- |
| 扩展修改并正常发送 | HTTP 1 次，仅含扩展渲染标记及正常历史 | 0 |
| 已回执尚未恢复、首次准备前、UNCHANGED 后失效 | 三例均为 0 次，并收到明确 EJS 错误 | 0 |
| prepared 后、调用前失效 | 流式和非流式各 0 次 | 0 |
| 首次调用后失效再重试 | 流式和非流式各 1 次，只有先前渲染结果，未发送第二次 | 0 |
| 普通修改钩子失效，未认领 EJS | 回退后 HTTP 1 次，结果 YES | 1 |
| 无第三方 | HTTP 得到 YES，另有 C01 的世界书与模式正向断言 | C01 为 1 |

## 二、消息快照继承

[上游 variables.ts:36–60、775–818](https://github.com/zonde306/ST-Prompt-Template/blob/49bc7edb87fa41f2283d5eec31c91a73ce9338dd/src/function/variables.ts#L798) 的 clonePreviousMessage 通过 variables_initialized 防止再次继承。C 总是合并前层，导致已删键复活。负对照在当前层保存空对象、上一层 n=1 时，重新生成得到了 old=1。

华灯已有足够信息。ai/src/main/java/me/rerere/ai/ui/Message.kt:38–53 保存每个 Swipe 的完整 mvuData 和 mvuRevision。R/TavernMessageData.kt:39–42、148、192–200、250、279 及 R/TavernChatJson.kt:256、410–412、447–452 分别处理新分支、导入、整对象替换与持久化。没有新增标志、迁移或回写。R/PromptEjs.kt:19–30 仅投影选中分支，null 时省略 vars。

A/prompt-ejs.js:3–15 仅在当前层没有快照时深复制最近有数据的前层选中快照。已存的空对象、非空对象均为完整状态，部分删除不会从历史补键，清空后也不补。全局和聊天缓存优先级保持 C 的约定。修订号可用于本地跟踪写入，不能单独判定是否初始化。旧记录或 JSONL 可能丢失修订号，仍以对象是否存在判断。导入后单看空对象无法还原过去的具体删除动作，已初始化为空和清空的渲染结果应相同。

T/f20/requests.kt.in:202–225 经 UIMessage 序列化与反序列化后对同一节点切换分支，7 个重新生成请求依次得到 4/old、missing/missing、6/missing、missing/missing、7/missing、6/missing、4/old。未推进聊天变量版本。TavernMessageDataTest.kt:382–397 另用真实 patchMessages 覆盖未写、空、写入、部分删除、清空五个状态，核对修订 0–4、同楼另一分支和 JSONL 往返。T/prompt-ejs.test.mjs:60–77 另测原地生成。

## 三、输出转义

[ST-Prompt-Template 49bc7edb87fa41f2283d5eec31c91a73ce9338dd](https://github.com/zonde306/ST-Prompt-Template/blob/49bc7edb87fa41f2283d5eec31c91a73ce9338dd/src/function/ejs.ts#L652) 的 src/function/ejs.ts:161、169、619、627 在直接编译和 worker 返回的函数中都使用 escaper 或本地 escape。652–655 直接返回原值。src/modules/handler.ts:261–294 的生成路径没有覆盖该函数，466–480 的 messageFormatting 属于显示路径。原疑点来自把标准库默认值当成扩展默认值。按用户确认，A/prompt-ejs.js:66–68 保留恒等函数并注明来源。

独立提取上述固定提交的 evalTemplate、escape、include 和 rethrow，经 TypeScript 转译后使用该提交的 src/3rdparty/ejs.js 运行普通非 worker 路径。T/prompt-ejs.test.mjs:79 起另用宿主内置库对照。T/f20/requests.kt.in:226–230 验证实际 HTTP。三处结果一致，宿主其他 XML 设置未改动。

```text
输入     <xml><b><%= value %></b><i><%- value %></i></xml>
变量     &<>"'
上游/R1  <xml><b>&<>"'</b><i>&<>"'</i></xml>
裸 EJS   <xml><b>&amp;&lt;&gt;&#34;&#39;</b><i>&<>"'</i></xml>
```

已有实体 `&amp;` 在两个标签中均只输出一次。该测试针对模型请求，不执行 HTML 展示。

## 回归记录

并列列出不同命令，不合计重叠测试。独立脚本无统一用例计数时以进程退出状态计。F05 从空目录编译。F20 使用项目 F08 夹具、真实 GenerationLoop、QuickJS JNI 和 ChatCompletionsAPI，Android 服务、部分配置与工具采用替身，扩展由模拟文档应答。网络捕获均为合成输入和本地回环，无私人角色卡或真实请求。

| 检查 | 通过 / 执行 | 失败与说明 |
| --- | --- | --- |
| C 原分支切出后、任何修改前的 Node 全集加 draft | 168/169 | 1，native-events.test.mjs:117 |
| R1 同一 Node 命令 | 170/171 | 1，同一行。含 F14.3 38/38、F19 1/1、R03 2/2 |
| prompt-ejs.test.mjs 单跑 | 6/6 | 0，新增继承和标准库对照两例 |
| f06/macros.py --f08 --f20 | 1/1 | 0，C01–C09 和 R1 三组全过。24 个 HTTP，其中 23 个非流式、1 个流式。撤权和 I/O 重试另按上表统计 |
| 运行时与会话 JUnit | 初次 87/87，加入往返测试后 88/88 | 0，RuntimeBinding、TavernMessageData、TavernEvents、GenerationHooks、DynamicPrompts、ConversationSession 和 ConversationSessionDraft |
| OpenAI ChatCompletions 六类 JUnit | 25/25 | 0 |
| Debug 类优先的独立 JUnit | 58/58 | 0，ChatService 及 Conversation 的 Checkpoint、Messages、RegenerateVersion、ToolCalls、UpsertMessage、Fork、Config、ModelSnapshot |
| f06/macros.py --f07 --f09 | 1/1 | 0，含只读扫描、世界书、宏变量、作用域、冻结及工具步骤。late 6/6，JUnit 59/59 和 25/25 |
| f06/macros.py --f08 | 1/1 | 0，四种来源共 16 个正则组合，R07 Chromium、JUnit 27/27 |
| f06/macros.py --f08 --f10 --floors | 1/1 | 0，V06、V07、D01–D10、楼层与重启恢复 |
| hd4f2/persistence.py | 51/51 | 0，含 B-R2 分支、工具清理和事务撤权 |
| hd4f2/slash.py | B 42/42、B-R1 78/78、JS 1/1 | 0 |
| hd4f2/messages.sh | 1/1 | 0，含 R20 5/5、四种模式各流式及非流式、草稿、P02 |
| hd4f1/browser.cjs | 32/32 | 0，等所有编译结束再单独执行一次，R02-03b 通过，未改超时 |
| mvu-browser.cjs 默认和 --f19 | 2/2 | 0，B15 预期拒绝过期写入，日志包含对应的 Stale or invalid message update |
| f06/positive.py | 1/1 | 0，覆盖普通请求、重试、工具、审批和异常 |

### 失败、编译与复现

Node 的唯一失败在 C 和 R1 均复现，tools/st-runtime/native-events.test.mjs:108–117 的静态检查期待 saveConversationLocked 中存在 insertConversation(toSave)、updateConversation(toSave) 及 committed 的旧序列。测试和 ChatService.kt 对比 C 无差异。未删除、跳过或放宽断言。C 的源码泄漏和删除复活是独立负对照，故意触发后检查结果。F08/F10 内预期的取消、错误正则、模拟中断由脚本断言，未计作未处理失败。

Android Kotlin 离线编译通过，Gradle 9.6.0、JDK 21、SDK 37.0，116 项中 3 项执行、113 项最新。沿用 C 的仓库外 init，通过 finalizeDsl 将 app、workspace 模块的 externalNativeBuild.cmake.path 置空。仅检查 Kotlin 编译，跳过 Web UI 打包。独立 Debug JUnit 使用真实类、Compose 编译插件和模块依赖，未运行完整 Gradle 单测。两个改动 JS 的 node --check、git diff --check 通过。

复跑示例沿用 C 的 F05_LIB 和 F05_OUT 仓库外目录、Playwright、Chromium 及 docs/HD_4D.md 的楼层依赖。Node 全集会因上述基线失败返回非零。

```bash
d=tools/st-runtime
bash "$d/f05/fetch.sh"
bash "$d/f05/compile.sh"
export MVU_TEST_CP="$F05_OUT:$(echo "$F05_LIB"/*.jar | tr ' ' :)"
python3 "$d/f06/macros.py" --f08 --f20
node --test "$d"/*.test.mjs "$d/hd4f2/draft.cjs"
bash gradlew --offline -I /workspace/skip.gradle --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx2350m -XX:MaxMetaspaceSize=768m" \
  -Pkotlin.compiler.execution.strategy=in-process -Pandroid.builder.sdkDownload=false \
  -x :web:buildWebUi :app:compileDebugKotlin
node --test "$d/hd4f1/browser.cjs"
```

## 剩余风险及后续验收

1. 边界是已收到且能识别的处理权声明。扩展没有声明、主动关闭生成并原样返回、声明到达前已经丢失、第三方在内部自行发送或产生副作用，不由本次修复接管。最后一次检查与外部 Provider 的执行无法组成原子事务，已交给 Provider 的请求无法撤回。失效后不再回退或重新求值。
2. 旧记录没有变更历史时无法还原曾经删除过哪些键。完整对象优先的策略会保留旧的空对象，不会把它当作未初始化。没有新增持久化 setvar、incvar、initial、include 或编辑器。
3. 尚未进行 Android 真机或 S003 验收。后续用同包名 me.rerere.rikkahub.huadeng.debug、同证书、versionCode 高于 259，优先采用既有优化 Release 方案和可下载的 GitHub Actions Artifact 覆盖安装。保留数据、API 和角色卡。以真实扩展开关、文档重载、流式及非流式重试、旧会话清空与切换 Swipe、重新生成、XML 标签为重点，配合 scrcpy、ADB、按需 DevTools 与只读数据库核对。
4. 本轮未构建 APK、签名、发布、创建 PR 或合并，未进入下一阶段。
