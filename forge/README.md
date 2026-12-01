# Forge 适配目录

从仓库根目录使用 Gradle Wrapper 构建。各版本线共用 `shared/src/main/resources/META-INF/mods.toml`，构建脚本负责填入模组版本、加载器和游戏版本范围。

| 目录 | 用途 | 构建示例 |
| --- | --- | --- |
| `early/` | 1.20.1、1.20.2、1.20.4 构建基线，含这一版本线的 Mixin 配置和资源包格式模板 | `./gradlew -p forge/early -PtargetMc=1.20.1 build` |
| `1.20.4/` | 1.20.4 的独立构建入口，复用 `early/early.gradle` | `./gradlew -p forge/1.20.4 build` |
| `modern/` | 1.20.6 至 1.21.11 的构建基线，版本适配规则见 `sources.gradle` | `./gradlew -p forge/modern -PtargetMc=1.21.8 build` |
| `next/` | 26.x 的 ForgeGradle 工程，使用官方命名和 Java 25 | `./gradlew -p forge/next -Pminecraft=26.3 build` |

`shared/src/main/java/` 保存 early 与 modern 复用的 Forge 入口、握手和网络实现。1.20.1 使用旧网络协议，其适配源码由 `early/early.gradle` 从 NeoForge 源码转换。26.x 的对应实现位于 `next/src/main/java/`。

`modern/overlays/` 放优先于默认实现的 Java 文件。1.21.8 及以后的构建基线使用 `bus7/java/` 的事件回调，1.21.10 和 1.21.11 还使用 `1.21.9/java/` 的世界渲染适配和 `modern/mappings/bucket.tiny` 的补充映射。
