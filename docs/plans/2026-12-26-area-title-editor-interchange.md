# 域名跳字编辑器 · 《晨岬》与跨片段创作

本轮接着[《星港》的工具复核](2026-12-26-area-title-editor-advanced.md)，让同一份素材能在矢量画稿、标题动画和游戏 HUD 之间往返。

## 先看成品

下载[晨岬.areahints](../area-title-interchange/晨岬.areahints)，打开 **设置 → 域名跳字编辑器**，把工程拖进窗口，在 **创作** 定位到第 45 刻。标题使用所在域名的主字幕和副字幕。工程使用 Minecraft 字体、2 倍主字号、副字号自动、静音。没有副字幕时自动收起副行。

![日照云帆港的全屏预览](../area-title-interchange/preview.png)

想从空白画稿开始，可以分别试用这两份文件。

| 文件 | 用途 |
| --- | --- |
| [晨岬.svg](../area-title-interchange/晨岬.svg) | 原始图形。用常见 SVG 形状、局部样式、符号复用、曲线、渐变和裁剪做出 72×40 的日出图标。 |
| [晨岬-导出.svg](../area-title-interchange/晨岬-导出.svg) | 游戏界面导出的标准路径与蒙版，同时保留可重新编辑的本机矢量参数。 |

完整工程内只有清单和工程正文。图形以可编辑节点保存在工程里，接收端无需准备 SVG 文件。工程格式为 17，需要包含本轮功能的客户端构建。模组发版号沿用仓库原值。

## 同时改两个片段的节奏

在 **创作** 或 **音频** 按 Shift+U，也可以点时间轴顶部的 **联合**。页面只列有可用关键帧的属性。行名中的 V 代表视觉层，A 代表音轨。斜线前是图层或轨道编号，斜线后是片段编号。

1. 打开《晨岬》，在 V3 / 1 的倍率和 V1 / 1 的 Y 位移两行拖框，或在联合页按 Ctrl+A。四个点应同时选中。
2. 把 → 起点从第 10 刻改成 14。图标缩放和标题位移各后移 4 刻，末点从第 34 刻到第 38 刻，↔ 跨度仍是 24 刻。
3. 按 Ctrl+Z 将两轨一起还原，按 Ctrl+Y 重做。想调整某一个点的值，双击菱形，直接进入原片段和属性。点回 **联合** 后仍可继续改时。

![创作端框选四点并设置共同跨度](../area-title-interchange/batch.png)

| 操作 | 鼠标与按键 |
| --- | --- |
| 选择范围 | 依次切换 **全部、图层、音频、选中层**。Ctrl+A 选择当前范围内未锁定、位于片段裁切区间内的点，包括滚动到屏幕外的行。 |
| 多选 | 点行名选整行。Ctrl 或 Shift 点选、拖框可切换选中状态。拖到列表上方或下方连续翻行。点击数量或按 Esc 取消选择。 |
| 移动和缩放 | 拖任一选中点整体平移。Alt 拖最早或最晚的点，固定另一端按比例拉伸。Alt+左右方向键移动一刻，关闭吸附时每步 1 毫秒，加 Shift 走十步。 |
| 定位和微调 | J / K 在筛选范围内跳到相邻时刻。点视觉关键帧会同步选择图层和片段，双击进入原通道。滚轮翻行，Ctrl+滚轮围绕指针缩放，中键平移时间轴。 |
| 动画 | F9 为所有选中点设缓入缓出。也可以切换插值或绑定方式，保留各点的值。音量点在联合页只改时刻，返回音量包络可整体上下调整增益。 |
| 剪贴 | Ctrl+C、Ctrl+X、Ctrl+V、Ctrl+D 和 Delete 对当前选择生效。粘贴以播放头为第一点，保留各点的相对时差和原轨道。 |

不同速度的片段先在工程时间上统一改时，再分别换算为各自的源时刻。粘贴优先回原片段，跨剪辑点时需要同轨存在唯一可容纳这组点的目标片段。原片段的不同属性留在一起。锁定、时间冲突、重叠候选或筛选掉剪贴板中的轨道会阻止整次粘贴。切回 **全部** 可以重新尝试。联合选择限当前样式或当前组件时间轴。输入框、调色器和弹窗优先处理自己的按键。

![接收端将四点一起后移到第十四刻](../area-title-interchange/retime.png)

## 独立控制颜色和不透明度

在 **创作 → 文字外观** 点渐变末色旁带加号的色带。用 A 在 **颜色** 和 **不透明度** 间切换。每条曲线包括两个固定位置端点和至多 14 个中间点。两个通道各自选择线性、缓入缓出或保持。每个相邻区间可独立设置中点，范围为 1%–99%，默认 50%。选择最右端点时，箭头指向它左边的区间。

![透明度曲线和独立的拖动方块](../area-title-interchange/opacity.png)

- 在图内拖点同时修改位置与高度，拖下方方块只改位置。左右键调位置，上下键调不透明度，Shift 加速。Tab 或色带上的滚轮切换点，Alt 拖动或 Ctrl+D 复制。
- 不透明度是 0–100 的百分数。**反相不透明度** 改变高度，**反转** 同时翻转两条曲线的取样方向。**清除** 只重置当前通道。Ctrl+Z 和 Ctrl+Y 在面板内生效，确认后主工程只记录一步。
- 文字按可见字素采样，单字使用曲线中央值。比如《晨岬》两端为 65%，中央为 100%，单字会完整显示。效果同时作用于文字、描边、阴影、发光和字形贴图。图层透明度与时间动画继续相乘，背景和饰线仍由图层控制。
- 画稿的颜色点可以带 A 通道，独立曲线在其基础上继续调节透明度。像素渐变工具处于蒙版模式时直接用已设置的不透明度曲线生成灰阶。渐变收藏保留中点和透明度。已有端色动画仍由时间轴控制。

《晨岬》的三个颜色依次为 `#76E8D4`、`#FFF4C9`、`#FCA75D`。不透明度第一段的中点在该段的 35%，后一段在 50%。曲线与主标题的 Y 位移、图标倍率都是独立设置。

## 从 SVG 进入原稿，再导回绘图软件

拖入单份静态 SVG 即可进入矢量编辑。当前已有画稿时，图形等比适配画布并作为新层加入，可一步撤销。也可以使用绘画页的 **导入 PNG / SVG**。没有原生选取窗口的客户端可在导入框粘贴完整文件路径。

![晨岬的原始节点和贝塞尔控制柄](../area-title-interchange/vector.png)

- 从 **路径** 切换正在编辑的形状，从 **图层** 切换不同合成层。可继续编辑节点、控制柄、位置、填充和蒙版。V 切换整条路径移动。导入保留亚像素坐标和小数描边，普通节点微调仍以原稿像素为步长。
- 在矢量绘制路径上按 G 或点 **渐变轴**，从起色位置拖向末色。径向渐变从圆心拖出半径。Shift+G 恢复按形状自动计算的方向。整条路径移动时，手工设置的渐变轴会跟随移动。
- 用 **SVG** 或 Ctrl+Shift+E 打开交换页，切换导出范围、输入文件名并确认。文件位于游戏目录的 `areas-hint/title-exports/`，重名自动编号。导出完成可复制路径。该操作不应用标题，也不会替换输入文件。

![SVG 导出完成后可复制本地路径](../area-title-interchange/export.png)

| 范围 | 包含内容 |
| --- | --- |
| 当前帧的可见矢量图层 | 保留图层顺序、平移、缩放、旋转、镜像、图层不透明度和矢量蒙版。隐藏项、其他动画帧、运动轨迹、原稿历史和工程绑定均不导出。 |
| 当前矢量图层 | 只处理当前可见层。其他层即使含像素或滤镜也不会进入文件。 |
| 当前路径 | 使用原稿局部坐标，便于单独取出一条形状、蒙版或运动轨迹。运动轨迹以可见描边表示。 |

含像素、外部底图、像素蒙版、调整层、向下剪贴、混合、透视或滤镜的范围会提示改选矢量层或当前路径。需要保留这些内容和完整动画时，请导出 `.areahints`。普通 SVG 渲染器使用标准图形，非线性渐变以分段色标近似。原样读回时，模组还会用经过校验的矢量元数据恢复路径和曲线。只要图形正文被外部工具改过，就按标准 SVG 重新解释。换行符和 UTF-8 BOM 的变化不影响这一判断。

![重新打开游戏导出的 SVG](../area-title-interchange/reimport.png)

### 支持范围

- 常见图形包括 path、rect、圆角矩形、circle、ellipse、line、polygon 和 polyline。路径支持绝对与相对的 M、L、H、V、C、S、Q、T、A、Z。圆弧和二次曲线会转成可编辑的三次曲线。
- 支持 viewBox、常用对齐方式、分组变换、局部 symbol 与 use、简单类名和 ID 样式、十六进制颜色、RGB、RGBA、常用颜色名、透明度、线帽和连接方式。渐变支持线性、同心径向、局部引用与坐标变换。常见裁剪和纯黑白矢量蒙版能转成可改节点的蒙版路径。
- 文件最大 2 MiB。独立导入的画布最长边最多 512 像素。每层 16 条路径，每条 128 个节点，单次转换上限 256 条路径、8192 个节点。画稿层上限为 48，XML 深度上限为 32。不允许 DTD、外部实体、外部引用和脚本。输入 XML 不进入分享包。
- 这是静态 SVG 子集。完整 CSS、文字排版、外链图片、滤镜、动画、非同心径向渐变、复杂嵌套蒙版和渐变描边等需要在外部先转换。开放路径填充、复杂交叠、组透明度、抗锯齿和字体渲染可能与专业绘图软件有差异。超出能力时应回看原图和导出效果。

## 可复用的验收样例

将工程拖入另一台客户端后，测试地名换为“青岚渡口观景台”。工程原本没有固定地名。改变四点的时间后，日出图标仍在标题上方，间隔为 5 个界面像素。

![接收端重新绑定七字域名](../area-title-interchange/open.png)

[示例测试](../../src/test/java/areahint/titleeditor/TitleGalleryTest.java)核对原始 SVG、游戏导出的 SVG 和工程原稿相同。对 11 种语言、16 类样本、3 种界面尺寸和 3 个时刻共 1584 组状态，逐项检查标题与图标的对齐、屏幕边界、副字幕收起以及预览与 HUD 绘制回调是否一致。这里使用固定宽窄字度量，真实游戏截图另行验证。

### 设计与实现依据

| 功能 | 参考和实现 |
| --- | --- |
| 联合关键帧 | 参考 [After Effects 的移动、复制和改时操作](https://helpx.adobe.com/after-effects/desktop/animate-in-after-effects/animation-keyframes/editing-moving-copying-keyframes.html)。[TitleKeyBatch](../../src/main/java/areahint/titleeditor/TitleKeyBatch.java) 统一工程时刻，各片段沿用原来的时间绑定。 |
| 不透明度与中点 | 参考 [Photoshop 渐变编辑](https://helpx.adobe.com/uk/photoshop/desktop/adjust-color/color-effects-techniques/edit-a-gradient.html)。[TitleGradient](../../src/main/java/areahint/titleeditor/TitleGradient.java) 供文字、像素画笔和路径填充共同取样。 |
| SVG | 按 W3C 的 [路径](https://www.w3.org/TR/SVG2/paths.html)、[坐标与变换](https://www.w3.org/TR/SVG2/coords.html)和[渐变](https://www.w3.org/TR/SVG2/pservers.html)实现静态交换子集。XML 读取采用 [JAXP 处理安全指南](https://docs.oracle.com/en/java/javase/24/security/java-api-xml-processing-jaxp-security-guide.html)中的外部访问限制。 |

## 格式和验证结果

批量操作沿用原有片段、绑定和关键帧格式。使用独立不透明度或分段中点时，最低工程版本为 16。使用自定义渐变轴、亚像素坐标、小数描边、特殊线帽或连接方式时，最低为 17。原稿的撤销历史和未插入的组件也参与版本判断。仅把渐变画笔落成像素不会单独提高工程版本。包含新曲线的个人渐变收藏使用本机格式 2，旧格式仍可读取。分享容器保留版本 1。

### 实机与文件核对

[验收脚本](../../tools/ingame-tests/title_interchange_cases.py)用游戏控件新建《晨岬》。通过真正的文件投递入口导入图形、调整一个节点并撤销，然后导出 SVG。在联合页框选四点，跨度从 20 刻变成 24 刻，再按 F9。另一个实例先复读游戏导出的 SVG，再导入工程，把四个点都后移 200 毫秒，撤销和重做后另存《新岬》。重导出工程逐字段比对，仅允许名称和四个时刻发生变化。

| 游戏和窗口 | 本机报告编号 | 已选用例通过 | 已核对画面状态 | JAR 摘要前 12 位 |
| --- | --- | ---: | ---: | --- |
| Fabric 1.20.4 · 1280×720 @3 | `20261226-190328-49034103` | 10 | 52 | `b95203b3bcae` |
| Fabric 26.3 · 1440×900 @2 | `20261226-190011-5be4ac18` | 4 | 21 | `669b21f2c71f` |
| Forge 1.20.4 · 1280×720 @3 | `20261226-185723-65512e26` | 3 | 13 | `395eaa20c4b8` |
| NeoForge 1.20.4 · 1280×720 @3 | `20261226-191231-dfb0b96e` | 3 | 13 | `ce1f31848922` |

20 项均通过，99 个已选画面状态均有独立截图。四个报告的结果均为 `passed_for_requested_scope`。全局 `coverage_gaps` 包含未选择的其他模组界面。四端都检查了《晨岬》的创作和导入，三套 1.20.4 还覆盖旧创作工作区。两套 Fabric 复测《星港》，Fabric 1.20.4 另测调色器、《暮潮》、逐字排版和画稿分享。截图来自表内 Fabric 1.20.4。分发文件最初由 `20261226-184349-03dc6200` 导出，复验时对照最终构建检查了相同的工程正文及 SVG。

独立读取预览和重入域名后的 HUD 原始像素。太阳和海浪取完全匹配的实色，避免混入背景的抗锯齿边缘。中心字在 1.20.4 的原生字体实测为 `(252, 241, 199)`，与色标逐通道最大差值是 3，因此字形采用 3 个色阶的容差。三张掩码逐像素对比，预览和实播的位置及数量一致。

| GUI 缩放 | 太阳 | 海浪 | 五字标题中央字 | 七字标题中央字 |
| --- | ---: | ---: | ---: | ---: |
| 3 倍 | 892 | 654 | 450 | 396 |
| 2 倍 | 392 | 286 | 200 | 176 |

四端游戏导出的 SVG 均与分发文件一致。四次工程导出的 `project.json` 逐字节相同。ZIP 容器可能因时间戳不同而有不同摘要。

| 文件 | SHA-256 |
| --- | --- |
| 晨岬.svg | `94116aad3a41cb935d0e518d6f32e66eb6b69353de83b5f9183ab9f3709f1d5c` |
| 晨岬-导出.svg | `6910722c44474f00e1d95b67e069a3cd6eeba0b3264129bd43311a911c71b0bd` |
| 晨岬.areahints | `b4c4933f8c98923fc3ac65fc302c8d47d5c673cf95489b86babe198c521d8200` |
| 包内 project.json | `1a4f92e3769748c2407f31705bcfdd792770295bab4306b00116e40d51f29968` |

### 独立渲染与运行时差异

- 仅在本机测试目录安装 `@resvg/resvg-js@2.6.2`，先移除导出 SVG 的 metadata，再用独立渲染器对两份图形按原始 72×40 分辨率栅格化。以 Alpha 大于 127 的像素构成轮廓，计算两张掩码的交集除以并集。仅保留整数节点时为 877/1012。保存小数控制柄、节点和描边后为 937/938，即 99.89%。这是单个样本的轮廓结果，不代表所有 SVG 或逐个颜色通道都完全相同。模组不依赖这个测试工具。
- 最初不同运行时把同一波浪的纵向渐变起点分别算成 19 和约 20.43。现在依据三次曲线导数求实际极值，画稿与导出复用同一映射。Java 8、17、21、25 运行同一个 Java 8 探针并使用 Gson 2.2.4，四份 SVG 摘要均与分发版本相同，工程和矢量参数往返相同。另测去除元数据后的非正方形对称渐变、外部改色和 Windows 换行。
- 同时检查过滤掉音轨后的粘贴、冲突回滚、单点和联合编辑切换、不同速度与裁切、成组拉伸、撤销恢复选区和小窗拖框翻行。主要测试入口为 [TitleBatchTest](../../src/test/java/areahint/titleeditor/TitleBatchTest.java)、[TitleOpacityTest](../../src/test/java/areahint/titleeditor/TitleOpacityTest.java)、[TitleSvgTest](../../src/test/java/areahint/titleeditor/TitleSvgTest.java) 和 [TitleMultiPathTest](../../src/test/java/areahint/titleeditor/TitleMultiPathTest.java)。

### 跨版本复现

根据[发布矩阵](../../tools/ingame-tests/targets.py)对 91 个版本与加载器组合去重，编译了 Fabric 21、Forge 25、NeoForge 15 个基线。含五个经典 Forge 基线的 SVG 和归档测试。对每个基线比对 78 份共用源码、编译类、Java 字节码版本、屏幕按键入口和新增功能。四个实机包另行核对翻译及文件摘要。11 份语言各 3157 个键，相对 `6cef3da` 各新增 27 项、更新一处导入路径提示。

Fabric 1.20.4 全量 JUnit 778 项，Forge 和 NeoForge 1.20.4 各 782 项，Fabric 26.3 独立测试集 360 项。四份结果无失败、错误或跳过。三套 1.20.4 各含相同的 405 项跳字测试。实机驱动单测 92 项和兼容性探针 6 项通过。

使用[构建命令](2026-12-26-area-title-editor-tools-review.md#复现)和[实机测试说明](../../tools/ingame-tests/README.md)准备对应的 JAR 与隔离实例。运行日志位于本机 `L:\cs\agent-compat\logs\title-interchange-20261226` 的 `checked-fabric.log`、`checked`、`final-runtime` 和 `bench`。实机证据位于 `L:\cs\agent-compat\runs\<编号>\report.json` 及同目录的测试实例。

```powershell
$py = 'L:\cs\agent-compat\python\Scripts\python.exe'
$paths = @('--no-build','--minecraft-dir','L:\cs','--cache','L:\cs\agent-compat\cache','--output','L:\cs\agent-compat\runs')
$common = @('--case','gui.title-interchange','--case','gui.title-interchange-import')
$star = @('--case','gui.title-advanced','--case','gui.title-advanced-import')
& $py -B tools/ingame-tests/run.py @paths @common @star --loader fabric --mc 1.20.4 --display 1280x720@3 --case gui.title-workspace --case gui.title-typography --case gui.title-tools --case gui.title-recolor --case gui.title-art-export --case gui.title-art-import
& $py -B tools/ingame-tests/run.py @paths @common @star --loader fabric --mc 26.3 --display 1440x900@2
foreach ($loader in 'forge','neoforge') {
    & $py -B tools/ingame-tests/run.py @paths @common --loader $loader --mc 1.20.4 --display 1280x720@3 --case gui.title-workspace
}
```

使用 [TitleVectorProbe](../../tools/title-editor/TitleVectorProbe.java) 比较目标运行时。先构建 Forge 1.7.10，再执行下列命令。测试工具按原有启动脚本寻找对应的 Java。

```powershell
$base = 'L:\cs\agent-compat\work\title-vector'
New-Item -ItemType Directory -Force -Path $base | Out-Null
$gson = (Get-ChildItem '.gradle-home\caches\modules-2\files-2.1\com.google.code.gson\gson\2.2.4' -Recurse -Filter 'gson-2.2.4.jar' | Select-Object -First 1).FullName
$classes = "forge\versions\1.7.10\build\classes\java\main;$base;$gson"
javac --release 8 -encoding UTF-8 -cp $classes -d $base tools/title-editor/TitleVectorProbe.java
foreach ($version in 8,17,21,25) {
    $java = & $py -B -c "import sys;sys.path.insert(0,'tools/ingame-tests');from launcher import game_java;print(game_java($version))"
    & $java '-Djava.awt.headless=true' '-Dfile.encoding=UTF-8' -cp $classes areahint.titleeditor.TitleVectorProbe docs/area-title-interchange/晨岬.svg $base docs/area-title-interchange/晨岬.areahints
}
```

复跑[离线基准](../../tools/title-editor/README.md)。JDK 21.0.10 下，256 个图片片段及 3072 个可见字素的普通浅层与深链 CPU 准备耗时 P95 为 0.318 和 0.284 毫秒。双层嵌套与动态色标组合为 1.141 和 1.368 毫秒。图集测试中 3072 个移动实例的 P95 为 0.0741 毫秒，回退为零。此基准不包含 GPU、文件导入或窗口绘制耗时。

本轮没有启动专服或经典 Forge 实机客户端，没有穷举全部第三方 SVG 编辑器和渲染后端。跨音轨选择、组合键与拖动取消主要由共用面板测试覆盖，未做外部音频的听感测试。没有修改域名 JSON、服务端权限或网络协议。
