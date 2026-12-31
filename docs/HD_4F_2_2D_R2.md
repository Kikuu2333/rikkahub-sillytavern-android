# HD-4F.2.2D / F14.2A-R2 定向修订记录

## 基线与范围

从干净的 `review/hd-4f-2-2d` 的 `4e76afa16eb356ae1a578c1c73d58fcf6899fdb5` 创建 `review/hd-4f-2-2d-r2`。git merge-base --is-ancestor 确认业务基线 `e306138b659adfdd5598a195a870f2e01fe468b0` 已包含。未引入 263 构建分支。

| 提交 | 路径与职责 |
|---|---|
| 831ed19bf1792d52fea4d3b22af2cce30511736c | app/src/main/assets/st-runtime/runtime.js 绑定会话，shims/event-shims.js 控制事件权限，shims/util-shims.js 管理所有权与属性存在性 |
| ee1d64e6a94e9e1bf75f7a636a4c5e1e45562bc2 | tools/st-runtime/chat-lifecycle.test.mjs 新增 10 项，tools/st-runtime/hd4f1/browser.cjs 新增 1 项。保留全部已有测试与断言 |
| 开发记录 | docs/HD_4F_2_2D_R2.md |

## R01 事件发送与注册

旧代码仅在监听回调内核验当前帧，失效到 release 间仍可发送和注册。现在由原 frameValid 核验 activeRun、原生代次、取消状态、连接、释放标记、WindowProxy 及原文档，再核对原生当前会话 ID。普通共享对象也用这一判断。未改变 MVU 专用发布逻辑。

- eventEmit 保持 async，eventEmitAndWait 直接返回底层结果。两者在进入共享源之前检查，已失效调用沿用 disposed 的空返回。有效时保持原派发顺序和等待方式。
- eventOn、eventOnce、eventMakeFirst、eventMakeLast 拒绝失效注册，返回可安全调用的空 stop。监听快照执行时再次判断。已由有效发送者开始的派发不会被整体撤回。
- stop、eventRemoveListener、eventClearEvent、eventClearListener、eventClearAll 和 dispose 只操作该实例保存的包装器，保留退出清理能力。没有重建或清空共享 EventSource。

## R02 所有权契约与兼容性代价

宿主直接赋值、存活帧和失效帧经 parent 赋值在 setter 中有相同接收者。不能从 this、值或原所有者状态反推出调用者。可靠的发布者身份来自安装时绑定的 initializeGlobal 闭包。显式替换描述符用于改变所有权，不能用来认证调用者。

| 状态 | 行为 |
|---|---|
| 首位发布者当前有效，未发生帧间转移 | 保留直接赋值转普通宿主数据属性，包括同值赋值。此兼容行为对能访问 parent 的脚本也可用 |
| 所有者已失效且描述符尚在，或同名发布已在帧之间转移 | 对来源不明的直接赋值抛 TypeError。宿主及有效帧也会被拒绝。原候选静默丢写或允许被取代者夺回。宿主缓存只在写成功后更新 |
| 当前所有者重复发布 | 可更新值，保留该发布链的撤权记录 |
| 另一有效帧通过绑定接口接管 | 更新 getter、setter 与所有权，WeakSet 记录被取代的发布者，禁止其在本链内回抢。原持有者退出不影响新值。该链删除后不永久占用名称 |
| 普通宿主数据、外部替换的访问器 | 帧发布不能覆盖。清理要求宿主、名称、owner、getter、setter 和属性标志仍匹配。旧 setter 不再有权写入 |

宿主需要在歧义窗口接管时，使用标准属性操作。仅在宿主已确认要接管该可配置共享项时执行，不能对任意全局属性批量执行。

```js
Object.defineProperty(window, name, {
    configurable: true, enumerable: true, writable: true, value,
});
// 如已有等待者，用宿主现有接口发出初始化通知并更新宿主缓存
TavernHelper.initializeGlobal(name, value);
```

直接替换描述符自身不发初始化事件。失败的原始赋值不会自动重放。未新增可经 parent 调用的特权函数。**限制**：同源代码能直接使用 defineProperty、删除属性或写普通可写数据属性，也能使用未发生转移的有效 setter。本修订保证绑定 API、旧描述符和受管清理的生命周期，无法阻止有任意宿主访问权的脚本绕过它们。若要求认证所有直接写入，需另行设计隔离边界。

## R03 发布与等待

[JS-Slash-Runner global.ts](https://github.com/N0VI028/JS-Slash-Runner/blob/c73b9b497d46eaa704b95159f20a9c4cea611667/src/function/global.ts#L18-L62) 使用 _.has 与初始化事件，在子窗口安装动态 getter。对照文件 Git blob 为 a66a19c5ba92bf0188890aabcb363e353702590f。SillyTavern 的事件源与助手的对象 API 分属不同层。

R2 用自有属性存在性加受管所有者有效性判断，内部私有 Symbol 表示未发布。有效 undefined 能立即或经通知完成等待，重复等待不挂监听。失效 getter 尚未清除时不算已发布。保持本项目平面名称、动态读取、返回实际值的 Promise、同名等待复用、30 秒超时与消费者退出取消。发布者退出不取消其他消费者对未来发布的等待。undefined、取消与超时的返回值相同，测试另查完成时序、子帧属性与监听数。未扩展为上游深路径或改变 Mvu 专用流程。

## 确定性对照

用 git archive 导出固定审查基线的生产资源，只放入同一份新增测试。Node 使用抽取的生产运行时和实际 shim，DOM 与原生绑定由夹具提供。原候选 1/10，R2 10/10。

| 项 | 固定原候选 | R2 |
|---|---|---|
| R01 代次、会话、换文档、移除 | 分别收到旧事件 3、4，各多注册 4 项 | 均为零。有效监听异步等待、一次性接收和新帧发送正常 |
| R02 退出窗口 | 原始写入没有报错，清理后没有属性 | 明确拒绝。显式接管后通知等待者，旧 setter、迟到发布和清理不影响 2 |
| R02 帧间接管 | A 覆盖了 B 的 5，得到 6 | 保留 5，拒绝旧帧直接回写。普通数据与外部 getter 保留 |
| R03 先发布、后发布 | 两次都跨过下一任务仍未完成 | 两种顺序均完成，重复等待无残留，转移后读取 42 |
| R03 失效 getter 防误判 | 原来即通过 | 保持通过，消费者释放后监听归零 |

复跑命令在仓库根执行。before.log 和 after.log 为同一组断言。负对照预期非零退出。

```sh
t=tools/st-runtime
base=$(mktemp -d)
git archive 4e76afa16eb356ae1a578c1c73d58fcf6899fdb5 app/src/main/assets/st-runtime "$t/chat-lifecycle.test.mjs" | tar -x -C "$base"
cp "$t/chat-lifecycle.test.mjs" "$base/$t/"
node --test --test-name-pattern='^R0[123] ' "$base/$t/chat-lifecycle.test.mjs"
node --test --test-name-pattern='^R0[123] ' "$t/chat-lifecycle.test.mjs"
node --test "$t"/*.test.mjs "$t"/hd4f2/draft.cjs "$t"/f06/*.test.mjs
node --test "$t"/hd4f1/browser.cjs
```

## 验证分级与复审重点

| 级别 | 结果 |
|---|---|
| 实际执行 | Node 24.22.3 定向 10/10，包含在运行时回归 199/199 内。含静态接线用例，不能据此推断原生行为 |
| 模拟环境执行 | Chromium 156.0.8078.79 最终源码 35/35。真实 iframe、生产资源、本地 MVU、合成卡及替身原生桥。移除后同步尝试两种发送和一次性注册，观察到事件序列 [1,6]、新增注册 0、undefined 别名存在、显式接管后值 4、旧发布清除 |
| 独立对照执行 | 沿用上一轮合成探针 3 轮隔离及 1 项固定 JSR 对照，共 4/4。各正向套件均无跳过、取消或失败 |
| 静态检查 | 3 个生产文件和 2 个测试文件 node --check 成功。基线生产文件 Git blob 与负对照一致，测试只追加，原内容未改 |
| 独立编译及 JVM 执行 | Kotlin K2JVMCompiler 目标 JVM 11 编译成功，JUnit 4.13.2 共 88/88。覆盖 TavernEvents、GenerationHooks、RuntimeBinding、TavernMessageData、DynamicPrompts、ConversationSession、ConversationSessionDraft。未修改 Kotlin |
| 未执行 | 全工程 Gradle、APK 构建签名安装、Android 仪器测试、私人角色卡及第三方扩展全集。没有手动触发工作流、Tag 或 Release |

Android 真机待验。用合成脚本在 WebView 复测移除当轮双发送、换文档、A→B→A、接管后释放、先等后发 undefined 及 MVU 启动。核对原生代次和会话读取时序、是否有重复通知、控制台异常及监听残留。不能推断 MyGO 两版全面兼容。跨 WebView、面板通知身份校验、F14.1b、F15/F16、F19/F20、F21、思考过程和脚本管理均未改动。

推送前检查 6 个现有工作流。分支 push 仅匹配 master、mingli、huadeng 和 review/hd-4e，发布匹配 v* 标签，其余入口为手动、定时或 issue。推送前 59 个远端分支与开工快照相同。交付附件另列开发记录自身 SHA、推送后全分支及工作流核验。
