# 跳字示例与离线测量

四个 Java 入口只用于开发和验证，编译目录独立于模组。使用 JDK 21，从仓库根目录执行。示例使用编辑器的 `TitleEditorPanel`、`TitleWorkspace.insert`、`TitlePaint`、`TitleAnimation` 和 `TitleArchive.write`。导出只接受新文件。原稿文件名使用随机 ID，ZIP 有时间戳，重做时比较工程字段、共享关系和 PNG 内容。

```powershell
$env:JAVA_TOOL_OPTIONS='-Djava.io.tmpdir=L:\cs\agent-compat\work'
.\gradlew.bat :1.20.4:build --offline --no-daemon
$dir = "L:\cs\agent-compat\work\coast-$(Get-Date -Format yyyyMMdd-HHmmss)"
New-Item -ItemType Directory -Path $dir | Out-Null
$gson = (Get-ChildItem '.gradle-home\caches\modules-2\files-2.1\com.google.code.gson\gson\2.10.1' -Filter 'gson-2.10.1.jar' -Recurse | Select-Object -First 1).FullName
$classes = "versions\1.20.4\build\classes\java\main;$gson"
$tools = Get-ChildItem tools/title-editor -Filter '*.java'
javac --release 17 -encoding UTF-8 -cp $classes -d $dir $tools.FullName
java -cp "$dir;$classes" areahint.titleeditor.CoastalExamples $dir "$dir\exports"
java -Xms384m -Xmx384m -XX:+UseSerialGC -cp "$dir;$classes" areahint.titleeditor.TitleFrameBench $dir
java -Xms384m -Xmx384m -XX:+UseSerialGC -cp "$dir;$classes" areahint.titleeditor.S8SequenceBench S8
java -Xms256m -Xmx256m -cp "$dir;$classes" areahint.font.AtlasBench
```

- 如果本机使用其他 Gradle 缓存，将 `$gson` 指向缓存中相同的二进制 JAR。
- 对比 S7 时，将 `git archive 1c9c2ca src/main/java/areahint/titleeditor src/main/java/areahint/font` 输出解包至独立临时目录，用同一 `$classes` 编译旧版两包，并把旧类目录置于运行时类路径最前。不要切换当前工作区。
- `TitleFrameBench` 的四路并行在同一时刻开始，交替使用两帧原稿。每帧检查 256 个图片片段和 3072 个可见字符。`rev` 统计回调观察到的图集页版本变化次数，不读取 GPU 计时。浅层和深链的输出校验和应各自保持一致。
- `S8SequenceBench` 用无声回调检查 64 个活动片段的调度与停止，另测 128 层排版前求值和 24 帧冷、热缓存。
- `AtlasBench` 对比静止与移动纹理在高重复率下的开销、改写矩形数和回退情况。
- 本机数据与采样条件见[验收报告](../../docs/plans/2026-12-25-area-title-editor-s8.md)。实机用例另见[运行说明](../ingame-tests/README.md)。
