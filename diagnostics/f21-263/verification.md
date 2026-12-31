
## 可复核证据

- [业务候选](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/e306138b659adfdd5598a195a870f2e01fe468b0) 与本次构建的 app/src/main 均为 82ad5672da82355060c0f807651f72097d1fcae2。没有改动已接受的生产源码、池、缓存、调度或 GPU 预算。
- [262 构建](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/52816037127) 的实际 APK 为 bb70dd3dd8dda42ddc70fbeca632b0fd39f6a395fe8ec4d5c88988621c04ac28。已核对公开 262 与归档 APK 的摘要。263 APK 为 afbbca4a346664c9b68e8dfdb5116848cd22c9167d14ece8240cbc79f7f6165e，119256498 字节。
- [263 归档](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/52945424941/artifacts/18321049575) SHA-256 b11fb0186f3d2764181febc050d2c5e2b250ac685602862f89f34b179b40d232。交付工作流校验归档、解压文件及上传回执的摘要。未二次打包用户 APK。
- [构建日志及 mapping](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/52945424941/artifacts/18321458922) 按 Actions 规则保留 30 天，下载可能需登录。完整 assembleRelease 包含 CMake 原生编译、minifyReleaseWithR8、stripChaquopyTests 和 packageRelease。mapping.txt 为 275361645 字节。检查优化后 DEX 的生成钩子调用、字段读写、Room、序列化和 JavascriptInterface 暴露方法。Chaquopy common 从 78.10 MB 到 59.50 MB，去除 4513 项。Web 静态文件 373、st-runtime 432、webui 4 个逐字节校验通过。
- 262 → 263 包名及签名一致，v2/v3 均验证通过。两包均通过 zipalign -c -P 16 4，27 个 arm64-v8a JNI 路径一致。详见 verification.txt 中的两套签名、Manifest 差异和库清单。Room v34 身份 22de108f89f9fcd4880cc27f032991cf 不变，schema 校验和迁移检查覆盖 33 个本地起点与 8 个上游起点。两包 DEX 包含数据库、配置及登录存储标记。这是静态更新兼容性检查，尚未在用户设备安装和打开数据库。
- [隔离包构建](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/52946408142) 通过两包签名、包名、runner 和生产脚本检查。首次设备步骤因 adb 路径失败，随后复用校验过的原始测试归档。独立包名 me.rerere.rikkahub.f21probe，测试包后缀 .test，使用同一固定测试证书，原始 PanelTouch、PanelGesture、PanelTouchTest 及脚本，未替换测试断言。用户版和测试宿主 panel-scroll.js SHA-256 均应为 21a14b3080474d3b2424ec59248cf323a1cbd62b4c32515d8d49a9f8aec81da4。

## Android 实测范围

API 35 x86_64 临时模拟器，Google WebView 124.0.6367.219。使用同一隔离包和 12 个原始方法，未改变断言。每次从空设备开始，未使用用户设备或私人数据。

- [首次运行](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/52947753664) 触发 12 项，全部因触摸注入窗口 UID 不匹配抛异常，不能据此评价滚动。
- [保持唤醒、解锁并设 720×1440、300 dpi](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/52948311407) 实测 12 项，8 通过，4 失败。PanelTouchTest.kt 第 337 行脚本写底后的严格等值为 false，尚未到用户 MOVE 断言。第 162 行同指反向后列表偏移期望 132 实际 106。第 330 行 hidden 动态屏障后 WebView 根 scrollY 期望 0 实际 26。第 350 行 RTL 长按建立选区超时，未进入拖柄断言。
- [同一配置改为 320 dpi](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/52948908163) 实测 12 项，9 通过，3 失败。第 337 行所在测试通过，尚不能确认前次失败完全由取整造成。第 162 行期望 168 实际 140，第 330 行期望 0 实际 28，第 350 行仍超时。两轮日志存在 InputDispatcher 警告，不能据此排除业务缺陷。没有把三次执行合并成通过率。

真机执行 0 项。请优先记录 C02–C07 黄框反向时列表是否回移、动态屏障下根文档是否同时移动、脚本写底后的恢复，以及 C10 RTL 长按能否选中及拖柄。模拟器覆盖隔离宿主，未证明完整 263 的升级、数据保留、缓存恢复和性能。待集中真机验收。
