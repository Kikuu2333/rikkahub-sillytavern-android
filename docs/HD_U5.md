# HD-U5 · 华灯 3.4.0 正式迁移结案

**HD-U 已正式接受，保留以下限制。** F01–F05 和 HD-P2B、P2D、P2F 在原验收范围内继续有效。F06、F07–F10 待开发。此前报告的阻塞判断反映对应阶段的证据，以下结论取代当时的准入建议，保留全部历史记录。

## 正式基线

|节点|提交|
|---|---|
|原上游 3.3.2（254）| `dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158` |
|固定上游 3.4.0（256）|[0833c318216e4c52def96d7cdd1acb7376bd6684](https://github.com/MiaoWuNYA/rikkahub-sillytavern-android/commit/0833c318216e4c52def96d7cdd1acb7376bd6684)|
|U2 合并| `50f4428c037510fad6dea9c01c518fe9553f5db8` |
|正式分支原 P2H| `13b315e61c533502fc975d476d227d34030471ef` |
|最后实测业务提交| `9427f347c253e43354898dd9abffd5b21d2bedc6` |
|review/hd-u2 与 fix/mvu-compat 快进落点| `bc5efce019042d1b7ae75f9d6960871dc55af860` |
|test/hd-u3a| `d99068cdfe54ffcc3feda7f04c4e8c3e49701d23` |
|test/hd-u3b-release 构建与记录| `d425dec8e9589ba45d2019044c72efef05adac79` → `9f0bfc7023de6e8c5929f873e2018c6f0576ec07` |

HD-U5 核对远端后以 ff-only 推进正式分支。P2H、固定上游及各修订均为候选祖先。正式快进后只追加本文和[开发记录](MVU_COMPAT_REPAIR.md)，本文件首次提交即 HD-U5 开发基线。可用 `git log --diff-filter=A --format=%H -- docs/HD_U5.md` 定位。

正式 app/src/main 树为 `51966419ffbe9a59221d9dd709d6cfcbf82969e5`，app/schemas 树为 `8f8bb9bf300ce7e5c456e9ea89d3cdff095cb0f0`。Room v34，identityHash `22de108f89f9fcd4880cc27f032991cf`。生产树和 schema 与候选一致。Gradle、工作流、Manifest 和原生安全配置与固定上游一致。未引入模拟器 ABI、Python 裁剪、测试包名或测试签名。两个测试分支的专用提交均未进入正式历史。

## 验收依据

- [U1](HD_U1.md) 评估后，[U2](HD_U2.md) 合入固定上游，保留 F05 Hook、后台生成及最终回复处理。严格读取历史，校验 UUID、Swipe、分页及 Unicode，拒绝以部分历史覆盖完整数据。
- [U2.1](HD_U2_1.md) 增加旧版稀疏索引确认整理、救援代次隔离和 FTS 事务回滚。[U3A](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/d99068cdfe54ffcc3feda7f04c4e8c3e49701d23/docs/HD_U3A.md) 暴露前台失败编辑污染和未知备份丢列。[U2.2](HD_U2_2.md) 改为成功提交后发布，破坏性转换前校验备份结构并保护已有待恢复任务。
- [U2.3](HD_U2_3.md) 复用严格验证的原始行摘要并缩短会话监视器持有时间。[U3A.1](HD_U3A_1.md) 通过 HistoryStamp 核对提交来源，六种旧会话覆盖在修复后均拒写，已提交行、FTS、内存和事件边界得到验证。
- [综合回归](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50602651398) 的 arm64 编译通过，[API 35 x86_64 仪器测试](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50602651398/job/156140861379) 使用生产 Room、requery 和 libsimple，37/37 通过。完整 JVM 1800 通过、1 失败（U-R02）、1 跳过（缺可选 DeepSeek 归档），综合 Run 为失败。Node 118/118、独立 Kotlin 60/60、文件 SQLite、F05 本地 HTTP/SSE 及 HD-P2 专项通过。HD-U5 只做 Git 和文档核验。
- [U3B 构建记录](https://github.com/Kikuu2333/rikkahub-sillytavern-android/blob/9f0bfc7023de6e8c5929f873e2018c6f0576ec07/docs/HD_U3B.md) 已通过独立产物审查。[Run 50609568891](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50609568891) 的 [APK 17359463983](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50609568891/artifacts/17359463983) 为华灯 MVU arm64 测试 Release，包名 `me.rerere.rikkahub.huadeng.debug`，APK SHA-256 `4af3a83d1ec3a2f82e360a341493cf35cbb546a5f45aab0059d7d94644227525`。与 P2G 同一测试证书，v2/v3 已验证，证书 SHA-256 `6247e10e1094084090c4b7f8cd5285cfc3815d602cae9b18266fc6543d113774`。正式接受源码迁移不涉及公开发布或降级保证。

## HD-U4 真机结果

依据用户操作和 ChatGPT 对 893 行运行时日志的独立核验，接受下列范围，无需补测。

|项目|结果及边界|
|---|---|
|T01|通过。从 P2G 3.3.2（254）覆盖安装至 U3B 3.4.0（256），版本正常。|
|T02|通过。原有数据保留。|
|T03|通过。历史变量和 Swipe 正常。|
|T04|通过。生成和变量更新正常。|
|T05|通过。重启后持久化正常。|
|T06|通过。复杂 HTML 开场白正常显示。|
|T07|部分验证。自制状态栏可展开，会话切换未见异常。缺少足够长的可展开历史，滚动返回后的动态展开未完整验证。|
|T08|主测试会话未见异常，真实长历史性能未验证。|
|T09|应用提示导出成功，用户未能在文件管理器中确认文件，实际产物和可恢复性未核实。|

日志确认已有 MVU 历史变量可读、测试卡变量初始化正常、复杂面板尺寸及视口修复有效。未观察到明显 P2F 异常休眠或调度拒绝，也未见明确的完整性拒写或旧快照覆盖错误。日志无法证明全部事务及持久化行为。这里的 T06 属于 U4，P2G 当时的 T06 仍记为未测试。

## 遗留事项与后续入口

- **U-R01 极端长历史。** 模拟器 1000 节点普通和混合热写中位数分别为 24.72、58.80 ms，达到准入条件。约 141.73 MiB 的极端样本热写中位数 485.45 ms，原生编辑约 6.34 秒。全量 BLOB 扫描、重复规范化、FTS 重建和冷路径开销留待独立专项。真实 arm64 长历史及低内存压力未充分验证，不再阻塞迁移。
- **U-R02 外置世界书预算。** PromptInjectionTransformerTest 的预算断言在固定上游、P2H 源码对照和候选均失败。生产注入所有命中外置条目，未按导入预算裁剪，可能增加上下文及费用。保留断言，F06 时结合 ST 扫描与动态注入契约重新评估。
- **U-R03 备份范围。** 普通本地备份不保证包含 `st_runtime/vars.json`、全部应用私有文件和 AndroidKeyStore 密钥。覆盖安装成功与隔离数据恢复测试均不能证明本次手机导出文件存在或所有备份均可恢复。
- **Q01 未开始会话提前持久化。** 用户仅查看开场白就留下历史。独立审查发现 F03 的 commitMessageData 在新会话未落库时可插入整个会话，可能由 MVU 自动初始化第 0 楼触发。P2H 已有此路径，未认定为 3.4.0 新增回归，仍待确定性复现。后续分别验证单纯查看、自动初始化、玩家发送、开场白选线或捏人及开始、脚本主动创建有效消息、玩家明确保存。不得一概禁止第 0 楼保存或自动删除既有单开场白会话。
- **渲染和脚本。** PERF-02 按钮数量再次增长。缓存回调出现 `ownerMatch=false`，用户未观察到对应显示故障。缓存所有者失效、超长 HTML 内嵌滚动性能、eventOnButton、第三方脚本及正则兼容问题均继续保留。

下一阶段 HD-3B 从正式分支 HD-U5 文档提交起步，按[开发记录](MVU_COMPAT_REPAIR.md) 的 F06 动态提示词注入条目分别评估世界书扫描和最终请求，保留 F05 Hook 边界。本轮未启动开发。
