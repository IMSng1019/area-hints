# Forge 适配目录

从仓库根目录使用 Gradle Wrapper 构建。各版本线共用 `forge/src/main/resources/META-INF/mods.toml`，构建脚本填入模组版本、加载器和游戏版本范围。

| 目录 | 用途 | 构建示例 |
| --- | --- | --- |
| `forge/versions/<版本号>/` | 1.20.1、1.20.2、1.20.4 各自的构建入口 | `./gradlew -p forge/versions/1.20.4 build` |
| `forge/` | 1.20.6 至 1.21.11 的构建入口，共用源码在 `src/`，各版本的差异在 `versions/` | `./gradlew -p forge -PtargetMc=1.21.8 build` |
| `forge/modern/` | 26.x 的 ForgeGradle 工程，使用官方命名和 Java 25 | `./gradlew -p forge/modern -Pminecraft=26.3 build` |

`forge/versions/1.20.4/src/` 保存早期版本的资源模板，以及后续版本仍复用的 Forge 入口、握手和网络实现。1.20.1 的旧网络协议适配从对应的 NeoForge 源码生成。26.x 的实现位于 `forge/modern/src/`。

`forge/sources.gradle` 按游戏版本选择适配文件。例如，1.21.8 构建沿用 `forge/versions/1.21.6/` 的事件回调，1.21.10 和 1.21.11 还会读取 `forge/versions/1.21.9/` 的世界渲染实现与 `forge/versions/1.21.10/mappings/` 的补充映射。
