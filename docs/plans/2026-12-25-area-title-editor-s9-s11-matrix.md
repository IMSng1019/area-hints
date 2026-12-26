# 域名跳字编辑器 S9～S11 跨版本核验

2026-12-25～26，按[实机测试矩阵](../../tools/ingame-tests/targets.py)枚举 91 个游戏与加载器组合，对应 61 个发布基线。逐项核对 Gradle 包装器、构建节点、共享源码输入和客户端入口。相邻游戏版本共用一个基线时只计一次编译。

## 构建覆盖

| 加载器 | 游戏目标 | 发布基线 | 编译通过 | 另行验证 |
| --- | ---: | ---: | ---: | --- |
| Fabric | 33 | 21 | 21 | 1.20.4 从首轮 621 项增至 624 项，26.3 保持 360 项，均通过，无跳过 |
| Forge | 35 | 25 | 9 | 全部五个经典基线执行 testClassicAreas |
| NeoForge | 23 | 15 | 5 | 1.20.3 和 1.20.4 分别检查独立构建节点，追加 1.21.8 背景预绘制分支 |

下表按构建基线与目标 Java 版本列出对应的游戏版本。**加粗**表示该单元格对应的基线已编译，普通字重表示核对了源代码路径。长横线表示此加载器在该行没有独立构建。游戏运行结果应按具体实例单列，编译通过不代表每个游戏版本都已启动。

| 构建基线 | Java | Fabric 游戏版本 | Forge 游戏版本 | NeoForge 游戏版本 |
| --- | ---: | --- | --- | --- |
| 1.7.10 | 8 | — | **1.7.10** | — |
| 1.8.9 | 8 | — | **1.8.9** | — |
| 1.12.2 | 8 | — | **1.12.2** | — |
| 1.14.4 | 8 | — | **1.14.4** | — |
| 1.16.5 | 8 | — | **1.16.5** | — |
| 1.16.5 | 17 | **1.16.5** | — | — |
| 1.18.1 | 17 | **1.18、1.18.1** | 1.18、1.18.1 | — |
| 1.18.2 | 17 | **1.18.2** | **1.18.2** | — |
| 1.19 | 17 | **1.19** | 1.19 | — |
| 1.19.2 | 17 | **1.19.1、1.19.2** | 1.19.1、1.19.2 | — |
| 1.19.3 | 17 | **1.19.3** | 1.19.3 | — |
| 1.19.4 | 17 | **1.19.4** | 1.19.4 | — |
| 1.20.1 | 17 | **1.20、1.20.1** | 1.20、1.20.1 | 1.20.1 |
| 1.20.2 | 17 | **1.20.2** | 1.20.2 | 1.20.2 |
| 1.20.3 | 17 | — | — | **1.20.3** |
| 1.20.4 | 17 | **1.20.3、1.20.4** | **1.20.3、1.20.4** | **1.20.4** |
| 1.20.6 | 21 | **1.20.5、1.20.6** | 1.20.6 | 1.20.5、1.20.6 |
| 1.21.1 | 21 | **1.21、1.21.1** | 1.21、1.21.1 | 1.21、1.21.1 |
| 1.21.3 | 21 | **1.21.2、1.21.3** | 1.21.3 | 1.21.2、1.21.3 |
| 1.21.4 | 21 | **1.21.4** | 1.21.4 | 1.21.4 |
| 1.21.5 | 21 | **1.21.5** | 1.21.5 | 1.21.5 |
| 1.21.8 | 21 | **1.21.6、1.21.7、1.21.8** | 1.21.6、1.21.7、1.21.8 | **1.21.6、1.21.7、1.21.8** |
| 1.21.10 | 21 | **1.21.9、1.21.10** | 1.21.9、1.21.10 | 1.21.9、1.21.10 |
| 1.21.11 | 21 | **1.21.11** | **1.21.11** | **1.21.11** |
| 26.1.2 | 25 | **26.1、26.1.1、26.1.2** | 26.1、26.1.1、26.1.2 | 26.1、26.1.1、26.1.2 |
| 26.2 | 25 | **26.2** | 26.2 | 26.2 |
| 26.3 | 25 | **26.3** | **26.3** | **26.3** |

## 共享源码与平台差异

- 共享求值、编辑、工程读写和媒体处理来自 [titleeditor](../../src/main/java/areahint/titleeditor/)。在 [Fabric 节点](../../settings.gradle)中，1.20.1～1.21.11 经 Stonecutter 预处理，[旧版适配](../../legacy/sources.gradle)从 1.20.1 生成 1.16.5、1.18.x 和 1.19.x。1.16.5 把客户端与主源集合并编译。
- [经典 Forge](../../forge/gradle/classic.gradle)以 Java 8 编译共享代码。1.7.10、1.8.9、1.12.2 走 legacyfml，1.14.4、1.16.5 走 fml。两条路径均调用 [ClassicTitleEditor](../../forge/classic/shared/src/main/java/areahint/classic/ClassicTitleEditor.java) 和 [ClassicHud](../../forge/classic/shared/src/main/java/areahint/classic/ClassicHud.java)。五个基线的独立测试覆盖旧提示音入队、出队、停止与断线释放。
- [Forge 1.18～1.20.4](../../forge/gradle/early.gradle)中，1.18.x 和 1.19.x 还要经过旧版 Fabric、Forge 两次转换。1.18.2 已实际执行两步生成和编译。[早期 NeoForge](../../neoforge/versions/1.20.2/early.gradle)的 1.20.3 节点取 1.20.4 共享源，但独立指定加载器版本，故与 [1.20.4 节点](../../neoforge/versions/1.20.4/build.gradle)分列。
- 1.20.6～1.21.11 的 [Forge](../../forge/sources.gradle) 和 [NeoForge](../../neoforge/build.gradle)从对应的 Fabric 节点生成代码并叠加平台类型和输入适配。26.x 的 [Fabric](../../build-modern.gradle)、[Forge](../../forge/modern/build.gradle) 和 [NeoForge](../../neoforge/modern/build.gradle)均使用 modern 客户端源码，再显式引入根目录字体和跳字包。
- [常规客户端](../../src/client/java/areahint/gui/TitleEditorScreen.java)在 1.21.6 之前可请求即时 OpenGL 读帧，检测到 Vulkan 时禁用采集。1.21.6 起及 [26.x](../../modern/src/client/java/areahint/gui/TitleEditorScreen.java)传入空采集器，保留实时背景与本地截图选项。经典版使用宿主提供的帧缓冲尺寸。上述检查只覆盖分支、编译和无窗口模拟，未据此判定显卡实机采集效果。
- [轻量兼容性探针](../../tools/test_compat_regressions.py)共 6 项通过。声音用例调用常规与现代客户端的真实 CPU、OpenGL、Vulkan 渲染器和去重逻辑，以测试桩替代游戏、绘制与声音输出。未测试实体声卡、物理显卡和专服启动。

## 构建产物和压力测试

截至 12 月 26 日累计编译 **35 个基线**，其余 26 个只核对了源码路径。12 月 25 日的 34 个基线中，Fabric 的第二轮命令覆盖全部 21 个节点，Gradle 报告 152 项任务，其中 84 项执行、68 项复用，两个 build 复用该轮已通过的测试。按该轮生成的 JUnit XML 汇总，两套测试均为零失败、零错误、零跳过。

12 月 25 日对 Forge 与 NeoForge 编译通过的 13 个基线，逐一比对生成目录中的 55 个跳字 Java 文件和仓库源文件，忽略换行符、首尾空白及 UTF-8 BOM。715 份源码均一致，且对应顶层类均已生成。Java 8、17、21、25 目标的 class 主版本号分别为 52、61、65、69。另检查了常规和现代客户端的游戏入口、编辑器、HUD、声音和预览类，以及经典版的独立 HUD 和编辑器。

按[离线基准说明](../../tools/title-editor/README.md)使用本轮 Fabric 1.20.4 编译类，在 JDK 21.0.10 上各跑一次。单次结果受系统负载和预热影响，只衡量对应的 CPU 工作。

| 工具与内容 | 中位数 | 第 95 百分位 | 另行核对 |
| --- | ---: | ---: | --- |
| TitleFrameBench 浅层，256 个图片片段和 3072 个字素 | 0.207 ms | 0.333 ms | 图集页版本每帧平均变化 1 次 |
| TitleFrameBench 深链，同样数量 | 0.258 ms | 0.367 ms | 每种构图预热 300 帧，采样 1000 帧 |
| S8SequenceBench，12 个并行域名各 32 轨，每轨 128 个片段 | 8.0 μs | 16.8 μs | 64 次开始、64 次停止，清理后合成缓存从 2 MiB 降至 0 |
| AtlasBench，3072 个移动纹理实例 | 0.0647 ms | 0.0946 ms | 7 页，每帧 24 个改写矩形，未回退 |
| AtlasBench，3072 个静止纹理实例 | 0.0305 ms | 0.0387 ms | 7 页，无改写矩形，未回退 |

[媒体回归测试](../../src/test/java/areahint/titleeditor/TitleMediaTest.java)另模拟只余 1 字节混音预算且采样已从缓存淘汰。连续 64 次提交均未重新装载采样，容量恢复后成功读取，同源两路只计一次。此项通过模拟预算状态验证，没有实际分配 128 MiB 音频。

## S10.1 旧指令追加编译

补入主、副字号的 `custom:<倍率>` 入口、保留的自定义排版入口和旧提示音切回入口后，再次执行下方两个非经典 Forge、NeoForge 的 `compileJava` 循环。Forge 1.18.2、1.20.4、1.21.11、26.3 与 NeoForge 1.20.3、1.20.4、1.21.11、26.3 共 8 个基线全部通过。与前述编译范围重叠的基线只计一次。

逐项核对每个基线的 8 份生成源码与对应 class，覆盖服务端指令、主副字号、标题格式和提示音入口。用 `javap` 确认两条字号指令均引用可保留完整末参的 `TITLE_SIZE_ARGUMENT`，并检查客户端收包时保留 `custom:` 后面的倍率。早期 Forge 的两轮转换和 26.x 的独立客户端均无需额外改写。追加检查没有启动游戏，日志与摘要在本机同名日志目录的 `command-size` 子目录。前述 Fabric 测试数量对应追加修改前的构建。

## 12 月 26 日补验实景预览

重新枚举的 91 个目标与前一天的基线、Java 版本、加载器版本和构建入口逐项相同。12 月 25 日追加指令测试后，Fabric 1.20.4 的 622 项测试与 26.3 的 360 项测试均通过，错误、失败和跳过均为 0。

用 `javap` 查看本机 21 个 Fabric 构建基线的 `Screen` 字节码，检查全屏实时背景需要避开的原版绘制调用。

| 构建基线 | 宿主调用 | 编辑器处理 |
| --- | --- | --- |
| 1.16.5～1.20.1 | `render` 不主动调用菜单背景 | 旧版转换后继续使用共享绘制逻辑 |
| 1.20.2～1.21.5 | `render` 内部调用 `renderBackground` | 实景全屏时跳过父类 `render` |
| 1.21.8、1.21.10、1.21.11 | `renderWithTooltip` 在 `render` 前已调用 `renderBackground` | 另外覆写背景入口，避免在实景上叠加菜单背景 |
| 26.1.2、26.2、26.3 | `extractRenderStateWithTooltipAndSubtitles` 单独调用 `extractBackground` | 在现代客户端的背景入口跳过实景遮罩 |

经典 Forge 另用配置菜单的真实控件复现了主菜单误启用实景的问题。即使尚未加载世界，两个菜单宿主也都持有 HUD。修复后由宿主检查实际玩家与世界状态。[ClassicMenuTest](../../forge/classic/shared/src/test/java/areahint/classic/ClassicMenuTest.java) 通过同一 HUD 模拟主菜单、进入世界和断线，验证未进世界时拒绝实景和冻结帧，进世界后能切实景，断线时实景关闭。[TitleSceneTest](../../src/test/java/areahint/titleeditor/TitleSceneTest.java) 补验不可采集时仍可用棋盘格背景。

补入公共字体切换与实景修复后，Fabric 21 个基线编译通过，Gradle 报告 152 项任务，其中 121 项执行、31 项复用。1.20.4 的 623 项和 26.3 的 360 项测试均无失败、错误或跳过。经典 Forge 五个基线均通过 `testClassicAreas` 和 `compileJava`，包括保留副字幕局部字体、切换为公共字体再恢复的检查。非经典 Forge 四个、NeoForge 五个基线均通过 `compileJava`。重新核对这 14 个基线的 770 份生成源码与对应 class，内容、目标 Java 版本和宿主背景分支均符合预期。

最后增加版本 11 组合工程的两次干净目录交接用例（`177e5bc`），仅改测试。重新运行 `:1.20.4:build :modern:26.3:build` 后分别为 624 与 360 项，错误、失败和跳过仍为零。最终两个 JAR 与当日[实机验收记录](2026-12-26-area-title-editor-s9-s11-acceptance.md)中对应的 1.20.4 和 26.3 成品摘要相同。

## 复核命令

从仓库根目录运行。复用本机已有的 Gradle 依赖，测试临时目录与本机记录位于 `L:\cs\agent-compat`。首轮 Forge、NeoForge 的单项日志、目标映射和生成类摘要分别保存于 `logs\title-s9-s11-20261225` 下的 `*.log`、`matrix.json` 和 `classes.json`。12 月 26 日的复验日志为 `work\s9-s11-final-1226.log` 和 `logs\title-scene-20261226\*.log`，均未提交。

```powershell
$env:JAVA_TOOL_OPTIONS='-Djava.io.tmpdir=L:\cs\agent-compat\work -Djdk.net.unixdomain.tmpdir=L:\cs\agent-compat\work'
$env:TEMP='L:\cs\agent-compat\work'
$env:TMP=$env:TEMP
& 'L:\cs\agent-compat\python\Scripts\python.exe' -B -m unittest tools.test_compat_regressions
.\gradlew.bat :1.16.5:compileJava compileClientJava :1.20.4:build :modern:26.3:build --continue --offline --no-daemon --max-workers=4 --console=plain
foreach ($v in '1.7.10','1.8.9','1.12.2','1.14.4','1.16.5') {
    .\forge\classic\gradlew.bat -p "forge/versions/$v" testClassicAreas compileJava --offline --no-daemon --max-workers=3
}
foreach ($node in 'forge/versions/1.18.2','forge/versions/1.20.4','neoforge/versions/1.20.3','neoforge/versions/1.20.4') {
    .\gradlew.bat -p $node compileJava --offline --no-daemon --max-workers=3
}
foreach ($loader in 'forge','neoforge') {
    .\gradlew.bat -p $loader '-PtargetMc=1.21.11' compileJava --offline --no-daemon --max-workers=3
    .\gradlew.bat -p "$loader/modern" '-Pminecraft=26.3' compileJava --offline --no-daemon --max-workers=3
}
.\gradlew.bat -p neoforge '-PtargetMc=1.21.8' compileJava --offline --no-daemon --max-workers=3
```

经典测试出现 Java 8 目标过时和 Log4j 回退到简单日志的提示。其余构建有 Gradle 与游戏 API 弃用提示。上述构建均以返回码 0 结束。
