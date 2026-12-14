# Forge 适配目录

以下命令从仓库根目录执行。1.12.2 及更早版本使用 `mcmod.info`，后续版本使用 `META-INF/mods.toml`。构建时按游戏版本填入加载元数据。

| 目录 | 用途 | 构建示例 |
| --- | --- | --- |
| `forge/versions/<版本号>/` | 1.7.10、1.8.9、1.12.2、1.14.4、1.16.5，使用独立的 Gradle Wrapper 构建 Java 8 模组 | `bash forge/classic/gradlew -p forge/versions/1.7.10 build` |
| `forge/versions/<版本号>/` | 1.18 至 1.20.4 的构建入口，按[安装表](../README.zh-CN.md#forge-安装)选择 JAR 基线 | `./gradlew -p forge/versions/1.19.2 build` |
| `forge/` | 1.20.6 至 1.21.11 的构建入口，共用源码在 `src/`，各版本的差异在 `versions/` | `./gradlew -p forge -PtargetMc=1.21.8 build` |
| `forge/modern/` | 26.x 的 ForgeGradle 工程，使用官方命名和 Java 25 | `./gradlew -p forge/modern -Pminecraft=26.3 build` |

构建上表五个 Java 8 成品时，用 JDK 21 启动 `forge/classic` 下的 Gradle Wrapper。Windows 示例为 `.\forge\classic\gradlew.bat -p forge/versions/1.16.5 build`。成品位于 `forge/versions/1.16.5/build/libs/`，安装时选择文件名以模组版本号结尾的 JAR。`build` 包括世界文件和域名检测测试；可用 `python tools/check_classic_forge_jar.py <游戏版本> <成品路径>` 复核字节码、元数据和各语言资源。

`forge/versions/1.20.4/src/` 保存早期版本的资源模板，以及后续版本仍复用的 Forge 入口、握手和网络实现。1.20.1 的旧网络协议适配从对应的 NeoForge 源码生成。26.x 的实现位于 `forge/modern/src/`。

五个 Java 8 版本均可在世界中长按绑定键（默认 X）打开命令、设置和审批面板。输入 `/areahint easyadd` 会打开建域向导。改用 `/areahint crosshairadd` 时，短按会记录准心所指的方块，水面和岩浆表面也可选取。选完域名、联合域名和等级后，在世界中短按绑定键记录顶点；长按返回向导，设置高度和颜色，在核对页保存。`/areahint editviz` 可按实际名称或联合域名搜索，选择域名后可用钢笔、边界笔和撤销重做调整轮廓。

安装对应的 Xaero 世界地图后，在地图中双击域名上的鼠标右键可打开域名管理。重叠处可选择要操作的域名。用 `/areahint check <联合域名>` 查看所属域名、等级、署名、高度和顶点。用 `/areahint tcp <域名>` 或 `/areahint udp <域名>` 前往中心或随机安全落点。

在 1.7.10，域名可以指定生存、创造或冒险模式。读取其他版本保存的旁观模式域名时，服务端使用当前世界的默认游戏模式。1.8.9 及其余三个版本可直接使用原版旁观模式。

普通玩家在启用 `submit_approval` 的服务器上提交修改后，可以通过 `/areahint approval list` 和 `/areahint approval show <编号>` 查看申请与版本号。管理员用 `/areahint approval approve <编号> <版本号> [意见]` 批准，也可使用 `return` 打回或 `reject` 拒绝。打回后，申请人可用 `/areahint approval edit <编号> <版本号>` 接续原申请，再执行对应编辑命令；`resubmit` 可原样重提。管理员确认时会校验存档中受影响的记录。服务器开关和默认游戏模式位于 `areas-hint/server-config.json`。

1.18 至 1.19.4 共六个构建节点。构建时先用 Python 3 执行仓库的 `legacy/prepare.py` 生成对应游戏源码，再由 `forge/legacy/` 适配 Forge 的事件、渲染、权限和网络接口。

`forge/sources.gradle` 按游戏版本选择适配文件。例如，1.21.8 构建沿用 `forge/versions/1.21.6/` 的事件回调，1.21.10 和 1.21.11 还会读取 `forge/versions/1.21.9/` 的世界渲染实现与 `forge/versions/1.21.10/mappings/` 的补充映射。
