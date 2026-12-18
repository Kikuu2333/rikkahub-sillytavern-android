# HD-P2C · 优化 Release

只在 test/hd-p2-release 手动运行 mvu-debug.yml，stage 为 HD-P2C，目标为 `:app:assembleRelease -PhdP2Release=true`。候选 [HD-P2B](HD_P2B.md) 为 `f2e25dd509d728ab562bc50d713f2425980c68aa`。仅继承 HD-G4A 的专用构建文件、测试证书指纹和验证工具，保持正式安全检查。测试证书可能无法使用官方加密插件。

对照 HD-G4A Run 50316680186 的 Artifact 17238007000。验证旧 APK 摘要、两端签名、Manifest、Room 与存储标记、源码树、优化产物、资源、桥及本轮视口诊断。只有全部通过才上传 APK。实际构建提交、时间、签名和核验输出见 source.log、signer.log、apk-verification.log。覆盖安装和显示效果待人工按 HD-P2B 末节验证。
