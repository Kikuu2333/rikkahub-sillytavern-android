# HD-4F.4-R2 变量执行边界、消息身份及思考区域归属修订

HD-4F.4-R2 候选完成，等待定向独立源码复审及真机验收。

## Git 与范围

- [R2 分支](https://github.com/Kikuu2333/rikkahub-sillytavern-android/tree/review/hd-4f-4-r2-thought-boundary) 为 `review/hd-4f-4-r2-thought-boundary`。
- 报告与源码在同一提交。检出该分支后可用 `git log -1 --format=%H -- docs/HD_4F_4_R2.md` 核对完整提交 SHA。
- 起点为 `review/hd-4f-4-r1-thought-origin` 的 `7342d0fd14b963abab780aca21b8b9436ca50d62`。开发前工作区干净，本地和远端 R1 一致，R2 同名分支不存在。核对 R1 的父提交为 `353a139b427110a44dbd78369836bff1bce87913`，再上一层为 `26dad9a579dcbbbe2e5e3c9527ea7bd9ba14fd4c`。从 R1 原提交直接建分支。
- 仅修订三个阻塞问题及关联回归。不合并候选或正式分支，不发布 Release，不交付 APK。

## P0-01　跨删除边界形成命令

**复现。** R1 的纯文本过滤器在被删除的区域两侧保留一个 LF。基线 JVM 探针确认 `_.set("hp",<cot>x</cot>0);` 会变成两行。基线 Chromium 探针使用 R1 bundle 的 Mvu.parseMessage，桥按 R1 的 LF 规则提供输入。跨界脚本和跨界 JSONPatch 分别把 hp 从 5 改成 0。另一个根因是 BitSet 只保存字符，删除整段时没有字符可供记录。

**修订。** RegexOrigins 另存字符之间的切点。未改动片段随正则偏移迁移，跨切点的匹配或捕获只读，替换文本继承保护。完全删除时保留半开区间 `[p,p)`，包括开头、末尾与空文本。编辑及开场白宏处理保留零长度结果，后续 PERSIST 可从元数据继续追踪。无需改写可见文本或向模型提供内部标记。

MVU 从宿主获取有序正文片段。每个片段单独送入真实 substitudeMacros，再逐段调用 Ft。InitVar 的独立 matchAll 也逐段执行。共享解析入口只合并命令数组，继续使用原来一次变量更新、一次事件序列和原提交逻辑，未给每段单独开提交。命令事件的文本参数仍保留可读的 LF 投影，内置解析器不会用它重新提取命令。无有效来源的已寻址调用在宏执行前失败。

命令顺序按片段位置及 Ft 原有片段内顺序确定。先完成来源验证、宏展开和提取，再进入原有命令执行循环。桥拒绝不会先应用部分命令。原装 JS 宏桥的变量副作用及异常回退依旧由宿主管理，不承诺把 JS 宏与 MVU 数据写入合成跨系统事务。Kotlin 正则的事务、预算、回滚和冲突检测未改。

额外模型应答进入结构化解析前同样不拼接片段。保留单段应答，原 So 允许最后一个更新块缺少闭合标签。若额外应答分为多个非空片段，只有最后一个更新块的起止标签同在一段才交给后续解析，避免仅执行前半块。跨界的结构化对象或不完整更新块会被拒绝，可能触发原有重试。这里限定的是额外模型应答的封装。正常聊天正文即使共用一个 UpdateVariable 包装，隔离区两侧的独立命令仍由共享解析入口逐段提取。

## P1-01　楼层身份和投影冲突

**复现。** 基线 JVM 在两个楼层放入完全相同的 hp 命令，其中一个有整段保护。匿名查询返回空串，普通楼层无法单独授权。再把受保护的 Text 加图片与普通单 Text 同时加入，输入 `["A"]` 得到 `["A"]`，空的 full 命中掩盖 compact 保护。

**修订。** getChatMessages 保留与消息端口同次读取的回执。runtime.js 为历史重放、恢复使用的原始行保留会话与代次。两者用不可枚举 Symbol 属性传递，不写入序列化消息。这样做是因为 Yt 与首楼初始化使用前者，重放和恢复直接读 SillyTavern.chat。按原始绝对楼层检查会话、代次、节点、选中分支序号及 ID、目标 Swipe 序号及 ID 和完整文本。首次投影的备用开场白通过原 projectGreetings 获取稳定 ID。TavernJsBridge 在宿主调用前后检查 RuntimeBinding 和 MessagePort 所有权。身份丢失、过期或文本不符时拒绝，不降级为匿名查询。

同楼层内同文 Swipe 取并集。已寻址的用户消息按其实际角色保留操作权限。匿名 parseMessage、额外提示词及 Pi 等无稳定来源的路径按完整投影和去除非文本槽的投影取并集。空集合不会消除另一来源的保护。保留 R1 的精确匹配、UTF-16 偏移及孤立受保护片段拒绝机制。匿名同文存在歧义时可能保守屏蔽普通内容，无法同时保证精确归属和零误伤。

沿用每端口、每不可变快照的索引。按会话 ID、messageNodes 引用、当前自定义思考规则及待展开问候集合判断复用。同投影重复区间在建索引时按两个坐标去重，避免 Kotlin 空区间相等语义吞掉其他切点。100、500、1,000、2,000 行分别读取来源 100、500、1,000、2,000 次，再查所有完整字符串新增 0 次。另测相同楼层和 Swipe 连续重复查询 100 轮，只读取首轮三个来源。

## P1-02　首次归属

**复现。** 基线 JVM 对已记载 first 来源的 `secret<cot>body</cot>` 返回空串。跨部件输入 `["<cot>A","B</cot>","<cot>C</cot>"]` 返回 `["","","<cot>C</cot>"]`。R1 Chromium 中 dr 清除状态栏占位符后，Pi 捕获的两个标签对都被删掉。

**修订。** 有效来源优先，零宽切点仍然代表首次归属已建立。越界或损坏的来源保守保护相应 Text，避免授权或改认下一对。只有没有既有来源的消息才逐个 Text 使用原解析器，仍要求首个完整非空字面量匹配，区分大小写并尊重规则启用状态。匿名结构化请求也逐槽识别。Pi 和 dr 按同一事件及同一副本识别已过滤行，不依赖占位符清理前后的字符串相等。新请求独立处理，Pi 单独捕获仍能过滤。

## 回归证据

| 项目 | 实测 |
| --- | --- |
| B01–B04 | Chromium 中实际 Mvu.parseMessage、substitudeMacros 和 JVM MacroEngine 联测。跨界脚本、JSONPatch、具名宏和简写均无写入，隐藏的 incvar 也未执行 |
| B05–B06 | 实际 PERSIST 删除、后续正则改前缀、再次 PERSIST、跨切点替换。持久化正文已形成命令，真实更新仍被阻止 |
| B07–B10 | 两侧 set、add、add 只派发一个命令批次，hp 结果为 6。局部宏得到 5 和 8。合法多行脚本与 JSONPatch 可执行，开关开启时标签内脚本和宏可写 |
| I01–I02 | 真实 Yt 读取和提交两个同文楼层，受保护楼层 hp 保持 5，普通楼层变为 0。投影和原始行两种入口另经共享解析函数验证 |
| I03–I08 | 完整和纯文本投影冲突、同楼层 Swipe、非选中初始化分支、过期身份、切换、文本不符、多部件及快照计数通过 |
| T01–T03 | 删除标签、整段删除、命名及普通捕获、复制、替换和后续规则继续保护第一次归属 |
| T04–T06 | 实际 dr 和 Pi generate、generateRaw 连续捕获，再单独执行 Pi，均保留第二对。独立事件重新检查 |
| T07–T10 | 跨 Text 的残缺标签保留，第三个 Text 才被识别。第二对内的脚本及递增正常执行，Analysis 仍按正文处理 |

R1 的 VariableUpdateFilterTest.A03 中一条断言原先要求跨图片组合两个残缺标签并删除，固化了 P1-02 表现 C。按 T07 改为保留两段，保留原 UTF-16、空槽、换行和省略图片断言，新增 T08 完整匹配以及已知和未知消息结构对照。其他既有断言未删减。测试环境补齐新桥接协议。浏览器只在测试路由追加导出，以调用原包的私有函数。生产资源含实际解析补丁，不含测试探针。

| 自动化项目 | 结果 |
| --- | --- |
| JVM 专项 | 152/152 通过，包含原 145 项及新增 7 项 |
| Node | 196/196 通过 |
| Chromium 扩展 | 41/41 通过 |
| Chromium HD-4F.4 | 4/4 通过，已包含在扩展套件内 |
| Chromium 与 JVM 端口 | 原有常规和 --thought 入口通过，含跨界、身份、宏读写、额外请求和 Pi 断言 |
| Python 补丁 | 2/2 通过，覆盖 12 个锚点的缺失、重复及错误版本和重复应用拒绝 |

### 全量 app JVM

| 版本 | 总计 | 通过 | 失败 | 跳过 |
| --- | ---: | ---: | ---: | ---: |
| 固定 R1 | 1,338 | 1,334 | 3 | 1 |
| R2 | 1,345 | 1,341 | 3 | 1 |

两次 Gradle 全量任务均返回失败。按测试类和用例名逐项核对，原 1,338 项结果无变化。DataLossPreventionTest 第 143 行、SaveGuardBehaviorTest 第 145 行、PromptInjectionTransformerTest 第 1551 行均在固定 R1 复现，涉及历史保存调用点、删除保护源码断言和世界书预算。DeepSeekImporterTest 的真实归档用例两次均跳过。失败和跳过均未计入通过数。

基线复现使用的独立临时 Kotlin 探针首次编译缺少 Uuid 导入，补齐导入后取得上列基线结果。R2 专项首跑通过。最初的浏览器联测使用空 schema，出现类型提示，改用有类型的 hp 夹具后，追加真实 Yt 提交检查及同一包装内两侧命令测试，复跑通过。常规 B15 故意制造过期写入，日志中的拒绝是该用例的预期行为。

## Bundle 与复现

沿用 vendored 42753fd。以 `26dad9a579dcbbbe2e5e3c9527ea7bd9ba14fd4c` 中未打补丁的资产为唯一输入，开发父提交仍为 R1。脚本校验 SHA-256 和锚点唯一性。已从原件重新生成，反向校验及 cmp 逐字节比较均通过。

| 文件 | SHA-256 |
| --- | --- |
| 原件 | `14e34d03df13567b8d1f5a4fb80c0ebb6cac5fe2fab057b5164912b598407df3` |
| R1 | `fd7dfd2e03bba241f3b68a49d6e928f51b6ae46cec5fd309466576901ed71a5a` |
| R2 | `1aacedbeb735da712314757eb1f6ee9e23dbf764215149cacf876b9525f13001` |

Linux x86_64，2 vCPU，8 GiB，Temurin 21.0.13.1，Gradle 9.6.0，Android SDK 37.0，Node 24.22.3，Chromium 156。沿用 R1 仓库外 JVM 初始化脚本，仅在 JVM 测试中关闭 CMake。Kotlin 和 JVM 测试代码编译通过。缺少 NDK 28.2.13676358，按本轮安排未执行完整 Android 构建，未生成或签名 APK。

在仓库根目录运行，R1_INIT 指向随附的 HD-4F.4-R1-JVM.gradle，Playwright 需能从 Node 加载。全量 JVM 命令会报告上述三个基线失败。

```bash
./gradlew -I "$R1_INIT" :app:r1Cp :app:testDebugUnitTest --offline -x :web:buildWebUi -x :app:installDebugPythonRequirements -Prikkahub.enableFirebase=false --max-workers=2 --console=plain -Pkotlin.compiler.execution.strategy=in-process
export MVU_TEST_CP="$(cat app/build/r1.cp)"
node --test tools/st-runtime/*.test.mjs
node --test tools/st-runtime/hd4f1/browser.cjs
node --test --test-name-pattern='HD-4F.4' tools/st-runtime/hd4f1/browser.cjs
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

专项在 JVM 命令追加 `--tests '*Regex*' --tests '*CustomThoughtTest' --tests '*ThinkTagTransformerTest' --tests '*MacroSubstitutionTest' --tests '*TavernMessageDataTest' --tests '*VariableUpdateFilterTest'`。

## 待验收及已知限制

- 实际 Android WebView 的本地和父窗口注入、宿主身份失效竞态、真实在线 Provider、Pi 网络请求、升级后旧记录和流式续写待独立验收。浏览器以同步 RPC 连接 Kotlin 端口，以模拟生成器触发真实 bundle 事件。没有模拟硬件或声明真机通过。
- 首楼初始化测试覆盖真实 bundle 及 Swipe 回执，历史重放和恢复覆盖原始行与共享更新入口。未在真机逐一操作重放按钮及自动清理恢复流程。
- 已丢失来源数据及标签的旧记录、任意第三方重新改写、外部自载 MVU 包无法保证恢复。未处理 P2/P3 的频繁快照重建、通用第三方变换、桥异常后可能的空请求、手机耗时与内存测量。

## 变更文件

- `app/src/main/assets/st-runtime/mvu/bundle.js`
- `app/src/main/assets/st-runtime/mvu/thought-guard.js`
- `app/src/main/assets/st-runtime/runtime.js`
- `app/src/main/assets/st-runtime/shims/message-data.js`
- `app/src/main/java/me/rerere/rikkahub/data/ai/ThoughtVariableGuard.kt`
- `app/src/main/java/me/rerere/rikkahub/data/ai/VariableUpdateFilter.kt`
- `app/src/main/java/me/rerere/rikkahub/data/ai/transformers/RegexOutputTransformer.kt`
- `app/src/main/java/me/rerere/rikkahub/data/st/regex/RegexOrigins.kt`
- `app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernRuntimeManager.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatVM.kt`
- `app/src/test/java/me/rerere/rikkahub/data/ai/VariableUpdateFilterTest.kt`
- `app/src/test/java/me/rerere/rikkahub/data/ai/transformers/RegexVariableTransactionTest.kt`
- `app/src/test/java/me/rerere/rikkahub/data/st/runtime/TavernBrowserFixture.kt`
- `docs/HD_4F_4_R2.md`
- `tools/st-runtime/hd4f1/browser.cjs`
- `tools/st-runtime/hd4f4/boundaries.cjs`
- `tools/st-runtime/hd4f4/patch.py`
- `tools/st-runtime/mvu-browser.cjs`
- `tools/st-runtime/thought-origins.test.mjs`
