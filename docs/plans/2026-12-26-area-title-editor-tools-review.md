# 域名跳字编辑器 · 调色与交互复核

从 `b51c861` 的 [S9～S11 验收结果](2026-12-26-area-title-editor-s9-s11-acceptance.md) 继续。按[主设计](2026-12-24-area-title-editor-design.md)中的实际创作任务复查。参考软件采用官方说明。验证对象是模组自己的编辑器、分享包和 HUD。

## 先试一份能改的工程

下载[暮潮.areahints](../area-title-tools/暮潮.areahints)，从 **设置 → 域名跳字编辑器** 拖入。在 **创作** 右击标题，或点击属性栏标题 → **内容**。把标尺定位到第 20 刻，点颜色左边的色块。此时应看到 `#9988AA`。改成喜欢的颜色，点左侧预览放大，Esc 返回调色器。确认会加入一个中间点，取消则仍只有两个点。

这份示例由 Fabric 1.20.4 的实际界面导出。主行绑定原主字幕，副行使用当前域名的副字幕。第 10 刻是 `#FF3355`，第 30 刻是 `#33DDFF`，中间按 RGB 通道线性插值。默认 Minecraft 字体、主字号 2 倍、副字号自动、静音，无外部素材。截图中的“星河渡”来自测试世界。接收者可以换成自己的域名。

![调色器与原主字幕对照预览](../area-title-tools/picker.png)

## 功能对照

已有工作区覆盖编辑动态域名常用的构图、绑定、动效、多轨声音、像素画和工程交换。复核时发现几个会打断创作的缺口，集中在取色和复用颜色、精确输入、跨轨操作、对象选择与撤销。本轮按下表补齐。完整桌面软件的功能范围仍大于模组。

| 参考和任务 | 复核前 | 本轮可实际操作 | 仍有的边界 |
| --- | --- | --- | --- |
| [PowerPoint 对象操作](https://support.microsoft.com/en-us/accessibility/powerpoint/use-keyboard-shortcuts-to-create-powerpoint-presentations) | 点选、框选、八向缩放、旋转、分布、组合和吸附 | Ctrl 拖出副本，Shift 限制方向、角点比例或 15° 旋转，Alt 暂停吸附，方向键逐像素微调，格式刷跨文字层复用 | 流式层拖出的是自由定位副本，原层仍会自动排布。格式刷保留目标层的相对位置、内容来源和动画。 |
| [Photoshop 选色](https://helpx.adobe.com/photoshop/desktop/adjust-color/choose-colors/choose-colors-in-the-color-panel.html) | 色号输入、绘画预设色、独立吸管 | 共用 HSV、RGB、十六进制色号，绘画支持 A 通道。原色还原、取样、最近用色、工程配色、个人收藏、放大预览 | 使用显示用 RGB。文字不透明度由独立属性控制。吸管读取已有背景、原稿或截图，无法取桌面其他窗口。 |
| [Photoshop 绘画和快捷键](https://helpx.adobe.com/photoshop/using/default-keyboard-shortcuts.html) | 画笔、图层、选区、蒙版、矢量路径、对称与洋葱皮 | 前后景切换、临时吸管、移动图层和组、选区加减和相交、反选、通过蒙版清除或剪贴、方向键挪节点、退出保护 | 选区基于当前层局部坐标。复制内容只在当前画稿中使用，切换工程不会携带原稿。每层仍是一条可编辑路径。 |
| [Premiere 时间轴](https://helpx.adobe.com/premiere/desktop/get-started/keyboard-shortcuts/default-keyboard-shortcuts.html) | 视觉和音频片段、修剪、滚动、波纹、拉伸、波形、音量包络 | 以鼠标指向的时刻缩放、横移、滚动轨道、前后剪辑点、单轨与跨轨分割、波纹删除、标记跳转 | Ctrl+Shift+K 只分割穿过播放头且有片段余量的未锁定轨道。原生提示音仍只支持从起点触发，精确裁切和定位使用 WAV。 |
| [After Effects 关键帧](https://helpx.adobe.com/after-effects/desktop/get-started/keyboard-shortcuts/keyboard-shortcuts-reference.html) | 数字通道、曲线、相对时间、逐字动画 | 文字色、渐变末色、描边与底色三个通道，U 筛选，J/K 跳转，F9 缓入缓出，拖调数值 | 复制和删除以当前编辑对象为单位。J/K 只访问当前通道裁切范围内的点。渐变仍以文字起色和末色两端为主。 |

**后续进展**　表格记录本轮完成时的状态。后续版本已支持多属性关键帧框选与成组拉伸、多色标渐变和收藏、同层多条路径、链接式嵌套组件。请看[《星港》操作与验证](2026-12-26-area-title-editor-advanced.md)，或直接下载[可编辑工程](../area-title-advanced/星港.areahints)。

## 操作重点

按 **F1** 或点击 **?** 查看当前页面的操作，按 1～5 切换分类，滚轮翻看。完整操作见[玩家说明](../../README.zh-CN.md#调色与常用操作)。

![紧凑创作区与图层选框](../area-title-tools/workspace.png)

- **输入优先**。首次点击覆盖原值，第二次可定位或拖选。支持 Home、End、方向键、Shift 选区、剪贴板与输入框局部撤销。固定文字和试播副字幕可用 Shift+Enter 换行。数字不完整时禁止应用，Esc 取消当前输入或拖动。仅主动按剪贴快捷键时访问系统剪贴板。
- **区分操作对象**。选中画布或轨名后方向键移动图层，Shift 使用 10 像素。Page Up / Page Down 逐刻定位。点击片段、关键帧或画布后，Ctrl+D、Ctrl+X/C/V 和 Delete 跟随当前编辑对象。M 切换标记，Ctrl+左右键跳转标记。Ctrl+K 分割所选片段，Ctrl+Shift+K 同时处理多轨，Shift+Delete 波纹删除片段。
- **调色与继承**。没有颜色关键帧时，文字旁的色块修改静态色，× 恢复域名继承。有颜色关键帧后，创作页的属性色块按播放头取色，手输的默认值仍独立保留。通过关键帧栏色块可直接编辑选中点。曲线从当前点作用到下一点，分割和改变时长沿用原有源时间映射。
- **原稿**。右键临时取色，Shift+右键取背景色，右击预设色也能设为背景色。框选、套索、魔棒用 Shift、Alt、Shift+Alt 组合选区。Ctrl+J 把选区复制到新层，V 拖移，方括号键调笔尖。选择有改动的原稿时，取消会提示继续或放弃。
- **保存范围**。最近取色只保留在当前编辑器中。主动收藏、取消收藏会单独更新本机 `title-swatches.json`，最多 64 色。损坏或未知版本文件保持只读。预览背景不随作品导出。分享容器版本仍为 1，只有使用颜色关键帧的工程、组件或动效需要内部格式 12。接收端要使用支持该格式的模组构建。

![独立画稿取色与透明通道](../area-title-tools/paint.png)

## 实现和回归定位

| 情况 | 处理 | 对应测试 |
| --- | --- | --- |
| 改停留时间按 Esc 会离开编辑器，文本无法中间修改 | 为数值、名称、文字、搜索框和色号复用带光标和选区的输入处理。字符按完整码点处理。 | `TitleInputTest`、`TitleGuideTest` |
| 1.20.4 底层文字透过调色器 | 调色页单独提交预览，停止绘制底层菜单。实机额外检查色板暗部的异常亮点。 | `TitleColorPickerTest`、`gui.title-tools` |
| 黑色或白色跳回红色，试色无法恢复继承 | 单独保留 HSV 中的色相。试色只记一次历史，取消恢复原绑定或回收临时关键帧。 | `TitleColorPickerTest`、`TitleColorAnimationTest` |
| 插值变色和描边与预览不一致的风险 | 跳字画面与时间轴共享求值。逐通道插值，不重新测量字形。字形切片的纯色缓存有界。 | `TitleTypesetTest`、`TitleColorAnimationTest` |
| Ctrl 拖出主行后额外下移 42 像素 | 从实际命中框带回排版的行偏移量，避免副本再占一行。 | `TitleWorkspaceTest` |
| 副字幕从 1500 ms 提前 250 ms 时，原来 1700 ms 的装饰到了 1200 ms | 先保存各片段的绝对起点，再按依赖顺序移动，装饰落在 1450 ms，原来 1800 ms 的音效落在 1550 ms。 | `TitleFollowTest`、`TitleNavigationTest` |
| 选区删除整层，吸管取不到变换层范围外的颜色 | 有选区时更新局部蒙版。合成取色绕开当前层的逆变换和辅助网格。 | `TitlePaintInputTest` |

![F1 分区操作速查](../area-title-tools/help.png)

## 验证结果

### 编译、单元测试与语言

按 [targets.py](../../tools/ingame-tests/targets.py) 枚举 91 个实际游戏目标和 61 个发布基线。下表中的“编译”按基线去重。编译检查覆盖全部基线，实机只覆盖下节列出的实例。

| 加载器 | 游戏目标 | 通过编译的基线 | 完整构建与测试 |
| --- | ---: | ---: | --- |
| Fabric | 33 | 21 / 21 | 1.20.4 通过 679 项，26.3 通过 360 项 |
| Forge | 35 | 25 / 25 | 1.20.4 通过 683 项。五个经典版均通过 `testClassicAreas`，1.16.5 另通过 `testClassicBrigadier` |
| NeoForge | 23 | 15 / 15 | 1.20.4 通过 683 项 |

每套 1.20.4 测试均包含 306 项跳字测试，三个加载器复用同一组用例。26.3 使用独立的现代测试集。四份 JUnit 结果均无失败、错误或跳过。实机驱动单测 87 项和兼容性探针 6 项通过。11 份语言文件各 3088 键，新增 48 键，保留原有 3040 键和值。另复核了四个实机 JAR 内的语言文件、跳字类与实际报告中的构建摘要。

基线与游戏版本对应关系沿用[版本矩阵](2026-12-25-area-title-editor-s9-s11-matrix.md)。逐基线比对 61 份共用跳字 Java 源码及顶层类、客户端屏幕入口和 Java 8、17、21、25 字节码版本。Forge 和 NeoForge 的 26.x 构建会切换输出目录，另用每个目标的 JAR 复核。

### 游戏画面与干净导入

[实机脚本](../../tools/ingame-tests/title_tool_cases.py) 调用客户端屏幕的鼠标、键盘、滚轮和文件投递入口。核对控件、磁盘工程和截图。以下编号对应本机 `L:\cs\agent-compat\runs\<编号>\report.json`。报告中未选择的模组其他功能不计为实机覆盖。

| 报告编号 | 游戏与窗口 | 用例和观测 |
| --- | --- | --- |
| `20261226-125106-07d36601` | Fabric 1.20.4 · 1280×720 @3 | `gui.title-tools`、`gui.title-workspace`、`gui.title-typography` 均通过。星河渡的中间色预览和重入末色各 1917 像素。本文截图及示例来自本次导出。 |
| `20261226-125447-28430813` | Fabric 26.3 · 1440×900 @2 | `gui.title-tools` 通过。SDL 左中右键、滚轮、J/K、F1、取色及实播，两个采样点各 852 像素。 |
| `20261226-125837-c9de0623` | Forge 1.20.4 · 1280×720 @3 | `gui.title-tools` 和 `gui.title-recolor` 均通过。星河渡各 1917 像素，接收端青石渡口北岸三次各 3447 像素。 |
| `20261226-130423-cd335efa` | NeoForge 1.20.4 · 1280×720 @3 | `gui.title-recolor` 通过。导入、改末色、放大对照、重导出及实播，三次各 3447 像素。 |
| `20261226-130817-d8716733` | NeoForge 1.20.4 · 1280×720 @3 | `gui.title-tools` 通过。两个采样点各 1917 像素。 |
| `20261226-130952-33557d60` | Fabric 26.3 · 1440×900 @2 | `gui.title-recolor` 通过。跨版本重编、导出并实播，三次各 1532 像素。 |
| `20261226-131149-8786fe0d` | Fabric 1.20.4 · 1280×720 @3 | `gui.title-recolor`、`gui.title-art-export`、`gui.title-art-import` 均通过。改色三次各 3447 像素。蒙版花饰导入时保留 164 个可见像素，重新编辑后为 176，预览与实播的花饰匹配分数均为 1。 |

七份报告共 12 项实机用例通过。四次导出的《暮潮》解包后工程字段完全一致。仓库中所附《暮潮》的 SHA-256 为 `751bc62512db369c95038b00b74aed3b41d08d5db28024f779a31a7fd2311b96`。接收端使用独立游戏目录和新的域名“青石渡口北岸”，把第二个颜色点改成 `#67E5C4`、收藏并另存“新岸”。对比导出工程，仅名称和该点的值改变。没有夹带测试世界的域名、画稿、收藏或其他配置。

### 复验过程与边界

首轮 1.20.4 的取色、保存和实播数值通过，但截图中有底层文字压在色板上。独立绘制调色页后补验色板暗部和整张截图。旧版 Forge 首次编译收藏功能时发现 1.7.10、1.8.9 使用的 Gson 需要显式 `JsonPrimitive`，已修复并复编全部基线。PowerShell 启动参数中包含点号的版本值需要整体加引号。最初未正确传递版本号的批次已重跑。

在 JDK 21.0.10 上按[离线测量说明](../../tools/title-editor/README.md)运行现有基准。256 个图片片段与 3072 个字素时，浅层和深链的 CPU 准备耗时 P95 分别为 0.276 和 0.261 ms。3072 个移动纹理实例的图集 P95 为 0.0684 ms，无回退。12×32×128 静音调度 P95 为 9 µs，64 次开始和停止匹配。该组数据只衡量本机既有负载，未测量对每个字素持续变色的最坏开销。

没有启动专服和经典 Forge 实例，没有穷举所有渲染后端、第三方字体和物理键盘布局。高频组合键、锁定、多选、裁切与拖动取消主要由共享面板测试覆盖。颜色和快捷键都在客户端工作，未改域名 JSON、服务端权限或网络协议。

### 复现

在仓库根目录执行下列 PowerShell 命令。游戏用例的准备条件和可选参数见[实机测试说明](../../tools/ingame-tests/README.md)。本轮日志位于本机 `L:\cs\agent-compat\logs\title-tools-20261226` 的 `verified-fabric.log`、`verified` 和 `bench`。

```powershell
$env:JAVA_TOOL_OPTIONS='-Djava.io.tmpdir=L:\cs\agent-compat\work -Djdk.net.unixdomain.tmpdir=L:\cs\agent-compat\work'
$env:TEMP='L:\cs\agent-compat\work'
$env:TMP=$env:TEMP
.\gradlew.bat :1.16.5:compileJava compileClientJava :1.20.4:build :modern:26.3:build --offline --continue --no-daemon --max-workers=4
foreach ($v in '1.7.10','1.8.9','1.12.2','1.14.4','1.16.5') {
    .\forge\classic\gradlew.bat -p "forge/versions/$v" testClassicAreas compileJava --offline
}
.\forge\classic\gradlew.bat -p forge/versions/1.16.5 testClassicBrigadier --offline
foreach ($loader in 'forge','neoforge') {
    $nodes = if ($loader -eq 'forge') {
        '1.18.1','1.18.2','1.19','1.19.2','1.19.3','1.19.4','1.20.1','1.20.2'
    } else { '1.20.1','1.20.2','1.20.3' }
    foreach ($v in $nodes) { .\gradlew.bat -p "$loader/versions/$v" compileJava --offline }
    .\gradlew.bat -p "$loader/versions/1.20.4" build --offline
    foreach ($v in '1.20.6','1.21.1','1.21.3','1.21.4','1.21.5','1.21.8','1.21.10','1.21.11') {
        .\gradlew.bat -p $loader "-PtargetMc=$v" compileJava --offline
    }
    foreach ($v in '26.1.2','26.2','26.3') {
        .\gradlew.bat -p "$loader/modern" "-Pminecraft=$v" compileJava jar --offline
    }
}
$py='L:\cs\agent-compat\python\Scripts\python.exe'
& $py -B -m unittest discover -s tools/ingame-tests/tests
& $py -B -m unittest tools.test_compat_regressions
$paths=@('--no-build','--minecraft-dir','L:\cs','--cache','L:\cs\agent-compat\cache','--output','L:\cs\agent-compat\runs')
foreach ($loader in 'fabric','forge','neoforge') {
    & $py -B tools/ingame-tests/run.py @paths --loader $loader --mc 1.20.4 --display 1280x720@3 --case gui.title-tools --case gui.title-recolor
}
& $py -B tools/ingame-tests/run.py @paths --loader fabric --mc 26.3 --display 1440x900@2 --case gui.title-tools --case gui.title-recolor
& $py -B tools/ingame-tests/run.py @paths --loader fabric --mc 1.20.4 --display 1280x720@3 --case gui.title-workspace --case gui.title-typography --case gui.title-art-export --case gui.title-art-import
```
