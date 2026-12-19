# HD-P2G Release · 会话切换调度修复候选

[HD-P2F](HD_P2F.md) 候选 `4587c27f0d1be733c536c97fdd8ba8772fbcde15`。沿用 HD-P2E 限定手动构建、固定证书和完整 Release 检查。对照旧包的七个生产文件差异逐个固定 Git blob，构建生产树必须与候选一致。保留原 DEX 核验并加入 P2F 代次与调度标记。

覆盖对照为 [HD-P2E 归档 17290562317](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50439618182/artifacts/17290562317)，[Job 155632484747](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50439618182/job/155632484747)，构建提交 `00931d00bfae1211e7dc42dea2cf3317a736f03f`，APK 118797272 字节，SHA-256 `db70388f7601a22fdfd8b84508dafd0fe277518e6e1b5d92c11692d8279591f1`。

## 2026-12-19 构建和上传成功

[下载 APK 归档](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50472136874/artifacts/17303534844) · [Run 50472136874](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50472136874) · [Job 155735408491](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50472136874/job/155735408491) · [核验日志](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50472136874/artifacts/17304002729)

一次调度成功。实际构建提交 `e28703e22c86be7f36246a697d570edfc064399b`，与 HD-P2F 的 app/src/main 树同为 `4feac1c99b5a0f1536ac425ee9e8ce9f54205317`。关于页 HD-P2G Release、来源 SHA、实际构建 SHA、时间 2026-12-19T09:43:02Z 均通过资源检查。后续只追加本记录。

- 解压后 app-release.apk 为 118805464 字节，SHA-256 `513e205e9c6ba4f4ceb49efb613d70ff4979a1c48b12ee33e118f6226b489d06`。归档为 113807264 字节，SHA-256 `c4cadee415324a642942af7bd81d43f46d21f01cfcf3139471c3fa7bbb8e680b`。重新下载后两项摘要与 CI 一致，APK 内部 CRC、关于页、Room 和 P2B/D/F 标记复核通过。
- 华灯 MVU 3.3.2（254），me.rerere.rikkahub.huadeng.debug，arm64-v8a，minSdk 26、targetSdk 37，debuggable=false。沿用 MVU_DEBUG_KEYSTORE_BASE64。新旧 APK 均单签名，v2/v3 通过，证书 SHA-256 均为 `6247e10e1094084090c4b7f8cd5285cfc3815d602cae9b18266fc6543d113774`。
- 实际 HD-P2E 旧包大小及摘要通过。包名、版本、sharedUserId、启动与存储属性一致，七个 Provider authority 集合一致，后缀为 .androidx-startup、.documents、.fileprovider、.firebaseinitprovider、.floatingx.app.init、.jlatexmathinitprovider、.mlkitinitprovider。Room 34 identityHash `22de108f89f9fcd4880cc27f032991cf`、rikka_hub、变量、插件设置、LoginVault 及 AndroidKeyStore 等标记通过。
- R8 映射 271782248 字节，baseline.prof 19696 字节、baseline.profm 891 字节。资源、原生库、优化 DEX 中的桥接接口、序列化、Room、F05 调用、P2B 视口、P2D 几何及 P2F 会话诊断通过工作流检查。
- 静态覆盖条件通过，未执行覆盖安装和真机显示验收。待独立审查后执行 [HD-P2F 一次批量复验](HD_P2F.md#诊断和一次批量复验)。重点看首次进入、单消息开场白和切换后无需滚动是否可见。缓存恢复旧高度回调仍为独立问题。
