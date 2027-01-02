# HD-4F.4-R1 思考链来源追踪与 MVU 查询性能修订

HD-4F.4-R1 候选完成，等待独立源码审查及真机验收。

## 交付与基线

- 仓库为 [Kikuu2333/rikkahub-sillytavern-android](https://github.com/Kikuu2333/rikkahub-sillytavern-android)，候选分支为 [review/hd-4f-4-r1-thought-origin](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/review/hd-4f-4-r1-thought-origin)。
- 开发前确认工作区干净，远端没有 R1 同名分支。本地 HEAD 与原候选远端分支同为 `353a139b427110a44dbd78369836bff1bce87913`，其唯一父提交为 `26dad9a579dcbbbe2e5e3c9527ea7bd9ba14fd4c`。R1 从原候选直接创建，未合并其他分支、修改正式分支或创建 Release。
- 此报告与实现同一提交。完整候选 SHA 可通过 `git log -1 --format=%H -- docs/HD_4F_4_R1.md` 核验。

## A 类根因及修复

原候选的数组分支逐个传入 `part.text`，第一个值发生变化后就停止处理后续文本。Kotlin 只查找与 `UIMessage.toText()` 完全相等的消息。该投影在每个相邻 part 间插入一个 LF，图片、工具、Reasoning 等非文本 part 投影为空字符串。因此 `["A",null]` 的完整投影是 `"A\n"`。正则删除标签后，单查 `"A"` 会丢掉仅存于 Text 元数据的受保护范围。实测基线在下表的每个规模均漏掉了所有首片段的受保护字符。

### 身份和坐标

Tavern 历史行有节点与 Swipe ID。额外模型使用的 SETTINGS_READY 事件携带模型消息对象，未保证持久化身份或 part ID。OpenAI 兼容层直接传入消息，原生 GenerationHookProjection 的 `_rikkaId` 是请求内随机标识，进入监听器前移除。不能把数组位置等同于历史楼层。R1 选用完整消息投影、part 的位置与 UTF-16 偏移。

1. JS 一次提交一行的有序字符串及 null 槽。只将对应的文本写入副本，图片、工具、注释等不送入桥。对所有片段执行来源过滤。Pi 与常规过滤器共享已处理副本标记，避免再删第二对标签。
2. Kotlin 的新桥沿用消息端口的文档与会话校验，调用前后均检查绑定。优先按整行投影精确查询，未命中时允许完整的纯文本投影匹配，以覆盖省去非文本槽的请求。压缩坐标只减掉被省略的 LF。直接把来源区间与各槽相交，保留内嵌换行，不用换行切割结果。原有字符串入口仍在宏展开前过滤，保留防拼接的换行。
3. 相同完整投影的助手 Swipe 取区间并集。不同完整消息仅有某段同文时，不跨消息套用范围。对无法匹配完整投影、却单独出现已知受保护片段的请求，端口返回失败。桥缺失、失效或数组不合法时 JS 清空该次额外请求副本并抛错，避免事件系统吞错后继续使用原内容。未知且没有受保护来源迹象的文本仍按既有标签解析器处理。
4. 保留默认开启、按规则启用、首个完整非空字面标签对及大小写语义。用户和系统消息、普通主模型事件保持原路径。未改动正则引擎、原生 Reasoning 权限、变量事务、预算或冲突检测。

### 多段回归

| 场景 | 实测结果 |
| --- | --- |
| A01 | Text 加图片保留末尾空槽，去掉图片的完整文本投影也能还原。JVM 与 Chromium 通过 |
| A02 | 两个同文 Text 的不同区间按各自位置处理。后一个片段仍被检查。JVM 与 Chromium 通过 |
| A03 | Text、非文本、Text 的双 LF、UTF-16 代理对、内嵌换行、跨片段范围和省略图片路径通过 |
| A04、A05 | 真实 PERSIST 删除标签及命名捕获复制后，桥过滤 `AAB` 得到 `B`，受保护的递增未写入。JVM 通过 |
| A06 | 不同 Swipe 同文取并集，切换及删除分支后按新快照重建。JVM 通过 |
| A07、A08 | 不同消息含相同片段、普通正文、未闭合或大小写不同的标签、动态设置和拒绝孤立片段均符合预期 |
| A09、A10 | Chromium 内真实 bundle 的额外事件及 Pi generate、generateRaw 捕获，经同步 RPC 到 JVM TavernMessagePort。请求副本、用户角色、图片、工具及原始数组断言通过 |

## B 类测量与索引

测量分为两层。Chromium 使用内置 bundle 的监听器，对一次额外解析事件计数。输入全为助手，每行是两个非空文本中间一张图片，基线按片段查询且首次查询漏过来源。JVM 用相同规模的固定会话，每行一个 Swipe，首个文本有一段元数据。先在改动前用基线类及原查询循环计数，再将原循环固定在回归测试中，对比经过实际新过滤器的读取次数。两者没有把初始化次数混入额外事件。

| 历史行数 | 基线桥调用 | R1 桥调用 | 基线访问并读取来源 | R1 首次读取来源 | 同快照再查全部完整字符串的新增读取 |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 100 | 200 | 100 | 20,000 | 100 | 0 |
| 500 | 1,000 | 500 | 500,000 | 500 | 0 |
| 1,000 | 2,000 | 1,000 | 2,000,000 | 1,000 | 0 |
| 2,000 | 4,000 | 2,000 | 8,000,000 | 2,000 | 0 |

- 单独测量首楼有两个助手 Swipe 且世界书触发初始化的场景，前后均为 4 次字符串过滤。每个 Swipe 的 InitVar 和共享宏入口各一次。其他初始化分支的次数取决于数据和配置。
- 基线每次查询均重新遍历全部消息并读取元数据。上表的 2N 次调用合计 2N² 次访问。R1 每个端口惰性建立一个索引，遍历所有楼层和 Swipe，对每个助手消息读取一次来源。查询使用哈希表并进行完整字符串相等比较。关闭隔离时不建索引。数字是访问计数，不代表耗时倍数。
- 端口内同步构建，缓存键是会话 ID 与不可变 messageNodes 列表的引用。新增、编辑、删除、Swipe、分叉、压缩及持久正则结果替换列表后，下次查询重建。会话切换由绑定检查和新端口隔离。设置逐次读取，解析结果不缓存。无全局历史缓存。
- 索引会保留当前快照与投影，内存成本随历史及来源区间增加。高频更换快照仍需重建。测量未覆盖每查一行就改写一次快照的工作负载，也没有测量手机延迟和峰值内存。

## 测试与构建

| 测试 | 固定基线 | R1 |
| --- | --- | --- |
| 全量 app JVM | 1,329 项，1,325 通过，3 失败，1 跳过 | 1,338 项，1,334 通过，3 失败，1 跳过 |
| JVM 专项 | 原专项 136 项纳入本次运行 | 首轮 143/145，修正新增断言后 145/145 |
| Node | 原 190 项保留 | 193/193 通过 |
| Chromium | 原 HD-4F.4 路径保留 | 扩展套件 40/40 通过。补入初始化及事件计数断言后，HD-4F.4 系列专项 4/4 通过，其中 3 项与前述套件重叠。常规和 --thought 两个 JVM 联测入口通过 |
| 补丁 | 42753fd 原件 | Python 2/2，通过反向验证与重建比较 |

全量逐项比较类名、测试名和结果，原 1,329 项状态无变化，新 9 项通过。两次全量 Gradle 任务都以失败结束。DataLossPreventionTest 第 143 行、SaveGuardBehaviorTest 第 145 行和 PromptInjectionTransformerTest 第 1551 行在两边均失败，分别涉及历史保存调用点、删除保护源码断言及世界书预算。DeepSeekImporterTest 的真实归档用例在两边均跳过。未调整上述测试或以通过计数。

首轮 JVM 的新增 A03 与 A06 对扁平字符串少算一个防止内容拼接的 LF。修正新增用例预期，保留原有过滤行为及全部旧断言。Chromium 新联测初次因 blob 内相对 RPC 地址无效失败，改绝对地址后暴露测试生成器缺少 Pi 的模型标记。按真实接口转发该字段后复跑通过。常规 mvu-browser 的 B15 主动制造过期提交，拒绝写入是该测试的预期结果。

环境为 Linux x86_64、2 vCPU、8 GiB、Temurin 21.0.13.1、Android SDK 37.0、Gradle 9.6.0、Node 24.22.3、Chromium 156.0.8078.79。

**Android 构建未通过。** 开发前后均执行 `./gradlew :app:assembleDebug --offline --max-workers=2`。环境没有指定的 NDK 28.2.13676358，配置阶段报 NDK not configured。未生成 APK，大小、校验值及签名验证均不适用。

JVM 专项与全量均使用仓库外 Gradle 初始化脚本，仅在 JVM 验证中将 externalNativeBuild.cmake.path 置空，跳过 Web UI 与 Python 依赖安装并关闭 Firebase，在同一环境运行固定基线与候选。Kotlin、Java 和 JVM 测试代码编译通过。未更改仓库的 Android 构建配置。

### 复现

在仓库根目录运行。下列 JVM 命令使用随交付提供的外部初始化脚本，设置 `R1_INIT` 指向该文件。其 r1Cp 任务将 Gradle 的测试类路径写入 app/build/r1.cp。Chromium 依赖本地 Playwright 与 /usr/bin/chromium。

```bash
./gradlew -I "$R1_INIT" :app:testDebugUnitTest --offline -x :web:buildWebUi -x :app:installDebugPythonRequirements -Prikkahub.enableFirebase=false --max-workers=2 --console=plain -Pkotlin.compiler.execution.strategy=in-process
./gradlew -I "$R1_INIT" :app:r1Cp --offline -Prikkahub.enableFirebase=false
export MVU_TEST_CP="$(cat app/build/r1.cp)"
node --test tools/st-runtime/*.test.mjs
node --test tools/st-runtime/hd4f1/browser.cjs
node tools/st-runtime/mvu-browser.cjs
node tools/st-runtime/mvu-browser.cjs --thought
python3 -B -m unittest discover tools/st-runtime/hd4f4
python3 -B tools/st-runtime/hd4f4/patch.py --check
asset=app/src/main/assets/st-runtime/mvu/bundle.js
copy=$(mktemp)
git show "26dad9a579dcbbbe2e5e3c9527ea7bd9ba14fd4c:$asset" > "$copy"
python3 -B tools/st-runtime/hd4f4/patch.py "$copy"
cmp "$copy" "$asset"
```

专项在全量命令附加 `--tests '*Regex*' --tests '*CustomThoughtTest' --tests '*ThinkTagTransformerTest' --tests '*MacroSubstitutionTest' --tests '*TavernMessageDataTest' --tests '*VariableUpdateFilterTest'`。本次只改已由 bundle 导入的 thought-guard.js。压缩 bundle 和固定版补丁脚本均无变更。重建产物逐字节一致，SHA-256 为 `fd7dfd2e03bba241f3b68a49d6e928f51b6ae46cec5fd309466576901ed71a5a`。较早提交只用于取得未打补丁的资产原件。

## 未验证范围与独立验收

- 真实 Android WebView 的 JavascriptInterface 注入、页面解绑、会话切换竞态及真实 Provider 出站流量仍需验收。浏览器使用实际 MVU 和 JVM 端口，以模拟生成函数及同步 RPC 代替在线服务与 Android WebView 传输。
- 检查默认开启和关闭时的真实多模态历史、图片、工具、同文 Swipe、流式续写、编辑、分叉、压缩和回放。检查正文宏、事务回滚与冲突处理。核查普通主请求、当前预设、其他预设、自定义模型和 Pi 两种捕获。
- 完整投影相同时仍按并集保守保护。若第三方任意改写已去标签的文本，导致完整投影和受保护片段均无法识别，或旧消息没有来源元数据，无法可靠重建。外部自行加载的其他 MVU 包也未验证。

## 修改文件

- `app/src/main/assets/st-runtime/mvu/thought-guard.js`
- `app/src/main/java/me/rerere/rikkahub/data/ai/ThoughtVariableGuard.kt`
- `app/src/main/java/me/rerere/rikkahub/data/ai/VariableUpdateFilter.kt`
- `app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernMessageData.kt`
- `app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernRuntimeManager.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatVM.kt`
- `app/src/test/java/me/rerere/rikkahub/data/ai/VariableUpdateFilterTest.kt`
- `app/src/test/java/me/rerere/rikkahub/data/ai/transformers/RegexVariableTransactionTest.kt`
- `app/src/test/java/me/rerere/rikkahub/data/st/runtime/TavernBrowserFixture.kt`
- `docs/HD_4F_4_R1.md`
- `tools/st-runtime/hd4f1/browser.cjs`
- `tools/st-runtime/hd4f4/origins.cjs`
- `tools/st-runtime/mvu-browser.cjs`
- `tools/st-runtime/thought-origins.test.mjs`
