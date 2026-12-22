# HD-3B.5 · F06 动态提示词注入正式结案

依据用户真机结果、ChatGPT 对运行时日志与签名产物的独立审查，以及此前 Android 联合验收，正式接受 F06 核心功能。F01–F06 在各自已验证范围内接受，HD-3A、HD-3B 正式结案。F07–F10 待开发。下一阶段 HD-4A 以本次结案文档提交为基线，处理 F07 变量作用域，本轮未启动。

## 版本与证据

- 正式分支 fix/mvu-compat 从 `41b3d137c94f299cc9adb3aeeecc606d7f81b586` 快进至 review/hd-3b 的 `8f0ab58516a7509d483af9ff717755ad385515e8`，随后只追加本记录和[主记录](MVU_COMPAT_REPAIR.md)。[调查](HD_3B_0.md)保留旧故障，[实现与修订](HD_3B.md)记录异步隔离及宏处理。HD-3B.3 最后修正兼容镜像的提交与清理时点。
- [Android 记录](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/4b6056934fba11ce12ad42610a461b6d62dcbd18/docs/HD_3B_3.md) 对应受测提交 `fb861236966bb9bb8ef67ee389b342f4d1660eb7` 和 [Run 50778749939](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50778749939)。F06 仪器 11/11。此前 WebView、回环 HTTP/SSE 与 Room 差分核对了历史原始行、UUID、Swipe、变量与 revision、FTS 和 F04 事件。重新打开数据库连接后数据一致，未验证杀进程。
- [签名产物记录](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/ec27c48716e96e1401f34ebbb36e356d25c106d4/docs/HD_3B_4.md) 和 [B4 夹具](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/ec27c48716e96e1401f34ebbb36e356d25c106d4/build-tools/hd-p1/B4.zip) 固定在构建分支最终 HEAD。实际构建 `4692a218bdc4f6fe406a0538f88741387490cf9c`，[Run 50812748080 / APK 17443659228](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50812748080/artifacts/17443659228)，APK SHA-256 为 `d25a0c0f2247c67ed016432ec85b29a2f8e39d029c72756b09eb508339ccff5b`。
- 两个受测提交与业务候选各模块 src/main 和 app/schemas 无差异。app/src/main 树为 `964df03c5c7c42eccfa058d8354805cdbb4753b1`，schema 树为 `8f8bb9bf300ce7e5c456e9ea89d3cdff095cb0f0`。保留 [F05](HD_3A.md) 及更早修复、[HD-P2](HD_P2F.md)、[HD-U](HD_U5.md) 和固定上游。未合入测试分支、模拟器配置、测试签名或版本号覆盖。官方安全机制未变。

## 真机结果

T01 华灯 MVU 3.4.0 从 HD-U3B（256）覆盖至 HD-3B.4（257）通过。T02 既有功能检查通过。T03 B4 导入通过，脚本自动加载，无需手动启用。此结论只涉及脚本，不推断世界书条目的默认开关。

T04、T05 两轮实际提示词通过。每个有值的标记在该轮只出现一次。

|标记|第一轮|第二轮|
|---|---|---|
|B4_ALIVE|有|有|
|B4_ONCE|有|无|
|B4_PASS|有|无|
|B4_EVENT|有|无|
|B4_BOOK|有|无|
|B4_DENY|无|无|
|LIME6839|无|无|

常驻对照两轮均有效。首轮异步放行、AFTER_COMMANDS 登记和世界书命中符合预期，拒绝项与仅扫描关键词均未发送。第二轮一次性内容清除，聊天历史未出现额外注入消息。`{{char}}`、`{{user}}` 正确展开。世界书条目失效会改变 SYSTEM 前缀，夹具产生缓存前缀分叉符合预期。

**T06 日志已导出并经 ChatGPT 审查。用户补充真机确认 T06 通过，重启后聊天记录正常保留。** 本次补正未重跑 T06，不扩大其他测试的验收范围。本轮未重建 APK 或重跑大型测试。

## 观察与限制

- B4 的 module-start 和 ready 各两次，同次生成的 event staged、filter=true、filter=false 也各两次。最终标记没有重复，第二轮清理正常。仅凭日志无法判断同一登记版本是否重复求值。后续应按脚本实例、帧和登记版本独立核实。
- 切换会话时出现 `No active injection host`，调用来源和实际影响未定。3.4.0 卡内脚本管理入口疑似缺失，自动加载仍正常。
- 支持前台普通生成、重生成和续写的动态快照。扫描和插入分开，重试及工具多步复用快照，once 在认领后即使过滤拒绝、失败或取消也会消费。审批快照不跨进程恢复。动态变量宏只读，未结束的超时 filter 会使同一 JS 环境保守拒绝动态编辑，直至续体结束或文档重建。
- 不自动覆盖后台、quiet、扮演、genraw 等独立入口。无主文档凭据的 Panel、全局 triggerSlash 不借用会话，斜杠 filter 闭包未支持。真实预设组合、超限裁剪、多模态、进程重启后审批、独立 Panel UI 和全部取消窗口仍未完整验证。
- U-R01 极端长历史及低内存性能、U-R02 外置世界书预算、U-R03 备份覆盖范围、Q01 未开始会话提前持久化继续保留。Q02 续写预填正文重复在有无 F06 时一致，引入版本未定位。
- PERF-02 按钮残留、WebView 缓存高度回调归属、超长 HTML 内嵌滚动、eventOnButton、第三方脚本及正则兼容问题仍开放。本轮未处理。
