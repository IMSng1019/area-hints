# Areas Hint 实机回归

从仓库根目录运行。脚本为每个目标加载待测发布 JAR，在独立 MC 实例中创建 `IngameTest` 世界，按玩家入口执行指令、录点、移动、打开界面，并核对存档、客户端状态、权限或实际画面。测试用的 Java Mod 由脚本临时编译，仅放入本轮实例。

## 第一次运行

需要 Python 3.11 或更新版本、用于编译驱动的 JDK，以及所选游戏目标的 Java。脚本会查找常见 JDK 目录，也可以通过 `INGAME_JAVA_8`、`INGAME_JAVA_17`、`INGAME_JAVA_21`、`INGAME_JAVA_25` 指定各自的 Java 可执行文件或安装目录。游戏窗口需要可用的图形环境。

```powershell
python -m venv .deps/ingame-test-venv
.\.deps\ingame-test-venv\Scripts\python.exe -m pip install -r tools/ingame-tests/requirements.txt
$testPython = '.\.deps\ingame-test-venv\Scripts\python.exe'
& $testPython tools/ingame-tests/run.py --list-targets
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --list-cases
```

按改动选择实机用例。例如，验证小地图域名名称随缩放切换，可运行下面的单项测试。示例使用已有启动器目录 `L:\cs`。其他机器可改为含 `versions`、`libraries` 和 `assets` 的游戏根目录，或设置 `INGAME_MINECRAFT_DIR`。

```powershell
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --minecraft-dir L:\cs --build --provision --case integration.xaero.minimap-levels
```

`--provision` 在测试缓存中安装缺少的游戏、加载器及匹配的联动依赖。已接受 Minecraft EULA 时可用 `--accept-eula` 启动本机测试服，该选项只在本轮服务器副本中写入 `eula=true`。已有测试服模板也可以直接使用自己的 EULA 配置。启动器里的存档、模组目录和登录账户无需改动。

## 常用任务

```powershell
# 核对所有已支持的实际游戏版本，选择已有产物及环境
& $testPython tools/ingame-tests/run.py --all --no-build --minecraft-dir L:\cs

# 用本轮构建的 JAR 复测全部联动，包括独立服权限和地图标记
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --minecraft-dir L:\cs --no-build --provision --accept-eula --case 'integration.*'

# 在所有 Forge 目标上执行注册清单对账
& $testPython tools/ingame-tests/run.py --loader forge --minecraft-dir L:\cs --case commands.inventory
```

- 默认运行所选目标的全部适用用例。`--case` 可重复指定，复测特定失败项。`--profile core`、`--profile integrations`、`--profile vulkan` 可按环境筛选。Sodium 与 VulkanMod 分开启动。
- GUI 与标题位置用例默认在 `960x540@2`、`1280x960@3` 和 `1280x720@3` 各跑一次。这里的数值是窗口宽、高和 GUI 缩放。第三种配置覆盖紧凑布局，能检查列表底部是否遮挡“完成”按钮。其余用例在首个窗口运行一次。重复传入 `--display` 可指定要验收的窗口，缩放 `0` 使用游戏自动选择的比例。报告会核对实际窗口、帧缓冲和有效缩放。
- `--mc` 填真实运行的游戏版本。例如 Fabric 1.20.5 会定位到 1.20.6 基线产物，再在 1.20.5 客户端里验证。可以用 `--jar` 给单个目标指定历史发布包。
- 通过 `--mods <目录>` 提供自己要验证的第三方模组版本和依赖。可按 `fabric-1.20.4` 等目标名建立子目录，里面直接放 JAR。遇到同一目录有多个匹配版本时，程序会列出文件名。运行时依赖来自真实加载清单。缺少适用依赖会记录为未运行。
- 通过 `--servers-dir` 复用多个目标的专服模板，每个子目录以 `加载器-MC版本` 命名。单个目标也可用 `--server-template <目录>`。模板可提供 `server-command.json`，例如 `["{java}", "-Xmx2G", "-jar", "fabric-server-launch.jar", "nogui"]`。脚本也能识别 `server.args` 和 Forge 的平台启动参数文件。审批和权限场景在本机回环专服中以实际玩家身份运行。
- `--cache` 控制可复用的下载目录，`--output` 控制本轮世界及报告目录。跨版本批量运行会产生多个世界、日志和截图，可以将输出放到空间充足的磁盘。

## 读报告和维护用例

终端最后输出 `report.json` 的路径。每个目标记录实际 MC、加载器版本、Java 要求、待测 JAR 的 SHA-256 与本轮用例范围。`tested_jar` 指向本轮保留的成品副本，各个窗口配置和独立服都使用同一份文件。`command_coverage` 列出该目标预期、实际发送和已通过行为断言的命令分支数量，以及仍未验证的路径。只运行注册清单对账时，行为验证数为零。每项用例记录通过、断言失败或未运行及原因。明确不适用的版本联动有单独说明。断言失败、适用功能未运行或游戏异常退出时，命令返回非零退出码。

每个环境下的 `results.json` 会在用例结束后更新。`client.log`、`game/logs/latest.log`、`game/ingame-test/steps.jsonl` 记录游戏和驱动活动，`game/ingame-test/evidence/` 保存截图，独立服控制台记录在 `server/console.log`。

专服会先接纳装有发布包的测试玩家，再用另一份缺少模组的同版本客户端连接并核对模组自身的拒绝说明。对应日志保存在该环境的 `guest/guest.log` 中。`gameplay.altitude-log` 验证跨出高度范围后的维度提示和域名进出日志，`network.sync` 验证服务端新增、重载域名以后客户端能显示正确标题。

## 查看界面和域名弹出位置

单独复测域名跳字编辑器时，在非经典版客户端运行下面的命令。用例会先试播、暂停、切换全屏示例，在第 70、110 和 116 刻截图，再分别检查取消和应用后的配置、重开后的草稿，以及旧字号指令对时间轴的影响。最后在真实跨域名后检查超过 4 秒的标题、两行副字幕和淡出画面。

Fabric 1.20.4 和 26.3 的 OpenGL 用例还会在进入编辑器前保留游戏原帧。切换到示例文字后选择实时背景，隐藏全屏控件，核对左上方地面纹理及与原帧的平均亮度差。1.20.4 另检查冻结帧，26.3 检查无法同步采集时能否改选棋盘格。实测值见报告中的 `visual.sceneDifferences`。

```powershell
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --no-build --minecraft-dir L:\cs --cache L:\cs\agent-compat\cache --output L:\cs\agent-compat\runs --case gui.title-editor
```

用 `--case gui.title-pointer` 检查跳字时间轴。脚本右击标尺添加标记，拖到第 28 刻，再用剃刀和右键把主行分成三段。删除首段，框选后两段并微移、撤销、重做，在第一段留下两个位置关键帧。报告保留片段菜单、选框与插值菜单截图。应用后核对原素材时刻、片段边界、标记和未改的副字幕。

用 `--case gui.title-workflow` 检查从输入到保存的完整操作。通过 Tab 连续改三段时长，右击轨名命名，用放大镜搜索并定位。按 I、O 设第 10 和 22 刻，循环时检查播放头始终在 500–1100 毫秒之间并发生回绕。首次命名后原地保存，再复制、筛选、重开并应用，核对生效工程与磁盘文件相同。报告记录轨道查找、试播区间和工程筛选画面及 `rangeSamplesMs`。

用 `--case gui.title-tools` 检查调色和输入。用例使用独立客户端，通过模组指令切换到简体中文。F1 打开速查，滚轮缩放、中键平移、右键选择内容。画对称图案并取色，再测试未保存确认。第 10 和 30 刻分别设为 `#FF3355`、`#33DDFF`，用 J / K 跳转，取消中间试色。检查预览插值和实际 HUD 末色，另检查色板暗区没有底层文字。报告的 `visual.exported` 指向本轮导出的《暮潮》。

用 `--case gui.title-recolor` 在全新客户端导入[已保存的《暮潮》](../../docs/area-title-tools/暮潮.areahints)。接收端以自己的域名“青石渡口北岸”预览，收藏新色、放大查看，改名为“新岸”后重新导出。脚本逐字段比对两个包，允许改动工程名和第二个颜色关键帧。对照原预览、改色后预览及实播笔画像素数，核实本地色板没有进入工程。

用 `--case gui.title-advanced` 从空白界面创建《星港》。脚本通过真实控件编辑三色渐变、切换预设、收藏、撤销和重做，按 U 过滤属性，跨行框选四点、拉伸并按 F9 缓动。随后在同一图层画三个形状，挖空、填色并建立两级链接。导出工程和应用后配置须一致。报告保留渐变编辑、渐变库、框选结果、路径、源时间轴、全屏预览和 HUD 截图。

用 `--case gui.title-interchange` 从[晨岬.svg](../../docs/area-title-interchange/晨岬.svg)制作跳字。独立实例通过游戏投递入口导入 SVG，微调一个节点并撤销，导出独立 SVG，检查 13 条路径、渐变和蒙版。标题颜色和不透明度分别打点。在 **联合** 页用鼠标跨两个视觉片段框选四点，修改跨度并按 F9，检查归档中的时刻、类型和外部附件。截图状态涵盖不透明度曲线、矢量编辑、SVG 导出、联合页、预览和 HUD。

用 `--case gui.title-interchange-import` 检查接收端。全新实例先读取[导出的 SVG](../../docs/area-title-interchange/晨岬-导出.svg)，再次导出的字节必须一致。再导入[晨岬.areahints](../../docs/area-title-interchange/晨岬.areahints)，把跨片段选择整体平移 200 毫秒，撤销、重做后另存。与原包比对，允许更改名称和四个时刻。两个用例均对照实际域名跳字与预览中太阳、波浪和中央字的像素掩码，图标只取完全匹配的实色，文字每通道容差为 3。

```powershell
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --no-build --minecraft-dir L:\cs --cache L:\cs\agent-compat\cache --output L:\cs\agent-compat\runs --case gui.title-interchange --case gui.title-interchange-import --display 1280x720@3
```

用 `--case gui.title-advanced-import` 在独立客户端导入[已保存的《星港》](../../docs/area-title-advanced/星港.areahints)。新域名为“青石渡”。根据星芯实际位置反算工作区坐标，右击花饰外接框的空角应打开视图，右击星芯应打开组件属性。只调整第二层组件的倍率，检查两侧金色星芯同时放大，撤销和重做后各自回到对应画面。另存“潮汐”，除工程名与倍率外所有字段应保持不变。两个用例可独立执行，接收端使用仓库里的文件。

两种用例都检查三处标题笔画以及两侧星芯的像素位置。半透明边缘会混入不同的预览底色和天空色，星芯仅取每通道偏差不超过 1 的区域。标题中间色只在首尾笔画之间计数，避免误把浅色花环算作标题。报告的 `maskSha256` 来自四张按位置排列的二值掩码。

```powershell
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --no-build --minecraft-dir L:\cs --cache L:\cs\agent-compat\cache --output L:\cs\agent-compat\runs --case gui.title-advanced --case gui.title-advanced-import --case gui.title-workspace --display 1280x720@3
```

```powershell
& $testPython tools/ingame-tests/run.py --loader forge --mc 1.20.4 --no-build --minecraft-dir L:\cs --cache L:\cs\agent-compat\cache --output L:\cs\agent-compat\runs --case gui.title-tools --case gui.title-recolor --display 1280x720@3
```

单独运行 `gui.title-editor-rules` 可验收四级域名规则。用例在隔离世界创建“望川郡 → 白鹭渡 → 旧码头 → 北门”和同级的石桥西、石桥东，从设置新建四级规则、调整图层顺序并模拟进入。应用后重新进入北门，再依次跨过同样显示为“石桥”的两处真实域名。先检查石桥西的空副字幕收起，再检查石桥东出现自己的“桥东小径”。脚本通过原版动作栏字形和青色、粉色两组像素核对全屏试播与真实 HUD 的文字、顺序和位置。报告分别保留 `title.rule-preview`、`title.rule-gate`、`title.rule-bridge` 和 `title.rule-union` 截图。

用 `--case gui.title-workspace` 复测创作页。脚本从设置新建当前等级规则，用实际鼠标事件拖动标题和片段、撤销重做、设置两个 X 关键帧和贝塞尔曲线。保存后检查工程字段，再次进入测试域名，按画布拖动距离和末关键帧偏移核对 HUD 字形。报告保留 `title.canvas`、`title.curve` 和 `title.transformed`，结束时移除本轮样式和规则。

用 `--case gui.title-typography` 复测逐字选择器。脚本从快捷页打开逐字属性，为主层独立选择 Minecraft 字体和描边，入场 10 刻、每字 4 刻。第 5 刻应只见第一个 H，第 10 刻应见两个 H，首字始终在相同位置。再以同一方案试播单字、2 字、3 字、7 字、超长域名、多语言、组合字符、颜色码、罕见字符、空副字幕和多行副字幕，核对主行边界及副行收起与分隔。保存并重开后比较首字笔画、完整预览与真实 HUD，并用夹在两个 H 之间的未分配码位和原版动作栏比对缺字表现。报告保留 `title.first-unit`、`title.all-units`、`title.combining`、`title.reopened-unit`、`title.units-hud`、`title.missing-hud` 及各样本的截图和边界。

同时指定 `--case gui.title-font --case gui.title-typography`，可在公共字体恢复默认后单独切换主层为入库的 TTF，对比切换前后的实际字形。

用 `--case gui.title-audio` 复测音轨。将 `AREA_HINT_TEST_WAV` 指向一份可用于测试的本地音频。请选 1–60 秒、最大 16 MiB 的整数 PCM WAV，支持 8–96 kHz、单声道或双声道。脚本把副本放入隔离实例，测试报告目录将保留副本和波形截图。没有指定文件或素材全静音时，用例会记录为未运行。

```powershell
$env:AREA_HINT_TEST_WAV = 'L:\cs\agent-compat\samples\title-sample.wav'
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --no-build --minecraft-dir L:\cs --cache L:\cs\agent-compat\cache --output L:\cs\agent-compat\runs --case gui.title-audio --display 1440x900@2 --display 1280x720@3
```

脚本从音符盒目录拖入竖琴音阶，导入 WAV 并拖到另一轨。按素材起音位置修剪前导静音，移回第 0 刻后调整轨道与片段音量，设置两点渐强、淡入和淡出。它检查独立试听、试播 350 ms 后的双轨混音、暂停和定位，再用 `/areahint soundlevel` 调整总音量、比对完整工程、重开并重新进入测试域名。报告中的 `sourceTrimMs` 是原音频裁去的毫秒数，`previewMix` 和 `hudMix` 记录混音器中的活动片段。截图为 `title.audio-keys`、`title.audio-paused` 和 `title.audio-hud`。用例验证游戏内的播放调度与解码，扬声器输出和设备延迟仍需另行检查。

### 跨客户端分享跳字工程

联跑 `gui.title-export` 与 `gui.title-import` 会为每个窗口分别启动发送端和接收端，创建各自的世界、工程目录和素材库。两端仅通过本轮目标目录下的 `title-share-<窗口>.areahints` 交接。请提供可用于本机分享测试的 WAV 和 TTF，选用拉丁字母 H 的外观明显区别于原版游戏字体的 TTF。脚本使用仓库图标作 PNG 原稿，报告目录会保留测试素材副本和分享包。

```powershell
$env:AREA_HINT_TEST_WAV = 'L:\cs\agent-compat\samples\title-sample.wav'
$env:AREA_HINT_TEST_TTF = 'L:\cs\agent-compat\samples\title-sample.ttf'
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --no-build --minecraft-dir L:\cs --cache L:\cs\agent-compat\cache --output L:\cs\agent-compat\runs --display 1280x720@3 --case gui.title-export --case gui.title-import
```

发送端在新工程中设置等级规则和逐字动效，加入 PNG、图层字体、组件、音符盒和带音量关键帧的 WAV，另存、复制、重命名、切换后测试未保存时返回编辑。保存副本并确认导出后，脚本逐项检查归档、素材摘要和原稿。随后用同名工程另导出一份不含 WAV 的包，再次拖入并手动重新链接，检查本机同名素材不会自动顶替、链接后不重复入库、原包和本地 HUD 配置不变。

接收端先检查空目录，再从游戏窗口拖入包，核对字体切换效果。将停留从 80 刻改为 90 刻，另存、再次导出并逐字段比对，随后应用并实际进入有副字幕的短域名、长域名及无副字幕域名。检查主行与全屏预览、两条本机副字幕与原版动作栏的笔画、空副行和双轨 PCM 活动数。报告中可对照发送端的 `archiveSha256` 和接收端的 `importedSha256`，并查看 `title.import-preview`、`title.reexport` 和三张 `title.hud-*` 截图。

要复测跨版本导入，先在源版本运行 `--case gui.title-export`。将 `AREA_HINT_TEST_PACKAGE` 设为该报告的 `visual.exported` 指向的文件，再在另一版本单独运行 `--case gui.title-import`。接收端只需界面导出的测试包。

### 绘画、截图分层与动态剪贴

`gui.title-art-export` 和 `gui.title-art-import` 使用两个独立客户端，仅在测试实例中关闭会遮挡绘画工具栏的新手教程。联跑时每种窗口配置单独交接一个包。跨版本时先运行第一条命令，将发送端报告中 `visual.exported` 的完整路径填入第二步，再运行接收端。

```powershell
$paths = @('--no-build', '--minecraft-dir', 'L:\cs', '--cache', 'L:\cs\agent-compat\cache', '--output', 'L:\cs\agent-compat\runs')
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 @paths --display 1280x720@3 --case gui.title-art-export
$env:AREA_HINT_TEST_ART_PACKAGE = 'L:\cs\agent-compat\runs\<发送端编号>\fabric-1.20.4\core-gui.title-art-export\game\areas-hint\title-exports\金叶.areahints'
& $testPython tools/ingame-tests/run.py --loader fabric --mc 26.3 @paths --display 1440x900@2 --case gui.title-art-import
```

发送端拖入本轮世界的双行 HUD 截图，从画面上的候选色块核对分层，重新框选、拆分、合并并绑定当前域名。给文字剪贴金箔后，开启横纵对称，在 32×32 原稿的左上象限画花瓣，另用蒙版隐藏叶脉。返回时间轴检查第 24 刻的暂停位置和图片层选中状态，给图片层添加 X 关键帧。导出后核对笔迹、蒙版、历史版本、所有 PNG 引用和摘要，检查原始截图没有随包导出。

接收端先检查工程和素材目录为空，采集本机“北门”和“江船候渡”的原始 HUD 作对照。导入后从图层页直接打开图片原稿，撤销、重做发送端的最后一笔蒙版，读取原稿画布的同一像素，再补画、修改蒙版、另存和重新导出。全屏预览验证文字位置不变而金箔独立移动。应用后分别跨入 `H`、`HHHHHHH` 和“北门”，检查竖横笔画、中文标题与副字幕、导入原稿与实播花饰的像素重合度。报告包含 `candidateColors`、`historyPixel`、`preview`、`moved`、`hud` 和两端分享包的摘要。

### 内置游戏预设

`gui.title-gallery-presets` 使用独立世界，从设置进入编辑器，按实际屏幕坐标选择每一套[内置游戏预设](../../docs/area-title-presets/README.md)，检查载入、另存和应用的边界。逐项比较已安装 JAR 里的原始工程、本机副本和生效快照。另拍长短街牌、无副字幕、首访和回访，检查预览与实播笔画位置。Forge 用 CPU，Fabric 和 NeoForge 用 OpenGL。无需外部字体、音频或分享包。

```powershell
$testPython = 'L:\cs\agent-compat\python\Scripts\python.exe'
$paths = @('--no-build', '--minecraft-dir', 'L:\cs', '--cache', 'L:\cs\agent-compat\cache', '--output', 'L:\cs\agent-compat\runs')
foreach ($loader in 'fabric','forge','neoforge') {
    & $testPython -B tools/ingame-tests/run.py --loader $loader --mc 1.20.4 @paths --display 1280x720@3 --case gui.title-gallery-presets
}
& $testPython -B tools/ingame-tests/run.py --loader fabric --mc 26.3 @paths --display 1440x900@2 --case gui.title-gallery-presets
& $testPython -B tools/ingame-tests/run.py --loader fabric --mc 1.20.4 @paths --display 1280x720@3 --case gui.title-gallery-presets-vulkan --provision
```

### 十二套原创工程的预览、再编辑与实播

`gui.title-gallery-export` 在同一编辑器中依次拖入 [十二份示例](../../docs/area-title-examples/)，每套都在本机域名“南渡”试播，截取入场、第 20 刻和片尾，保存后通过素材核对页导出。两端可在同一条命令内运行，脚本按目标与窗口建立独立交接目录。跨版本时，可按下面的顺序在新进程中逐次接收，第二步的目录请使用发送端报告的 `visual.exported`。

```powershell
$paths = @('--no-build', '--minecraft-dir', 'L:\cs', '--cache', 'L:\cs\agent-compat\cache', '--output', 'L:\cs\agent-compat\runs')
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 @paths --display 1280x720@3 --case gui.title-gallery-export
$env:AREA_HINT_TEST_GALLERY = 'L:\cs\agent-compat\runs\<发送端编号>\fabric-1.20.4\title-gallery-1280x720@3'
& $testPython tools/ingame-tests/run.py --loader fabric --mc 26.3 @paths --display 1440x900@2 --case gui.title-gallery-import
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 @paths --display 1280x720@3 --case gui.title-gallery-vulkan --provision
```

接收端首先检查工程、字体和素材目录为空。每套导入后，用本地实际域名按规则顺序算出首访预览应选中的样式，核对编辑器选中项，只给它增加一刻停留。在“栖霞港”试播第 20 刻，保存并再次导出。校验时允许内容相同的原稿被去重改名，按包内摘要比较所有笔迹、蒙版和历史引用。再应用到本机，先进入另一个无副字幕的地点，再返回栖霞港。十二套轮用六种无副字幕输入，含单字、长英文、跨语种混排、超长中文、组合字符和七字中文。每套都在 OpenGL、CPU 各采集两张实播图，独立核对当前后端、文字增减、动态文字的绝对坐标和笔画交并比。真实的首访记录不随草稿重置，发现提示的固定文案可以随回访变化。单独的 Vulkan 用例要求可用的 VulkanMod，每套各实播两处，回退不会计为通过。

有独立图片的样式还要验证预览和 HUD 实际占用了相应的纹理槽。报告的 `previewAtlas`、`afterApplyAtlas` 和 `hud` 下的 `atlas` 分别记录试播、应用后返回设置页和实播时的槽位。切换工程后，两组旧纹理槽均须清零。此检查只观察客户端保存的纹理对象引用。

报告中的 `visual.projects` 逐套保留导入和导出包的 SHA-256、文字边界、掩码摘要、字形评分及截图名。测试驱动只为图册用例注册额外的 HUD 计时回调。`visual.frameIntervals` 为试播或实播采样窗口中相邻回调间隔的均值、中位数、P95 和最大值，含场景绘制、游戏 40 FPS 上限和垃圾回收。堆用量为每段采样前后的整个客户端 JVM 快照，未强制回收。截图、PNG 读回与脚本轮询在采样窗口外执行。以上数据不能单独推算跳字绘制成本、显存占用或内存泄漏。

### 五种连续跨域名模式

单独运行下面的测试。它直接拖入 `01-upper.areahints`，不依赖另一个客户端的导出目录。

```powershell
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --no-build --minecraft-dir L:\cs --cache L:\cs\agent-compat\cache --output L:\cs\agent-compat\runs --display 1280x720@3 --case gui.title-gallery-crossing
```

每次从编辑器的连续模式页切换并应用，分别进入青色的 `HHHHHHH` 与粉色的 `H`。两个真实地点均没有副字幕。测试驱动只读当前后端的绑定文字、起点、时长和退场标记，脚本另从实播截图检查字形。立即替换必须重启时钟，仅替换文字必须保留起点。平滑切换将交叠调整为 1800 毫秒，在中间一帧检查前一地点的残留笔画和新地点的主行。排队时只有前一行可见，新段在此前起点加 3800 毫秒时开始。并行时核对两个标题的垂直间距。报告的 `visual.modes` 保存每种模式的编辑器画面、前后地点、队列快照和交叠证据。

### 其他界面与实播检查

```powershell
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --no-build --minecraft-dir L:\cs --cache L:\cs\agent-compat\cache --output L:\cs\agent-compat\runs --case gui.title-editor-rules
```

```powershell
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --minecraft-dir L:\cs --no-build --provision --case 'gui.*' --case 'hud.*'
```

GUI 用例通过游戏里的点击、输入、滚动和返回操作逐项核对可视指令入口，并对特定流程检查取消、确认和保存后的实际状态。入口通过说明该路径可达，报告中的 `verified_workflows` 给出另外验到结果的操作。标题用例保留稳定和淡出后的 PNG，按基线的水平居中、距顶部四分之一屏高的锚点，核对字形边界、字号和两行副字幕的位置。该预期适用于安装模组的客户端，允许字体留白及像素取整。

复测玩家的界面状态时可以使用下面的命令。默认的完整测试也包含这些用例。

```powershell
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --minecraft-dir L:\cs --no-build --provision --accept-eula --case 'gui.area-*' --case 'gui.*approval*' --case gui.description-book --case 'hud.text.*'
```

- **域名编辑与地图管理**。检查玩家在域名树中搜索空结果、恢复选择、输入重名、取消修改、保存中英混排名称并重新读取。适用的 Xaero 版本从地图中真实选取域名，验证管理向导的预填对象与取消后的正式数据。经典 Forge 从各自的原生表单检查非法等级、退出、保存确认，以及重载后的实际域名与联合域名。
- **经典菜单代际**。经典 Forge 的新版面板逐个核对 53 个入口，包括 `addarea` 的域名输入页和 `description` 的原版书本。使用 `--jar` 指定旧版 51 项菜单时，脚本按成品中的界面类型选择预期入口，校验旧表单直接保存后能否读回，并列明该包尚未提供的审批页和搜索树。
- **多人服审批**。测试玩家以普通权限提交变色申请，验证审批前、退回后、重提、批准及拒绝时的正式域名数据、可操作按钮、意见和分页历史。空待审列表在新建专服中验收。用例使用同一个真实账号轮换普通玩家与管理员权限。经典 Forge 的 `gui.classic-approval` 从绑定键面板进入本代审批页，在服务端核对申请人、版本号、处理意见和域名实际颜色。
- **域名描述书**。在正式书本界面提交空白页、写入两页中英混排文字、来回翻页、保存后重开、取消草稿和确认删除。短按绑定键读回当前域名，核对纸面笔画及存档原文。经典 Forge 在指令中录入描述，使用本代原版书本验收阅读。
- **玩家会看到的文字**。通过进出域名触发长中文标题、自动换行以及有明确换行的混排副字幕，对照当前游戏字体独立绘制的字样检查缺字、错序、遮挡和裁切。混排场景切换 Minecraft 自带的 Unicode 字体并核对字宽和实际字形。遇到原版自动调整 GUI 缩放时，`observed_viewports` 会记录启用该字体时实际使用的缩放。
- **查看操作结果**。`player_state_coverage` 按实际目标、窗口及用例列出 `verified`（状态及独立 PNG）、`unverified`（仍缺证据）和 `case_status`。点击某个页面后仍须核对相应的游戏状态、数据或真实图像。截图要能完整解码并通过尺寸校验，每个状态要有各自的文件。遗漏声明的状态会使该用例失败。某一步失败时，只要仍能核实窗口，已经验证的前序状态会保留，后续操作列为未核实。

- 总报告的 `complete` 仅在全部选定目标执行结束后设为 `true`。先查看本轮 `scope`、`result` 和每项状态。失败或缺少适用依赖的测试也会正常结束并给出原因。全部选项均不适用时，`result` 为 `not_applicable`。
- `visual_coverage` 按显示配置和用例统计。`selected_status` 对应本次选中的视觉检查，`status` 同时考虑该版本其它适用的视觉用例。`gaps` 列出失败、未运行及被筛选掉的项目。缺少本次截图、帧缓冲尺寸错误、误用其它用例截图均无法通过。
- `screen_coverage` 从待测 JAR 的实际继承关系枚举具体 Screen 类，包括内部类和对话框。每项视觉用例开始和结束时都会核对实际窗口、帧缓冲和 GUI 缩放。`coverage_gaps` 表示存在具体缺口。按尺寸查看 `layout_checked`、`observed_without_layout_check`、`not_observed`，可以定位有截图与布局断言的界面、只观察到的界面及未进入的界面。`menu_entries` 逐个核对入口与对应页面的独立截图，多条入口可以共用一个 Screen。静态存在的类也可能是占位或只在特定条件下出现。
- `suite_status` 的 `passed_for_tested_scope` 表示该目标在所列条件下通过已声明断言。`incomplete` 表示范围或证据有缺口。复用通过结果时请对应发布包 SHA、实际加载器、窗口和所测操作。新页面、其它语言或资源包、未覆盖的错误状态与视觉观感，需要相应的断言或针对性复核。
- 完整运行会把 UI/HUD 失败、配置内缺少证据的玩家状态及缺少布局验证的页面计入验收结果，进程返回非零退出码。使用 `--case` 或 `--profile` 复现单项时，可加 `--require-visual-coverage` 同时要求整套界面验收通过。每个目标的 `ui_hud_result` 给出对应结论，`passed_for_configured_checks` 的范围限于配置中的页面、路径和显示条件。

新增或修改指令时，更新 `command_coverage.py` 的预期可执行分支，并在 `cases.py`、`editing_cases.py` 或 `approval_cases.py` 中补上玩家操作和结果断言。运行时注册对账负责发现新增、缺失或改名的路径。经典 Forge 还按其旧命令分发方式逐项验证。无命令的标题切换、绑定键等行为有自己的场景。联动的适用条件、所需模组和行为断言集中在 `integrations.py`。

```powershell
& $testPython -m unittest discover -s tools/ingame-tests
& $testPython -m unittest discover -s tools/ingame-tests/tests
```
