# HD-4D.1 定向修订

分支 `review/hd-4d-1` 从 HD-4D `5a0ffaa516135d3a099eff822bc31ea95e8929ae` 创建。另取 HD-4C `efdd56d79ff248d5ae870fa3d9096b1e1ec594e4` 做 P01 对照。正式线 `1b214b1e2c05ecb26d0f7808e1125d62dc495af2` 未动。先提交夹具 `4e5060ce6`，再改生产代码。未修改存档、发布设置、第三方扩展或 300 ms 等待上限。

## 复现和修订

### P01 原生持久化正则，已复现

原生 AssistantRegex 的 stSourceId 为 null，映射后验证 nativeRule 存在。初始 EXP 为 0。用 `<EXP_UPDATE>10</EXP_UPDATE>` 和 `{{addvar::EXP::$1}}`，跨版本 HTTP 对照保留普通前缀 result，防止 Provider 丢弃空行。下列数值来自独立 JVM 日志和回环 OpenAI 请求的后置读取行。

| 版本 | 完成转换后文本 | 当时 EXP | 后续 HTTP |
|---|---|---|---|
| HD-4C | `result{{addvar::EXP::10}}` | 0 | EXP=10，读历史时才写 |
| HD-4D | `result{{addvar::EXP::10}}` | 0 | EXP=0，历史只读 |
| 修订 | `result` | 10 | EXP=10，重复两次及重启保持 10 |

`Assistant.kt` 中的原生编译缓存、手动替换和变长后顾模拟仍负责原生匹配。通过 `RegexScriptEngine.kt` 传入持久化模板回调，命中时按顺序消费配置中的变量表达式。命名组避免与宏结尾的双右花括号冲突。可写回调不在平台替换异常后重试。模型正文、捕获值、显示和请求投影没有获得写入权限。没有改变 OutputTagCleanupTransformer 或 F09 的历史策略。

### P02 无监听器及无关监听器，均已复现

两种基线 HTTP 都带未展开的楼层宏。修订后均发出 `{"HP":90}`、`HP: 90` 和 `90`。GenerationHooks 和 TavernRuntimeManager 仅为已就绪主宿主、带目标宏的未保护文本放行无监听器路径。仍使用 F05 的绑定、遮蔽、投影、取消与时限，不创建宿主。generation-hooks.js 允许该内置处理，runtime.js 按全局 TavernHelper 对象识别处理权。固定版助手在 function/index.ts 安装新的全局对象，已安装时保留其 MacroLike 开关与处理权。未验证原地修改同一对象的其他扩展。返回值中嵌入的宏仍是原文本。

### P03 草稿覆盖提交，已复现

| 用例 | 权威值 | HD-4D 内置 HTTP | 修订内置 HTTP |
|---|---|---|---|
| HP 90，rev 1，JS 未保存改为 12 | 90 | 12 | 90 |
| 另一文档通过带 UUID、revision 守卫的桥提交 75，rev 2 | 75 | 12 | 75 |

runtime.js 在 pullChat 完成代次与会话校验、恢复槽位存在性之后，合并草稿之前向内置读取器提供新快照。JS 镜像保留 12。固定助手函数通过 ST live chat 读取时两版均为 12，特意保留真实扩展的读取契约。没有用延时解决冲突。未绑定页回看前楼，明确绑定空对象返回 null，选中 Swipe 及外部提交后立即请求仍分别读到 55、42。旧会话返回 STALE。事件已开始但未完成时仍最多等 300 ms，超时用已提交值，不等待后台解析和节流。

### P04 正文二次解释，已复现

payload 为 `{{incvar::counter}}`。直接读取、嵌套读取、捕获、前一条输出再捕获共四种输入，用户发送和编辑各测一次。基线八例都把 0 写成 1，修订后八例均保留原始数据、计数保持 0。

MessageRegexes 只在需要求值的提交正文中记录替换范围。后续正则仍匹配实际文本，正文解析前才把替换结果作为不透明参数交给原 MacroEngine。未匹配的显式用户宏仍执行，正文宏参数可接收替换数据。ChatService 和 ChatPage 的开场白使用同一隔离方式，保留开场白专用求值。斜杠正文不进入用户正文二次求值。未改编辑部件及草稿无写入。遇到换行归一、思考块保护或规则中止造成范围无法验证时，保守保留正文，不补执行其中的写宏。

空输入在 ChatService 发送、斜杠和编辑入口先拒绝。有效输入经过正则或宏处理后也可能变成空串。GenerationLoop 的非空最终回复检查在完成转换之后，变量可能已修改。文件或聊天提交失败也可能留下内存写入。未增加跨存储回滚，不能保证 Room 与变量文件原子提交。

### P05 查看器作用域，确认静态来源有偏差

ChatVM 与查看器都从 getAssistantOf 获得会话助手。旧查看器直接读 mode.presetGroup 和设置里的脚本桶，运行时使用 TavernScriptStore 的绑定和内存覆盖。ChatDrawer 改为复用 enabledPresetGroups，与 buildTavernScriptsJson 共用三源合并，按实际脚本开关和未裁剪的显式 ID 选键。只保留可归属的显式角色 UUID 和预设名，不把 char:0、default 映射给当前会话。不同来源复用同一 ID 仍共享原桶。没有额外枚举变量存储，查看器界面和 350 ms 刷新生命周期未变。

## 本轮验证

代码与测试截至 `41c3c8bfcc0ccfa283fe3c53351bc5c9dc2c37df`，最终文档提交的 HEAD 见交接回复。环境沿用 [HD-4D](HD_4D.md) 的 JSR_SRC、NODE_PATH、F05_LIB 和 Compose 缓存。基线在 4e5060ce6 上复用 HD-4D 未改过的 F05 类路径，宏与正则重新编译。候选重建 F05 到独立的 d1.jar，F08/F10 在临时目录编译相关生产片段。

```bash
# 仅在 4e5060ce6 的工作区运行，下两条分别检查 HD-4C、HD-4D
python3 tools/st-runtime/f06/macros.py --f08 --f10 --hd4c-native
python3 tools/st-runtime/f06/macros.py --f08 --f10 --review-base --floors

# 修订候选
export F05_LIB=/workspace/lib F05_OUT=/workspace/d1.jar
export MVU_TEST_CP="$F05_OUT:$F05_LIB/*"
bash tools/st-runtime/f05/compile.sh
java -cp "$MVU_TEST_CP" org.junit.runner.JUnitCore \
  me.rerere.rikkahub.data.st.runtime.{RuntimeBinding,TavernMessageData,TavernEvents,GenerationHooks,DynamicPrompts}Test \
  me.rerere.rikkahub.data.sync.PendingRestoreTest
node tools/st-runtime/mvu-browser.cjs --f05
node tools/st-runtime/mvu-browser.cjs --f07
python3 tools/st-runtime/f06/macros.py --f07 --f09
python3 tools/st-runtime/f06/macros.py --f08
python3 tools/st-runtime/f06/macros.py --f08 --f10 --floors
F11_LIB=/workspace/compose bash tools/st-runtime/f11/check.sh
node --test tools/st-runtime/*.test.mjs tools/st-runtime/f06/*.test.mjs
git diff --check 5a0ffaa516135d3a099eff822bc31ea95e8929ae HEAD
```

- 两个基线问题复现命令均通过。候选 JVM 78/78，F05、F07 浏览器通过。F06 late 6/6，扫描和发送保持只读。F07/F09 组合 JUnit 59/59、25/25，跨端测试及 M01–M08 通过。F08 R01–R09、Chromium 及 JUnit 27/27 通过。
- F10 通过。纯更新标签的 SSE 用例在完整原始帧取消时 EXP 仍为 0，正常完成时文本为空且 EXP 为 10。另测数字和命名捕获、字面美元符号、全局多次匹配、后顾、规则顺序、续写、重绘、混合正文、开场白和重复请求。独立 JVM 重启消息 `02d84bfb-356d-4935-a64d-3bfad1d2b329` 仍读到 10。原有历史投影、S008 两轮 ab/ab/ac/ac、写失败及半写后 halt(73) 恢复也随夹具重跑。
- 楼层回环改用 GenerationHooks.runGenerationHooks 和实际投影。无监听器、无关 AFTER、草稿冲突、冷启动、超时和同轮释放通过。助手测试使用固定源码函数及模拟的全局对象安装，未安装完整扩展。
- F11 测试将旧组 old 绑定到运行时组 bound，验证只选 bound 脚本、卡内及已启用全局脚本。单独编译 Compose 查看器和快照，D14–D16 与独立 JVM 恢复通过。未执行完整 ChatDrawer 的 Android 编译。
- Node 为 130/131，沿用 HD-4D 已记录的基线对照。唯一失败仍为 native-events.test.mjs 第 117 行 B06/B07/B08/B16 保存源码结构断言，未修改。差异空白检查通过。
- 未重跑独立 F06 positive.py、默认 MVU 全流程及旧 F08 --baseline。无完整 Android SDK，未做整应用编译、APK、真机 UI、Room 故障中断或真实扩展内 /trigger 重入测试。真机复审应重点覆盖纯宏导致空消息、保存失败、跨页冲突和助手实际加载顺序。
