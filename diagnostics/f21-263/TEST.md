# 华灯 MVU 263 一次集中验收

仅限原 262 测试版。请在同一设备、相同刷新率和省电设置下进行，先备份。无需卸载、清数据、重新配置 API 或重导私人卡。用一份合成会话，不要发送给模型。

## 更新前后

1. 从本预发布下载 SHA256SUMS、diagnostics.zip 和文件名以 release-263.apk 结尾的唯一用户包。Windows 在空目录执行以下 PowerShell 命令。核验通过后解压，打开 TEST.md。无需把 Instrumentation.zip 传到手机。

~~~powershell
$ErrorActionPreference = 'Stop'
foreach ($file in 'diagnostics.zip','HD-4F.3-F21-C-R2-1-release-263.apk') {
  $hash=(Get-FileHash -Algorithm SHA256 $file).Hash.ToLower()
  if ((Get-Content SHA256SUMS) -cnotcontains "$hash  $file") { throw "摘要不匹配 $file" }
}
Expand-Archive diagnostics.zip -DestinationPath F21
adb devices
adb shell dumpsys package me.rerere.rikkahub.huadeng.debug | Select-String 'versionCode=|versionName='
adb shell getprop ro.product.cpu.abilist
~~~

2. 只连一台已授权的设备。确认包名如上、3.4.0、262、支持 arm64-v8a。如果安装来源不确定，可用 adb shell pm path 查出 base.apk，adb pull 到本地私有目录后核对 SHA-256 为 bb70dd3dd8dda42ddc70fbeca632b0fd39f6a395fe8ec4d5c88988621c04ac28。包不匹配请停下。
3. 只需导入一次新版 F21.json，创建空白测试聊天。沿用原 A/B 面板，新增的控件都在 B。可在 262 先导入，再直接沿用此会话。若已更新，跳过 262 对照，**不要降级**。在 B 收起长文后点一次追加 12 层，确认 12/12 后回到面板，给聊天列表留出滚动空间。不要重复追加。
4. 先在 262 做下面的性能对照。之后仅通过系统“更新”或下列命令安装一次。若报签名、降级、解析或安装冲突，立即停止。检查版本码变为 263、原聊天、分支、附件、设置与登录状态均保留。
~~~powershell
adb install -r .\HD-4F.3-F21-C-R2-1-release-263.apk
adb shell dumpsys package me.rerere.rikkahub.huadeng.debug | Select-String 'versionCode=|versionName='
~~~

## 统一采集与性能对照

电脑进入 F21 目录，Python 3 和 adb 在 PATH 中。打开合成会话前运行一次 `py -3 collect.py`，进入后点“采样”，完成后按 Ctrl+C。每版各一份。仅写入本地白名单事件，零条时标记日志缺失，仍可做目测，不发送原始 logcat。另开窗口在每版测量前后运行 `py -3 collect.py --stats`，只追加版本、时间和数值至 F21-stats.txt。

每版预热一次。依次在普通长对话上下滑 30 秒，B 长文与黄框交替滑 60 秒，离场返回 5 次，再连续 3 分钟交替两面板。记录普通聊天流畅度、长文及内滚跟手程度、首次加载、首帧闪白或高度跳动、末段卡顿和多面板内存趋势。可在本机观察私人聊天，采集时只打开合成卡。gfxinfo 为进程累计统计，同一进程可用前后 janky 增量除以 frames 增量。进程重启、计数回退、分母为零或 NA 时留空。P95 为累计值，PSS 和主进程 CPU 为快照，不能代表全部 WebView 渲染负载。别将桌面结果当手机帧率。

## 263 单次流程

先竖屏，黄框初始 auto，屏障 auto。标记每项通过、失败或未测，失败只记编号、方向、边界和表现。黄框 IN 01–24，框外 B 01–120 为文档，外层 00–02 和追加楼层为聊天。拖动时同时观察相邻标记，区分网页、内框和列表。

|编号|操作及观察|
|---|---|
|C01|B 点长文，从框外连续慢拖、快甩，再在惯性中同向按下。编号连续，减速自然，未抵边时列表稳定。|
|C02|黄框中段双向拖，只有 IN 变化。切 pan-up 由手指下移起步，pan-down 由上移起步，分别试反向起步和合法起步后不抬手反向。禁止起步时观察聊天接手。每次切换后重新落指，最后复原 auto。|
|C03|收起长文，黄框到顶继续下拉，无网页余量时聊天接手。快慢各一次。|
|C04|黄框到底继续上推，再展开长文从黄框边界重新起步，观察根文档。切屏障 contain 后再试，观察是否越过黄框滚根，恢复 auto。|
|C05|框外文档顶部下拉，看前面的消息。|
|C06|文档底部上推，看后续楼层。把黄框回到中段，点“下次拖动写到底”，在框内上推，记下是否取消、是否双滚或持续停滞。抬手重试应恢复。|
|C07|C03–C06 交接后不抬手反向，网页有余量时恢复。连续快甩并立刻再按，观察有无双重消费或误锁。|
|C08|A 折叠后拖空白，列表跟手。快速抬手无延迟跳跃，普通消息惯性正常。|
|C09|点计数每次只增一，拖过按钮不误点。|
|C10|长按中英及双向文本，拖两个选择柄跨行，复制，核对菜单、选区与内容。选区外仍能滚，折叠后恢复。|
|C11|只输入测试字，收键盘，开关弹窗，检查焦点与滚动。|
|C12|横条左右到两端，再双指接触后抬起，单指恢复。退后台返回复查。|
|C13|A 展开和延迟资源、B 抵边与惯性交替，状态互不干扰。|
|C14|滚至 12/12 后返回，观察首帧和第一拖。横屏重测长文、黄框与缓存，转回竖屏。重载后旧动作不应重放。|
|C15|独立全屏滚动及输入后返回，内联高度、列表与另一面板正常。|

只需反馈机型、Android/WebView 版本、编号及简短结论。日志先自行检查，勿上传原始日志、私人聊天、角色卡、密钥或设备标识。脚本没有上传功能。

## 可选独立测试

Instrumentation.zip 仅供测试，核对外层 SHA256SUMS 后在电脑新目录解压。用单台空闲测试设备或独立模拟器，解锁保持亮屏，不触摸，运行 `py -3 run-tests.py`。脚本只安装 me.rerere.rikkahub.f21probe 和其 .test，已存在时停止。使用同源 PanelTouchTest 和真实 Compose/WebView，结果仅存本地 results.txt。无需把普通 Debug 应用装到 262/263 上。隔离宿主不覆盖完整 App 的缓存、升级与全屏验收。
