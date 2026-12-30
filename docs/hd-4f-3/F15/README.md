# F15 只读复验

在任意目录并排放置本目录 F15、华灯 base 和 SillyTavern st。探针从源码中提取生产函数，不调用外部模型。首次准备依赖需要联网。运行用 JDK 21、Kotlin 2.4.21、Python 3.12、Node 及 bash。

```bash
git -C base rev-parse HEAD   # 0393c01f194389b06683143b9ade45ad5f4baa81
git -C st rev-parse HEAD     # ee4bd4fd7bcafc58e35bbad0df2af8b8498859e4
(cd st && node ../F15/upstream.cjs)
(cd base && node ../F15/web.cjs)
export F05_LIB="$PWD/jars" F05_OUT="$PWD/f05.jar" PROBE_OUT="$PWD/probe.jar"
(cd base && bash tools/st-runtime/f05/fetch.sh && bash tools/st-runtime/f05/compile.sh)
(cd base && python3 ../F15/run.py)
bash F15/extra.sh
```

- [上游](upstream.txt) 直接执行固定 engine.js、regexFromString、runRegexCallback 的函数体。去除模块导入导出语法，替代设置、角色、预设管理器与宏回调。仅以 Nova 替代 char 并记录回调输入，不推断上游完整宏引擎写入结果。
- [整页助手](web.txt) 执行 webui/app.js 中的显式格式化函数，数据提供器返回生产桥两类字段形状。没有 Android WebView。
- [JVM](jvm.txt) 由 run.py 在临时目录扩展仓库 F08 夹具，保留 candidate.kt.in 的原断言与 4 组 JUnit，附加 cases.kt.in。StImportCompat 取实际解析与合并函数，夹具设置 Huadeng 改为 data class 以支持 copy。F08 夹具只提供必要设置、存储和 Android 服务替身。固定档案样本另行给出绑定条件。未运行文件选择器或 Room。slash.py 提取生产命令分支、解析器、切换方法，设置提交用内存替身。未模拟权限、异步 UI、宏化命令、真实写盘。HTTP 仅指向 127.0.0.1。夹具关闭流时可有 canceled，非法表达式用例会打印 PatternSyntaxException，实际汇总 OK (27 tests)。
- [补充断言](extra.txt) 复用同一临时夹具的类，重测草稿、历史、混合部件、预设和变量。应用源码未修改。本次没有运行 Android、上游完整页面、在线提供商、真实 Swipe 手势或生产扩展。用于复验的本地路径按此页相对目录安排即可。输出端口、计时、临时名可变。

使用 `python3 F15/check.py` 检查保存结果。可把四个脚本的标准输出分别保存为 upstream.txt、web.txt、jvm.txt、extra.txt，传给 `python3 F15/check.py 输出目录` 对照。本脚本锁定本次观察，包含故障结果，不是修复后的通过标准。
