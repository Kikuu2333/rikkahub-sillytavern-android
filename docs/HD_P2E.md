# HD-P2E Release · 首次测量修复候选

构建来源为 [HD-P2D](HD_P2D.md) `73eb8a77908593053da021a734ac7ee2bef2698e`。仅保证内嵌 AndroidView 按已确定的 Box 大小首次测量，带有限的原生和 JS 尺寸诊断。复杂面板最终呈现待独立审查与真机验收。

沿用 HD-P2C 专用工作流、签名密钥与固定证书。只在 `test/hd-p2e-release` 手动触发。核对新旧源码差异时仅放行两个面板文件及运行时只读代次属性，另外逐字比较移除该属性后的运行时文件。构建分支的生产树必须与完整候选相同。保留原 DEX 验证并增加 P2D 原生测量标记。

对照为 [HD-P2C Run 50344844329](https://github.com/Kikuu2333/rikkahub-sillytavern-android/actions/runs/50344844329/artifacts/17249339769)，提交 `a4c37f78e4e7c66efb1b9aa8dd9c162f036c77ff`，APK SHA-256 `047853546836710667ab2fde896576a0f50136cba9d5c1e37dd769ab1e658e10`。
