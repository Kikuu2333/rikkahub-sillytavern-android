# HD-P2C · 优化 Release

只在 test/hd-p2-release 手动运行 mvu-debug.yml，stage 为 HD-P2C，目标为 `:app:assembleRelease -PhdP2Release=true`。候选 [HD-P2B](HD_P2B.md) 为 `f2e25dd509d728ab562bc50d713f2425980c68aa`。仅继承 HD-G4A 的专用构建文件、测试证书指纹和验证工具，保持正式安全检查。测试证书可能无法使用官方加密插件。

对照 HD-G4A Run 50316680186 的 Artifact 17238007000。验证旧 APK 摘要、两端签名、Manifest、Room 与存储标记、源码树、优化产物、资源、桥及本轮视口诊断。只有全部通过才上传 APK。实际构建提交、时间、签名和核验输出见 source.log、signer.log、apk-verification.log。覆盖安装和显示效果待人工按 HD-P2B 末节验证。

## 实际结果

[Run 50344844329](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50344844329) · [Job 155306625470](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50344844329/job/155306625470) 成功。[APK 归档 17249339769](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50344844329/artifacts/17249339769) · [核验日志 17250445589](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50344844329/artifacts/17250445589)。

- 关于页 HD-P2C Release，来源为上述候选，实际构建 `a4c37f78e4e7c66efb1b9aa8dd9c162f036c77ff`，UTC `2026-12-18T17:03:15Z`。本次追加结果仅修改本文件。两分支 app/src/main 树为 `58753953d79784204bae290c3348e7d496f17017`。
- 华灯 MVU 3.3.2（254），`me.rerere.rikkahub.huadeng.debug`，min 26、target 37、arm64-v8a、debuggable=false。已重新下载归档并解压核对唯一文件 app-release.apk，118793176 字节，SHA-256 `047853546836710667ab2fde896576a0f50136cba9d5c1e37dd769ab1e658e10`，与签名后 CI 输出一致。新旧包均为单签名，v2/v3 验证通过，证书 SHA-256 `6247e10e1094084090c4b7f8cd5285cfc3815d602cae9b18266fc6543d113774`。
- CI 取实际旧包，SHA-256 `9fad1b66fbeb35a10087cb7400b84d638d42bfc1d290ac9d57fc1b4548bd24d7`。包名和版本、全部 7 项 Provider authorities、sharedUserId 缺省及设备保护存储和直接启动标志一致。Room schema 34、identityHash `22de108f89f9fcd4880cc27f032991cf`，两包均含该标识、rikka_hub、变量文件、设置、插件、登录库及 AndroidKeyStore 标记，对应存储源码相同。静态覆盖安装条件通过。未经实际安装或解密验证。
- Release R8 mapping 271556762 字节，baseline.prof / baseline.profm 分别 19668 / 894 字节。st-runtime 428 项逐字节一致。DEX 桥方法及 F05 调用断言通过。对照 G4A 的 main 源码差异仅为候选两处面板文件，复核 classes3.dex 同时含视口写入与 P2B 诊断标记。此证据不代替实际屏幕几何测试。保留 [HD-P2B 单次日志验收方案](HD_P2B.md)，等待独立审查后再进行真机验收。
