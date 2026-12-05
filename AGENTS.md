# Repository Guidelines

## Project Structure & Module Organization

Areas Hint is a Minecraft Fabric 1.20.4 mod built with Gradle and Java 17. Server/shared code lives in `src/main/java/areahint/`, with the main entry point at `Areashint.java`. Client-only code lives in `src/client/java/areahint/`, including detection, rendering, UI, and key handling. Resources are split the same way: `src/main/resources/` contains `fabric.mod.json`, mixin config, the icon, and language files under `assets/areas-hint/lang/`; `src/client/resources/` contains client mixin config. Documentation and feature notes are kept in root Markdown files such as `README.md`, `COMMAND_USAGE.md`, and `TRANSLATION_GUIDE.md`.

## Build, Test, and Development Commands

Use the Gradle wrapper from the repository root:

- `./gradlew build` or `.\gradlew.bat build`: compiles, tests, remaps, and packages the mod.
- `./gradlew test`: runs the JUnit 5 test suite.
- `./gradlew runClient`: launches a local Minecraft client for manual testing.
- `./gradlew runServer`: launches a development server.
- `./gradlew runDatagen`: regenerates Fabric data outputs.
- `./gradlew clean`: removes build artifacts.

## Coding Style & Naming Conventions

Use Java 17 and keep package names under `areahint`. Follow the existing feature-package layout: server networking in `src/main/java/areahint/<feature>/`, client managers and UI in `src/client/java/areahint/<feature>/`. Name classes by role, for example `ExpandAreaManager`, `ExpandAreaUI`, and `ExpandAreaServerNetworking`. Keep JSON keys compatible with existing area data (`vertices`, `second-vertices`, `base-name`, `surfacename`). Prefer clear, localized translatable text entries in `assets/areas-hint/lang/*.json`.

## Testing Guidelines

JUnit 5 is configured in `build.gradle`. Add tests under `src/test/java/areahint/`, mirroring the package under test, and name classes `*Test`. Prioritize unit tests for geometry, color validation, JSON conversion, permissions, and world-folder logic. During in-game checks, use `/areahint debug on`, `/areahint boundviz`, and `/areahint reload` where relevant.

日常改动优先用相关单元测试或编译受影响的版本验证。只有用户明确要求，或必须进入游戏才能验证改动时，才启动 Minecraft 实机测试。按改动选择有代表性的版本，用户指定测试范围时以该次要求为准。

本机测试统一使用 `L:\cs`。复用该目录的游戏版本和依赖，测试实例、下载缓存、存档、日志及报告也放在其子目录。按[实机测试说明](tools/ingame-tests/README.md)运行脚本时，可用 `--minecraft-dir L:\cs --cache L:\cs\agent-compat\cache --output L:\cs\agent-compat\runs` 指定这些位置。复现单项问题时用 `--case` 选择相关用例并记录结果。专服模板可通过 `--servers-dir L:\cs\agent-compat\templates` 复用。

## Commit & Pull Request Guidelines

Recent commits use concise version-number messages such as `4.3.6`; keep release commits in that style. For feature work, use short imperative summaries that identify the changed area, for example `Add teleport permission checks`. Pull requests should describe behavior changes, list test commands run, mention affected client/server paths, and include screenshots or short recordings for UI, rendering, or in-game command changes.

### Modrinth 发版命名

- 版本号以模组版本为主体。Fabric 直接使用模组版本，Forge 和 NeoForge 分别加 `forge-`、`neoforge-` 前缀。
- 以 Minecraft `1.20.4` 为构建基线的包省略后缀。其余包加 `-<Minecraft 构建基线>`。一个 JAR 兼容多个 Minecraft 版本时，在 Modrinth 勾选全部兼容版本。
- 例如 Fabric 1.20.4 用 `4.8.10`，Fabric 1.21.5 用 `4.8.10-1.21.5`，Forge 1.20.4 用 `forge-4.8.10`，NeoForge 26.3 用 `neoforge-4.8.10-26.3`。显示标题沿用 `Area Hints <版本号>`。

## Agent-Specific Instructions

Do not edit generated build output in `build/`, runtime data in `run/`, or local IDE files unless explicitly requested. Preserve user-facing Chinese terminology around “域名” and area JSON fields unless changing documented behavior.

# 建议
- 我的话会涉及到一些概念主要是在域名文件json格式当中：完整格式为{"name": "这里是区域名称（我将其定义为域名 这个定义上下文通用）", "vertices": [这是多边形的一个点（一级顶点）,{"x":横坐标,"z":纵坐标},{"x":横坐标,"z":纵坐标},{"x":横坐标,"z":纵坐标}],"second-vertices":[{"x":横向最小坐标值,"y":纵向最大坐标值},{"x":横向最大坐标值,"y":纵向最大坐标值},{"x":横向最大坐标值,"y":纵向最小坐标值},{"x":横向最小坐标值,"y":纵向最小坐标值}],"altitude": {"max":最大的高度,"min":最小的高度"},"level": 指域名等级（ 必须为整数 数字越大域名等级越小 1为顶级域名 2为二级域名 3为三级域名 2和3为次级域名 注意 1对于域名等级并不是最大值 每个维度有维度域名 维度域名等级为0.5 ） ,"base-name":"这里是该域名所指向的是上一级的域名（指向的域名的域名等级必须等于该域名等级-1,null就是无上级域名）,"signature":null(的是该域名的创建者 null指无创建者) ,"color":"这里是域名颜色用的是十六进制表示法","surfacename":"这里指联合域名（或者叫表面域名）"} 每个世界都有一个世界文件夹 second-vertices为二级顶点

绑定键指模组内统一的按键，用于记录顶点等等

- 代码注释详细 使用中文注释 单处注释尽量只用一行
- 代码文件尽量保持与原架构一致
- 我的提示词中涉及需要参考的对象都是可以正常运作的 你需要详细读取代码 理解它的实现
- 添加或者修改翻译文件时必须将所有的翻译文件都进行对应语言的修改 不要偷懒 不要用英文批量替换 非不必要不进行翻译文件的行数的减少
- 所有的子agent也是直接在main上修改，不需要创额外的worktree
- 你自己commit 直接在main上修改 可以写测试
- 目前模组引入多版本架构以及其他多加载器 你的每次功能和bug的改动需要检查其他所有版本以及其他加载器的所有版本是否兼容 进行对应的修改
