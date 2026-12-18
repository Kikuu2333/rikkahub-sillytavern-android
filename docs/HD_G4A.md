# HD-G4A · F05 独立 Release 候选

仅在 test/hd-g4-release 手动触发 mvu-debug.yml，阶段 HD-G4A，唯一目标 `:app:assembleRelease -PhdG4Release=true`。复用 HD-P1 的构建隔离、签名和 R8 检查。关于页显示阶段、来源、构建提交及 UTC 时间。无官方口令的测试分支使用既有独立测试证书，官方加密插件兼容性不作保证。

业务与 schemas 固定为 review/hd-3a 的 9310d86d8882564f7f1a7219f7fe62b421dd5793。仅允许工作流、构建配置、证书指纹、验证脚本与本记录不同。逐文件比对 APK 资源，结合 R8 mapping 和 DEX 核查 F05 宿主、调用及五个新增 JS 接口。

强制对照 test/mvu-release 的 7e493c62cd76483f212c98c23e6e48f1cf7456f0，Run 50220831702，Artifact 17194577521，APK SHA-256 ddfcbf398ae6c15d67e2d26368735e32e2c84412c8a8dad5d1125f80174d8bf9。两版必须同包同证、3.3.2（254）、不可调试、Provider authorities 相同。检查 Room v34、数据库与设置、变量存储、浏览器登录及 Keystore 命名空间。静态验证不代表已安装或已读取旧数据。

仅上传通过全部检查的 APK。实际构建 SHA 与时间见 source.log，签名与 APK 摘要、优化及对照结果见 signer.log 和 apk-verification.log。HD-G4B 待验证同用户覆盖安装、原数据及密文、WebView 和 F05 真机行为。若系统提示卸载或删除数据则取消。
