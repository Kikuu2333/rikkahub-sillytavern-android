# HD-4E · Debug 验收交接

基线为 HD-4D.1 `f746188abca2eb013846813740007eba33760690`，分支为 `review/hd-4e`。正式分支仍在 `1b214b1e2c05ecb26d0f7808e1125d62dc495af2`。未合并、未创建 PR、未改发布或插件安全配置。

## 修订及证据

### 原生正则

夹具走 AssistantRegex、MessageRegexes 的持久化路径。匹配 `(A)`，替换 `$12`。追踪用例的输入是 `A{{getvar::absent}}`，AI 用例把替换模板改为 `$12{{setvar::digits::$12}}`。

| 版本 | 普通 A | 追踪用例保存文本 | AI 保存文本 | digits |
|---|---|---|---|---|
| HD-4C efdd56d79 | A2 | `A2{{getvar::absent}}` | `A2{{setvar::digits::A2}}` | 未写 |
| HD-4D.1 f746188ab | A2 | 空串 | 空串 | 空串 |
| HD-4E | A2 | A2 | A2 | A2 |

`Assistant.kt` 逐匹配路径按存在的最长合法组号消费数字，余下数字保留。含反斜杠时按需用平台 Matcher 检查模板是否接受原生转义，非法替换保留原有 JS/HTML 降级方式。探测不执行宏，替换回调不重试。覆盖 0 组、前导零、12 组、命名组、完整匹配、反斜杠、字面美元、变长后顾、多匹配及连续规则。捕获和读取结果保持数据身份，历史只读。JVM 与 Android 正则实现仍须真机对照。

### 脚本按钮

原有按钮 Hub 能上报并派发事件，旧 DOM 容器不可见，Android 没有消费列表的入口。基线禁用脚本后重载、再切换会话均残留按钮。未复现多个宿主重复扣数。

新增入口为**聊天抽屉 → 菜单（星光图标）→ 脚本按钮**，紧邻「查看变量」，只在当前会话有可见按钮时显示。点选“脚本名 · 按钮名”派发一次并关闭弹窗。F11 仍只读。仅消费当前主运行时的可见注册项，面板副本不接收此点击。绑定代次、主 WebView、当前列表和 JS 侧可见性共同约束投递。脚本重载及切换时清空旧注册。

[合成卡](../tools/st-runtime/hd4e/button-card.json) 无联网或模型调用。Chromium 加载卡内脚本，在 iframe 注册「计数 +1」。桥接夹具将上报交给 JVM 生产解析函数，再把 Kotlin 生成的命令送回页面。聊天变量 counter 从 0 变为 1。隐藏、移除、禁用脚本重载、切换后列表为空。重载两个同名按钮，另一个脚本设为加 100，点目标只增加 1。旧代次命令及隐藏点击被拒绝。Node 另测 A → B → A 对同名按钮的旧点击。

浏览器夹具直接提供卡片 extensions 和桥接传输。Android 导入、WebView 的 JavascriptInterface 实际调用、Compose 展示及手指点击留给真机。此入口覆盖运行时按钮 API，不保证自定义 HTML 弹窗、复杂 DOM 或第三方管理界面可用。

## 本轮重跑

复用 HD-4D.1 的 F05_LIB、NODE_PATH、JSR_SRC 和 Compose 依赖。复现提交 `9c56f3348` 上运行下列前三条。其余在修订后运行，重编 F05 到独立 e.jar，F08/F10 各自编译相关生产片段。

```bash
python3 tools/st-runtime/f06/macros.py --f08 --f10 --hd4c-native
HD4E_BASE=1 python3 tools/st-runtime/f06/macros.py --f08 --f10 --review-base
node tools/st-runtime/mvu-browser.cjs --buttons --before-buttons

export F05_LIB=/workspace/lib F05_OUT=/workspace/e.jar
export MVU_TEST_CP="$F05_OUT:$F05_LIB/*"
bash tools/st-runtime/f05/compile.sh
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{RuntimeBinding,TavernMessageData,TavernEvents,GenerationHooks,DynamicPrompts}Test \
  me.rerere.rikkahub.data.sync.PendingRestoreTest
node tools/st-runtime/mvu-browser.cjs --buttons
node tools/st-runtime/mvu-browser.cjs --f05
node tools/st-runtime/mvu-browser.cjs --f07
python3 tools/st-runtime/f06/macros.py --f08
python3 tools/st-runtime/f06/macros.py --f07 --f09
python3 tools/st-runtime/f06/macros.py --f08 --f10 --floors
F11_LIB=/workspace/compose bash tools/st-runtime/f11/check.sh
node --test tools/st-runtime/*.test.mjs tools/st-runtime/f06/*.test.mjs
git diff --check f746188abca2eb013846813740007eba33760690 HEAD
```

- JVM 78/78，按钮、F05、F07 浏览器通过。F07/F09 为 59/59、25/25，M01–M08 通过，F06 扫描及发送只读。F08 为 27/27，R01–R09 和 Chromium HTML 渲染通过。
- F10 D01–D10、楼层回环和 HD-4D.1 修订用例通过。原生更新保存 result，HTTP 收到 `EXP=10`，独立 JVM 重启后同一消息 `6825d4dd-2737-4b90-9fb7-79dc9cc1fa13` 仍为 10。覆盖流式取消、续写、历史投影变化、S008 两轮和夹具自带恢复测试。HP 草稿为 12、外部提交为 75 时内置宏发送 75，助手 live chat 仍读 12。真实助手部分沿用固定源码函数夹具，未安装全套扩展。
- F11 独立 Compose 编译及 D14–D16 保存、重启通过，修订号 7，查看零写入。Node 首跑 100/131，生命周期提取夹具缺少新引用的按钮模块，接入生产模块后 130/131。唯一失败是 [HD-4D.1](HD_4D_1.md) 已记录的 native-events.test.mjs 第 117 行 B06/B07/B08/B16 保存源码结构断言，未削弱断言。
- 未单独重跑 F06 positive.py、旧 F08 基线、完整 MVU 流程或 Room 故障注入。沿用前阶段的 300 ms 有限等待策略及限制，不保证任意异步脚本在请求前提交，也不保证跨存储原子性。

## APK

固定构建候选 [6bff6a54ff156bd939d20c2b890dd1e7c4fee84f](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/6bff6a54ff156bd939d20c2b890dd1e7c4fee84f)。之后仅补充测试及本文档，交接 HEAD 见最终报告。[Actions 构建和核验日志](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/51227008175) · [下载 Debug 归档](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/51227008175/artifacts/17619896320)（需登录，预计 2027-03-23 UTC 到期）。

本地缺完整 SDK。使用仅对本仓库 review/hd-4e 生效的 [Debug 工作流](../.github/workflows/hd-4e.yml)。JDK 21，Python 3.12，仓库 NDK/CMake 配置，Node 22、pnpm 11 按锁文件构建 Web UI。单独构建后跳过重复的 Web 任务。Gradle 完整编译和组装成功，用时 12 分 11 秒。

```bash
(cd web-ui && pnpm install --frozen-lockfile && pnpm run build)
./gradlew :app:compileDebugKotlin :app:assembleDebug -x :web:buildWebUi -Prikkahub.enableFirebase=false \
  --max-workers=2 --stacktrace --console=plain -Pkotlin.compiler.execution.strategy=in-process \
  '-Dorg.gradle.jvmargs=-Xmx6g -XX:MaxMetaspaceSize=1536m'
```

| 核验项 | 实物结果 |
|---|---|
| 解压后的 app-debug.apk | 188043950 字节，工作区副本 HD-4E-debug.apk |
| APK SHA-256 | `07cef92ca830668244ea8ddba4a883f98d370fc4b0786926d4cac2237263b27c` |
| Actions ZIP SHA-256 | `f899a24f0167492a3789621c4bbc347afe9e0aae5a36305dc4d95d178f350b2d` |
| aapt | `me.rerere.rikkahub.huadeng.debug`，3.4.0（256），min 26，target 37，arm64-v8a |
| apksigner verify --verbose --print-certs | 通过，单一 Android Debug 签名，APK 签名方案 v2 |
| 证书 SHA-256 | `6f6457e8af33f87aa3ac67d5c171fb28349aa1c79802ce983ae47479455f8e69` |

7 个 Provider authority 全部带 `me.rerere.rikkahub.huadeng.debug.` 前缀，后缀为 fileprovider、documents、androidx-startup、mlkitinitprovider、floatingx.app.init、firebaseinitprovider 和 jlatexmathinitprovider。未见与正式包名冲突，实际并装及启动待测。保留 libhdguard.so，不保证正式版 v2 加密插件能在 Debug 中运行。

CI 对比了 373 个本次生成的 Web UI 文件和 8 个运行时资源，字节一致。验证了 AssistantKt、VariableLookbehind、MessageRegexes、TavernRuntimeManager、ScriptButtonsKt、ChatDrawerKt 和 VariableViewerKt 的 DEX 描述符。直连下载被拒后经 GitHub 连接器下载同一归档，本地复核 ZIP 及 APK 两个哈希、CRC、运行时 JS 和 DEX，确认包含 nativeEscapes、parseScriptButtons、__rikkaFireScriptButton 与查看器。

## 真机验收单

使用独立测试聊天，先测合成数据，再用自己的角色卡。记录机型、Android 及 WebView 版本、APK 哈希、脚本版本、复现步骤、变量值和脱敏请求片段。每项记录通过、失败或未测。

1. 核对哈希，保留正式版并安装 Debug。分别冷启动，确认包、聊天及设置独立。旧 Debug 可能签名不同，先备份，勿清理正式版。
2. 导入合成卡，再导入测试预设和世界书，核对启用状态及触发位置。使用自己的模型配置，避免传输真实隐私数据。
3. 发送 `初始化{{setvar::HP::100}}`，再发 `{{getvar::HP}}/{{setvar::HP::90}}{{getvar::HP}}`，预期保存 100/90，聊天 HP 为 90。
4. 配置原生 AI 输出持久化正则 `(A)` → `$12{{setvar::digits::$12}}`，让模型只输出 A。保存 A2，变量为 A2。下一次构建时在预设中读取 digits，对照「查看提示词」。再以 `<EXP_UPDATE>([0-9]+)</EXP_UPDATE>` → `{{addvar::EXP::$1}}` 检查更新一次及流式取消。
5. 反复查看、续写、重生成、改变历史深度并重启。旧标签不重复加值，仅新增的合法更新生效。
6. 切换 Swipe，比较选中页、revision、状态栏及请求。前页 HP 90 时未绑定新楼层应回看，明确绑定空对象时不回看。
7. 使用真实酒馆助手、MVU、Zod 检查初始化、事件修改、最终提交和紧接着发送。若请求早于提交，记录时间及扩展版本。
8. 抽屉菜单「查看变量」切换作用域、楼层和 Swipe，搜索、折叠、复制、暂停及刷新，对照「查看提示词」。检查无额外写入、消息或跨会话残留。
9. 启用运行时和合成卡脚本，在菜单点「脚本按钮 → HD-4E · 计数 +1」。F11 聊天 counter 应首次为 1，再点为 2。禁用脚本重载、切到无按钮聊天，确认入口消失，返回后一次点击只加 1。
10. 验证复杂开场白、含美元与反斜杠的 HTML/CSS/JS、状态栏和原有交互。区分按钮事件成功与页面自定义 UI 是否受支持。
