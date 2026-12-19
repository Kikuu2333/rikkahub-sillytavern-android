# HD-P2E Release · 首次测量修复候选

构建来源为 [HD-P2D](HD_P2D.md) `73eb8a77908593053da021a734ac7ee2bef2698e`。仅保证内嵌 AndroidView 按已确定的 Box 大小首次测量，带有限的原生和 JS 尺寸诊断。复杂面板最终呈现待独立审查与真机验收。

沿用 HD-P2C 专用工作流、签名密钥与固定证书。只在 `test/hd-p2e-release` 手动触发。核对新旧源码差异时仅放行两个面板文件及运行时只读代次属性，另外逐字比较移除该属性后的运行时文件。构建分支的生产树必须与完整候选相同。保留原 DEX 验证并增加 P2D 原生测量标记。

对照为 [HD-P2C Run 50344844329](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50344844329/artifacts/17249339769)，提交 `a4c37f78e4e7c66efb1b9aa8dd9c162f036c77ff`，APK SHA-256 `047853546836710667ab2fde896576a0f50136cba9d5c1e37dd769ab1e658e10`。

## 2026-12-19 恢复构建成功，等待独立审查

用户恢复 Actions 后，原工作流一次调度成功。实际构建提交 [00931d00bfae1211e7dc42dea2cf3317a736f03f](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/00931d00bfae1211e7dc42dea2cf3317a736f03f)。业务来源仍为上列 HD-P2D 候选，生产树一致。关于页 HD-P2E Release、来源 SHA、构建 SHA 和时间 2026-12-19T03:48:07Z 已在资源中核对。后续只更新本记录。

[Run 50439618182](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50439618182) · [Job 155632484747](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50439618182/job/155632484747) · [下载 APK 归档](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50439618182/artifacts/17290562317) · [核验日志](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50439618182/artifacts/17291025608)

- 下载复核通过。归档 SHA-256 为 `1c4ff12561a041ade576fe6acae1f03162832401660173d05070af9cfcea27a4`。解压后 app-release.apk 为 118797272 字节，SHA-256 为 `db70388f7601a22fdfd8b84508dafd0fe277518e6e1b5d92c11692d8279591f1`，与 CI 一致。APK 内部 CRC、关于页和面板 DEX 标记另行复核通过。
- 华灯 MVU 3.3.2（254），me.rerere.rikkahub.huadeng.debug，arm64-v8a，minSdk 26、targetSdk 37，debuggable=false。单签名，v2/v3 通过，新旧包证书 SHA-256 均为 `6247e10e1094084090c4b7f8cd5285cfc3815d602cae9b18266fc6543d113774`。
- 工作流核对了实际 HD-P2C 旧包哈希。新旧包名、版本、sharedUserId、存储及启动属性一致。七个 Provider authority 集合相同，包名后缀为 .androidx-startup、.documents、.fileprovider、.firebaseinitprovider、.floatingx.app.init、.jlatexmathinitprovider、.mlkitinitprovider。Room v34 identityHash `22de108f89f9fcd4880cc27f032991cf`、rikka_hub、变量、设置及 LoginVault 标记通过。
- R8 优化及映射检查通过，baseline.prof 19699 字节，baseline.profm 895 字节。资源、原生库、DEX 桥接方法、序列化、Room、F05 优化后调用、P2B 视口与 P2D 原生尺寸标记均通过既定检查。未重跑已通过的开发回归。
- 静态覆盖安装条件通过。尚未实际覆盖安装或验证复杂面板显示。独立审查后按 [一次批量复验](HD_P2D.md#一次批量复验) 执行。

## 历史记录 · 2026-12-19 首次调度阻塞（已解除）

预定构建提交 [570444140b58d11d5395dd51aff86a9500d5ce9b](https://github.com/Kikuu2333/rikkahub-sillytavern-android/commit/570444140b58d11d5395dd51aff86a9500d5ce9b)。候选与该提交的 app/src/main 树均为 `f00fe92c3b3688d49a3116563809e3d46a132444`。本地执行工作流的来源检查通过，包含 Room schema、关键存储文件、证书固定值、候选祖先及构建变更范围。YAML 解析、Python 语法及 git diff --check 通过。

- gh workflow run 和复核零运行后的直接 dispatch 均被 GitHub 拒绝。工作流 ID 452736042，ref 为 test/hd-p2e-release，stage 为 HD-P2E。两次均为 HTTP 422，原文为 `Actions has been disabled for this repository.`。工作流元数据为 active。读取仓库 Actions permissions 返回 HTTP 403 `Resource not accessible by integration`，无法确认停用原因。未更改仓库权限、安全设置或密钥。
- 按分支和提交查询均为 0 次运行。没有 Run、Job、Android 编译、签名或上传，**没有 HD-P2E APK**。不能声明新包通过覆盖条件或 DEX 核验。
- 已下载旧 HD-P2C 归档，实际 APK 为 118793176 字节，SHA-256 与上文一致，ZIP 校验通过。二进制清单包含 me.rerere.rikkahub.huadeng.debug、3.3.2 及包名加 .fileprovider、.documents、.androidx-startup 的字符串。旧 DEX 含 Room 34 的 `22de108f89f9fcd4880cc27f032991cf`、rikka_hub、变量、设置及 LoginVault 存储标记。仅为旧包检查。
- 待仓库恢复可用的 Actions 后，在该专用分支以 stage=HD-P2E 调度 mvu-debug.yml。应按届时实际运行 SHA 记录构建。工作流要求华灯 MVU 3.3.2（254）、原包名、arm64-v8a、非调试 Release、R8、Baseline Profile、既有 MVU_DEBUG_KEYSTORE_BASE64 及固定证书 SHA-256 `6247e10e1094084090c4b7f8cd5285cfc3815d602cae9b18266fc6543d113774`。新旧签名、清单、Provider、Room、存储、关于页、业务来源与 DEX 检查仍待执行。通过并上传后再独立审查，最后按 [单次日志方案](HD_P2D.md#一次批量复验) 真机验收。
