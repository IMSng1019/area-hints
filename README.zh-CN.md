<a id="top"></a>

<p align="center">
  <a href="./README.md">English</a> · <strong>简体中文</strong>
</p>

<p align="center">
  <img src="src/main/resources/assets/areas-hint/icon.png" alt="Areas Hint Icon" width="128" height="128">
</p>

<h1 align="center">Areas Hint 域名模组</h1>

<p align="center">
  <img alt="Minecraft 构建目标" src="https://img.shields.io/badge/Minecraft-1.16.5%20%7C%201.18%E2%80%931.21.11%20%7C%2026.1%E2%80%9326.3-3C8527?style=flat-square">
  <img alt="Fabric / Forge / NeoForge" src="https://img.shields.io/badge/Loader-Fabric%20%2F%20Forge%20%2F%20NeoForge-DBD0B4?style=flat-square">
  <img alt="Java" src="https://img.shields.io/badge/Java-17%20%2F%2021-ED8B00?style=flat-square&logo=openjdk&logoColor=white">
  <img alt="源码版本" src="https://img.shields.io/badge/Mod-4.8.9-8A2BE2?style=flat-square">
  <img alt="License" src="https://img.shields.io/badge/License-MIT-blue?style=flat-square">
</p>

<p align="center">
  为你的 Minecraft 世界增添沉浸式区域名称提示。
</p>

<p align="center">
  当玩家进入你定义的区域时，屏幕上方会优雅显示该区域的名称，让建筑、地图、RPG 场景与多层级世界观拥有更强的代入感与仪式感。
</p>

<p align="center">
  <a href="https://modrinth.com/mod/area-hints">Modrinth 下载</a> ·
  <a href="https://github.com/IMSng1019/area-hints/issues">问题反馈</a> ·
  <a href="./LICENSE">MIT 许可证</a>
</p>

<p align="center">
  <a href="#quickstart">快速开始</a> ·
  <a href="#commands">命令系统</a> ·
  <a href="#data-format">数据格式</a> ·
  <a href="#development">构建与开发</a> ·
  <a href="#docs">相关文档</a>
</p>

---

## 亮点速览

| 类型 | 内容 |
|---|---|
| 区域定义 | 支持多边形区域、二级顶点 AABB 预筛选、多层级域名体系 |
| 显示能力 | 支持区域名、联合域名、维度域名、副字幕与描述查询 |
| 编辑方式 | 支持 `/areahint easyadd`、扩展/收缩/分割、签名、描述等交互式流程 |
| 服务端管理 | 支持提交审批、打回后重新申请、域名城市化、客户端模组校验与域名游戏模式 |
| 地图与音效 | 支持 Xaero 小地图 / 世界地图覆盖层、BlueMap 标记及域名切换音效 |
| 性能与架构 | 采用客户端检测 + 服务端同步，并结合高度过滤与射线法优化 |

---

<a id="overview"></a>

## 概述

Areas Hint 是一个适用于 **Fabric**、**Forge** 和 **NeoForge** 的区域提示模组，当前源码版本为 **4.8.9**。
它允许玩家使用多边形定义区域（项目内通常称为“域名”），并在进入区域时显示自定义名称。

模组支持：

- 多边形区域定义
- 多层级域名体系
- 高度过滤
- 维度域名显示
- 交互式区域创建与编辑
- 多种提示文字渲染与域名标题样式设置
- 域名副字幕、描述、签名与安全传送
- 多世界 / 多服务器独立数据管理
- 权限系统与地图系统兼容扩展
- 域名修改审批、临时预览、审批回复与打回后重新申请
- 域名城市化、强制客户端模组校验与按域名切换游戏模式
- 可选的域名切换音效、音高和音量设置

在设计上，模组采用**客户端检测 + 服务端同步**的思路：
客户端负责提示所需的区域检测与显示，服务端负责数据存储、权限处理、审批与同步。启用域名游戏模式时，服务端会独立使用玩家坐标和正式域名数据判断游戏模式。

---

## 特点

- **玩家自定义**：自由命名区域，设定范围、颜色、层级与高度。
- **性能友好**：结合高度预筛选、AABB 预检查与射线法检测，减少无效计算。
- **自动区域提示**：进入区域时自动显示名称，适合 RPG、建筑展示与剧情地图。
- **多级区域支持**：区域可嵌套，例如“王国 → 主城 → 王座厅”。
- **维度名称支持**：离开所有普通区域时显示当前维度名称。
- **交互式创建**：支持 `/areahint easyadd` 等命令进行交互式编辑。
- **可编辑性强**：支持扩展、收缩、分割、重命名、重新着色、修改高度、描述与副字幕。
- **权限可控**：支持基础权限节点、签名者操作规则和 LuckPerms 兼容。
- **地图与传送**：支持 Xaero 小地图 / 世界地图覆盖层、BlueMap 标记，并提供域名中心 / 随机安全传送。
- **显示方式丰富**：支持 CPU / OpenGL / Vulkan（实验性）以及多种域名标题样式与大小设置。
- **兼容性扩展**：可与 LuckPerms、BlueMap 等系统协同使用。

---

## 为什么选择它？

### 对玩家友好
普通玩家也可以通过交互式流程参与区域创建与修改，而不必依赖手写 JSON。

### 对服主友好
适合服务器主城、村落、副本、野区、建筑区、剧情区域、活动区域等管理场景。

### 对地图作者友好
可通过域名层级、维度域名与联合域名构建更完整的世界观提示系统。

### 对性能友好
模组在区域检测上采用分层优化思路，先快速排除，再进行精确判断。

---

## 适合场景

- **RPG 服务器**：为主城、王国、村庄、副本、野区、地下城等区域添加名称提示。
- **冒险地图**：在关键剧情点、机关房间、隐藏区域、章节地点中展示自定义名称。
- **建筑服务器**：为大型建筑、展馆、社区区域、作者作品集提供空间标签。
- **单人生存世界**：记录家园、矿区、农场、港口、遗迹、维度据点等重要地点。

---

## 目录

- [概述](#overview)
- [特点](#特点)
- [为什么选择它？](#为什么选择它)
- [适合场景](#适合场景)
- [适用版本与依赖](#适用版本与依赖)
- [安装说明](#安装说明)
- [快速开始](#quickstart)
- [核心概念](#核心概念)
- [命令系统](#commands)
- [服务端配置与审批](#server-config)
- [数据格式与配置说明](#data-format)
- [多世界 / 多服务器文件夹机制](#多世界--多服务器文件夹机制)
- [架构设计](#架构设计)
- [模块划分](#模块划分)
- [核心算法说明](#核心算法说明)
- [文件结构](#文件结构)
- [相关文档](#docs)
- [模组兼容性](#compatibility)
- [构建与开发](#development)
- [已知限制与说明](#已知限制与说明)

---

## 适用版本与依赖

### 基础环境

当前源码版本为 `4.8.9`。下表来自 `settings.gradle` 中实际启用的构建目标和 `gradle.properties` 中的依赖参数；它表示当前源码的构建配置，不代表所有版本都已发布或完成游戏内验证。下载时请以 Modrinth 对应文件标注的 Minecraft 版本为准。

| 可安装的 Minecraft 正式版 | JAR 文件名版本 | Java 最低版本 | Fabric Loader 最低版本 | 构建使用的 Fabric API |
|---|---|---|---|---|
| 1.16.5 | `1.16.5` | `17` | `0.19.5` | `0.42.0+1.16` |
| 1.18–1.18.1 | `1.18.1` | `17` | `0.19.5` | `0.46.6+1.18` |
| 1.18.2 | `1.18.2` | `17` | `0.19.5` | `0.77.0+1.18.2` |
| 1.19 | `1.19` | `17` | `0.19.5` | `0.58.0+1.19` |
| 1.19.1–1.19.2 | `1.19.2` | `17` | `0.19.5` | `0.77.0+1.19.2` |
| 1.19.3 | `1.19.3` | `17` | `0.19.5` | `0.76.1+1.19.3` |
| 1.19.4 | `1.19.4` | `17` | `0.19.5` | `0.87.2+1.19.4` |
| 1.20–1.20.1 | `1.20.1` | `17` | `0.16.14` | `0.92.12+1.20.1` |
| 1.20.2 | `1.20.2` | `17` | `0.19.5` | `0.91.6+1.20.2` |
| 1.20.3–1.20.4 | `1.20.4`（开发基线） | `17` | `0.16.14` | `0.97.2+1.20.4` |
| 1.20.5–1.20.6 | `1.20.6` | `21` | `0.16.14` | `0.100.8+1.20.6` |
| 1.21–1.21.1 | `1.21.1` | `21` | `0.16.14` | `0.116.17+1.21.1` |
| 1.21.2–1.21.3 | `1.21.3` | `21` | `0.19.5` | `0.114.1+1.21.3` |
| 1.21.4 | `1.21.4` | `21` | `0.19.5` | `0.119.4+1.21.4` |
| 1.21.5 | `1.21.5` | `21` | `0.19.5` | `0.128.2+1.21.5` |
| 1.21.6–1.21.8 | `1.21.8` | `21` | `0.19.5` | `0.136.1+1.21.8` |
| 1.21.9–1.21.10 | `1.21.10` | `21` | `0.19.5` | `0.138.4+1.21.10` |
| 1.21.11 | `1.21.11` | `21` | `0.19.5` | `0.141.6+1.21.11` |
| 26.1–26.1.2 | `26.1.2` | `25` | `0.19.5` | `0.155.3+26.1.2` |
| 26.2 | `26.2` | `25` | `0.19.5` | `0.161.0+26.2` |
| 26.3 | `26.3` | `25` | `0.19.5` | `0.166.2+26.3` |

使用 Fabric 1.16.5 时，请在启动器中为该实例选择 Java 17。独立 Fabric 服务端也使用 Java 17 启动。Forge 1.16.5 使用 Java 8。

同一行的游戏版本使用同一个 Fabric JAR，并安装适合实际游戏版本的 Fabric API。例：Minecraft 1.20.5 使用文件名带 1.20.6 的模组和 1.20.5 的 Fabric API；26.1 使用 0.145.1+26.1 或兼容更新版。

### 可选兼容 / 集成

- **LuckPerms**：权限节点兼容
- **BlueMap**：地图标记相关扩展
- **Xaero's Minimap / Xaero's World Map**：域名边界、填充与名称覆盖层；需安装与 Minecraft 版本和加载器匹配的地图文件，兼容接口更新时仍可联动
- **Mod Menu**：可选配置界面集成
- **Sodium**：已在 `fabric.mod.json` 中作为建议兼容项列出
- **VulkanMod**：实验性 Vulkan 渲染模式所需的可选环境

---

## 安装说明

### Forge 安装

按游戏版本选择一个 Forge 安装包，放入客户端和服务端的 `mods` 目录。例如 Minecraft 1.21.7 使用 `area-hints-forge-1.21.8-4.8.9.jar`。域名 JSON 和世界文件夹沿用对应 Fabric 版本的格式。

| Minecraft | Forge JAR 文件名中的游戏版本 | Forge 构建（与左栏顺序一致） | 游戏 Java |
| --- | --- | --- | --- |
| 1.7.10 | 1.7.10 | 10.13.4.1614 | 8 |
| 1.8.9 | 1.8.9 | 11.15.1.2318 | 8 |
| 1.12.2 | 1.12.2 | 14.23.5.2859 | 8 |
| 1.14.4 | 1.14.4 | 28.2.26 | 8 |
| 1.16.5 | 1.16.5 | 36.2.34 | 8 |
| 1.18、1.18.1 | 1.18.1 | 38.0.17、39.1.2 | 17 |
| 1.18.2 | 1.18.2 | 40.3.12 | 17 |
| 1.19 | 1.19 | 41.1.0 | 17 |
| 1.19.1、1.19.2 | 1.19.2 | 42.0.9、43.5.2 | 17 |
| 1.19.3 | 1.19.3 | 44.1.23 | 17 |
| 1.19.4 | 1.19.4 | 45.4.5 | 17 |
| 1.20、1.20.1 | 1.20.1 | 46.0.14、47.4.29 | 17 |
| 1.20.2 | 1.20.2 | 48.1.0 | 17 |
| 1.20.3、1.20.4 | 1.20.4 | 49.0.2、49.2.13 | 17 |
| 1.20.6 | 1.20.6 | 50.2.15 | 21 |
| 1.21、1.21.1 | 1.21.1 | 51.0.33、52.1.21 | 21 |
| 1.21.3、1.21.4、1.21.5 | 各自对应版本 | 53.1.16、54.1.22、55.1.18 | 21 |
| 1.21.6、1.21.7、1.21.8 | 1.21.8 | 56.0.9、57.0.3、58.1.26 | 21 |
| 1.21.9、1.21.10 | 1.21.10 | 59.0.5、60.1.18 | 21 |
| 1.21.11 | 1.21.11 | 61.1.0 | 21 |
| 26.1、26.1.1、26.1.2 | 26.1.2 | 62.0.9、63.0.2、64.1.5 | 25 |
| 26.2、26.3 | 各自对应版本 | 65.1.5、66.1.9 | 25 |

请使用各游戏版本对应的 Forge 构建。官方未发布 Minecraft 1.20.5 和 1.21.2 的 Forge。[Forge 官方发布清单](https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json)

在 1.18 和 1.18.1，域名可视化编辑器使用内置坐标网格。1.18.2 及后续版本的地图覆盖层使用对应版本的 Xaero 接口。

**经典 Forge 五个版本（1.7.10、1.8.9、1.12.2、1.14.4、1.16.5）** 共用世界目录 `areas-hint/localhost_<世界名>/`。安装到客户端和服务端后，输入 `/areahint easyadd` 按玩家位置创建域名，输入 `/areahint crosshairadd` 按准心所指的方块创建域名，或用 `/areahint editviz` 选择已有域名。可以在网格上画边界、修改属性和保存，也可以在编辑器中进入世界录点，短按绑定键（默认 X）记录当前位置，长按回到编辑器。绑定键可在游戏的控制设置中修改。`/areahint boundviz` 切换游戏世界中的边界线。

五个版本均支持可选的 Xaero 小地图和世界地图域名覆盖层。在 Xaero 世界地图中按绑定键可进入域名编辑器。安装模组的客户端可用 CPU 或 OpenGL 显示 RGB 颜色、闪烁色和多行副标题；原版客户端使用最接近的原版十六色。管理员可以用 `/areahint add <JSON>` 导入域名，或手工修改文件后执行 `/areahint reload`。

下表列出已核对接口的 Forge 地图版本。

| Minecraft | Xaero's Minimap | Xaero's World Map |
| --- | --- | --- |
| 1.7.10 | 21.10.44 | 1.14.1.33 |
| 1.8.9 | 21.10.41 | 1.14.1.31 |
| 1.12.2 | 26.6.0 | 1.47.0 |
| 1.14.4 | 23.3.14 | 1.29.17 |
| 1.16.5 | 26.6.0 | 1.47.0 |

经典 Forge 的 Xaero 小地图和全屏世界地图各自按视野选择名称等级。放大可看到更细的域名名称，缩小可看到上级名称。在世界地图上将鼠标移入多边形，可查看真实名称、联合域名、等级、上级、签名、高度、颜色和已有描述。小地图与世界地图的覆盖层分别读取个人配置里的 `xaeroMinimapOverlayEnabled` 和 `xaeroWorldMapOverlayEnabled`。

在服务器端，Forge 1.14.4 可配合 BlueMap 3.8，Forge 1.16.5 可配合 BlueMap 3.16。域名保存或重载后，BlueMap 自动更新对应维度的立体边界和高度；删除域名时一并移除标记。请同时满足所选 BlueMap 发行版的 Java 要求。[BlueMap 3.8](https://github.com/BlueMap-Minecraft/BlueMap/releases/tag/v3.8) · [BlueMap 3.16](https://github.com/BlueMap-Minecraft/BlueMap/releases/tag/v3.16)

五个版本均可查询服务器提供的 LuckPerms API 5。旧版 SpongeForge 或兼容 Bukkit 的混合服务端也可以通过宿主服务注册表提供 API 4.4。Forge 1.7.10 有社区发布的 API 5 移植。[LuckPerms Forge 1.7.10 发行清单](https://github.com/AlphaConqueror/LuckPerms-Forge-1.7.10/releases)

节点使用 `areahint.command.<指令>`。明确设置的允许或拒绝优先，未配置节点时使用该指令的默认权限和归属规则。经典客户端使用 OpenGL。VulkanMod 上游发行清单从 Minecraft 1.18.2 开始，支持 Fabric 和 Quilt。[LuckPerms Forge 发行清单](https://modrinth.com/plugin/luckperms/versions?l=forge) · [VulkanMod 发行清单](https://modrinth.com/mod/vulkanmod/versions)

### NeoForge 安装

按游戏版本选择下表中的 JAR 版本，将同一个包放进客户端和服务端的 `mods` 目录。文件名中的版本是构建基线。例如 Minecraft 1.21.7 使用 `area-hints-neoforge-1.21.8-4.8.9.jar`。

| Minecraft | JAR 版本 | 游戏 Java |
| --- | --- | --- |
| 1.20.1、1.20.2、1.20.3、1.20.4 | 各自对应版本 | 17 |
| 1.20.5–1.20.6 | 1.20.6 | 21 |
| 1.21–1.21.1 | 1.21.1 | 21 |
| 1.21.2–1.21.3 | 1.21.3 | 21 |
| 1.21.4、1.21.5 | 各自对应版本 | 21 |
| 1.21.6–1.21.8 | 1.21.8 | 21 |
| 1.21.9–1.21.10 | 1.21.10 | 21 |
| 1.21.11 | 1.21.11 | 21 |
| 26.1–26.1.2 | 26.1.2 | 25 |
| 26.2、26.3 | 各自对应版本 | 25 |

Minecraft 1.20.1 使用 NeoForged 早期的 47.1.106 发行版。域名 JSON、世界文件夹和翻译资源沿用对应 Fabric 版本的格式。客户端可从 NeoForge 模组列表打开配置界面。

### Fabric 客户端安装
1. 为目标 Minecraft 版本安装 **Fabric Loader**，使用上表对应的 Java 版本
2. 安装与 Minecraft 版本匹配的 **Fabric API**
3. 从 [Modrinth](https://modrinth.com/mod/area-hints) 下载匹配的本模组 `.jar`，放入 `mods` 文件夹
4. 启动游戏

### Fabric 服务端安装
1. 安装 **Fabric Loader**
2. 安装 **Fabric API**
3. 将本模组的 `.jar` 文件放入服务端 `mods` 文件夹
4. 启动服务端

### 推荐安装方式
为了获得完整功能，建议**客户端与服务端同时安装**。
在单人世界中，客户端与集成服务端会共同工作。

---

<a id="quickstart"></a>

## 快速开始

第一次使用时，建议按下面流程体验：

1. 安装模组并进入世界
2. 执行 `/areahint easyadd` 按玩家位置录点，或执行 `/areahint crosshairadd` 用准心远程录点
3. 按交互提示完成：
   - 域名名称
   - 域名等级
   - 上级域名（如果有）
   - 使用绑定键记录顶点
   - 高度范围
   - 颜色设置
4. 保存后进入该区域即可查看顶部提示。单人存档中的域名修改自动免审。世界开放到局域网后，房主和访客都按房主的审批配置操作。装有域名模组的多人服务器按服主配置审批。
5. 可使用 `/areahint addsubtitle` 为域名添加副字幕，或使用 `/areahint adddescription` 添加书本式描述
6. 可使用 `/areahint check` 查看联合域名列表，用 `/areahint boundviz` 查看边界
7. 若手动修改了普通配置文件或区域文件，可使用 `/areahint reload` 重新加载；服务端全局 `server-config.json` 的变更需要重启服务端

---

## 核心概念

### 1. 域名
本项目中的“域名”不是网络域名，而是**你为某个游戏区域定义的名称单位**。
例如：

- 王国
- 主城
- 商业区
- 王座厅
- 地下矿井

### 2. 一级顶点 `vertices`
域名多边形本体的顶点集合，用于真正的区域形状判断。

### 3. 二级顶点 `second-vertices`
二级顶点是对区域边界的辅助描述，常用于包围盒（AABB）预筛选等快速判断。
你也可以理解为用于加速检测的边界矩形信息。

### 4. 域名等级 `level`
- `1`：顶级域名
- `2`：二级域名
- `3`：三级域名
- 以此类推，**数字越大，层级越低**
- 普通域名等级应为整数
- 维度域名在概念上属于 `0.5` 级，位于顶级域名之上；显示时普通区域优先，维度域名单独存放在维度配置中

### 5. 上级域名 `base-name`
指向该域名所属的上一级域名。
普通父子域名的等级相差 `1`；顶级域名没有普通上级时可使用 `null`。
例如：

- `王座厅` 的 `base-name` 可以是 `主城`
- `主城` 的 `base-name` 可以是 `王国`

### 6. 联合域名 / 表面域名 `surfacename`
用于显示组合后的名称，或用于构造更适合展示的表面名称。

### 7. 创建者 `signature`
记录该域名由谁创建。
可用于权限判断、管理与追踪。

### 8. 扩展签名 `signatures`
`signatures` 是额外授权玩家列表，用于让多个玩家共同维护同一个域名或其下级域名。

### 9. 副字幕 `subtitle` / `subtitlecolor`
副字幕会显示在域名标题下方。没有 `subtitle` 字段或内容为空时不会显示副字幕；`subtitlecolor` 支持十六进制颜色，也支持模组内的闪烁颜色值。

### 10. 域名类型 `type`
缺少 `type` 的域名按 `rural`（乡村）处理。通过城市化申请并获批，或由权限等级至少为 2 的 OP 执行城市化后，域名保存为 `"type": "urban"`（城市）。城市化申请由服务端配置 `submit_urban_area` 独立控制，默认关闭。

### 11. 域名游戏模式 `gamemode`

可选值为 `survival`、`creative`、`adventure`、`spectator`。仅在服务端开启 `force_use_areahint` 时应用；当前最深层域名没有合法值或玩家离开所有域名时，使用服务端 `default_gamemode`，不继承父域名模式。

---

<a id="commands"></a>

## 命令系统

> 更细的操作说明可参考 [`COMMAND_USAGE.md`](./COMMAND_USAGE.md)。
> 命令的实际权限表现可能受权限系统、服务器配置与版本实现影响，下面按常见使用场景整理。

### 命令入口与绑定键

命令可以直接在聊天栏输入 `/areahint ...` 执行，也可以在空闲状态下**长按绑定键约 0.5 秒**打开指令可视化主面板。可视化面板中的按钮仍然会走同一套 `/areahint` 命令逻辑，不会绕过权限、签名或服务端校验。

绑定键是模组内统一的操作键，配置字段为 `recordKey`，默认值为 `88`，对应键盘 `X` 键。它的用途会根据当前流程自动切换：

| 使用场景 | 绑定键行为 |
|---|---|
| `easyadd`、`expandarea`、`shrinkarea`、`dividearea`、`addhint` 等录点流程中 | 短按记录当前玩家所在坐标作为顶点 |
| `crosshairadd` 录点时 | 短按记录准心命中的方块坐标，支持水面和岩浆表面。自动高度使用命中方块的 Y |
| 图形化录点流程中 | 短按记录坐标，长按约 0.5 秒打开继续、完成、取消等操作面板 |
| 没有交互流程正在进行时 | 短按查询当前位置的域名 / 维度域名描述，长按打开指令可视化主面板 |
| 指令可视化界面已打开时 | 按绑定键可关闭当前指令可视化界面 |

更换绑定键时执行 `/areahint replacebutton`，按提示按下新的按键，再执行或点击 `/areahint replacebutton confirm` 保存；使用 `/areahint replacebutton cancel` 可取消本次更换。`Esc`、`Enter`、`Tab`、`Shift`、`Ctrl`、`Alt` 和未知键不能设置为绑定键。绑定键配置只影响当前客户端，并会写入客户端 `config.json`。

### 基础命令

| 命令 | 说明 | 常见权限 |
|---|---|---|
| `/areahint help` | 显示命令帮助 | 所有人 |
| `/areahint reload` | 重新加载配置与域名文件 | 管理员 |
| `/areahint on` | 启用客户端域名提示 | 所有人（可由 LuckPerms 限制） |
| `/areahint off` | 关闭客户端域名提示 | 所有人（可由 LuckPerms 限制） |

### 域名查看与管理

| 命令 | 说明 | 常见权限 |
|---|---|---|
| `/areahint check` | 显示所有联合域名列表 | 所有人 |
| `/areahint check <联合域名>` | 查看指定联合域名详情 | 所有人 |
| `/areahint delete` | 启动交互式域名删除 | 所有人（通常仅限可操作域名） |
| `/areahint tcp [域名]` | 传送到域名中心点附近的安全位置 | 传送权限 |
| `/areahint udp [域名]` | 随机传送到域名内的安全位置 | 传送权限 |
| `/areahint settp [命令头]` | 设置传送使用的命令头，例如 `tp` 或 `minecraft:tp` | 传送设置权限 |

### 域名创建与编辑

| 命令 | 说明 | 常见权限 |
|---|---|---|
| `/areahint add <JSON>` | 通过 JSON 添加域名（保留兼容，推荐使用 `easyadd`） | 管理员 |
| `/areahint easyadd` | 启动交互式域名添加 | 所有人 |
| `/areahint crosshairadd` | 通过准心选取方块、水面或岩浆表面来创建域名，支持 `easyadd` 的全部子命令 | 所有人 |
| `/areahint addarea` | `easyadd` 的完整别名，支持同一套交互子命令 | 所有人 |
| `/areahint rename` | 启动交互式域名重命名 | 所有人 |
| `/areahint addsignature` | 为域名添加扩展签名 | 默认要求当前域名主签名或扩展签名包含当前玩家，或管理员等级至少 2 |
| `/areahint deletesignature` | 删除域名扩展签名 | 默认要求当前域名主签名或扩展签名包含当前玩家，或管理员等级至少 2 |
| `/areahint replaceareagamemode` | 选择域名并设置生存 / 创造 / 冒险 / 旁观模式；需要开启 `force_use_areahint` | 默认管理员等级 2，可由 LuckPerms 配置 |

### 域名几何编辑

| 命令 | 说明 | 常见权限 |
|---|---|---|
| `/areahint expandarea` | 从列表中选择域名扩展 | 所有人 |
| `/areahint expandarea <域名>` | 直接指定域名进行扩展（推荐） | 所有人 |
| `/areahint shrinkarea` | 从列表中选择域名收缩 | 默认要求当前域名主签名或扩展签名包含当前玩家，或管理员等级至少 2 |
| `/areahint shrinkarea <域名>` | 直接指定域名进行收缩（推荐） | 默认要求当前域名主签名或扩展签名包含当前玩家，或管理员等级至少 2 |
| `/areahint dividearea` | 启动交互式域名分割 | 所有人 |

`shrinkarea`、`addsignature`、`deletesignature` 的默认归属判断只检查当前域名自己的 `signature` 与 `signatures`，不采用上级域名的签名。`expandarea` 保留原有的当前域名或直属上级域名签名规则，管理员等级至少为 2 时也可操作。这些编辑命令仍优先使用明确配置的 LuckPerms 节点结果。

### 域名城市化

| 命令 | 说明 | 常见权限 |
|---|---|---|
| `/areahint applyurbanarea` | 选择服务端当前维度的域名申请城市化；需要开启 `submit_urban_area` | 默认等级 0；普通玩家限当前域名的 `signature` 为本人或 `signatures` 包含本人，OP 等级至少 2 可操作全部符合条件的域名 |

服务端全局 `areas-hint/server-config.json` 中的 `submit_urban_area` 默认 `false`，关闭时隐藏指令与可视化入口。开启后，私有单人世界中有权限的城市化操作直接生效。在多人服务器和已开放的局域网世界中，普通玩家提交申请，OP 同意后写入 `"type": "urban"`。OP 自己操作即时生效。

LuckPerms 节点为 `areahint.command.applyurbanarea`，不会替代当前域名主签名或扩展签名的归属检查，也不会授予 OP 审批身份。上级域名的签名不授予城市化权限。城市化申请复用可视化预览、临时顶点编辑、打回修改、历史意见和离线回复，详见 [城市化与审批使用说明](COMMAND_USAGE.md#域名城市化)。

在 Fabric 1.20.4 服务端或单人游戏中安装 Advanced Teleport（ATP）1.2.0 后，正式保存为 `urban` 的域名会自动注册为 ATP 城市。ATP 使用一级顶点围成的 X/Z 多边形，不限制高度。已有城市在启动时导入，边界修改、删除和恢复乡村都会同步。详见 [Advanced Teleport 城市联动](COMMAND_USAGE.md#advanced-teleport-城市联动)。

### 单个顶点编辑

| 命令 | 说明 | 常见权限 |
|---|---|---|
| `/areahint addhint` | 启动交互式顶点添加 | 所有人 |
| `/areahint deletehint` | 启动交互式顶点删除 | 所有人 |

### 样式与显示设置

| 命令 | 说明 | 常见权限 |
|---|---|---|
| `/areahint recolor` | 启动交互式域名重新着色 | 所有人 |
| `/areahint sethigh` | 启动交互式域名高度设置 | 所有人 |
| `/areahint hintrender` | 查看当前渲染模式 | 所有人 |
| `/areahint hintrender <cpu\|opengl\|vulkan>` | 设置渲染模式 | 所有人 |
| `/areahint titlestyle` | 启动交互式域名标题样式选择 | 所有人 |
| `/areahint titlesize` | 启动交互式域名标题大小选择 | 所有人 |
| `/areahint addsubtitle` | 添加或替换域名副字幕 | 管理员或可操作签名者 |
| `/areahint replacesubtitle` | `addsubtitle` 的替换语义别名 | 管理员或可操作签名者 |
| `/areahint deletesubtitle` | 删除域名副字幕 | 管理员或可操作签名者 |
| `/areahint replacesubtitlecolor` | 修改域名副字幕颜色 | 管理员或可操作签名者 |
| `/areahint replacesubtitlesize` | 修改本客户端副字幕大小 | 所有人 |
| `/areahint frequency` | 显示当前检测频率 | 所有人 |
| `/areahint frequency <1-60>` | 设置检测频率，支持小数 | 所有人 |

### 域名切换音效

| 命令 | 说明 |
|---|---|
| `/areahint replacesoundevent` | 打开音效分类与选择流程 |
| `/areahint replacesoundevent select <声音ID> <音高>` | 选择可用音效，音高范围 `0.5–2.0` |
| `/areahint replacesoundevent none` | 关闭域名切换音效 |
| `/areahint soundlevel` | 打开音量选择 |
| `/areahint soundlevel <0-1>` | 设置音量，支持小数，`0` 为静音 |

音效配置只影响当前客户端，默认不播放声音。可视化面板提供相同入口；在聊天中直接输入 `/areahint replacesoundevent` 或 `/areahint soundlevel` 也会打开同一套本地设置。

### 描述系统

| 命令 | 说明 | 常见权限 |
|---|---|---|
| `/areahint adddescription` | 添加普通域名描述 | 管理员或可操作签名者 |
| `/areahint replacedescription` | 替换普通域名描述 | 管理员或可操作签名者 |
| `/areahint deletedescription` | 删除普通域名描述，只删除描述文件 | 管理员或可操作签名者 |
| `/areahint adddimensionalitydescription` | 添加维度域名描述 | 管理员或维度域名签名者 |
| `/areahint replacedimensionalitydescription` | 替换维度域名描述 | 管理员或维度域名签名者 |
| `/areahint deletedimensionalitydescription` | 删除维度域名描述，只删除描述文件 | 管理员或维度域名签名者 |

### 维度域名管理

| 命令 | 说明 | 常见权限 |
|---|---|---|
| `/areahint dimensionalityname` | 启动交互式维度域名管理 | 视服务器配置而定 |
| `/areahint dimensionalitycolor` | 启动交互式维度域名颜色管理 | 视服务器配置而定 |
| `/areahint firstdimname <名称>` | 首次进入无名新维度时设置维度域名 | 所有人（可由 LuckPerms 限制） |
| `/areahint firstdimname_skip` | 跳过首次维度域名设置 | 所有人（可由 LuckPerms 限制） |

### 其他功能

| 命令 | 说明 | 常见权限 |
|---|---|---|
| `/areahint replacebutton` | 启动交互式绑定键更换 | 所有人（可由 LuckPerms 限制） |
| `/areahint boundviz` | 切换边界可视化显示 | 所有人（可由 LuckPerms 限制） |
| `/areahint language` | 启动交互式语言选择 | 所有人（可由 LuckPerms 限制） |
| `/areahint debug` | 切换调试模式 | 管理员 |
| `/areahint debug on` | 启用调试模式 | 管理员 |
| `/areahint debug off` | 关闭调试模式 | 管理员 |
| `/areahint debug status` | 查看调试状态 | 管理员 |
| `/areahint serverlanguage <语言代码>` | 设置服务端日志语言 | 控制台 / 高权限 |

> 默认权限节点位于 `areahint.command.*` 下，例如 `areahint.command.easyadd`、`areahint.command.addsubtitle`、`areahint.command.teleport`。未安装 LuckPerms 或节点未定义时，模组会回退到原版权限等级与签名者规则。

以下个人设置与首次维度命名指令可以通过独立节点控制；这些节点默认使用权限等级 0 回退，因此不配置 LuckPerms 时仍保持原有开放行为：

| 指令 | LuckPerms 节点 |
|---|---|
| `/areahint on` | `areahint.command.on` |
| `/areahint off` | `areahint.command.off` |
| `/areahint firstdimname` | `areahint.command.firstdimname` |
| `/areahint firstdimname_skip` | `areahint.command.firstdimname_skip` |
| `/areahint replacebutton` | `areahint.command.replacebutton` |
| `/areahint language` | `areahint.command.language` |
| `/areahint boundviz` | `areahint.command.boundviz` |

副字幕指令的权限映射如下，其中 `replacesubtitle` 与 `addsubtitle` 使用同一套添加或替换流程：

| 指令 | LuckPerms 节点 |
|---|---|
| `/areahint addsubtitle`、`/areahint replacesubtitle` | `areahint.command.addsubtitle` |
| `/areahint deletesubtitle` | `areahint.command.deletesubtitle` |
| `/areahint replacesubtitlecolor` | `areahint.command.replacesubtitlecolor` |
| `/areahint replacesubtitlesize` | `areahint.command.replacesubtitlesize` |

`crosshairadd` 与 `addarea` 使用 `areahint.command.easyadd`，`tcp` 与 `udp` 使用 `areahint.command.teleport`，描述替换指令分别复用对应的描述添加节点。

---

<details>
<summary><strong>展开查看子命令速查</strong></summary>

## 子命令速查

这一节按当前命令注册结构列出常用入口。交互式流程中的点击按钮会自动补全对应子命令，通常不需要手写全部步骤；空闲状态下长按绑定键也可以打开指令可视化主面板来选择常用命令。

### 基础与开关

- `/areahint help`
- `/areahint reload`
- `/areahint on`
- `/areahint off`
- `/areahint debug`
- `/areahint debug on`
- `/areahint debug off`
- `/areahint debug status`
- `/areahint serverlanguage <语言代码>`

### 查看、删除与传送

- `/areahint check`
- `/areahint check <联合域名>`
- `/areahint delete`
- `/areahint delete select <域名>`
- `/areahint delete confirm`
- `/areahint delete cancel`
- `/areahint tcp`
- `/areahint tcp <域名>`
- `/areahint udp`
- `/areahint udp <域名>`
- `/areahint settp`
- `/areahint settp <命令头>`

### 维度域名

- `/areahint dimensionalityname`
- `/areahint dimensionalityname select <维度>`
- `/areahint dimensionalityname name <新名称>`
- `/areahint dimensionalityname confirm`
- `/areahint dimensionalityname cancel`
- `/areahint dimensionalitycolor`
- `/areahint dimensionalitycolor select <维度>`
- `/areahint dimensionalitycolor color <颜色>`
- `/areahint dimensionalitycolor confirm`
- `/areahint dimensionalitycolor cancel`
- `/areahint firstdimname <名称>`
- `/areahint firstdimname_skip`

### 创建与基础编辑

- `/areahint add <JSON>`
`/areahint crosshairadd` 可以从指令面板启动。取点距离延伸到客户端连续加载的区块边缘。未命中时会提示并保留已录的顶点。以下 `easyadd` 子命令也可用于 `crosshairadd`，例如 `/areahint crosshairadd undo`。

- `/areahint easyadd`
- `/areahint easyadd cancel`
- `/areahint easyadd level <1-3>`
- `/areahint easyadd base <上级域名>`
- `/areahint easyadd continue`
- `/areahint easyadd finish`
- `/areahint easyadd altitude auto`
- `/areahint easyadd altitude custom`
- `/areahint easyadd altitude unlimited`
- `/areahint easyadd color <颜色>`
- `/areahint easyadd save`
- `/areahint addarea`
- `/areahint addarea cancel`
- `/areahint addarea level <1-3>`
- `/areahint addarea base <上级域名>`
- `/areahint addarea continue`
- `/areahint addarea finish`
- `/areahint addarea altitude auto`
- `/areahint addarea altitude custom`
- `/areahint addarea altitude unlimited`
- `/areahint addarea color <颜色>`
- `/areahint addarea save`
- `/areahint rename`
- `/areahint rename select <域名>`
- `/areahint rename confirm`
- `/areahint rename cancel`
- `/areahint recolor`
- `/areahint recolor select <域名>`
- `/areahint recolor color <颜色>`
- `/areahint recolor confirm`
- `/areahint recolor cancel`
- `/areahint sethigh`
- `/areahint sethigh <域名>`
- `/areahint sethigh custom <域名>`
- `/areahint sethigh unlimited <域名>`
- `/areahint sethigh cancel`
- `/areahint replaceareagamemode`
- `/areahint applyurbanarea`

### 几何与顶点编辑

- `/areahint expandarea`
- `/areahint expandarea <域名>`
- `/areahint expandarea select <域名>`
- `/areahint expandarea continue`
- `/areahint expandarea save`
- `/areahint expandarea cancel`
- `/areahint shrinkarea`
- `/areahint shrinkarea <域名>`
- `/areahint shrinkarea select <域名>`
- `/areahint shrinkarea continue`
- `/areahint shrinkarea save`
- `/areahint shrinkarea cancel`
- `/areahint dividearea`
- `/areahint dividearea select <域名>`
- `/areahint dividearea continue`
- `/areahint dividearea save`
- `/areahint dividearea name <新域名名称>`
- `/areahint dividearea level <1-3>`
- `/areahint dividearea base <上级域名>`
- `/areahint dividearea color <颜色>`
- `/areahint dividearea cancel`
- `/areahint addhint`
- `/areahint addhint select <域名>`
- `/areahint addhint continue`
- `/areahint addhint submit`
- `/areahint addhint cancel`
- `/areahint deletehint`
- `/areahint deletehint select <域名>`
- `/areahint deletehint toggle <顶点索引>`
- `/areahint deletehint submit`
- `/areahint deletehint cancel`

### 显示与客户端配置

- `/areahint frequency`
- `/areahint frequency <1-60>`（支持小数）
- `/areahint hintrender`
- `/areahint hintrender <cpu|opengl|vulkan>`
- `/areahint titlestyle`
- `/areahint titlestyle select <style>`
- `/areahint titlestyle cancel`
- `/areahint titlesize`
- `/areahint titlesize select <size>`
  - 主字号可选预设或自定义倍率，例如 `/areahint titlesize select custom:1.25`。可视化指令中的“自定义”只需输入数字。
- `/areahint titlesize cancel`
- `/areahint replacesubtitlesize`
- `/areahint replacesubtitlesize select <size>`
  - 副字号也支持 `custom:1.25`。用 `auto` 恢复跟随主字号。两项都只修改本机当前方案。
- `/areahint replacesubtitlesize cancel`
- `/areahint replacebutton`
- `/areahint replacebutton confirm`
- `/areahint replacebutton cancel`
- `/areahint language`
- `/areahint language select <语言代码>`
- `/areahint language cancel`
- `/areahint boundviz`
- `/areahint replacesoundevent`
- `/areahint replacesoundevent category <分类> [页码]`
- `/areahint replacesoundevent instrument <声音ID> [页码]`
- `/areahint replacesoundevent select <声音ID> <音高>`
- `/areahint replacesoundevent none`
- `/areahint replacesoundevent cancel`
- `/areahint soundlevel [0-1]`

### 副字幕、描述与签名

- `/areahint addsubtitle`
- `/areahint addsubtitle select <域名>`
- `/areahint addsubtitle color <颜色>`
- `/areahint addsubtitle confirm`
- `/areahint addsubtitle cancel`
- `/areahint replacesubtitle`
- `/areahint replacesubtitle select <域名>`
- `/areahint replacesubtitle color <颜色>`
- `/areahint replacesubtitle confirm`
- `/areahint replacesubtitle cancel`
- `/areahint deletesubtitle`
- `/areahint deletesubtitle select <域名>`
- `/areahint deletesubtitle confirm`
- `/areahint deletesubtitle cancel`
- `/areahint replacesubtitlecolor`
- `/areahint replacesubtitlecolor select <域名>`
- `/areahint replacesubtitlecolor color <颜色>`
- `/areahint replacesubtitlecolor confirm`
- `/areahint replacesubtitlecolor cancel`
- `/areahint adddescription`
- `/areahint adddescription search [关键词]`
- `/areahint adddescription select <域名>`
- `/areahint adddescription text <描述>`
- `/areahint adddescription confirm`
- `/areahint adddescription cancel`
- `/areahint replacedescription`
- `/areahint replacedescription search [关键词]`
- `/areahint replacedescription select <域名>`
- `/areahint replacedescription text <描述>`
- `/areahint replacedescription confirm`
- `/areahint replacedescription cancel`
- `/areahint deletedescription`
- `/areahint deletedescription search [关键词]`
- `/areahint deletedescription select <域名>`
- `/areahint deletedescription confirm`
- `/areahint deletedescription confirm2`
- `/areahint deletedescription cancel`
- `/areahint adddimensionalitydescription`
- `/areahint adddimensionalitydescription search [关键词]`
- `/areahint adddimensionalitydescription select <维度域名>`
- `/areahint adddimensionalitydescription text <描述>`
- `/areahint adddimensionalitydescription confirm`
- `/areahint adddimensionalitydescription cancel`
- `/areahint replacedimensionalitydescription`
- `/areahint replacedimensionalitydescription search [关键词]`
- `/areahint replacedimensionalitydescription select <维度域名>`
- `/areahint replacedimensionalitydescription text <描述>`
- `/areahint replacedimensionalitydescription confirm`
- `/areahint replacedimensionalitydescription cancel`
- `/areahint deletedimensionalitydescription`
- `/areahint deletedimensionalitydescription search [关键词]`
- `/areahint deletedimensionalitydescription select <维度域名>`
- `/areahint deletedimensionalitydescription confirm`
- `/areahint deletedimensionalitydescription confirm2`
- `/areahint deletedimensionalitydescription cancel`
- `/areahint addsignature`
- `/areahint addsignature select <域名>`
- `/areahint addsignature name <玩家名>`
- `/areahint addsignature confirm`
- `/areahint addsignature cancel`
- `/areahint deletesignature`
- `/areahint deletesignature select <域名>`
- `/areahint deletesignature name <玩家名>`
- `/areahint deletesignature confirm`
- `/areahint deletesignature confirm2`
- `/areahint deletesignature cancel`

---

## ExpandArea 与 ShrinkArea 补充说明

### ExpandArea（域名扩展）

#### 方式一：直接指定域名（推荐）
```text
/areahint expandarea <域名>
```
- 支持 Tab 补全
- 只显示你有权限扩展的域名
- 直接进入记录顶点流程

#### 方式二：从列表选择
```text
/areahint expandarea
```
- 显示可点击的域名列表
- 点击对应按钮选择域名

### ShrinkArea（域名收缩）

#### 方式一：直接指定域名（推荐）
```text
/areahint shrinkarea <域名>
```
- 支持 Tab 补全
- 只显示你有权限收缩的域名
- 直接进入记录顶点流程

#### 方式二：从列表选择
```text
/areahint shrinkarea
```
- 显示可点击的域名列表
- 显示权限提示
- 点击对应按钮选择域名

### 常见流程子命令

#### ExpandArea 子命令
- `/areahint expandarea continue`
- `/areahint expandarea save`
- `/areahint expandarea cancel`

#### ShrinkArea 子命令
- `/areahint shrinkarea continue`
- `/areahint shrinkarea save`
- `/areahint shrinkarea cancel`

</details>

---

<a id="server-config"></a>

## 服务端配置与审批

服务端启动时读取运行目录下的全局 `areas-hint/server-config.json`。修改此文件后重启服务端；客户端世界目录中的同名文件是连接时同步的副本。

```json
{
  "submit_approval": true,
  "submit_urban_area": false,
  "force_use_areahint": false,
  "default_gamemode": "survival",
  "PreventMobSpawning": -1
}
```

| 配置项 | 默认值 | 行为 |
|---|---|---|
| `submit_approval` | `true` | 普通玩家已获授权的域名修改先提交审批；OP 即时修改 |
| `submit_urban_area` | `false` | 独立启用城市化申请，关闭时隐藏命令和可视化入口 |
| `force_use_areahint` | `false` | 登录前校验客户端模组，并启用服务端域名游戏模式控制 |
| `default_gamemode` | 服务器默认模式 | 域名未指定合法模式或玩家离开所有域名时使用 |
| `PreventMobSpawning` | `-1`（关闭） | 阻止敌对怪物在指定等级及更深层域名内生成或从外部进入。填 `2` 保护二级、三级及以后的域名，按各域名的轮廓和高度生效。填 `0.5` 保护整个维度。 |

示例中的 `survival` 不是固定的补齐值：服务端会从自己的默认模式初始化 `default_gamemode`，专用服务器对应 `server.properties` 的 `gamemode`。已有合法值会保留。缺失字段或非法值会自动补齐 / 修复；损坏的 JSON 会先备份为 `server-config.invalid-*.json.bak`，再生成默认配置。

### 提交、预览与回复

1. 普通玩家完成已获授权的创建、删除、几何编辑、重命名、颜色、高度、签名、副字幕或描述修改后，服务端保存申请，正式域名等待审批后更新。
2. 长按绑定键打开可视化面板。OP 使用“提交审批”查看申请，普通玩家使用“审批回复”查看自己的结果。
3. OP 可填写意见并选择“同意”“不同意”或“打回”。申请详情支持临时边界预览、传送及增删顶点；这些编辑不会提前写入正式文件。
4. 被打回的申请可继续修改并重新申请，历史意见会保留。离线玩家的回复会在下次连接时同步。

审批沿用玩家原有权限。若正式域名在申请期间发生变化，服务端会核对最新数据。多人世界单独启用 `submit_urban_area` 时，城市化仍需按配置审批。

加入未安装域名模组的服务器时，你可以用 `/areahint easyadd`、`/areahint crosshairadd`、`/areahint add` 和 `/areahint editviz` 创建或编辑个人域名。数据按服务器地址、端口和玩家账号保存在本机，只有自己可见，重进同服可以继续编辑。

预览按钮会自动调用以下分支，通常无需手动输入；索引从 `0` 开始：

```text
/areahint tcp approval <申请ID> [索引]
/areahint addhint approval <申请ID> [索引]
/areahint deletehint approval <申请ID> [索引]
```

### 客户端模组校验与域名游戏模式

开启 `force_use_areahint` 后，玩家必须安装支持登录握手的客户端模组，且模组版本不低于服务端。缺少模组或版本过旧时会拒绝进入并提供下载地址。

此时服务端根据自己的玩家坐标、当前维度和正式域名数据选择最深层域名，应用其 `gamemode`；缺失或非法时使用 `default_gamemode`，不继承父域名模式。关闭客户端标题提示不会关闭这一功能。

使用 `/areahint replaceareagamemode` 选择域名和游戏模式，或通过可视化面板进入同一向导。默认需要权限等级 `2`，LuckPerms 节点为 `areahint.command.replaceareagamemode`。保存后会完整重载并同步域名。

详细操作与存储规则见 [命令使用说明](./COMMAND_USAGE.md)。

---

<a id="data-format"></a>

## 数据格式与配置说明

### 域名数据格式（JSON）

下面是单个域名对象。`overworld.json`、`the_nether.json`、`the_end.json` 的根节点应为对象数组，例如 `[ { ... } ]`。一级顶点与二级顶点均使用 `x` / `z` 坐标，高度由 `altitude` 单独控制。

```json
{
  "name": "精灵森林",
  "vertices": [
    { "x": 0, "z": 10 },
    { "x": 10, "z": 0 },
    { "x": 0, "z": -10 },
    { "x": -10, "z": 0 }
  ],
  "second-vertices": [
    { "x": -10, "z": 10 },
    { "x": 10, "z": 10 },
    { "x": 10, "z": -10 },
    { "x": -10, "z": -10 }
  ],
  "altitude": {
    "max": 100,
    "min": 0
  },
  "level": 2,
  "base-name": "蛮荒大陆",
  "signature": "player_name",
  "signatures": ["friend_name"],
  "color": "#55FFAA",
  "surfacename": "精灵森林",
  "subtitle": "林间风声与古树低语",
  "subtitlecolor": "#AAFFCC",
  "type": "rural",
  "gamemode": "adventure"
}
```

示例中的二级域名需要已有一级域名“蛮荒大陆”作为上级；独立的顶级域名可改为 `"level": 1`、`"base-name": null`。

### 字段说明

| 字段 | 含义 | 说明 |
|---|---|---|
| `name` | 域名名称 | 玩家进入区域时看到的名称基础 |
| `vertices` | 一级顶点 | 多边形本体顶点，决定真实区域形状 |
| `second-vertices` | 二级顶点 | 辅助边界顶点，通常用于快速预筛选 |
| `altitude.min` | 最低高度 | 玩家高度低于此值时不触发 |
| `altitude.max` | 最高高度 | 玩家高度高于此值时不触发 |
| `level` | 域名等级 | 普通域名使用整数；数值越大层级越低 |
| `base-name` | 上级域名 | 指向上一级域名；顶级域名可为 `null` |
| `signature` | 创建者 | 可为玩家名或 `null` |
| `signatures` | 扩展签名 | 额外可操作玩家列表，可为空数组或省略 |
| `color` | 域名颜色 | 推荐使用十六进制颜色值，也支持模组定义的闪烁颜色 |
| `surfacename` | 联合 / 表面域名 | 用于显示层面的联合名称，可为 `null` |
| `subtitle` | 域名副字幕 | 可选字段；为空或不存在时不显示 |
| `subtitlecolor` | 副字幕颜色 | 可选字段；支持十六进制颜色或闪烁颜色 |
| `type` | 域名类型 | `rural`（乡村）或 `urban`（城市）；缺失时按 `rural` 处理 |
| `gamemode` | 域名游戏模式 | 可选字段；仅在 `force_use_areahint` 开启时应用，缺失或非法时使用服务端默认模式 |

### 关于 `level`
- `1` 表示顶级域名
- `2` 表示二级域名
- `3` 表示三级域名
- 依此类推
- **数字越大，层级越低**
- 维度域名在概念上属于 `0.5` 级，但通常单独存储，不直接与普通区域 JSON 混写

### 配置文件格式（`config.json`）

客户端配置位于游戏运行目录下的 `areas-hint/config.json`。以下为默认值；未锁定的语言设置可以跟随游戏语言。

```json
{
  "frequency": 1,
  "hintRender": "OpenGL",
  "titleStyle": "mixed",
  "enabled": true,
  "recordKey": 88,
  "titleSize": "medium",
  "subtitlesize": "auto",
  "boundVizEnabled": false,
  "xaeroMinimapOverlayEnabled": true,
  "xaeroWorldMapOverlayEnabled": true,
  "language": "zh_cn",
  "languageLocked": false,
  "teleportFormat": "tp",
  "soundEvent": "none",
  "soundPitch": 1.0,
  "soundLevel": 1.0
}
```

### 配置项说明

| 字段 | 含义 | 说明 |
|---|---|---|
| `frequency` | 每秒最大检测次数 | 默认 `1`；命令范围 `1–60`，支持小数；数值越高，检测间隔越短 |
| `hintRender` | 提示文字渲染模式 | 可选 `CPU`、`OpenGL`、`Vulkan`（实验性） |
| `titleStyle` | 域名标题样式 | 可选 `full`、`simple`、`mixed` |
| `enabled` | 客户端提示开关 | `true` 时显示域名提示，`false` 时关闭 |
| `recordKey` | 绑定键键码 | 默认 `88`，对应 X 键；录点、描述查询和指令可视化入口共用此键 |
| `titleSize` | 域名标题大小 | 可选 `extra_large` 到 `extra_small`，也支持 `custom:<倍率>` |
| `subtitlesize` | 副字幕大小 | 默认 `auto`，也支持标题大小同一套预设和 `custom:<倍率>`；兼容读取旧字段 `subtitleSize` |
| `titleProject` | 生效的跳字快照 | 可选。保存时长、样式、规则、图层、时间轴、组件、音轨和绘画原稿的引用，缺省时沿用原有动画 |
| `titleProjectId` / `titleProjectName` | 本机关联 | 已应用工程的本地标识与名称。工程改名后通过标识查找新名称 |
| `titleFontId` / `titleImages` | 素材引用 | 公共字体和附加的图片原稿。未指定字体时沿用旧的 `title-font.ttf` |
| `boundVizEnabled` | 边界可视化开关 | 控制 `/areahint boundviz` 的持久状态 |
| `xaeroMinimapOverlayEnabled` | Xaero 小地图覆盖层 | 默认 `true`，需安装匹配版本的小地图 |
| `xaeroWorldMapOverlayEnabled` | Xaero 世界地图覆盖层 | 默认 `true`，需安装匹配版本的世界地图 |
| `language` | 模组语言 | 对应语言文件名，例如 `zh_cn`、`en_us` |
| `languageLocked` | 语言锁定 | 为 `true` 时不跟随游戏语言自动切换 |
| `teleportFormat` | 传送命令头 | 默认 `tp`，可设置为 `minecraft:tp`、`teleport` 等有效命令头 |
| `soundEvent` | 切换音效 | 默认 `none`（关闭），或可用的声音事件 ID |
| `soundPitch` | 音高 | 默认 `1.0`，范围 `0.5–2.0` |
| `soundLevel` | 音量 | 默认 `1.0`，范围 `0.0–1.0` |

### 域名跳字编辑器

长按绑定键（默认 **X**），选择 **设置 → 域名跳字编辑器**。编辑器读取本机已生效的设置。返回设置时，尚未点“完成”的改动会保留，编辑器明确修改过的同名设置会同步显示。切换工程并应用会带入该工程的整套跳字公共参数。取消外层设置不会撤销编辑器已应用的改动。

**只调一小段**　把播放头放到想看的起点按 I，移到终点按 O，再播放或打开循环。也可以直接选中片段或多个关键帧，按 Shift+空格循环选区。点紫色区间按钮或按 Alt+X 恢复整段试播。[查看区间试播、轨道查找和保存图解](docs/area-title-workflow/README.md)

**从游戏预设开始**。点 **快捷 → 游戏预设** 或 **工程 → 游戏预设**，选中游戏名，点 **播放** 或 **全屏预览**。点 **载入副本** 继续修改，点 **应用** 后，下次进入域名时生效。只想留作备选，点 **工程 → 保存** 即可。浏览不会替换草稿，已有修改会在载入前提示保存。

[查看 10 款游戏的 11 套预设与实机画面](docs/area-title-presets/README.md)。原神的普通白字和高危险度红字分开选择。空洞骑士可切换首访与回访试播。所有预设都使用本地域名和副字幕，保留公共提示音、音高和音量。载入会替换整份跳字工程，原工程有自制音轨时请先保存。

- **快捷 → 公共设置 → 编辑样式 → 随屏幕缩放** 可切换当前样式的缩放方式。预设默认随画面等比缩放，旧工程保持原有 GUI 像素尺寸。
- **创作 → 文字排版** 可选本机衬线体、无衬线体、粗体及粗斜体，也可以换成自己的 TTF。不同机器的字形可能略有不同。**文字外观 → CPU 底色** 控制是否自动补黑底，手动设定的底色仍生效。

- 画布显示打开时的域名、颜色和副字幕。没有副字幕的地点只显示标题。点击右上角的“域名预览”可改看示例，点“全屏预览”按游戏实际尺寸查看。播放会带上当前样式启用的音轨，暂停、拖动播放头和逐刻定位时静音。
- **快捷 → 公共设置 → 编辑样式** 直接选要修改的样式。触发分配仍在 **触发** 页。用 **公共标题格式** 切换完整、简洁和混合，影响使用原主字幕的图层。需要暂时隐藏自定义排版时点“原主字幕”，可以随时恢复。
- **公共字体** 可导入 TTF，点文件名后应用于继承层。画布下的“字体”和创作页的“文字排版”仍编辑当前层。**公共提示音** 支持搜索、试听、切换事件、音高和总音量。选旧提示音后仍可从 **音频** 切回多轨。
- 点主字幕、副字幕两侧的 `−` / `+` 切换预设，或点中间数值输入 0.1 至 8 的倍率。副字幕支持“自动”。原来的 `/areahint titlesize` 和 `/areahint replacesubtitlesize` 仍可单独修改字号。
- 点入场、停留、退场数值输入刻数。每刻 50 毫秒，默认依次为 10、60、6 刻。把停留改为 100 刻，第 110 刻开始向上淡出，第 116 刻结束。拖动时间轴定位，空格播放或暂停，Page Up / Page Down 逐刻移动，按住 Shift 每次移动 10 刻。焦点在时间轴时也可用左右键逐刻移动。
- **应用** 把当前草稿写入客户端配置，下一次进入域名时使用。**默认时长** 只重置正在编辑的样式。公共字号、其他样式和触发规则会保留。

#### 调色与常用操作

在编辑器里按 **F1** 或点 **?** 打开操作速查。可按 1–5 切换分类，滚轮翻看，Esc 返回。小窗下点击右栏顶部的属性名，能直接跳到“内容”“文字外观”“相对布局”等页面。

- **调色**。点文字色、渐变末色、描边与底色、画笔前后景色、截图文字颜色或纯色预览背景旁的色块。右侧竖条调色相，方框横向调饱和度、纵向调明度。可以直接输入 H/S/V、RGB 和 `#RRGGBB`，画笔还支持 A 通道和 `#AARRGGBB`。点击左侧预览放大，再次点击或按 Esc 返回。点原色色块回到打开时的状态，确认后整次试色可一步撤销。
- **复用颜色**。调色器内按 I 从预览背景、原稿或截图取色。试色窗口列出最近确认或拾取的颜色和工程用色。点星号收藏当前色，最多 64 个，存放在本机 `areas-hint/title-swatches.json`。收藏立即保存，取消试色不会撤回收藏，导出也不会带走个人色板。
- **变色动画**。在 **创作 → 内容** 或 **文字外观** 点颜色旁的 ◇，在时间轴的关键帧色块设置起始色。移动播放头后点属性色块，试色并确认即可在该时刻写入新点。取消会移除临时点。例子中第 10 刻为 `#FF3355`，第 30 刻为 `#33DDFF`，线性过渡的第 20 刻是 `#9988AA`。颜色点覆盖静态值，删除该通道的全部关键帧后恢复原色或继承。工程含颜色关键帧时需要支持内部版本 12 的客户端，分享扩展名仍为 `.areahints`。
- **输入数值或文字**。首次点击选中原值，可直接覆盖、再次单击定位光标或拖选。支持 Ctrl+X / C / V 和局部撤销。固定文字和试播副字幕可用 Shift+Enter 换行。横拖变换、排版、音量等数值，或点入后用 ↑ ↓ 微调，Shift 加速十倍。Esc 先取消当前输入或拖动。
- **连续填值**。点入一组输入框后，用 Tab 确认当前值并跳到下一个，Shift+Tab 反向移动。可连续输入三段时长、位置和缩放、关键帧时间与数值、音频切点等。数值不完整时先修正或按 Esc。每次确认的改动可分别撤销。

直接试用[暮潮.areahints](docs/area-title-tools/暮潮.areahints)。拖入后从 **创作 → 内容** 修改两处颜色关键帧，标题会显示你所在的域名。[查看实机截图、参考软件对照和验证记录](docs/plans/2026-12-26-area-title-editor-tools-review.md)

#### 用《星港》试做渐变、动画和花饰

拖入[星港.areahints](docs/area-title-advanced/星港.areahints)，进 **创作** 并定位到第 40 刻。主字幕会换成当前域名，两侧花饰贴着实测字宽移动。操作图见[星港制作与验证记录](docs/plans/2026-12-26-area-title-editor-advanced.md)。

- **文字渐变**。选主字幕，在 **文字外观** 点渐变末色旁带加号的色带。点击空处加色标，点色块调色，拖动或输入百分比定位。每条渐变最多 16 个色标，包含首尾两端。起色可继承域名，末色可跟随起色。已经打点的端色仍从颜色关键帧编辑。
- **色标快捷键**。Tab、Shift+Tab 或滚轮选择色标。左右键移动 1%，Ctrl 精调到 0.01%，Shift 移动 10%。Shift 拖动按 5% 吸附，Alt 拖动或 Ctrl+D 复制。Delete 删除中间色标。Esc 先取消当前拖动。Ctrl+Z、Ctrl+Y 撤销和重做色标修改，确认后工程只记一步。
- **渐变库**。文字、像素画笔和矢量填充共用 12 条内置色带。星号将当前色带收藏到本机 `areas-hint/title-gradients.json`，最多 64 条。收藏立即保存，独立于工程。画稿保留色号内的透明度、渐变类型和曲线。文字使用 RGB，独立不透明度曲线与图层、关键帧和逐字动画的不透明度相乘。
- **联动花饰**。双击任意一侧花饰进入组件 #2，把内部倍率从 0.68 改为 0.9，点 **更新源** 或按 Ctrl+S 返回。两边会一起变大。要只改一侧，先选它并点 **组件实例 → 独立源**。在主时间轴按 Ctrl+Z 可撤销整次源编辑，点 **应用** 才会改变后续进入域名时的跳字。

#### 用《晨岬》试做跨片段动画

拖入[晨岬.areahints](docs/area-title-interchange/晨岬.areahints)，在 **创作** 定位到第 45 刻。海面上方的图标来自[这份 SVG](docs/area-title-interchange/晨岬.svg)，地名和副字幕取自你的世界。[图文教程与跨版本验证](docs/plans/2026-12-26-area-title-editor-interchange.md)

1. **跨片段改时**。在创作或音频工作区按 Shift+U，或点时间轴的 **联合**。V 表示视觉层，A 表示音轨，斜线后是片段序号。在两行空白处拖框，或按 Ctrl+A 选中四点。把 → 起点从 10 改到 14，图标缩放和标题位移会一起后移 4 刻。拖首尾点时按住 Alt 可缩放整组时间，双击菱形编辑原通道数值。
2. **渐变不透明度**。选主字幕，进入 **文字外观 → 编辑渐变**，按 A 切换颜色与不透明度。在曲线上拖动改变位置和高度，下方方块只改位置。左右键改位置，上下键改不透明度。颜色与不透明度各有最多 16 个点，每段的中点可设为 1%–99%。单字标题使用不透明度曲线的中央值。
3. **交换 SVG**。拖入一个静态 SVG 打开矢量画稿，已有画稿会把新图层等比放入当前画布。矢量页按 G 拖出渐变轴，Shift+G 恢复自动方向。点绘画页顶部的 **SVG** 或按 Ctrl+Shift+E，选择当前帧可见矢量、当前层或当前路径，导出到 `areas-hint/title-exports/`。同名文件自动编号。
4. **确认范围**。输入限 2 MiB，支持常用图形、路径、局部复用、基础样式、渐变、裁剪和黑白矢量蒙版。外部资源、脚本、文字和滤镜需要先在绘图软件中转换或移除。SVG 分享静态图形。要保留图层历史、像素、域名绑定和动画，请分享 `.areahints`。

#### 管理和分享工程

想从现成的工程开始，可以打开[沿岸手记 · 12 套原创跳字](docs/area-title-examples/README.md)。每张预览下都有可导入的 `.areahints`。主行读取你所在的域名，示例选择了 Minecraft 字体，默认静音。

1. 点左上角 **工程**。第一次可以直接保存现有设置，也可以 **新建** 并命名。**保存** 更新编辑中的工程，**另存为** 创建独立副本并继续编辑它。两者都不改变游戏中的跳字。
2. 在本地工程列表选中一行，点 **打开** 切换草稿，或 **复制**、**重命名** 这份已保存的工程。**恢复默认** 建立可预览的默认草稿。带 `*` 的草稿尚未保存，切换、取消或按 Esc 退出时可以保存、放弃修改或返回编辑。
   - 按 Ctrl+O 打开工程列表，直接输入名称片段搜索。↑ ↓ 或 Page Up / Down 选择，Enter 打开。Esc 先清除筛选。Ctrl+N 可新建工程。
   - 工程已保存过且与本地文件对应时，Ctrl+S 或创作页的 **保存** 会留在当前页面，保留试播和撤销历史。首次保存需要命名，Ctrl+Shift+S 另存为。保存冲突时可保留手头的草稿并另存。
3. 回到编辑器 **应用**，以后重开会显示上次生效的内容，包括旧指令改过的公共设置。想保留可单独切换的版本，请先 **保存**。当生效内容和本地工程不同，首次保存会建议新名称，避免覆盖另一版。
4. 在 **工程 → 导出** 核对当前草稿所用的字体、WAV、图片和游戏声音。逐项选择有权分享的文件，不能随包分发的点 **不随包分发**。确认导出至客户端的 `areas-hint/title-exports/<工程名>.areahints`，同名文件自动加序号。游戏声音只记录 ID，接收者需要相应的游戏资源或资源包。
5. 把一个 `.areahints` 拖入编辑器或点 **工程 → 导入**。使用路径输入框时粘贴完整路径并点“下一步”。先用本机域名或模拟样本预览，继续编辑，确认后保存或应用。导入只创建草稿，已入库的素材在取消后保留。
6. 缺失素材标有 `!`。普通导入会为同名的 WAV、TTF 和 PNG 自动编号，避免替其他工程补上缺件。要主动补齐，请从 **工程 → 导出** 进入资源核对页，选中缺件，点 **重新链接** 或拖入同类型文件，更新本工程内所有相同引用。暂不补齐时字体回退为游戏字体，缺失的 WAV 静音。重新链接能撤销，原来的切点和关键帧保留。

本地工程位于 `areas-hint/title-projects/`，备份时请连同 `title-fonts/` 和 `title-media/` 一起保存。跨客户端只需发送导出的包。包内不含本地工程 ID、世界文件、预览样本、到访记录或无关配置。自定义固定文字和素材文件名会随工程分享。

#### 按等级编辑

1. 在 **模拟** 选择等级、首访或回访以及样本。也可以保留打开时的实际域名。切到 **触发 → 新增规则**，输入目标等级或选“维度”（0.5 级）。新规则默认复制当前样式，点“分配”可改为复用已有样式。
2. 点击“到访”“副字幕”“联合域名”可设置条件。条件同时满足才命中，用上下箭头调整优先级，第一条匹配的规则生效。可以只配首访、只配回访或都不限。未命中时使用默认样式。删除样式会让引用它的规则改用默认样式。
3. 在 **图层** 切换要编辑的样式和图层。可添加、删除、上下移动，选择文字来源、真实名称或显示名。各层可调 X/Y 偏移、相对倍率、颜色（如 `#55FFFF`，点 × 恢复继承）、动效与下划线。回到 **快捷** 可单独调整这套样式的三段时长。
4. 回到 **模拟** 检查命中的规则和样式。用“模拟进入”连续试播不同样本。试播不消耗首访。首访按当前连接、维度与域名 ID 区分，旧数据使用真实名称。切维度保留记录，退出重进重新计算。原有的返回上级时隐藏跳字仍生效。
5. 点预览下方的 **命中详情** 查看等级、到访、副字幕和联合域名条件。用左右箭头检查各层的来源、当前值和动效。空副字幕、断链、隐藏或被独显排除的图层会显示相应原因。

例如给四级域名新建规则，把“原主字幕”改为“当前域名”，保留“副字幕”。添加“向上 N 级”，填 2 并移到最上面，再添加“指定第 N 级”，填 1 并放在末尾。对 **望川郡 → 白鹭渡 → 旧码头 → 北门**，四行依次为 **白鹭渡、北门、往来皆是客、望川郡**。把 2 改成 1，第一行变为“旧码头”。切换无副字幕样本，副字幕、它的下划线和占位一起收起。

等级只能从当前真实父链中取值，断链、循环、错级时收起不可用的图层。显示名优先取联合域名。同名的真实域名可以分别触发。副字幕始终取当前普通域名自己的 `subtitle` 和 `subtitlecolor`，用原指令管理。维度域名没有副字幕。复杂排版在标题样式处显示“自定义”。旧 `titlestyle` 选择会暂时启用标准主副行，在编辑器点“启用自定义排版”可切回。公共字号、字体和声音仍由原设置控制。

#### 创作画布与多轨时间轴

**从鼠标开始**　右击标尺、片段或关键帧，菜单会显示操作对象和指针处的时刻。按 Esc、右击或单击菜单外部可关闭。点片段后按 F1，直接查看时间轴操作。可跟着[实机图解](docs/area-title-pointer/README.md)练习分割、框选和改缓动。

**找到某一层**　点时间轴的放大镜或按 Ctrl+F，按名称、编号（V1、A2）、当前文字或声音文件名搜索。按 Enter 定位，播放头若已在片段内会留在原处。右击轨名或按 Ctrl+R 可命名图层、音轨。名称只供编辑识别，会随工程分享。清空名称可恢复自动标签。

工程名旁的星号表示有未保存改动。点 **保存** 保留当前版本，点 **素材库** 开关左侧抽屉，用右侧的小箭头收起或展开功能区。小窗可以切换抽屉与属性。搜索素材，点星号收藏，输入文件夹名后点分配。收藏和文件夹存放在本机 `title-collections.json` 中，不随工程导出。

把图片拖入画布或点 **插入**，选中后可直接打开裁剪、镜像、蒙版与绘画。把声音拖到视觉轨道会在对应时刻新建音轨。拖到已有音轨则加入该轨。时间轴可切换轨道高度，音量点、波形和标记沿同一时标显示。

在 **创作** 中编辑当前样式。它和 **快捷**、**图层** 共用一份草稿，切页保留选择和播放头。宽窗口左边可直接选工具，窄窗口点击右栏顶部的属性名直接跳页，也可以用两侧箭头或在标题上滚动切页。悬停图标查看操作名。可拖动两处分隔条，或收起属性栏和时间轴。

1. **摆放文字**。点画布上的文字或轨名，拖动定位，拖八个白色控制点缩放，拖橙色控制点旋转。拖空白处框选，按住 Ctrl 或 Shift 加选，也可开启“多选”。用“排列”对齐到屏幕或选区、等距分布。用“视图”放大选区、平移、切换背景、参考线和安全区。这些辅助项仅供编辑时参考。
   - **全屏预览 → 背景** 和 **创作 → 视图 → 背景** 共用同一选择，文字来源独立。游戏画面在全屏下透出。支持即时读取的 OpenGL 客户端可冻结一帧。延迟提交或 Vulkan 客户端可在背景页拖入本机 PNG。参考图采样到最多 160×100，便于观察明暗和位置，不写素材库、不随工程分享。点 **隐藏控件** 检查下方字幕，单击或按 Esc 恢复。
   - 安全区标出准星、聊天、快捷栏、生命与饥饿、Boss 血条、药水效果和小地图的大致范围。第三方界面可能有不同布局。
2. **编辑内容**。双击对象打开“内容”。固定文字可直接输入，域名和副字幕只改绑定与表现。“自动排布”按行排列，缺失数据会收起。“自由定位”相对屏幕水平中心、四分之一高度定位，不占行高。用“变换”输入位置、倍率、纵向拉伸、角度和不透明度。
3. **编排片段**。每层一条视觉轨，轨名可拖动排序，上轨覆盖下轨。可锁定、隐藏或独显。拖片段中间移动，拖边缘修剪。点击剪辑工具依次切换波纹、滚动和速率拉伸。波纹会平移后续片段，滚动调整相邻片段的公共切点，拉伸改变播放速度。定位后可分割、复制、删除或添加片段。选择多层后拖动片段可整体移动。
4. **安排时间**。点标尺数字区定位，拖下方三色条分界改整体阶段。点击时间单位轮换刻、秒、毫秒。关闭吸附可精确到毫秒。用 `−` / `+` 缩放时间轴，`<` / `>` 平移，`=` 适配全长。点“标记”在播放头增删对齐点。在“片段”页可指定自己的开始和三段时长，或恢复继承。比如设置一段 0、0、6 刻的片段并绑定“退场开始”，将整体停留从 60 改为 100 刻，它就从第 70 刻移到第 110 刻，在第 116 刻结束。
5. **制作动画**。在“变换”点属性旁的 ◇ 添加关键帧。移动播放头，再加一点，点 `=` 数值输入目标值。位置和角度是相对偏移，倍率和不透明度是乘数。拖菱形移动关键帧，左端点控制到下一点的曲线。在“曲线”中拖贝塞尔控制点或直接输入坐标。“效果”可叠加、调整强度、调序和开关动效。
   - 在 **关键帧** 或 **曲线** 选中点，点时间旁的绑定按钮，依次切换固定时刻、开始、入场结束、退场开始、结尾和比例。切换时点留在原处。拖动或输入时刻可改变偏移或比例，悬停查看解析结果。
   - 例如将合拢动画的两个点分别放在退场开始、结尾，再选择对应绑定。回到快捷页改停留，两个点会一起移动。停留为零时重合的点仍保留，恢复时长后可以分别编辑。旧工程的固定点保持原源时刻。
   - 剪辑后只能选择片段范围内的点，包含两端。范围外的点仍参与插值，恢复裁切后可继续编辑。
   - 在片段的关键帧空白处跨属性拖框。按 Ctrl 或 Shift 点击菱形可加选或取消，点左侧属性名可切换整行。Ctrl+A 选择当前片段裁切范围内的点。拖动任一选中点可整体平移，Alt 拖首尾点可等比改时。也可直接输入整组起点（→）和跨度（↔）。发生同通道冲突时保留原有点。
6. **复用作品**。在“组件”保存所选图层，或单独保存当前片段的动效。插入组件会生成可解组、可独立编辑的副本。用“更新”替换库内模板。应用动效会替换所选片段的关键帧和效果。按 Ctrl+A 全选，Ctrl+G 组合，Ctrl+Shift+G 解组，Ctrl+D 复制，Delete 删除。在画布或轨名上操作时编辑图层，点中片段后编辑片段，点关键帧后编辑选中的点。Ctrl+X / C / V 在当前工程内剪切、复制和粘贴同类对象。Ctrl+Z 撤销，Ctrl+Y 或 Ctrl+Shift+Z 重做。
   - **链接插入** 会把组件作为一个实例加入时间轴。可以独立设置位置、缩放、旋转、透明度、裁切和变速。双击实例可逐级进入源时间轴，局部时间从零开始。**更新源** 返回上一层并同步引用，**返回** 可放弃草稿。**换源** 切换到另一个可用组件，**独立源** 复制该实例使用的整套嵌套定义。组件仍被引用时不能删除。
   - 同一组件里的多个组会分别保留内部参照。若解组或重组会改变“相对组”的参照对象，该层将直接引用原来的参照层。

| 操作区域 | 鼠标和键盘 |
| --- | --- |
| 画布 | 滚轮围绕指针缩放，中键拖动平移。Alt 单击轮选鼠标下重叠的未锁定图层，再直接拖动选中的层。右击图层打开内容属性，右击空白打开视图。Ctrl 拖动生成副本，自动排布的副本转为自由定位。 |
| 选中对象 | 方向键移动 1 像素，Shift 加速至 10 像素。Shift 拖动限制方向，角点等比缩放，旋转按 15° 步进。Alt 暂停吸附。Ctrl+Shift+C / V 复制或粘贴文字外观，保留各层的内容、时间和相对定位。 |
| 时间轴 | 滚轮在标尺上缩放，在多行轨道上滚动。Ctrl+滚轮以指针为中心缩放，Shift+滚轮或中键拖动平移。M 增删标记，Ctrl+← / → 跳到前后标记，↑ / ↓ 跳到选中轨道的剪辑点。 |
| 标记与对齐 | 右击标尺增删标记，拖金色标记改时刻，下方三色条仍用于调整阶段。移动片段时，首尾都可吸附到播放头、标记和其他片段边缘。亮线指示对齐处。S 开关吸附，Alt 拖动可临时关闭。 |
| 试播区间 | 右击标尺设入点和出点，或右击片段选择 **循环试播选区**。紫色条标明试播范围。可在范围外定位和编辑，按播放时从入点开始。跨轨循环保留间隔。区间只用于预览，切换样式或工程会清除。 |
| 剪辑 | 点剃刀或按 C，在目标位置单击分割。Shift 单击切开该时刻所有未锁定轨道。V 或 Esc 退出剃刀。V、B、N、R 分别选择修剪、波纹、滚动、速率拉伸。Ctrl+K 分割所选片段，Ctrl+Shift+K 分割通过播放头的所有未锁定片段。右击单个片段可波纹删除。 |
| 片段多选 | 在空白处拖框，或按 Shift 单击增减片段、拖框增减整片选区。拖至上下边缘可翻行。金框表示入选，支持同层多段和跨视觉、音频轨道。拖动其中一段可整体平移，Ctrl 拖动已选片段可复制，松手放下，Esc 取消。 |
| 片段微调 | 选中片段后 Alt+左右键移动一刻，关闭吸附时为 1 毫秒，Shift 加速十倍。Ctrl+D 将副本追加到相关轨道末尾。Ctrl+X / C / V 剪切、复制或粘贴多选片段，保留原轨和相对时间。在创作页直接拖波形可移动或修剪，单击进入音频页。 |
| 联合 | Shift+U 打开，按全部、图层、音频或选中层筛选。Ctrl 或 Shift 加选点或整行，拖到上下边缘翻行。J / K 跳到筛选范围内的相邻点。Ctrl+C / X / V 按原轨道粘贴到播放头，同轨目标不明确或有冲突时整组保持原状。 |
| 关键帧 | 右击属性行空白处可在指针位置打点，右击已有点可选插值、复制或删除。右击多选中的点会操作整组。U 筛选已打点的属性，J / K 跳到当前通道的上一点或下一点。F9 设置缓入缓出。Alt+左右键平移选中点一刻，关闭吸附时为 1 毫秒，按住 Shift 则移动十步。Esc 取消多选。 |

#### 一次制作，按实际域名逐字播放

1. 在 **快捷 → 逐字动画** 开启“可见字符”，或在 **创作** 选中某个图层的片段再打开“逐字动画”。主字幕、副字幕、各级域名可以分别设置。只想看逐字效果时，把图层的基础动效选为“静止”，避免同时叠加整层渐显。
2. 在 **范围** 选择整段、可见字符、词、排版后的行或域名等级。等级模式按完整路径的各级分批。调起止百分比、方向、中心或随机种子。空格和分隔符可单独决定是否占拍，颜色码和换行不占拍。中心向外时，偶数个字中间两个同时开始。
3. 在 **节奏** 设置单元时长。固定总时长默认跟随片段入场。入场 10 刻、单元 4 刻时，2、3、7 字的启动间隔分别为 6、3、1 刻。自适应间隔会在入场时间不够时压短间隔。固定间隔超过原入场时顺延本片段的停留和退场，不移动其他片段。入场上限为 9999 刻，超过上限会压缩间隔。裁切、分割或变速后保留手动片长。小窗的三个数依次为单元序列用时、实际入场、片段长度。
4. 在 **变换** 设单元起始位移、倍率、旋转和不透明度，在 **曲线** 选择缓动或拖贝塞尔手柄。用 **组件** 保存动效或图层组合。切到 **模拟** 换样本，或点 **自填** 输入试播域名和副字幕，副字幕用 `/n` 换行。试播内容仅在编辑期间使用。

#### 图层字体、外观与相对布局

- 在原设置页保存的 `.ttf` 会同时收入游戏目录的 `areas-hint/title-fonts/`。也可直接把其他字体放入该目录再重开编辑器。点快捷页的字体或 **创作 → 字体排版**，为当前层选继承、Minecraft 或本地字体。文件缺失、字形不全或含原版格式样式时由游戏字体绘制，原引用保留。可在统一公共字体和图层字体之间切换。
- 字体排版支持横竖排、对齐、字间距和行间距。自动适配会缩小长标题，过长时优先换行。也可指定缩小适配、自动换行或手动换行。**文字外观** 可设阴影、描边、发光、渐变末色、底色、背景透明度、内边距和下划线。内边距为 20 时，饰线比文字框宽 40 个 GUI 像素。
- 在 **相对布局** 设最小和最大文字框宽度，0 表示不另设限制。相对屏幕时，X/Y 的 0%、50%、100% 分别锚定起边、居中、末边。参照另一层或组合首个非从属层时，0% 和 100% 向外贴边。比如 X 设 100%、Y 设 50%，在“变换”设 X 为 8，文字会停在参照层右侧 8 像素。缺少对应副字幕时，依附它的图层也收起。
- 点 ◇ 为字距、描边、发光和背景加相对变化，或在 **视觉效果** 为揭示百分比、波浪、模糊和粒子数打关键帧。揭示按字素顺序进行。发光和模糊使用有限次字形偏移采样，大段文字叠加效果时会增加绘制开销。

工程按实际用到的功能选择最低兼容版本。基础排版从版本 4 开始支持，音轨从版本 5 开始支持，颜色关键帧、可编辑多色标渐变、多路径原稿、链接组件分别需要版本 12、13、14、15。独立不透明度或自定义中点需要版本 16。渐变轴、亚像素节点、小数描边或特殊线帽和连接方式需要版本 17。分享容器仍为 `.areahints`。接收端需支持工程所用的内部版本。字体和本地音频只保存文件名。

#### 给跳字配音

1. 进入 **音频**。左侧素材库用箭头切换音符盒、当前提示音、本地音频和其他游戏声音。可按乐器或声音 ID 搜索，音符盒每种乐器有 0–24 共 25 个音阶。选中后点 **试听** 单独听原声。窄窗口用左上角的“属性”和“素材库”切换抽屉。
2. 从素材库把音阶拖到时间轴空白行的第 0 刻。在编辑器里拖入本机 WAV，或点 **导入**。再把它拖到另一条轨道。点 **插入** 会放在当前播放头。按空格听混音。按同一标尺上的标记对齐视觉关键帧，也可把片段绑定到退场开始，调整停留时长时一起移动。
3. 拖动波形中部可移动片段或换轨，拖边缘可修剪。将播放头放在片段内点 **分割**。右侧可单独试听片段，设置音高 0.5–2、速率 0.25–4、音量和淡入淡出。淡化时长按源素材毫秒输入，分割保留原渐变。拖动 A1、A2 等轨道名称调整顺序，轨道支持锁定、静音和独听。
4. 选中片段，在 **关键帧** 页点击波形打点，或定位后点 **+ 关键帧**。左右拖动改时间，上下拖动改音量，也可输入 0–100 的百分数。按 Ctrl 或 Shift 在音量线上拖框选中多点，整组上下拖动时保留相对音量差，最小值或最大值碰到边界时一起停止。用 Delete 删除选中点。左端点控制到下一点的变化，在 **曲线** 页可调贝塞尔控制柄。总音量、轨道音量、片段音量、音量曲线与淡化相乘。快捷页的总音量和 `/areahint soundlevel 0.4` 都只调总控。
5. **应用** 后，命中有音轨的样式就由时间轴接管声音。清空片段或静音整轨时不会再播旧提示音。没有音轨的样式仍用原设置。选择 **使用旧提示音** 或用 `/areahint replacesoundevent` 选原有选项可临时切回，音轨保留。回到音频页点 **启用多轨音频** 即可恢复。

选中视觉或音频片段，在属性页点 **图层 ×** 循环选择联动目标。例如分别给饰线和提示音选择副字幕。内容缺失、隐藏或被独显排除时，两者一起收起。淡入过程中某帧透明不会重新播音。**×** 表示独立播放，**?** 表示原参照已删除，需重新指定。

用时间绑定按钮选择开始、入场结束、退场开始、结尾或比例，再改片段开始时刻设置偏移。目标有多段时，入场看最早一段，退场看最后结束的一段。若只想根据内容决定是否出现，请选择固定时刻。原生声音事件只能从头触发，拖到中间无法定位原声。

**素材范围**

- 外部音频支持整数 PCM WAV，单声道或双声道、8–96 kHz、8/16/24/32 位，每份不超过 60 秒、16 MiB。WAV 和 PNG 保存在本机 `areas-hint/title-media/`，TTF 沿用 `title-fonts/`。同内容复用，导入不会覆盖原文件。取消工程仍保留已入库文件。26.3 和部分经典 Forge 版本可以粘贴完整文件路径。
- 缺失文件时选中片段，在素材库选好新文件后点 **替换素材**。替换保留时间范围、切点、关键帧和淡化。较短的新素材播完后剩余部分静音。素材库也可调用字体、组件和动效。选中 PNG 后点 **加入工程** 可单独附带原图，点 **从工程移除** 可取消附件。图层仍在使用的素材会保留。PNG 最大 4096 × 4096、16 MiB。
- 游戏声音按事件 ID 引用当前资源包。可解码事件固定使用首个变体。无法解码时标明限制，原生回退只能从头触发和停止，不支持真实波形、从中间恢复或播放中连续调节增益。多轨混音使用 Java Sound 默认输出设备，跟随游戏主音量与玩家分类音量。更换游戏内输出设备时，两者可能使用不同设备。

#### 绘画、图片图层和金箔文字

1. 在 **创作** 页暂停到想编辑的时刻，选一条文字轨。打开 **绘画 → 金箔纹理 → 剪贴到文字**。试播短名、长名或副字幕，纹理按当前字形裁切。调整“平移”控制每秒移动的纹理像素数，填 0 停止，负值反向。缺少素材或无法取得字形蒙版时回退到普通文字。
2. 再打开 **绘画**，填写宽高，点 **+ 像素画**。默认 32 × 32，最大 512 × 512。开启 **对称 X** 和 **对称 Y**，只画左上角的一瓣花。点 **蒙版** 后铅笔隐藏，橡皮恢复，原始笔迹保留。点 **+ 图片** 回到原播放头，拖动新轨道的位置、修改时长或打关键帧。要让花饰贴着标题边缘，用 **相对布局** 选择文字层作为参照。
3. 也可在绘画页拖入 PNG、点 **导入**，或在 **音频 → 素材库** 双击图片。大图保留原文件，按比例缩至画布范围。画到一半再拖进 PNG 会增加一层。调色板上方可输入 `#RRGGBB` 或 `#AARRGGBB`。用框选、套索或魔棒限定范围，裁剪会生成蒙版。像素工具中的钢笔单击画折线，拖动画二次曲线，回车结束路径。笔迹落成像素。
   - 右键或按住 Alt 临时取前景色，Shift+右键取背景色。X 交换前后色，D 恢复黑白，方括号键调整笔尖。滚轮缩放，中键平移，Ctrl+0 还原视图，V 移动当前图层或组。矢量页用方向键微调节点。
   - 框选、套索和魔棒支持 Shift 加选、Alt 减选、Shift+Alt 取交集。Ctrl+A 全选，Ctrl+Shift+I 反选，Ctrl+D 取消已有选区，Ctrl+J 复制到新图层。Delete 通过蒙版清除选区内容，无选区时删除图层。Esc 可取消当前笔画，退出修改过的画稿时会要求确认。
   - 要保留节点和控制柄，选 **绘画 → + 矢量路径** 或 **图片 → 内容 → 矢量路径**。每层可保留 16 条路径，支持直线、矩形、椭圆、对称、填充、渐变和描边。点 **路径 → + 路径** 在本层追加。可切换、复制、调序、反向、隐藏或移除路径。矢量模式下 Ctrl+J 复制当前路径，V 移动整条路径。绘制和蒙版可分别合并、相减、相交或排除重叠。可见运动路径的位移相加。栅格化会处理本层所有同类可见路径，保留隐藏路径和其他类型。详见[星港花饰](docs/plans/2026-12-26-area-title-editor-advanced.md)。
4. 右侧箭头切换图层、变换、效果和帧。图层可组合移动、改变顺序、向下剪贴和混合。变换支持镜像、缩放、旋转和单向透视，效果可调亮度、对比度、模糊、描边和阴影。调整层作用于下方合成结果。帧页可指定本帧或所有帧，打开洋葱皮参考上一帧，设置每帧 20–10000 毫秒。每份原稿最多 48 层、24 帧。
5. 双击画布中的图片或已剪贴的文字，或选中后点 **绘画 → 编辑原稿**。复制轨道时共用原稿。选 **更新共享原稿** 会更新本工程所有引用，选 **独立副本** 只更新当前层。工作区内可撤销 32 步，提交后主时间轴把本次修改记作一步。带原稿的工程最低使用版本 6，保存和分享会携带最近 5 步绘画历史。导出前请核对原始图片、隐藏层、蒙版和历史版本是否都可分发。

#### 让图片跟随字宽，从中间展开

在 **创作** 中选图片，打开 **相对布局**，把参照设为主字幕，X 设为 50%。在 **字体排版** 页把图片切换到 **跟随宽度**，内边距填 20，图片就比实测字宽多 40 个 GUI 像素。可以在相对布局里限制最小和最大宽度。不指定参照时，以屏幕宽度减去左右内边距为准。

要让标题底板同时包住主行和多行副字幕，选 **联合包围盒** 逐层加入参照，再设 **四侧内边距** 和宽高上下限。**九宫格** 保留四角的设计尺寸，目标过小时等比缩小。文字的 **视觉效果 → 按字形裁切** 能让揭示边界穿过笔画，取不到字形遮罩时回退到透明度过渡。详见[双行题签和九宫格操作](docs/plans/2026-12-25-area-title-editor-s11-backdrop.md)。

在 **视觉效果** 点 **中心展开**，分别在开头、入场结束、退场开始、结尾设置 0、100、100、0。文字按字框露出比例渐显，图片按原稿列裁切。中心展开可以和从左向右的“揭示”叠加。“跟随宽度”或“中心展开”要求工程格式至少为版本 7。

#### 从游戏截图提取图层

在 **绘画 → 截图分层** 拖入一张 PNG。编辑器在本机估算标题区域、文字与装饰、颜色、字高、间距、描边、阴影和字体类别。问号表示待确认。可切换原图对照、重新拖框、拆分、向下合并，或点 **重新框选** 切到 **框选追加**，单独框出背景或图标。

选中候选后打开 **文字外观** 校正横竖排、位置、字高、间距、颜色、描边、阴影和本机字体。拆分、合并或重新框选后可在对照页撤销。边角的图案和其他 HUD 元素有时也会被选中，请核对后再提交。详见[本地校正与 168 张截图复测](docs/plans/2026-12-25-area-title-editor-s11-screenshots.md)。

逐项选择 **当前域名**、**副字幕**、输入 **固定文字** 或选 **图片**。文字优先匹配同用途的未锁定图层，当前域名也可复用原主字幕。点 **更新 N · 用途** 可指定另一层或选 **+ 图层**。仅改绑定时保留原排版，勾选 **采用估算外观和位置** 才会更新外观。点 **时间轴** 一次提交，原片段和关键帧保留，可整次撤销。

图片可在抠图和保留框内背景之间切换，提交后可双击补画。识别不做文字转录，也不推测动画。只有确认用作图片的选区会生成 PNG，完整截图不会自动入库或分享。

#### 连续跨域名

| 模式 | 再次进入时的表现 |
| --- | --- |
| 立即替换 | 立即开始新一段，也是默认模式。 |
| 平滑切换 | 旧段提前淡出，新段同时入场。交叠时长以毫秒设置。 |
| 排队播放 | 保存到达时的内容和样式。工程使用旧提示音时随该段出队播放，静音轨仍保持静音。等待队列满时淘汰最早的等待项，保留正在播放的一段。 |
| 仅换文字 | 同一套样式延续播放进度，更新文字、颜色和排版。换样式、时长改变或域名层已结束时重新播放。 |
| 并行显示 | 按实测尺寸堆叠或分栏，可调整间距和数量上限。超限时移除最早的一段。 |

提示音仍在实际进入时由原逻辑播放一次。切换维度或断开连接会清空当前播放。经典 Forge 连接只下发标题文本的早期服务端时，仅能按收到的内容和默认样式时长显示。

### 域名标题样式说明

| 样式 | 说明 |
|---|---|
| `full` | 显示完整域名路径 |
| `simple` | 仅显示当前所在层级的域名 |
| `mixed` | 根据层级与场景组合显示，适合作为默认选项 |

### 渲染模式说明

| 模式 | 说明 |
|---|---|
| `CPU` | 兼容性较高的软件渲染方案 |
| `OpenGL` | 默认推荐模式 |
| `Vulkan` | 当前为实验性实现；检测到 VulkanMod 时优先允许使用，否则会回退到 OpenGL |

### 维度域名配置格式（`dimensional_names.json`）

```json
[
  {
    "dimensionId": "minecraft:overworld",
    "displayName": "蛮荒大陆",
    "color": "#FFFFFF",
    "signature": null
  },
  {
    "dimensionId": "minecraft:the_nether",
    "displayName": "恶堕之域",
    "color": "#AA0000",
    "signature": null
  },
  {
    "dimensionId": "minecraft:the_end",
    "displayName": "终末之地",
    "color": "#AA00AA",
    "signature": null
  }
]
```

### 维度域名说明

- 维度域名用于在玩家**不处于任何普通区域**时显示当前维度名称
- 在概念上，维度域名的优先级低于普通区域
- 玩家刚进入世界、或离开所有普通区域时，可显示维度域名
- `color` 控制维度域名显示颜色，`signature` 用于维度描述等权限判断

### 描述文件格式

域名描述和维度域名描述不直接写入普通域名 JSON，而是存放在当前世界文件夹的 `database/` 目录中。描述文件内容为独立 JSON：

```json
{
  "description": "这里是可以通过书本界面编辑的域名描述"
}
```

---

## 多世界 / 多服务器文件夹机制

本模组支持为不同世界、不同服务器自动创建独立文件夹。
这样做的好处是：**不同存档、不同服务器之间的域名与维度域名配置互不干扰。**

### 示例目录结构

个人域名位于 `areas-hint/personal/<服务器标识>/<玩家 UUID>/`，客户端日志会显示当前目录。旧版若有手工维护的 `<地址>_TempWorld` 目录，且目录名省略了端口，请先用对应账号进入目标服务器一次，退出游戏后再把域名 JSON 和 `database/` 复制到该账号的个人目录。

路径相对于客户端或服务端的游戏运行目录，位于 `areas-hint/`，不是 `config/areas-hint/`。以下以客户端目录为例；服务端配置和审批历史保存在服务端自己的全局目录。

```text
.minecraft/areas-hint/
├── config.json
├── lang/
├── server-config.json             # 服务端全局配置（服务端 / 集成服务端使用）
├── approval-requests/              # 服务端申请及审批历史，按 worldKey 分目录
├── 192.168.1.100_MyServer/
│   ├── overworld.json
│   ├── the_nether.json
│   ├── the_end.json
│   ├── dimensional_names.json
│   ├── server-config.json          # 连接时同步的客户端副本
│   ├── approval-replies.json       # 当前玩家的审批回复与历史
│   └── database/
│       ├── overworld/
│       ├── the_nether/
│       └── the_end/
├── localhost_SinglePlayer/
│   ├── overworld.json
│   ├── dimensional_names.json
│   └── database/
└── localhost_Server/
    ├── overworld.json
    ├── the_nether.json
    ├── the_end.json
    ├── dimensional_names.json
    └── database/
```

### 工作原理

1. **连接检测**：加入世界或服务器时，检测当前连接信息
2. **文件夹创建**：若不存在对应文件夹，则自动创建
3. **文件初始化**：在对应文件夹中生成维度 JSON、`dimensional_names.json` 与 `database/` 描述目录
4. **路径重定向**：后续域名、维度域名、描述与传送操作都使用当前世界 / 当前服务器的数据路径
5. **同步一致性**：服务端与客户端通过网络同步保证当前世界上下文一致

服务端申请文件位于 `areas-hint/approval-requests/<worldKey>/<申请UUID>.json`，其中 `worldKey` 由服务端存档路径生成。客户端回复文件也记录当前玩家 UUID，避免切换账号后混淆回复。

---

## 架构设计

模组采用**客户端 - 服务端分离架构**。

### 客户端部分
- 负责读取配置与同步后的区域数据
- 执行区域检测逻辑
- 负责提示文字渲染与动画显示
- 提供交互式 UI、语言切换、描述书本界面、边界可视化与 Mod Menu 配置

### 服务端部分
- 负责区域数据与维度数据管理
- 处理命令、权限、描述文件、签名与数据同步
- 为客户端提供当前世界上下文与区域数据
- 保存与处理审批申请、城市化及回复历史
- 执行登录握手校验，并在开启强制模组时独立计算域名游戏模式

---

## 模块划分

### 1. 核心模块（Core）
- 模组初始化
- 生命周期管理
- 注册命令与事件监听

### 2. 数据模型模块（Data Model）
- 域名数据结构
- 配置数据结构
- 维度域名数据结构
- 副字幕、扩展签名与描述数据结构

### 3. 文件管理模块（File Management）
- 配置目录创建
- JSON 读取与写入
- 默认配置生成
- 当前世界 `database/` 描述目录管理

### 4. 区域检测模块（Area Detection）
- AABB 预筛选
- 高度过滤
- 射线法区域判断
- 区域层级与优先级计算

### 5. 渲染模块（Rendering）
- CPU / OpenGL / Vulkan 渲染实现
- 区域提示动画
- 标题、副字幕、样式与大小控制

### 6. 网络模块（Networking）
- 服务端向客户端同步区域与维度数据
- 处理各种交互式功能的数据包

### 7. 世界文件夹管理模块（World Folder Management）
- 不同世界 / 服务器的数据路径隔离
- 自动创建与切换世界文件夹

### 8. 维度域名模块（Dimensional Names）
- 维度名称管理
- 离开普通区域时的名称显示
- 维度相关同步与 UI

### 9. 命令模块（Commands）
- 域名创建、删除、重命名
- 几何编辑
- 描述、副字幕、传送和扩展签名
- 显示设置
- 调试功能

### 10. 权限模块（Permission）
- 权限节点定义
- 权限服务封装
- LuckPerms 兼容
- 域名创建者与扩展签名者操作判断

### 11. 地图集成模块（Map Integration）
- BlueMap 兼容桥接
- 动态标记状态与颜色支持
- Xaero 小地图 / 世界地图的边界、填充与名称覆盖层

### 12. 描述与副字幕模块（Description / Subtitle）
- 普通域名与维度域名描述的查询、添加、替换、删除
- 原版书本界面编辑描述
- 域名副字幕文本、颜色与大小管理

### 13. 传送模块（Teleport）
- 域名中心点传送
- 域名范围内随机安全落点搜索
- 客户端传送命令头配置

### 14. 服务端管理模块
- 服务端配置自动补齐与修复
- 提交审批、预览、回复与打回后重新申请
- 域名城市化与域名游戏模式
- 客户端登录握手校验

### 15. 音效与版本适配模块
- 客户端域名切换音效、音高与音量
- Stonecutter 多版本编排
- 版本目录中的网络、渲染和第三方兼容实现

---

## 核心算法说明

### 射线法（Ray Casting）
模组使用射线法判断玩家当前位置是否位于多边形内部：

- 向一侧发射一条射线
- 计算它与多边形边界的交点数
- **奇数次相交**：点在多边形内
- **偶数次相交**：点在多边形外

### 优化机制
在进行精确判断前，通常会先执行：

1. **高度预筛选**
2. **AABB 包围盒快速排除**
3. **再进入射线法精确判断**

这样可以减少不必要的计算开销。

---

## 文件结构

```text
areas-hint/
├── README.md                       # 英文首页
├── README.zh-CN.md                 # 简体中文说明
├── src/
│   ├── main/java/areahint/         # 服务端与共享代码
│   │   ├── Areashint.java          # 模组入口
│   │   ├── approval/              # 提交审批、预览与回复
│   │   ├── config/                # 服务端配置
│   │   ├── gamemode/              # 服务端域名游戏模式
│   │   ├── handshake/             # 客户端模组登录校验
│   │   ├── urban/                 # 城市化申请
│   │   ├── permission/            # 权限节点与 LuckPerms
│   │   ├── map/                   # BlueMap 集成
│   │   └── ...                    # 命令、数据、文件、网络及各编辑功能
│   ├── main/resources/
│   │   ├── fabric.mod.json
│   │   └── assets/areas-hint/      # 图标与各语言翻译
│   ├── client/java/areahint/       # 客户端检测、渲染和交互
│   │   ├── AreashintClient.java
│   │   ├── commandui/             # 指令可视化面板
│   │   ├── detection/             # 高度过滤、AABB 与多边形检测
│   │   ├── render/                # 标题与副字幕渲染
│   │   ├── soundevent/            # 域名切换音效
│   │   ├── xaero/                 # 地图覆盖层共享逻辑
│   │   └── ...
│   ├── client/resources/          # 客户端 Mixin 配置
│   └── test/java/areahint/         # 现有 JUnit 测试
├── versions/<Minecraft版本>/
│   ├── src/                       # 版本适配与第三方兼容实现
│   └── build/libs/                # 对应版本的构建产物
├── docs/plans/                    # 功能与多版本设计记录
├── tools/                         # 维护与核对脚本
├── gradle/wrapper/                # Gradle Wrapper
├── build.gradle                   # 各版本共享构建脚本
├── settings.gradle                # 当前启用的构建目标
├── stonecutter.gradle             # 开发活跃版本
├── gradle.properties              # 模组版本与各目标依赖
└── LICENSE
```

---

<a id="docs"></a>

## 相关文档

如果你想查看更细的使用或开发信息，可以继续阅读以下文档：

- [域名 Java API](./api/README.md) · [接口参考](./api/REFERENCE.md) · [错误码手册](./api/ERRORS.md) · [兼容与迁移](./api/COMPATIBILITY.md)
- [快捷操作和本机诊断](./COMMAND_USAGE.md#联动模组的快捷操作) · [通用审批接入](./api/README.md#联动审批) · [API 1.7.0 联动示例](./api/README.md#体验示例模组)
- [`COMMAND_USAGE.md`](./COMMAND_USAGE.md) —— 命令使用说明
- [`LOG_FEATURE.md`](./LOG_FEATURE.md) —— 日志功能说明
- [`RECOLOR_REFACTOR_SUMMARY.md`](./RECOLOR_REFACTOR_SUMMARY.md) —— 重新着色相关重构说明
- [`REPLACEBUTTON_IMPLEMENTATION_SUMMARY.md`](./REPLACEBUTTON_IMPLEMENTATION_SUMMARY.md) —— 替换绑定键实现说明
- [`REPLACEBUTTON_EXPANDAREA_SHRINKAREA_INTEGRATION.md`](./REPLACEBUTTON_EXPANDAREA_SHRINKAREA_INTEGRATION.md) —— 替换绑定键与扩展 / 收缩流程集成说明
- [`SHRINKAREA_REFACTOR.md`](./SHRINKAREA_REFACTOR.md) —— 收缩域名重构说明
- [`SHRINKAREA_CHANGES.md`](./SHRINKAREA_CHANGES.md) —— 收缩域名变更记录
- [`TITLESIZE_GUIDE.md`](./TITLESIZE_GUIDE.md) —— 域名标题大小说明
- [`TITLESTYLE_INTERACTIVE_GUIDE.md`](./TITLESTYLE_INTERACTIVE_GUIDE.md) —— 域名标题样式交互说明
- [`TRANSLATION_GUIDE.md`](./TRANSLATION_GUIDE.md) —— 翻译指南
- [`TRANSLATION_REPORT.md`](./TRANSLATION_REPORT.md) —— 翻译报告
- [`CLAUDE.md`](./CLAUDE.md) —— 项目开发与结构说明
- [多版本规划](./docs/plans/multiversion/README.md) —— 版本适配规划与历史构建记录

历史设计文档可能包含尚未实施的方案，实际行为以当前源码和构建配置为准。

---

<a id="compatibility"></a>

## 模组兼容性

| 可选模组 | 联动用途 |
|---|---|
| LuckPerms | `areahint.command.*` 权限节点；未定义节点时按原版权限等级与域名操作规则回退 |
| BlueMap | 服务端域名标记与颜色更新 |
| Mod Menu | 客户端配置界面 |
| Xaero's Minimap | 绘制域名边界与填充。名称根据缩放和文字间距选择等级，每次显示一个层级。0.5 级维度域名的名称始终隐藏 |
| Xaero's World Map | 按当前视野应用相同的名称分级规则，支持悬停查看和域名交互 |
| VulkanMod | 实验性 Vulkan 渲染模式 |

Xaero 联动按实际接口检查，不再要求模组版本号完全相同；对应 Minecraft 版本中接口兼容的更新仍可联动。未安装或初始化接口不兼容时，仅关闭对应联动。请使用与 Minecraft 版本和加载器匹配的地图文件。下表为编译基线，已检查的较新版本与验证范围见[联动检查记录](docs/plans/2026-11-16-optional-integration-audit.md)。

| Minecraft | Xaero's Minimap | Xaero's World Map |
|---|---|---|
| `1.16.5` | `25.2.0` | `1.39.2` |
| `1.18.2`, `1.19.2` | `25.3.2` | `1.39.2` |
| `1.19` | `22.12.0` | `1.26.1` |
| `1.19.3` | `23.9.3` | `1.37.8` |
| `1.19.4` | `25.2.10` | `1.39.2` |
| `1.20.1` | `25.3.2` | `1.39.2` |
| `1.20.2` | `25.2.0` | `1.39.2` |
| `1.20.4` | `25.2.0` | `1.39.2` |
| `1.20.6` | `25.2.10` | `1.39.12` |
| `1.21.1` | `25.3.2` | `1.39.2` |
| `1.21.2` | 上游无对应 Fabric 发行版 | 上游无对应 Fabric 发行版 |
| `1.21.3` | `25.2.0` | `1.39.2` |
| `1.21.4` | `25.3.2` | `1.39.2` |
| `1.21.5` | `25.3.2` | `1.39.5` |
| `1.21.8` | `25.3.2` | `1.40.2` |
| `1.21.9` | `25.2.15` | `1.39.17` |
| `1.21.10` | `25.3.2` | `1.40.2` |
| `1.21.11` | `25.3.2` | `1.40.2` |
| `26.1.2` | `26.6.2` | `1.47.2` |
| `26.2` | `26.6.2` | `1.47.2` |
| `26.3` | `26.6.2` | `1.47.2` |

1.18 和 1.18.1 使用内置坐标网格编辑域名，对应的 Xaero 版本缺少域名覆盖层接口。1.19 的边界笔通过已加载区块判断水陆。

Sodium 在模组元数据中列为建议项。其他渲染、性能或地图模组的共存情况取决于 Minecraft 版本和整合包组合；这些可选模组不随 Areas Hint 一起打包。

Minecraft `1.21.2` 保留域名核心功能与独立可视化编辑器，暂不提供 Xaero 联动：两种地图均没有此目标的官方 Fabric 文件，`1.21.3` 文件也明确排除了它。其余新增目标使用上表对应版本的地图构件。具体过程见[中间版本适配记录](docs/plans/2026-11-18-intermediate-fabric-support.md)。

---

<a id="development"></a>

## 构建与开发

### 常用开发命令

1.16.5、1.18 和 1.19 系列构建使用 Python 3.8 及以上版本转换共用的 1.20.1 源码。运行 `./gradlew :1.16.5:build` 即可构建 1.16.5 的 JAR。可用 `-Ppython=解释器路径` 指定 Python。

从仓库根目录使用 Gradle Wrapper。构建全部目标时使用 **JDK 25**；`settings.gradle` 决定参与构建的版本，`stonecutter.gradle` 当前活跃版本仍为 `1.20.4`。`modern` 源码分支使用 Minecraft 官方名称和独立的 no-remap 构建脚本。

```bash
# 构建所有 Fabric 版本
./gradlew build --no-parallel

# 构建 Forge 的早期版本、主版本线或 26.x
./gradlew -p forge/versions/1.19.2 build
./gradlew -p forge/versions/1.20.1 build
./gradlew -p forge/versions/1.20.4 build
./gradlew -p forge '-PtargetMc=1.21.8' build
./gradlew -p forge/modern '-Pminecraft=26.3' build

# 构建 NeoForge，按上表选择基线
./gradlew -p neoforge/versions/1.20.4 build
./gradlew -p neoforge '-PtargetMc=1.21.8' build
./gradlew -p neoforge/modern '-Pminecraft=26.3' build

# 只构建一个目标
./gradlew :1.20.4:build
./gradlew :modern:26.3:build

# 运行指定版本的开发环境
./gradlew :1.20.4:runClient
./gradlew :1.20.4:runServer
./gradlew :1.20.4:runDatagen

# 现有测试与清理任务
./gradlew :1.20.4:test
./gradlew clean
```

Windows PowerShell 中将 `./gradlew` 换成 `.\gradlew.bat`，例如：

```powershell
.\gradlew.bat :1.20.4:build
```

### 构建产物命名

旧版 Stonecutter 产物位于 `versions/<Minecraft版本>/build/libs/`，现代分支产物位于 `modern/versions/<Minecraft版本>/build/libs/`，文件名遵循「模组名-平台-MC版本-模组版本」格式：

```text
versions/1.20.4/build/libs/area-hints-fabric-1.20.4-4.8.9.jar
forge/versions/1.20.4/build/libs/area-hints-forge-1.20.4-4.8.9.jar
neoforge/versions/1.20.4/build/libs/area-hints-neoforge-1.20.4-4.8.9.jar
versions/1.21.4/build/libs/area-hints-fabric-1.21.4-4.8.9.jar
modern/versions/26.3/build/libs/area-hints-fabric-26.3-4.8.9.jar
```

安装普通 `.jar`，不要安装 `-sources.jar` 或 `-dev.jar`。`mod_loader` 只参与产物命名，修改它不会把 Fabric 模组转换为 Forge / NeoForge 模组。

### 开发建议
- 调试区域检测时可使用 `/areahint debug on`
- 测试区域边界时可配合 `/areahint boundviz`
- 修改配置文件或区域 JSON 后可执行 `/areahint reload`
- 修改描述功能时同时检查当前世界 `database/` 目录
- 对区域层级、包围盒与高度条件进行联调时，建议同时查看客户端与服务端日志

---

## 已知限制与说明

- **Vulkan 渲染目前仍偏实验性**，不建议作为默认选项依赖；没有 VulkanMod 环境时会回退到 OpenGL
- 兼容性列表会随着整合包环境、Fabric 生态版本、显卡驱动和其他模组更新而变化
- 某些命令的可用性与权限表现可能受服务器权限配置影响
- 描述命令只删除或修改描述文件，不会删除域名本体
- 传送功能依赖当前维度域名数据和安全落点搜索，复杂地形中可能找不到可站立位置
- 若你手动编辑 JSON，请确保字段命名与层级关系正确，否则可能导致域名不显示或层级异常

---

## 许可证

本项目采用 [MIT 许可证](./LICENSE)。

[返回顶部](#top) · [English](./README.md)
