# 跳字示例与离线测量

这里的 Java 入口只用于开发和验证，编译目录独立于模组。使用 JDK 21，从仓库根目录执行。示例使用编辑器的 `TitleEditorPanel`、`TitleWorkspace.insert`、`TitlePaint`、`TitleAnimation` 和 `TitleArchive.write`。导出只接受新文件。原稿文件名使用随机 ID，ZIP 有时间戳，重做时比较工程字段、共享关系和 PNG 内容。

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
java -Xms384m -Xmx384m -XX:+UseSerialGC -cp "$dir;$classes" areahint.titleeditor.TitleFrameBench $dir --linked
java -Xms384m -Xmx384m -XX:+UseSerialGC -cp "$dir;$classes" areahint.titleeditor.S8SequenceBench S8
java -Xms256m -Xmx256m -cp "$dir;$classes" areahint.font.AtlasBench
java '-Djava.awt.headless=true' -cp "$dir;$classes" areahint.titleeditor.TitleVectorProbe docs/area-title-interchange/晨岬.svg $dir docs/area-title-interchange/晨岬.areahints
```

- 如果本机使用其他 Gradle 缓存，将 `$gson` 指向缓存中相同的二进制 JAR。
- `CoastalExamples.phases` 显式把展开、侧移和收拢的四个点绑定到片段开始、入场结束、退场开始和结尾。只替换受影响的独立包，再将全部 12 个文件以文件名为根目录条目重新压缩到 `Coastal-Notes.zip`。`TitleGalleryTest` 逐项比对合集和独立包，并保留一份 S8 的第 7 版横幅作固定点对照。
- 仅工程、组件、动效或音量包络包含绑定点时使用工程版本 8。固定点仍保存源时间 `ms`，绑定点另存 `anchor`、`offsetMs` 和 `ratio`。先根据片段实际三段时长确定源时刻，再映射到剪辑后的时间轴。重合点按保存顺序保留，到达该时刻后取最后一个点，缩短停留再恢复不会丢点。
- 对比 S7 时，将 `git archive 1c9c2ca src/main/java/areahint/titleeditor src/main/java/areahint/font` 输出解包至独立临时目录，用同一 `$classes` 编译旧版两包，并把旧类目录置于运行时类路径最前。不要切换当前工作区。
- `TitleFrameBench` 的四路并行在同一时刻开始，交替使用两帧原稿。每帧检查 256 个图片片段和 3072 个可见字符。`rev` 统计回调观察到的图集页版本变化次数，不读取 GPU 计时。浅层和深链的输出校验和应各自保持一致。
- 加上 `--linked` 后，每路使用 64 个双层嵌套组件实例。八份底层组件各含一层文字和一张图片。文字有 16 个色标和两个起色关键帧，输出校验和也会计入文字颜色。可见图片和字素总数不变。
- `S8SequenceBench` 用无声回调检查 64 个活动片段的调度与停止，另测 128 层排版前求值和 24 帧冷、热缓存。
- `AtlasBench` 对比静止与移动纹理在高重复率下的开销、改写矩形数和回退情况。
- `TitleVectorProbe` 从 SVG 读取路径，导出到独立临时目录，再读回并核对画稿。第三个参数可传入界面导出的《晨岬》，检查工程中的同一份矢量图及归档往返。脚本会打印本次生成的 SVG 路径。跨运行时检查可使用 [Java 8、17、21、25 共用探针](../../docs/plans/2026-12-26-area-title-editor-interchange.md#跨版本复现)。
- 本机数据与采样条件见[验收报告](../../docs/plans/2026-12-25-area-title-editor-s8.md)。实机用例另见[运行说明](../ingame-tests/README.md)。

## 维护游戏预设

模组按 `TitlePresets.IDS` 中的顺序读取 `src/main/resources/assets/areas-hint/title-presets/<id>.json`。每份文件都是独立的 `TitleDocument`，对应无外部依赖的 `.areahints` 中的 `project.json`。图形以矢量节点保存在工程正文里。添加方案时也要在每种语言中提供 `areahint.title_editor.preset_<id>`，并更新构图断言和实机取样位置。

[GamePresets.java](GamePresets.java) 使用 [ornaments](ornaments) 的 SVG 原稿生成本批工程。按上文编译后，在新的输出目录重做并对照。工具会写入同名 JSON，已在游戏内手工精修的版本请先比对差异。

```powershell
java -cp "$dir;$classes" areahint.titleeditor.GamePresets "$dir\presets"
git diff --no-index -- src/main/resources/assets/areas-hint/title-presets "$dir\presets"
.\gradlew.bat :1.20.4:test --tests 'areahint.titleeditor.TitlePreset*' --tests 'areahint.titleeditor.TitleGalleryTest' --offline
```

预设内的系统字族只用于图层，公共字体仍支持 Minecraft 和入库 TTF。带有系统字族、随屏缩放或关闭 CPU 自动底色的工程使用格式 18。所有入场延迟都绑定在入场结束之前，退场绑定在退出阶段的两端。修改三段时长或 SVG 后可用[游戏预设用例](../ingame-tests/README.md#内置游戏预设)核对。
