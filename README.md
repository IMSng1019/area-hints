<a id="top"></a>

<p align="center">
  <strong>English</strong> · <a href="./README.zh-CN.md">简体中文</a>
</p>

<p align="center">
  <img src="src/main/resources/assets/areas-hint/icon.png" alt="Areas Hint icon" width="128" height="128">
</p>

<h1 align="center">Areas Hint</h1>

<p align="center">
  <img alt="Minecraft build targets" src="https://img.shields.io/badge/Minecraft-1.16.5%20%7C%201.18%E2%80%931.21.11%20%7C%2026.1%E2%80%9326.3-3C8527?style=flat-square">
  <img alt="Fabric / Forge / NeoForge" src="https://img.shields.io/badge/Loader-Fabric%20%2F%20Forge%20%2F%20NeoForge-DBD0B4?style=flat-square">
  <img alt="Java" src="https://img.shields.io/badge/Java-17%20%2F%2021-ED8B00?style=flat-square&logo=openjdk&logoColor=white">
  <img alt="Source version" src="https://img.shields.io/badge/Mod-4.8.9-8A2BE2?style=flat-square">
  <img alt="License" src="https://img.shields.io/badge/License-MIT-blue?style=flat-square">
</p>

<p align="center">
  Give the places in your Minecraft world a name.
</p>

<p align="center">
  Define custom regions and show their names as players enter them, with nested areas, subtitles, descriptions, map overlays, and optional sounds.
</p>

<p align="center">
  <a href="https://modrinth.com/mod/area-hints">Download on Modrinth</a> ·
  <a href="https://github.com/IMSng1019/area-hints/issues">Report an issue</a> ·
  <a href="./LICENSE">MIT license</a>
</p>

<p align="center">
  <a href="#quickstart">Quick start</a> ·
  <a href="#commands">Commands</a> ·
  <a href="#server-config">Server configuration</a> ·
  <a href="#data-format">Data format</a> ·
  <a href="#development">Build from source</a>
</p>

---

<a id="overview"></a>

## Overview

Areas Hint supports **Fabric**, **Forge** and **NeoForge**. The current source version is **4.8.9**. A region can be a polygon with an altitude range, and regions can form a hierarchy such as **Kingdom → Capital → Throne Room**.

Use it for RPG servers, adventure maps, building showcases, or landmarks in a survival world. Players can create and edit areas through commands, clickable chat prompts, and an in-game command panel.

| Feature | What it provides |
|---|---|
| Area geometry | Polygon boundaries, altitude limits, bounding-box filtering, and nested areas |
| Titles | Area and dimension names, combined display names, subtitles, colors, and configurable title styles and sizes |
| Editing | Interactive creation, expansion, shrinking, splitting, vertex editing, renaming, and signatures |
| Descriptions | Area and dimension descriptions displayed and edited through a book interface |
| Navigation | Boundary visualization, center and random safe teleportation, Xaero overlays, and BlueMap markers |
| Server management | Edit approval, temporary previews, revision and resubmission, urbanization requests, and area game modes |
| Client preferences | Rendering mode, language, shared action key, detection frequency, and transition sounds |
| World separation | Separate area, dimension, and description data for each world or server |

The client detects areas for title display using synchronized data. The server manages persistent data, permissions, approvals, and synchronization. When area game modes are enabled, the server independently checks player positions against its own area data.

## Contents

- [Overview](#overview)
- [Versions and requirements](#versions)
- [Installation](#installation)
- [Quick start](#quickstart)
- [Core concepts](#concepts)
- [Commands](#commands)
- [Server configuration and approval](#server-config)
- [Data format and client configuration](#data-format)
- [World and server folders](#storage)
- [Architecture and source layout](#architecture)
- [Optional integrations](#compatibility)
- [Build and development](#development)
- [Further documentation](#docs)
- [Limitations](#limitations)
- [License](#license)

<a id="versions"></a>

## Versions and requirements

These are the targets currently enabled in `settings.gradle`, with dependencies from `gradle.properties`. This table describes the source build configuration; it does not imply that every target has been published or verified in-game. Check the Minecraft version on the individual Modrinth download before installing.

| Supported Minecraft releases | JAR filename version | Minimum Java | Minimum Fabric Loader | Fabric API used by the build |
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
| 1.20.3–1.20.4 | `1.20.4` (development baseline) | `17` | `0.16.14` | `0.97.2+1.20.4` |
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

For Fabric on Minecraft 1.16.5, select Java 17 in the launcher and use Java 17 to start a dedicated server. The Forge build for 1.16.5 uses Java 8.

Use the same Fabric JAR for every game version in a row. Install Fabric API for the actual game version. For example, Minecraft 1.20.5 uses the 1.20.6 mod JAR with Fabric API for 1.20.5. For 26.1, use 0.145.1+26.1 or a compatible later release.

LuckPerms, BlueMap, Mod Menu, Xaero's Minimap, Xaero's World Map, and VulkanMod are optional. See [Optional integrations](#compatibility) for their roles and the Xaero compatibility baselines.

<a id="installation"></a>

## Installation

**Forge** supports the Minecraft releases with official Forge builds from 1.18 through 26.3. Install the same JAR in the client and server `mods` folders. Minecraft 1.18 and 1.18.1 share the 1.18.1 JAR, and Minecraft 1.19.1 and 1.19.2 share the 1.19.2 JAR. On 1.18 and 1.18.1 the area editor uses its built-in coordinate grid. For other releases, see the [Forge installation table](README.zh-CN.md#forge-安装).

Separate Java 8 Forge builds for **1.7.10, 1.8.9, 1.12.2, 1.14.4 and 1.16.5** provide area and dimension titles from the server's world folder. With the mod on both sides, use `/areahint easyadd` to create a domain, `/areahint editviz` to edit its polygon and properties, and `/areahint boundviz` to display boundaries in the world. While recording vertices in the world, tap the binding (X by default) to add the current position and hold it to return to the editor. These builds also display domain overlays on the matching Xaero Minimap and World Map releases.

On both Xaero maps, zoom in to read local domain names and zoom out to read their parents' names. Each map chooses a label level for its own view. On the world map, hover over a domain to see its properties and description. The client settings `xaeroMinimapOverlayEnabled` and `xaeroWorldMapOverlayEnabled` control the two overlays independently.

BlueMap 3.8 on Forge 1.14.4 and BlueMap 3.16 on Forge 1.16.5 display domain boundaries and altitude ranges. Markers update when a domain changes or the world files are reloaded. Check the Java requirement of the BlueMap release you install. [BlueMap 3.8](https://github.com/BlueMap-Minecraft/BlueMap/releases/tag/v3.8) · [BlueMap 3.16](https://github.com/BlueMap-Minecraft/BlueMap/releases/tag/v3.16)

All five builds can query a server-side LuckPerms API 5 provider. Older SpongeForge or Bukkit-compatible server hosts can also supply LuckPerms API 4.4 through their service registry. Forge 1.7.10 has a community API 5 port. [LuckPerms Forge 1.7.10 releases](https://github.com/AlphaConqueror/LuckPerms-Forge-1.7.10/releases)

An explicit grant or denial for `areahint.command.<command>` takes precedence. An undefined permission uses the command's default permission and ownership rules. Classic clients use OpenGL. Upstream VulkanMod lists Fabric and Quilt releases starting at Minecraft 1.18.2. [LuckPerms Forge releases](https://modrinth.com/plugin/luckperms/versions?l=forge) · [VulkanMod releases](https://modrinth.com/mod/vulkanmod/versions)

**NeoForge** uses the same area JSON format, world folders and translations as the corresponding Fabric version. Place the matching NeoForge JAR in the client and server `mods` folders. Some Minecraft patches share a JAR. For example, use `area-hints-neoforge-1.21.8-4.8.9.jar` on Minecraft 1.21.6, 1.21.7 and 1.21.8. See the [NeoForge version table](README.zh-CN.md#neoforge-安装).

**Fabric**

1. Install Fabric Loader for your Minecraft version and use the Java version listed above.
2. Install Fabric API for that Minecraft version.
3. Download the matching Areas Hint JAR from [Modrinth](https://modrinth.com/mod/area-hints) and place it in the instance's `mods` folder.
4. Start the game or server.

Install the mod on **both the client and the server** for shared areas and server administration. If only your client has the mod, `/areahint easyadd`, `/areahint crosshairadd`, `/areahint add` and `/areahint editviz` save personal areas on your computer. Only you see them. Rejoining with the same server address, port and account restores them. Servers can require a compatible client installation with `force_use_areahint`.

<a id="quickstart"></a>

## Quick start

1. Run `/areahint easyadd` (alias `/areahint addarea`) to record your position or `/areahint crosshairadd` to aim at blocks from a distance.
2. Follow the prompts to choose the area name, level, and parent, record polygon vertices, and set altitude and color.
3. Use the shared action key, **X by default**, to record vertices. While idle, hold it for about **0.5 seconds** to open the command panel.
4. Save the area. In a private singleplayer world, authorized edits take effect immediately. Opening the world to LAN activates the host’s multiplayer approval settings. On a modded multiplayer server with `submit_approval: true`, non-OP edits await approval and OP edits take effect immediately.
5. Enter the saved or approved area to see its title. Use `/areahint boundviz` to show boundaries and `/areahint check` to list combined area names.
6. Add a subtitle with `/areahint addsubtitle`, or a book description with `/areahint adddescription`.
7. After manually editing area files or regular configuration, run `/areahint reload`. Changes to the server-wide `server-config.json` require a server restart.

<a id="concepts"></a>

## Core concepts

The project calls a named in-game area a **domain** (域名 in the Chinese interface). Here, “area” and “domain” refer to the same feature.

| Concept | Meaning |
|---|---|
| Primary vertices (`vertices`) | Polygon vertices on the horizontal `x` / `z` plane |
| Secondary vertices (`second-vertices`) | Bounding rectangle used for fast area filtering, also using `x` / `z` |
| Altitude (`altitude`) | Minimum and maximum vertical coordinates |
| Level (`level`) | An integer: `1` is a top-level area, `2` its child, `3` the next level; larger numbers mean deeper nesting |
| Parent (`base-name`) | The immediate parent area, whose level is one less; a top-level area can use `null` |
| Combined / surface name (`surfacename`) | The name used for a combined display |
| Creator signature (`signature`) | The creator's player name, or `null` |
| Additional signatures (`signatures`) | Additional players authorized under the area's editing rules |
| Subtitle (`subtitle`, `subtitlecolor`) | Optional text below the title, with its own color |
| Area type (`type`) | `rural` by default when absent; an approved urbanization changes it to `urban` |
| Game mode (`gamemode`) | An optional area game mode, used only when the server enables `force_use_areahint` |

Dimension names conceptually sit above ordinary areas at level `0.5`, but are stored separately in `dimensional_names.json`. Ordinary area titles take display priority; the dimension name is shown when the player is outside all ordinary areas.

<a id="commands"></a>

## Commands

Use `/areahint ...` in chat or open the command panel with the shared action key. Interactive buttons supply the next command arguments for you. Server commands still enforce permissions, signatures, and server configuration when launched from the panel.

In the reference below, `<argument>` is required and `[argument]` is optional. Every command uses the `/areahint` root; transition-sound settings are handled locally by the client.

### Shared action key

The `recordKey` setting defaults to `88`, the GLFW key code for **X**.

| Context | Action |
|---|---|
| Recording vertices | Tap to record the player's current coordinates |
| Recording through the graphical workflow | Hold for about 0.5 seconds to open continue / finish / cancel actions |
| Idle | Tap to read the current area or dimension description; hold to open the command panel |
| Command panel open | Press the key to close the panel |

To change it, run `/areahint replacebutton`, press a new key, then use `/areahint replacebutton confirm`. Use `cancel` to discard the change. Escape, Enter, Tab, Shift, Ctrl, Alt, and unknown keys cannot be assigned. This setting is saved locally in `config.json`.

### General and navigation

| Command | Purpose |
|---|---|
| `/areahint help` | Show command help |
| `/areahint reload` | Reload configuration and area files; administrator access by default |
| `/areahint on` / `/areahint off` | Enable or disable local area title hints |
| `/areahint check [combined-name]` | List combined names or inspect a specific one |
| `/areahint delete` | Start interactive area deletion |
| `/areahint tcp [area]` | Teleport to a safe location near an area's center |
| `/areahint udp [area]` | Find a random safe destination within an area |
| `/areahint settp [command-prefix]` | Set the teleport command prefix, such as `tp` or `minecraft:tp` |

Teleportation uses `areahint.command.teleport`; configuring its command prefix uses `areahint.command.settp`.

### Creation and geometry

| Command | Purpose |
|---|---|
| `/areahint easyadd` / `/areahint addarea` | Create an area using your position for each vertex |
| `/areahint crosshairadd` | Use the first block, water or lava surface under the crosshair. Supports all `easyadd` subcommands |
| `/areahint add <JSON>` | Add an area from JSON; administrator access by default |
| `/areahint rename` | Rename an area |
| `/areahint expandarea [area]` | Expand an area, optionally selecting it directly |
| `/areahint shrinkarea [area]` | Shrink an area, optionally selecting it directly |
| `/areahint dividearea` | Split an area |
| `/areahint addhint` / `/areahint deletehint` | Add or remove individual vertices |
| `/areahint sethigh` | Configure an area's altitude range |
| `/areahint addsignature` / `/areahint deletesignature` | Manage additional signatures |
| `/areahint replaceareagamemode` | Choose an area and game mode; requires `force_use_areahint`, with permission level 2 by default |
| `/areahint applyurbanarea` | Request urbanization; requires `submit_urban_area` |

Direct selection with `expandarea` and `shrinkarea` supports Tab completion filtered to areas the player may edit. With no area argument, a clickable list is shown. During either workflow, use `continue`, `save`, or `cancel` as prompted.

Unless LuckPerms explicitly configures the command node, `shrinkarea`, `addsignature`, and `deletesignature` require the player's name in the current area's own `signature` or `signatures`, or operator permission level 2 or above. A parent's signature does not grant access to these three commands. Expansion retains its existing rule: a signature on the current area or its immediate parent grants access, as does operator permission level 2 or above. Explicit LuckPerms node results retain their existing precedence for these editing commands.

For urbanization, non-OP players can select rural areas whose own `signature` names them or whose `signatures` list includes them. A parent's signature does not grant access. OPs with permission level 2 or above can select any eligible area. Non-OP requests require approval even when ordinary edit approval is disabled; OP changes apply immediately. The permission node `areahint.command.applyurbanarea` does not bypass the ownership check or grant approval authority.

With Advanced Teleport (ATP) 1.2.0 installed on a Fabric 1.20.4 server or in singleplayer, saved `urban` areas automatically become ATP cities. ATP uses the X/Z polygon in `vertices` at all heights. Existing cities load at startup. Boundary edits update the same city, and deleting an area or reverting it to `rural` removes its city. Run `/areahint reload` after editing the files manually.

### Titles and display

| Command | Purpose |
|---|---|
| `/areahint recolor` | Change an area's title color |
| `/areahint hintrender [cpu\|opengl\|vulkan]` | Show or change the rendering mode |
| `/areahint titlestyle` | Choose full, simple, or mixed title display |
| `/areahint titlesize` | Choose a title size |
| `/areahint addsubtitle` / `/areahint replacesubtitle` | Add or replace an area's subtitle |
| `/areahint deletesubtitle` | Remove an area's subtitle |
| `/areahint replacesubtitlecolor` | Change the subtitle color |
| `/areahint replacesubtitlesize` | Change local subtitle size |
| `/areahint frequency [1-60]` | Show or set the maximum detection frequency per second; decimals are supported |
| `/areahint boundviz` | Toggle boundary visualization |

### Descriptions and dimension names

| Command | Purpose |
|---|---|
| `/areahint adddescription` / `/areahint replacedescription` | Add or replace an area description |
| `/areahint deletedescription` | Delete an area description without deleting the area |
| `/areahint adddimensionalitydescription` / `/areahint replacedimensionalitydescription` | Add or replace a dimension description |
| `/areahint deletedimensionalitydescription` | Delete a dimension description |
| `/areahint dimensionalityname` | Manage dimension names interactively |
| `/areahint dimensionalitycolor` | Manage dimension title colors |
| `/areahint firstdimname <name>` | Name a previously unnamed dimension when first prompted |
| `/areahint firstdimname_skip` | Skip the initial dimension naming prompt |

Description edits follow administrator or authorized signature rules. Ordinary area and dimension descriptions are stored separately from the area geometry files.

### Transition sounds

| Command | Purpose |
|---|---|
| `/areahint replacesoundevent` | Open the sound category and selection workflow |
| `/areahint replacesoundevent select <sound-id> <pitch>` | Choose an available sound with pitch from `0.5` to `2.0` |
| `/areahint replacesoundevent none` | Disable transition sounds |
| `/areahint soundlevel` | Open volume selection |
| `/areahint soundlevel <0-1>` | Set volume; decimals are supported and `0` mutes it |

Sound preferences affect only the current client. Sounds are disabled by default. The command panel provides the same controls, and typing `/areahint replacesoundevent` or `/areahint soundlevel` in chat opens the same local settings.

### Language and diagnostics

| Command | Purpose |
|---|---|
| `/areahint language` | Choose the client language |
| `/areahint replacebutton` | Change the shared action key |
| `/areahint debug [on\|off\|status]` | Toggle, set, or inspect debugging; administrator access by default |
| `/areahint serverlanguage <language-code>` | Set the server log language; permission level 4 by default |

### Permissions

Command nodes use the `areahint.command.*` namespace. When LuckPerms is absent or a node is undefined, the mod falls back to vanilla permission levels and the applicable area editing rules. Some editing nodes override those fallback rules; urbanization ownership and OP approval authority have separate checks.

The following personal settings and first-time naming commands have their own nodes and use permission level `0` as the fallback:

| Command | LuckPerms node |
|---|---|
| `on` | `areahint.command.on` |
| `off` | `areahint.command.off` |
| `firstdimname` | `areahint.command.firstdimname` |
| `firstdimname_skip` | `areahint.command.firstdimname_skip` |
| `replacebutton` | `areahint.command.replacebutton` |
| `language` | `areahint.command.language` |
| `boundviz` | `areahint.command.boundviz` |

Some aliases share a permission node:

| Command or alias | LuckPerms node |
|---|---|
| `easyadd`, `addarea`, `crosshairadd` | `areahint.command.easyadd` |
| `tcp`, `udp` | `areahint.command.teleport` |
| `addsubtitle`, `replacesubtitle` | `areahint.command.addsubtitle` |
| `deletesubtitle` | `areahint.command.deletesubtitle` |
| `replacesubtitlecolor` | `areahint.command.replacesubtitlecolor` |
| `replacesubtitlesize` | `areahint.command.replacesubtitlesize` |
| `adddescription`, `replacedescription` | `areahint.command.adddescription` |
| `adddimensionalitydescription`, `replacedimensionalitydescription` | `areahint.command.adddimensionalitydescription` |

<details>
<summary><strong>Expand the subcommand reference</strong></summary>

These are common command branches. Interactive buttons supply arguments during each workflow.

### General commands

- `/areahint help`
- `/areahint reload`
- `/areahint on`
- `/areahint off`
- `/areahint debug`
- `/areahint debug on`
- `/areahint debug off`
- `/areahint debug status`
- `/areahint serverlanguage <language-code>`

### Inspection, deletion, and teleportation

- `/areahint check`
- `/areahint check <combined-name>`
- `/areahint delete`
- `/areahint delete select <area>`
- `/areahint delete confirm`
- `/areahint delete cancel`
- `/areahint tcp`
- `/areahint tcp <area>`
- `/areahint udp`
- `/areahint udp <area>`
- `/areahint settp`
- `/areahint settp <command-prefix>`

### Dimension names

- `/areahint dimensionalityname`
- `/areahint dimensionalityname select <dimension>`
- `/areahint dimensionalityname name <new-name>`
- `/areahint dimensionalityname confirm`
- `/areahint dimensionalityname cancel`
- `/areahint dimensionalitycolor`
- `/areahint dimensionalitycolor select <dimension>`
- `/areahint dimensionalitycolor color <color>`
- `/areahint dimensionalitycolor confirm`
- `/areahint dimensionalitycolor cancel`
- `/areahint firstdimname <name>`
- `/areahint firstdimname_skip`

### Creation and basic editing

- `/areahint add <JSON>`
Select **Add area with crosshair** in the command panel or run `/areahint crosshairadd`. The action key records the targeted block’s integer coordinates. Automatic altitude uses the recorded Y values. You can aim beyond normal reach up to the edge of the loaded chunks. A miss leaves all points intact. All of the following `easyadd` steps also work with `crosshairadd`, including `/areahint crosshairadd undo`.

- `/areahint easyadd`
- `/areahint easyadd cancel`
- `/areahint easyadd level <1-3>`
- `/areahint easyadd base <parent-area>`
- `/areahint easyadd continue`
- `/areahint easyadd finish`
- `/areahint easyadd altitude auto`
- `/areahint easyadd altitude custom`
- `/areahint easyadd altitude unlimited`
- `/areahint easyadd color <color>`
- `/areahint easyadd save`
- `/areahint addarea`
- `/areahint addarea cancel`
- `/areahint addarea level <1-3>`
- `/areahint addarea base <parent-area>`
- `/areahint addarea continue`
- `/areahint addarea finish`
- `/areahint addarea altitude auto`
- `/areahint addarea altitude custom`
- `/areahint addarea altitude unlimited`
- `/areahint addarea color <color>`
- `/areahint addarea save`
- `/areahint rename`
- `/areahint rename select <area>`
- `/areahint rename confirm`
- `/areahint rename cancel`
- `/areahint recolor`
- `/areahint recolor select <area>`
- `/areahint recolor color <color>`
- `/areahint recolor confirm`
- `/areahint recolor cancel`
- `/areahint sethigh`
- `/areahint sethigh <area>`
- `/areahint sethigh custom <area>`
- `/areahint sethigh unlimited <area>`
- `/areahint sethigh cancel`
- `/areahint replaceareagamemode`
- `/areahint applyurbanarea`

### Geometry and vertex editing

- `/areahint expandarea`
- `/areahint expandarea <area>`
- `/areahint expandarea select <area>`
- `/areahint expandarea continue`
- `/areahint expandarea save`
- `/areahint expandarea cancel`
- `/areahint shrinkarea`
- `/areahint shrinkarea <area>`
- `/areahint shrinkarea select <area>`
- `/areahint shrinkarea continue`
- `/areahint shrinkarea save`
- `/areahint shrinkarea cancel`
- `/areahint dividearea`
- `/areahint dividearea select <area>`
- `/areahint dividearea continue`
- `/areahint dividearea save`
- `/areahint dividearea name <new-area-name>`
- `/areahint dividearea level <1-3>`
- `/areahint dividearea base <parent-area>`
- `/areahint dividearea color <color>`
- `/areahint dividearea cancel`
- `/areahint addhint`
- `/areahint addhint select <area>`
- `/areahint addhint continue`
- `/areahint addhint submit`
- `/areahint addhint cancel`
- `/areahint deletehint`
- `/areahint deletehint select <area>`
- `/areahint deletehint toggle <vertex-index>`
- `/areahint deletehint submit`
- `/areahint deletehint cancel`

### Display and client preferences

- `/areahint frequency`
- `/areahint frequency <1-60>` (decimals supported)
- `/areahint hintrender`
- `/areahint hintrender <cpu|opengl|vulkan>`
- `/areahint titlestyle`
- `/areahint titlestyle select <style>`
- `/areahint titlestyle cancel`
- `/areahint titlesize`
- `/areahint titlesize select <size>`
- `/areahint titlesize cancel`
- `/areahint replacesubtitlesize`
- `/areahint replacesubtitlesize select <size>`
- `/areahint replacesubtitlesize cancel`
- `/areahint replacebutton`
- `/areahint replacebutton confirm`
- `/areahint replacebutton cancel`
- `/areahint language`
- `/areahint language select <language-code>`
- `/areahint language cancel`
- `/areahint boundviz`
- `/areahint replacesoundevent`
- `/areahint replacesoundevent category <category> [page]`
- `/areahint replacesoundevent instrument <sound-id> [page]`
- `/areahint replacesoundevent select <sound-id> <pitch>`
- `/areahint replacesoundevent none`
- `/areahint replacesoundevent cancel`
- `/areahint soundlevel [0-1]`

### Subtitles, descriptions, and signatures

- `/areahint addsubtitle`
- `/areahint addsubtitle select <area>`
- `/areahint addsubtitle color <color>`
- `/areahint addsubtitle confirm`
- `/areahint addsubtitle cancel`
- `/areahint replacesubtitle`
- `/areahint replacesubtitle select <area>`
- `/areahint replacesubtitle color <color>`
- `/areahint replacesubtitle confirm`
- `/areahint replacesubtitle cancel`
- `/areahint deletesubtitle`
- `/areahint deletesubtitle select <area>`
- `/areahint deletesubtitle confirm`
- `/areahint deletesubtitle cancel`
- `/areahint replacesubtitlecolor`
- `/areahint replacesubtitlecolor select <area>`
- `/areahint replacesubtitlecolor color <color>`
- `/areahint replacesubtitlecolor confirm`
- `/areahint replacesubtitlecolor cancel`
- `/areahint adddescription`
- `/areahint adddescription search [keyword]`
- `/areahint adddescription select <area>`
- `/areahint adddescription text <description>`
- `/areahint adddescription confirm`
- `/areahint adddescription cancel`
- `/areahint replacedescription`
- `/areahint replacedescription search [keyword]`
- `/areahint replacedescription select <area>`
- `/areahint replacedescription text <description>`
- `/areahint replacedescription confirm`
- `/areahint replacedescription cancel`
- `/areahint deletedescription`
- `/areahint deletedescription search [keyword]`
- `/areahint deletedescription select <area>`
- `/areahint deletedescription confirm`
- `/areahint deletedescription confirm2`
- `/areahint deletedescription cancel`
- `/areahint adddimensionalitydescription`
- `/areahint adddimensionalitydescription search [keyword]`
- `/areahint adddimensionalitydescription select <dimension-name>`
- `/areahint adddimensionalitydescription text <description>`
- `/areahint adddimensionalitydescription confirm`
- `/areahint adddimensionalitydescription cancel`
- `/areahint replacedimensionalitydescription`
- `/areahint replacedimensionalitydescription search [keyword]`
- `/areahint replacedimensionalitydescription select <dimension-name>`
- `/areahint replacedimensionalitydescription text <description>`
- `/areahint replacedimensionalitydescription confirm`
- `/areahint replacedimensionalitydescription cancel`
- `/areahint deletedimensionalitydescription`
- `/areahint deletedimensionalitydescription search [keyword]`
- `/areahint deletedimensionalitydescription select <dimension-name>`
- `/areahint deletedimensionalitydescription confirm`
- `/areahint deletedimensionalitydescription confirm2`
- `/areahint deletedimensionalitydescription cancel`
- `/areahint addsignature`
- `/areahint addsignature select <area>`
- `/areahint addsignature name <player-name>`
- `/areahint addsignature confirm`
- `/areahint addsignature cancel`
- `/areahint deletesignature`
- `/areahint deletesignature select <area>`
- `/areahint deletesignature name <player-name>`
- `/areahint deletesignature confirm`
- `/areahint deletesignature confirm2`
- `/areahint deletesignature cancel`

</details>

---

<a id="server-config"></a>

## Server configuration and approval

The server reads the global `areas-hint/server-config.json` from its game directory at startup. Restart the server after changing it. The file with the same name inside a client's world folder is a synchronized copy, refreshed on connection.

```json
{
  "submit_approval": true,
  "submit_urban_area": false,
  "force_use_areahint": false,
  "default_gamemode": "survival",
  "PreventMobSpawning": -1
}
```

| Option | Default | Behavior |
|---|---|---|
| `submit_approval` | `true` | Authorized edits by non-OP players become requests; OP edits apply immediately |
| `submit_urban_area` | `false` | Independently enables urbanization requests and their command / panel entry |
| `force_use_areahint` | `false` | Checks the client mod during login and enables server-enforced area game modes |
| `default_gamemode` | The server's default mode | Used outside all areas or when the selected area has no valid game mode |
| `PreventMobSpawning` | `-1` (off) | Prevents hostile mobs from spawning in or entering areas at the specified numeric level and deeper. For example, `2` protects levels 2, 3, and higher numbers within their altitude limits. Use `0.5` to cover entire dimensions. |

The example uses `survival`, but the initial `default_gamemode` comes from the server's own default mode (`gamemode` in `server.properties` on a dedicated server). Existing valid values are preserved. Missing fields and invalid values are repaired automatically. A damaged JSON file is backed up as `server-config.invalid-*.json.bak` before defaults are generated.

### Requests, previews, and replies

1. A non-OP player completes an authorized edit, such as area creation or deletion, geometry changes, renaming, color, altitude, signatures, subtitles, or descriptions. With approval enabled, the server saves a request and leaves the active data unchanged.
2. Hold the action key to open the command panel. OPs can open the approval queue; applicants can view their own approval replies.
3. An OP can add comments and **approve**, **reject**, or **return** a request for revision. Request details include temporary boundary previews, teleportation, and vertex editing without applying those edits to the active files.
4. A returned request can be revised and resubmitted with its comment history. Offline applicants receive their replies after reconnecting.

Approval does not expand the applicant's existing editing permissions. Command nodes do not grant OP approval authority. If the underlying area changes while a request is pending, approval will not silently overwrite the newer data.

When `submit_urban_area` is enabled, an authorized player in a private singleplayer world can urbanize an eligible area immediately. On modded multiplayer servers and LAN worlds, non-OP urbanization requests require approval even when `submit_approval` is disabled. An OP’s change takes effect immediately.

Preview buttons invoke these branches automatically. The optional area index starts at `0`:

```text
/areahint tcp approval <request-id> [index]
/areahint addhint approval <request-id> [index]
/areahint deletehint approval <request-id> [index]
```

### Required client installation and area game modes

With `force_use_areahint` enabled, a joining client must support the mod's login handshake and have a mod version at least as new as the server's. Missing or outdated installations are rejected with a download address.

The server uses its own player coordinates, current dimension, and active area files to choose the deepest applicable area and apply its `gamemode`. A missing or invalid mode falls back to `default_gamemode`; it does not inherit the parent's mode. Leaving all areas also applies the default. Disabling local title hints does not disable this behavior.

Run `/areahint replaceareagamemode`, choose an area, then choose survival, creative, adventure, or spectator. The command panel exposes the same workflow. It requires permission level `2` by default and supports `areahint.command.replaceareagamemode`. Saving triggers an area reload and synchronization.

For more detailed workflow notes, see [COMMAND_USAGE.md](./COMMAND_USAGE.md) (Simplified Chinese).

---

<a id="data-format"></a>

## Data format and client configuration

### Area JSON

This is a single area object. The root of a dimension file such as `overworld.json`, `the_nether.json`, or `the_end.json` must be an **array of area objects**, for example `[ { ... } ]`. Both vertex lists use `x` / `z`; vertical limits are stored separately in `altitude`.

```json
{
  "name": "Elven Forest",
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
  "base-name": "Wild Continent",
  "signature": "player_name",
  "signatures": ["friend_name"],
  "color": "#55FFAA",
  "surfacename": "Elven Forest",
  "subtitle": "Wind through the ancient trees",
  "subtitlecolor": "#AAFFCC",
  "type": "rural",
  "gamemode": "adventure"
}
```

This level-2 example assumes a level-1 parent named `Wild Continent` exists. Use `level: 1` and `base-name: null` for an independent top-level area.

| Field | Purpose |
|---|---|
| `name` | Area name |
| `vertices` | Polygon vertices defining the actual shape |
| `second-vertices` | Auxiliary bounding rectangle for filtering |
| `altitude.min`, `altitude.max` | Lower and upper height limits |
| `level` | Integer hierarchy level; larger values mean deeper nesting |
| `base-name` | Immediate parent area, or `null` for an independent top-level area |
| `signature` | Creator's player name, or `null` |
| `signatures` | Additional authorized player names; may be empty or omitted |
| `color` | Title color; hexadecimal colors and the mod's flashing color values are supported |
| `surfacename` | Combined display name; may be `null` |
| `subtitle` | Optional subtitle; omitted or empty text is not displayed |
| `subtitlecolor` | Optional subtitle color, including supported flashing values |
| `type` | `rural` or `urban`; absent values are treated as `rural` |
| `gamemode` | Optional `survival`, `creative`, `adventure`, or `spectator`; applied only with `force_use_areahint` |

### Client configuration (`config.json`)

The client configuration is stored at `areas-hint/config.json` in the game directory. These are the default values; the unlocked language can follow the game's language.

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

| Setting | Meaning |
|---|---|
| `frequency` | Maximum checks per second; default `1`, command range `1–60`, decimals supported. Higher values shorten the detection interval |
| `hintRender` | `CPU`, `OpenGL`, or experimental `Vulkan` |
| `titleStyle` | `full`, `simple`, or `mixed` |
| `enabled` | Whether local area title hints are enabled |
| `recordKey` | Shared action key; `88` is X |
| `titleSize` | Presets from `extra_large` to `extra_small`, or `custom:<scale>` |
| `subtitlesize` | `auto`, a size preset, or `custom:<scale>`; the older `subtitleSize` spelling is also accepted when reading |
| `titleProject` | Active snapshot with timing, styles, rules, layers, animation, components and audio tracks. Omit it to use the original animation. |
| `titleProjectId` / `titleProjectName` | Local ID and name of the applied project. The ID follows local renames. |
| `titleFontId` / `titleImages` | Shared font and attached source images. An unspecified font uses the existing `title-font.ttf`. |
| `boundVizEnabled` | Persistent boundary visualization setting |
| `xaeroMinimapOverlayEnabled` | Enable the overlay when a matching Xaero minimap is installed |
| `xaeroWorldMapOverlayEnabled` | Enable the overlay when a matching Xaero world map is installed |
| `language` | Language code, such as `en_us` or `zh_cn` |
| `languageLocked` | Keep the selected language instead of following the game language |
| `teleportFormat` | Teleport command prefix; defaults to `tp` |
| `soundEvent` | An available sound event ID, or `none` to disable sounds |
| `soundPitch` | Pitch from `0.5` to `2.0`; default `1.0` |
| `soundLevel` | Volume from `0.0` to `1.0`; default `1.0` |

### Area Title Editor

Hold the action key (**X** by default) and open **Settings → Area Title Editor**. The editor reads your active settings. To change your font, title style or sound first, save those changes in Settings before opening the editor.

To preview a short section, press I at the start and O at the end. Play it once or enable looping. Shift+Space loops selected clips or the span of selected keyframes. Click the purple range button or press Alt+X to clear it. [Illustrated walkthrough in Chinese](docs/area-title-workflow/README.md)

Open **Quick → Game presets** or **Projects → Game presets** to browse [11 editable designs inspired by 10 games](docs/area-title-presets/README.md). Select a game and press **Play** or **Full-screen preview**. **Load copy** opens a separate draft. **Projects → Save** keeps it for later. **Apply** changes the HUD the next time you enter an area.

Genshin Impact has separate normal and danger designs. Hollow Knight shows an ornate title on first visits and a small corner title on return. Each design uses your area data and keeps your default sound event, pitch and volume. Save any custom audio tracks with your current project before switching.

- **Quick → Defaults → Edit style → Scale with screen** scales the current style with the viewport. Game presets enable this by default. Older projects keep their GUI pixel sizes.
- Choose a local serif, sans serif, bold or italic face in the text settings or import your own TTF. System typefaces can vary across machines. **Appearance → CPU backdrop** controls the automatic black background. Explicit backgrounds still render.

- The preview uses the current location's title, colors and subtitle. Areas without a subtitle show just the title. Switch to sample text using **Area preview** or use **Full-screen preview** to see the actual HUD scale. Preview playback includes the active audio tracks. Pausing, seeking and stepping through ticks are silent.
- Use the size buttons to cycle through presets or click a value to enter a scale from 0.1 to 8. Subtitles also support automatic sizing. The `titlesize` and `replacesubtitlesize` commands still change sizes independently.
- Enter durations in ticks. Each tick lasts 50 ms. Fade in, hold and fade out default to 10, 60 and 6 ticks. Set the hold to 100 ticks and the title starts moving up at tick 110 and disappears at tick 116. Drag to seek, press Space to play or pause, and use Page Up or Page Down to step by one tick. Hold Shift for ten ticks. The left and right arrows also step through time when the timeline has focus.
- **Apply** writes the draft to the client settings for the next area entry. **Default timing** resets just the selected style.

#### Color and input controls

Press **F1** or click **?** for shortcuts by workspace. Use 1–5 to switch sections, scroll for more commands and press Esc to return. Click the inspector title to jump to a property page.

- Click a swatch beside a text color, gradient end, outline, paint color, screenshot correction or solid preview background. Drag the hue strip and saturation/brightness square, or enter HSV, RGB or `#RRGGBB`. Paint also accepts alpha and `#AARRGGBB`. Click the preview for a larger view. Click the original swatch to reset the change.
- Press I in the picker to sample artwork, a screenshot or the preview background. The star saves up to 64 favorites locally in `areas-hint/title-swatches.json`. Favorites are independent of project undo and sharing.
- Click ◇ beside a color in **Create → Content** or **Appearance**. Set the first color with the keyframe swatch. Move the playhead, click the property swatch and confirm another color. A linear change from `#FF3355` at tick 10 to `#33DDFF` at tick 30 gives `#9988AA` at tick 20. Removing the channel's keys restores its static or inherited color. Projects with color keys require internal format 12.
- Click to replace an input, click again to position the caret or drag to select. Use Ctrl+X/C/V, local undo and Shift+Enter for line breaks in fixed text and sample subtitles. Drag transform, typography and volume values horizontally or use the up and down arrows inside the field. Shift multiplies the step by ten. Esc cancels the current input or gesture.

Drop [Dusk Tide (暮潮.areahints)](docs/area-title-tools/暮潮.areahints) into the editor and open **Create → Content**. This editable two-key example uses your local title. [View screenshots and the verification report in Chinese](docs/plans/2026-12-26-area-title-editor-tools-review.md).

#### Edit the Star Harbor example

Drop [Star Harbor (星港.areahints)](docs/area-title-advanced/星港.areahints) into the editor and go to tick 40 in **Create**. Your area name replaces the sample title. The ornaments follow its measured edges. See the [illustrated walkthrough in Chinese](docs/plans/2026-12-26-area-title-editor-advanced.md).

- In **Appearance**, click the small gradient strip with a plus sign beside the end color. Click to add a stop, drag it or enter its position, then click the swatch to set a color. A gradient supports 16 stops including both endpoints. The first color can inherit the area color and the last can follow the first. Edit animated endpoints on the timeline.
- Use Tab, Shift+Tab or the wheel over the strip to select a stop. Arrow keys move it by 1%, Ctrl by 0.01% and Shift by 10%. Shift-drag snaps to 5%. Alt-drag or Ctrl+D duplicates a stop. Delete removes an interior stop. Ctrl+Z and Ctrl+Y work inside the dialog. Confirming records one edit in project history.
- **Gradients** offers 12 built-in choices for text, pixel brushes and vector fills. The star stores up to 64 favorites locally in `areas-hint/title-gradients.json`. Favorites stay out of exported projects. Artwork keeps alpha, gradient type and curve. For text, gradient opacity multiplies layer opacity, keyframes and text animation.
- Double-click either ornament to open component #2. Change the inner scale from 0.68 to 0.9 and choose **Update source** or press Ctrl+S. Both sides grow. To change only one side, select it and choose **Instance → Make unique** first. Click **Apply** on the main timeline to use the draft on future area entries.

#### Edit the Dawn Cape example

Drop [Dawn Cape (晨岬.areahints)](docs/area-title-interchange/晨岬.areahints) into the editor and seek to tick 45 in **Create**. The sunrise uses [this editable SVG](docs/area-title-interchange/晨岬.svg). The title and subtitle come from your world. [Illustrated walkthrough and compatibility notes in Chinese](docs/plans/2026-12-26-area-title-editor-interchange.md).

1. Press Shift+U in **Create** or **Audio** to open **Multi-clip**. V marks visual layers, A marks audio tracks and the number after the slash identifies the clip. Drag across both rows or press Ctrl+A to select all four keys. Set the start (→) to 14 ticks. The image scale and title position both move four ticks later. Alt-drag an end key to stretch timing. Double-click a key to edit its value in the original channel.
2. Open the gradient strip in **Appearance**. Press A to switch between color and opacity. Drag a graph point in two dimensions or use the lower handle to change its position only. Left/right changes position and up/down changes opacity. Each channel supports 16 stops including endpoints, with midpoints from 1% to 99%. A single character samples the center of the opacity curve.
3. Drop a static SVG to edit its paths or add it to an open drawing. In vector mode, press G and drag to set the gradient axis. Shift+G resets it. Click **SVG** in the drawing toolbar or press Ctrl+Shift+E. Export the visible vector layers of this frame, the current layer or a single path. Files go to `areas-hint/title-exports/` with numbered suffixes for duplicates.
4. SVG input is limited to 2 MiB. Common shapes, paths, local symbols, basic styles, gradients, clipping and black-and-white vector masks are supported. Convert or remove external resources, scripts, text and filters first. To share history, raster artwork, area bindings and animation, use `.areahints`.

#### Managing and sharing projects

Try [Coastal Notes, twelve editable title projects](docs/area-title-examples/README.md). Drop any `.areahints` file into the editor. The examples use the Minecraft font and your local area data. They are silent.

1. Open **Projects** at the top left. Save the current setup or choose **New** and enter a name. **Save** updates the project you are editing. **Save As** creates a separate copy and switches to it. Both leave your HUD unchanged.
   - Ctrl+O opens the project list. Type part of a name to filter it, use Up/Down or Page Up/Down to select and Enter to open. Esc clears the filter first. Ctrl+N creates a project.
   - Ctrl+S saves an existing local project in place, keeping the editor, playback and undo history open. The first save asks for a name. Use Ctrl+Shift+S for a new copy.
2. Select a saved project to **Open**, **Duplicate** or **Rename** it. **Restore defaults** starts a fresh draft with the original behavior. A star marks unsaved changes. When switching, cancelling or exiting with Esc, you can save, discard changes or go back to editing.
3. Return to the editor and click **Apply**. The editor reopens the active snapshot, including adjustments made by commands. To keep a separate version in your library, save it first. If the active snapshot differs from the saved version, the editor suggests a new name when you save.
4. Open **Projects → Export** to review the draft’s fonts, WAV files, images and game sounds. Exclude files you lack permission to share. Confirm to write `areas-hint/title-exports/<name>.areahints`. Existing filenames receive a numbered suffix. Game events travel as IDs and may require the same resource packs on the receiving client.
5. Drop a single `.areahints` file into the editor or choose **Projects → Import**. If prompted, paste the full path and click **Next**. Preview the draft with local areas or samples, edit it, then save or apply it. Cancelling keeps imported assets in the library.
6. Select any missing file marked `!` and click **Relink** or drop a file of the same type onto the review page. You can also reach this page through **Export**. This updates all matching references and supports undo. Timing and keyframes stay intact. Missing fonts fall back to the game font and missing WAV clips stay silent.

For a local backup, keep `areas-hint/title-projects/`, `title-fonts/` and `title-media/` together. To share a project, send just its exported package. It includes fixed text and asset filenames. Local project IDs, world data, samples, visit history and unrelated settings stay on your client.

#### Level rules and layers

1. In **Test**, pick a sample level or keep the current location. Open **Rules → Add rule** and enter the level or pick a dimension (level 0.5). A new rule copies the selected style. Use **Assign** to share a style across rules.
2. Filter by first visit or revisit, subtitle and union name. Each filter is optional. Use the arrows to order the rules. The first rule satisfying every filter wins. The default style applies when nothing matches or a referenced style is deleted.
3. In **Layers**, choose a style to edit. Add, reorder or delete layers. Pick a source, real or display name, offsets, relative size, color, motion and underline. Enter a color such as `#55FFFF` or clear it with × to inherit. **Quick** edits the selected style's timing.
4. In **Test**, check the matching rule and use **Test entry** to simulate successive arrivals. First visits are tracked per connection, dimension and area ID, using real names for older data. Changing dimensions preserves visits. Disconnecting resets them. Previewing never counts as a visit. Hiding titles on return to a parent still applies.

For a level 4 style, change the original title to the current area, keep its subtitle, add a layer two levels up and move it to the top, then add a level 1 footer. This skips level 3. Switch the first layer to one level up to see the parent instead. Missing ancestors, invalid links and cycles hide unavailable bindings. Display names prefer union names. Two areas sharing one display name can trigger independently. A missing subtitle removes its underline and space. Only the current area's `subtitle` and `subtitlecolor` are used. Dimensions never supply subtitles.

Custom layouts appear as **Custom** in title style settings. Choosing an original `titlestyle` temporarily uses the standard title and subtitle. Choose **Enable custom layout** to restore the layers. Existing size, font and sound controls still apply.

#### Create with the canvas and timeline

Right-click the ruler, a clip or a keyframe to see actions at the pointer time. Press Esc, right-click again or click outside to close the menu. Click a clip and press F1 for timeline shortcuts. The [illustrated guide in Chinese](docs/area-title-pointer/README.md) walks through a complete edit.

Click the magnifying glass or press Ctrl+F to find a track by name, number (V1, A2), preview text or sound file. Enter jumps to the track and preserves the playhead if it is already inside the clip. Right-click a track name or use Ctrl+R to rename it. Names travel with shared projects and stay off the HUD. Clear a name to restore the default label.

Tab confirms a value and focuses the next field in its panel. Shift+Tab goes back. Correct incomplete numbers or press Esc to cancel the current input. Each confirmed change has its own undo step.

**Create**, **Quick** and **Layers** share a draft. Use the left toolbar or the arrows above the inspector to switch tools. Hover over compact icons for labels. Drag the dividers or hide either panel to make more space.

1. Click a title or track and drag it into position. Drag a white handle to resize or the orange handle to rotate. Drag on empty space for a marquee, or use Ctrl, Shift or **Multi-select**. **Arrange** aligns and distributes objects. **View** controls zoom, panning, guides, backgrounds and safe areas for editing only.
2. Double-click to open **Content**. Edit fixed text or change a dynamic binding. Auto layout collapses missing rows. Free positioning uses the horizontal center and one quarter of the screen height as its origin. Use **Transform** for numeric offsets, scale, vertical stretch, rotation and opacity.
3. Each layer has a visual track. Drag track names to reorder them, with the foreground at the top. Lock, hide or solo tracks. Drag clips to move them and their edges to trim. Cycle the trim tool to ripple later clips, roll an adjacent cut or stretch playback speed. Split at the playhead, duplicate or delete clips. Select several layers to move them together.
4. Drag the ruler to seek or its colored boundaries to retime the style. Cycle ticks, seconds and milliseconds. Disable snapping for millisecond precision. Use `−` and `+` to zoom, `<` and `>` to pan and `=` to fit. Toggle a marker at the playhead. In **Clip**, override or inherit timing. Bind a 0/0/6-tick clip to the start of the fade out. Increasing the style hold from 60 to 100 ticks moves that clip from tick 70 to tick 110 and it ends at tick 116.
5. Click ◇ beside a property, move the playhead and add a second keyframe. Enter its value beside `=`. Positions and angles are offsets. Scale and opacity are multipliers. Drag diamonds to move keys. The left key controls the curve to the next key. Drag Bézier handles or enter their coordinates. **Effects** lets you stack, adjust, toggle and reorder motions.
   - Drag a box across property rows in **Keyframes**. Ctrl-click or Shift-click a point to toggle it or a property name to toggle the row. Ctrl+A selects the keys within the current trim. Move the group by dragging a selected point. Alt-drag the first or last key to scale the timing, or enter the start (→) and span (↔). A conflicting time in a channel leaves its existing keys intact.
6. **Component** saves selected layers or a clip's animation. Insert independent copies, ungroup them and update the stored template when ready. Applying a motion replaces the clip's effects and keyframes. Press Ctrl+A to select all, Ctrl+G to group and Ctrl+Shift+G to ungroup. Ctrl+D and Delete act on the focused layer, clip or selected keys. Use Ctrl+X/C/V within a project to cut, copy and paste objects of the same type. Undo with Ctrl+Z and redo with Ctrl+Y or Ctrl+Shift+Z.
   - **Insert link** creates an instance with its own transforms and clip timing. Double-click to edit the source on a local timeline. **Update source** returns to the parent and updates all instances as a single edit. **Back** lets you discard the changes. **Relink** changes the source and **Make unique** copies the referenced definitions for one instance. Remove or relink all instances before deleting a source.

| Workspace | Shortcuts |
| --- | --- |
| Canvas | Zoom at the pointer with the wheel. Pan by dragging the middle button. Alt-click to cycle through overlapping unlocked layers, then drag the one you want. Right-click an object for **Content** or empty space for **View**. Ctrl-drag to duplicate in place using free positioning. |
| Selection | Nudge by one pixel with arrows or ten with Shift. Shift-drag to constrain the axis, scale corners proportionally or rotate in 15° steps. Hold Alt to suspend snapping. Ctrl+Shift+C/V copies and pastes text appearance without changing bindings or timing. |
| Timeline | Scroll tracks or zoom over the ruler. Ctrl+wheel zooms at the pointer. Shift+wheel or middle drag pans. M toggles a marker, Ctrl+Left/Right jumps between markers, and Up/Down jumps between edits. |
| Markers and snapping | Right-click the ruler to add or remove a marker. Drag the gold handle to move it. Use the colored strip below it to edit phase lengths. Either end of a moving clip can snap to the playhead, markers and other clip edges. A line shows the alignment. S toggles snapping. Hold Alt to suspend it. |
| Preview range | Right-click the ruler to set in and out points or right-click a clip for **Loop selection**. A purple bar shows the range. You can scrub outside it. Switching styles or projects clears the range. |
| Cutting | Click **Razor** or press C, then click a clip to split it. Shift-click to cut across unlocked tracks. Exit with V or Esc. V, B, N and R select trim, ripple, roll and rate stretch. Ctrl+K splits selected clips at the playhead. Ctrl+Shift+K splits unlocked clips there. Right-click a single clip for ripple delete. |
| Clip selection | Drag from a gap to select clips. Shift-click or Shift-drag to toggle them, including clips on the same track or across visual and audio tracks. Drag to the top or bottom to scroll. Drag a gold-outlined clip to move the group. Ctrl-drag selected clips to copy, release to place or press Esc to cancel. |
| Clip timing | Alt+Left/Right nudges clips by one tick or 1 ms with snapping off. Shift multiplies the step by ten. Ctrl+D appends copies after the last clip on the affected tracks. Ctrl+X/C/V preserves group timing on the original tracks. Drag a waveform in **Create** to move or trim it. Click to open **Audio**. |
| Multi-clip | Shift+U opens the page. Filter all, visual, audio or selected layers. Ctrl-click or Shift-click to toggle points or rows. Drag to the top or bottom to scroll. J/K jumps across matching rows. Ctrl+C/X/V pastes on the original tracks at the playhead. Ambiguous targets or conflicts block the entire paste. |
| Keys | Right-click an empty spot on a property row to add a key. Right-click a key to choose interpolation, duplicate or delete. A selected key acts on its group. U filters animated properties. J/K jumps to adjacent keys in the current channel. F9 eases selected keys. Alt+Left/Right nudges them one tick, or 1 ms with snapping off. Add Shift for ten steps. Esc clears a multi-key selection. |

#### Animate a title of any length

1. Open **Quick → Text animation** and enable **Visible characters**, or select a clip in **Create** first. Each clip can use its own selector. Set the layer's base motion to **Static** to see just the text animation.
2. Animate the entire block, characters, words, laid-out lines or individual levels of a path. Choose a percentage range, direction, center or random seed. Spaces and separators can count as beats. Formatting codes and line breaks take none. With a centered outward animation, the middle two characters of an even-length title start together.
3. In **Pace**, start with a 10-tick entrance and a 4-tick unit. With fixed duration, 2, 3 and 7 characters start 6, 3 and 1 ticks apart respectively. Adaptive spacing shortens the interval as needed. Fixed spacing can delay this clip's hold and exit without moving other clips. The entrance is capped at 9999 ticks. Trimming, splitting or stretching preserves the edited length. Compact readouts show the unit sequence, entrance and clip lengths in that order.
4. Set initial position, scale, rotation and opacity and edit the easing curve. Save the animation or component and try different samples in **Test**. Choose **Type** to preview your own area and subtitle. Use `/n` for subtitle breaks. Samples stay in the editor.

#### Layer fonts, appearance and positioning

- Saving a `.ttf` in settings also stores a copy under `areas-hint/title-fonts/` in the game directory. You can place more fonts there and reopen the editor. Click the font in **Quick** or go to **Create → Typography**. Choose the common font, Minecraft or a local file per layer. Missing files, unsupported clusters and styled Minecraft text fall back to the game font. The original selection is retained.
- Set writing direction, alignment, letter and line spacing. Auto fit shrinks long titles and wraps very long ones. You can also choose shrink, wrap or manual breaks. **Appearance** controls shadow, outline, glow, gradient, background, padding and underline. Padding of 20 extends the underline 20 GUI pixels on each side.
- In **Relative layout**, set minimum and maximum text width, with 0 for no extra constraint. Screen percentages align the object's edges or center with the screen. Layer and group anchors place the object outside the reference at 0% and 100%. For example, choose a layer, set X to 100% and Y to 50%, then add an X offset of 8 in **Transform**. The object stays 8 pixels to the right of its reference. A missing subtitle also hides layers attached to it.
- Click ◇ to animate letter spacing, outline, glow or background relative to their base values. **Visual effects** adds keyframes for character reveal, wave, blur and particles. Glow and blur use multiple offset glyph draws, which cost more on long passages.

Projects use the lowest compatible format. Basic typography requires format 4, audio tracks 5, animated colors 12, editable multi-stop gradients 13, multiple paths on one artwork layer 14 and linked components 15. Independent opacity and custom midpoints require format 16. Gradient axes, subpixel nodes, fractional strokes and custom line caps or joins require format 17. Use a client that supports the project's format. Local font and audio references contain only filenames.

#### Add sound to a title

1. Open **Audio**. Use the arrows in the library to browse note blocks, your current entry sound, local files and game sounds. Search by instrument or sound ID. Each note block instrument has 25 pitches numbered 0–24. Select an item and click **Audition** to hear it on its own. In a narrow window, switch between **Properties** and **Library** at the top left.
2. Drag a note to an empty row at tick 0. Drop a local WAV into the editor or click **Import**, then drag the file onto another track. **Insert** places a clip at the playhead. Press Space to play both tracks. Align sounds with visual keyframes using markers, or bind a clip to the start of the exit phase so it moves when you change the hold duration.
3. Drag the middle of a waveform to move a clip across time or between tracks. Drag either edge to trim, or put the playhead inside the clip and click **Split**. Use the inspector to audition that clip, adjust pitch (0.5–2), speed (0.25–4) and volume, or set fades in source milliseconds. Splitting preserves the original envelope. Drag track names such as A1 to reorder tracks. Each track has lock, mute and solo controls.
4. Click the waveform in **Keyframes**, or move the playhead and click **+ Keyframes**. Drag horizontally to change time or vertically to adjust volume. Enter percentages from 0 to 100. Ctrl-drag or Shift-drag a box on the envelope to select multiple points. Moving the group vertically preserves relative gain differences. Delete removes the selected points. The left point controls the transition to the next one. Edit Bézier handles in **Curve**. Master, track and clip levels multiply with the envelope and fades. The **Quick** page and `/areahint soundlevel 0.4` adjust only the master level.
5. Click **Apply**. Styles with audio tracks take over the original entry sound, even if all clips are muted or deleted. Styles without tracks keep the original sound. Choose **Use original sound** or select an event with `/areahint replacesoundevent` to switch back while keeping the tracks. **Enable multitrack audio** restores them.

**Local files and playback**

- Import mono or stereo integer PCM WAV files at 8–96 kHz and 8, 16, 24 or 32 bits, up to 60 seconds and 16 MiB. WAV and PNG files go into `areas-hint/title-media/`. Fonts use `title-fonts/`. Identical files are reused. Cancelling the draft keeps imported assets. On 26.3 and some classic Forge clients, paste the full path to select a file.
- To relink a missing clip, select it, select a different file and click **Replace asset**. Timing, cuts, fades and keyframes stay intact. A shorter replacement leaves silence at the end. The library also lets you apply fonts, components and motions. Select a PNG and click **Add to project** to attach its source or **Remove from project** to detach it. Images referenced by layers remain in the project. PNG files may be up to 4096 × 4096 and 16 MiB.
- Game events reference the current resource pack by ID. The editor uses the first variant for repeatable playback. If decoding fails, the editor flags the event and uses native playback from the beginning only. These events cannot show a waveform, resume mid-clip or change gain continuously. The mixer follows the game master and player levels and uses the default Java Sound device, which can differ from the selected in-game output device.

#### Paint, image layers and textured lettering

1. Pause in **Create**, select a text track and choose **Paint → Gold leaf → Clip to text**. Try different names and subtitle lengths. Scroll speed is in texture pixels per second. Use zero for a still fill or a negative value to reverse direction. Missing textures and unsupported glyph masks fall back to ordinary lettering.
2. Open **Paint** again, set the canvas dimensions and choose **+ Pixel art**. The default is 32 × 32 and the maximum is 512 × 512. Enable symmetry on both axes and draw one petal in the top left. In mask mode the pencil hides pixels and the eraser restores them. Choose **+ Images** to select the new track at the same playhead position. Move, trim or animate it, or anchor it to a title edge in **Relative layout**.
3. Drop a PNG into **Paint**, import one, or double-click an image in the audio library. Larger originals remain intact while the canvas fits them to size. Drop another PNG into the painting to add a layer. Enter `#RRGGBB` or `#AARRGGBB` above the palette. Use a selection, lasso or wand to limit edits. Cropping uses a mask. Click with the pen to connect points, drag to curve the path, then press Enter to end it. Strokes become pixels.
   - Right-click to sample the foreground color or Shift+right-click for the background. X swaps them, D resets them and the bracket keys adjust the brush. Use the wheel and middle button to zoom and pan, Ctrl+0 to reset and V to move a layer or group.
   - Shift adds to a selection, Alt subtracts and Shift+Alt intersects. Ctrl+A selects all, Ctrl+Shift+I inverts, Ctrl+D clears an active selection and Ctrl+J copies to a new layer. Delete masks the selected area or removes a layer if there is no selection. Esc cancels a stroke. Closing a modified painting requires confirmation.
   - Choose **Vector path → Paths** to keep up to 16 editable paths per artwork layer. Add, duplicate, reorder, hide, reverse or delete a path. In vector mode, Ctrl+J duplicates the current path and V moves it. Combine, subtract, intersect or exclude overlap for drawings and masks separately. Motion paths add their offsets. Rasterizing affects all visible paths of the active kind on the layer.
4. Use the right-side arrows to switch between layers, transforms, effects and frames. Group layers, clip to the layer below, blend, mirror, stretch, rotate or apply one-axis perspective. Adjust brightness, contrast, blur, outline and shadow. An adjustment layer affects the composite below it. Choose whether a layer appears on every frame or just one, preview the previous frame with onion skin and set 20–10000 ms per frame. Artwork supports up to 48 layers and 24 frames.
5. Double-click an image or textured text on the canvas, or select it and choose **Paint → Edit artwork**. Duplicate tracks share artwork. **Update shared art** changes all its references in this project. **Make independent** changes just this layer. The painting session retains 32 undo steps. Returning to the timeline groups the edit into one step. Projects with artwork use format 6. Saving and sharing retain the five most recent painting steps. Review source images, hidden layers, masks and history before distributing them.

#### Size a banner to the title

In **Create**, select an image and use **Relative layout** to anchor it to a title at X = 50%. Under **Typography**, choose **Match width** and set **Padding** to 20. The image spans the measured text plus 40 GUI pixels, subject to the minimum and maximum widths. Without a reference it spans the screen minus the padding. Only the width stretches.

In **Visual effects**, key **Center wipe** at 0%, 100%, 100% and 0% at the start, end of the entrance, start of the exit and end of the clip. The wipe crops image columns and fades glyphs by their visible fraction. It intersects with the existing left-to-right reveal. Projects using either **Match width** or **Center wipe** require format 7. Other projects keep formats 1–6.

#### Separate a screenshot

Open **Paint → Split screenshot** and drop a PNG. Local analysis estimates the title area, text and ornaments, colors, height, spacing, outline, shadow and font category. Check the suggested regions against the original. Drag to reselect, split or merge regions, or switch **Reselect** to **Add crop** to isolate a background or icon.

Choose the current area, subtitle, typed fixed text or an image for each region you want. Choose cutout or retain the cropped background. You can opt into the estimated text style and placement. Return to **Timeline** to commit your choices. Existing title and subtitle tracks keep their clips and keys. Double-click an image to retouch it. The tool does not transcribe text or infer animation. Only regions confirmed as images create PNG files. The full screenshot stays out of the library and package unless you explicitly include it.

#### Switching areas

| Mode | What happens on arrival |
| --- | --- |
| Replace now | Start the new title immediately. This is the default. |
| Crossfade | Fade out the previous title as the new one starts. Set the overlap in milliseconds. |
| Queue | Capture the content and style at arrival. At the waiting limit, drop the oldest waiting title and keep the active one. |
| Text only | Keep the same style's clock and refresh text, colors and layout. Restart when the style or timing changes or when the area name has already ended. |
| Show together | Stack or use columns with adjustable spacing. Drop the oldest title at the limit. |

Sounds still play once on actual entry. Changing dimensions or disconnecting clears playback. On classic Forge, older servers that only send plain titles can only display the received content with the default style's timing.

### Title styles and rendering

| Title style | Display |
|---|---|
| `full` | Full area path |
| `simple` | Only the current area's name |
| `mixed` | A combination based on the hierarchy and context; the default style |

| Rendering mode | Notes |
|---|---|
| `CPU` | Software rendering option |
| `OpenGL` | Default rendering mode |
| `Vulkan` | Experimental; requires VulkanMod, otherwise falls back to OpenGL |

With `subtitlesize: "auto"`, the subtitle stays one size step below the title.

### Dimension names (`dimensional_names.json`)

```json
[
  {
    "dimensionId": "minecraft:overworld",
    "displayName": "Wild Continent",
    "color": "#FFFFFF",
    "signature": null
  },
  {
    "dimensionId": "minecraft:the_nether",
    "displayName": "Infernal Realm",
    "color": "#AA0000",
    "signature": null
  },
  {
    "dimensionId": "minecraft:the_end",
    "displayName": "The Last Frontier",
    "color": "#AA00AA",
    "signature": null
  }
]
```

Dimension names can appear when joining a world or leaving all ordinary areas. `color` controls their title color; `signature` participates in permissions for dimension descriptions and related actions.

### Description files

Descriptions live in the current world's `database/` directory rather than in the area geometry JSON. Each description is a separate JSON document:

```json
{
  "description": "A description that can be edited through the book interface."
}
```

---

<a id="storage"></a>

## World and server folders

Data is stored under `areas-hint/` in the game directory, not under `config/areas-hint/`. The mod creates and selects a separate folder for each world or server, keeping area files, dimension names, and descriptions isolated.

```text
.minecraft/areas-hint/
├── config.json
├── lang/
├── server-config.json                  # Global settings on a server / integrated server
├── approval-requests/                  # Server-side requests and history
│   └── <worldKey>/
│       └── <request-UUID>.json
└── <server-address>_<world-name>/
    ├── overworld.json
    ├── the_nether.json
    ├── the_end.json
    ├── dimensional_names.json
    ├── server-config.json              # Client copy refreshed on connection
    ├── approval-replies.json           # Current player's replies and history
    └── database/
        ├── overworld/
        ├── the_nether/
        └── the_end/
```

Personal areas live in `areas-hint/personal/<server ID>/<player UUID>/`. The client log shows the selected folder. If you kept manual area files in an old `<host>_TempWorld` folder that omitted the port, join the intended server once, exit the game, then copy your dimension JSON and `database/` into that account’s personal folder.

A dedicated server stores its global configuration and requests in its own game directory. Request `worldKey` values are derived from the server save path. Client reply files also record the player's UUID to keep replies separate when switching accounts.

When joining a world, the mod identifies the connection, creates missing folders and data files, selects the corresponding paths, and synchronizes the world context with the server. Area edits, descriptions, dimension names, and teleportation then use that context.

<a id="architecture"></a>

## Architecture and source layout

The client handles area detection, title animation, command interfaces, descriptions, boundary visualization, sound preferences, and map overlays. The server handles persisted data, commands, permissions, approvals, login checks, synchronization, and area game modes.

Detection filters by altitude and bounding box before applying a point-in-polygon ray-casting check. An odd number of boundary crossings means the point is inside; an even number means it is outside. Hierarchy and overlap rules then choose the applicable area.

```text
areas-hint/
├── README.md                          # English landing page
├── README.zh-CN.md                    # Simplified Chinese documentation
├── src/
│   ├── main/java/areahint/            # Shared and server code
│   │   ├── Areashint.java             # Main entry point
│   │   ├── approval/                 # Requests, previews, and replies
│   │   ├── config/                   # Server configuration
│   │   ├── gamemode/                 # Server-enforced area game modes
│   │   ├── handshake/                # Client mod login checks
│   │   ├── urban/                    # Urbanization requests
│   │   ├── permission/               # Permission nodes and LuckPerms
│   │   ├── map/                      # BlueMap integration
│   │   └── ...                       # Commands, data, files, networking, editing
│   ├── main/resources/
│   │   ├── fabric.mod.json
│   │   └── assets/areas-hint/         # Icon and translations
│   ├── client/java/areahint/          # Client detection, rendering, and interaction
│   │   ├── AreashintClient.java
│   │   ├── commandui/                # Command panel
│   │   ├── detection/                # Altitude, bounding box, and polygon checks
│   │   ├── render/                   # Titles and subtitles
│   │   ├── soundevent/               # Transition sounds
│   │   ├── xaero/                    # Shared overlay logic
│   │   └── ...
│   ├── client/resources/             # Client mixin configuration
│   └── test/java/areahint/            # Existing JUnit tests
├── versions/<Minecraft-version>/
│   ├── src/                          # Version adapters and integration implementations
│   └── build/libs/                   # Artifacts for this target
├── docs/plans/                       # Feature and multi-version design records
├── tools/                            # Maintenance and verification scripts
├── gradle/wrapper/                   # Gradle Wrapper
├── build.gradle                      # Shared build script
├── settings.gradle                   # Enabled build targets
├── stonecutter.gradle                # Active development version
├── gradle.properties                 # Mod version and per-target dependencies
└── LICENSE
```

Shared feature packages cover creation and geometry editing, subtitles, descriptions, signatures, teleportation, data, and world folders. Minecraft-specific networking, rendering, and optional integration implementations live under the corresponding `versions/` target.

<a id="compatibility"></a>

## Optional integrations

| Optional mod | Integration |
|---|---|
| LuckPerms | `areahint.command.*` permission nodes, with vanilla and area-rule fallbacks |
| BlueMap | Server-side area markers and color updates |
| Mod Menu | Client configuration screen |
| Xaero's Minimap | Draws domain boundaries and fills. Names follow zoom and available space, with one hierarchy level shown at a time. Level 0.5 dimension names stay hidden. |
| Xaero's World Map | Uses the same name selection for the current map view and supports hovering over and interacting with domains. |
| VulkanMod | Experimental Vulkan rendering mode |

Xaero integrations check the installed interfaces instead of requiring an exact mod version. Compatible updates for the same Minecraft target can load; an absent mod or an incompatible initialization disables only that integration. Use the Xaero build matching both Minecraft and the mod loader. The table lists the build baselines; newer releases checked for compatibility are recorded in the [integration audit](docs/plans/2026-11-16-optional-integration-audit.md).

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
| `1.21.2` | No upstream Fabric release | No upstream Fabric release |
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

On 1.18 and 1.18.1, edit areas in the built-in coordinate grid. The Xaero versions for those releases lack the overlay API. On 1.19 the boundary pen samples land and water in loaded chunks.

Sodium is listed as a suggested mod in the metadata. Compatibility with other rendering, performance, and map mods depends on the Minecraft version and modpack. Optional integrations are not bundled with Areas Hint.

Minecraft `1.21.2` runs the core area features and standalone editor without Xaero integration: neither map has an official Fabric file for this target, and the `1.21.3` files explicitly exclude it. The other new targets use the corresponding map versions listed above. See the [intermediate-version adaptation record](docs/plans/2026-11-18-intermediate-fabric-support.md).

<a id="development"></a>

## Build and development

The 1.16.5, 1.18 and 1.19 builds use Python 3.8+ to adapt the shared 1.20.1 sources. Run `./gradlew :1.19.2:build` to build the JAR for 1.19.1 and 1.19.2. Set `-Ppython=/path/to/python` to select a Python interpreter.

Run the Gradle Wrapper from the repository root. Use **JDK 25** to build all enabled targets. `settings.gradle` selects the build targets, while `stonecutter.gradle` keeps `1.20.4` as the active development version. The `modern` source branch uses official Minecraft names and a separate no-remap build script.

```bash
# Build all Fabric targets
./gradlew build --no-parallel

# Build Forge for an early version, the main version line, or 26.x
./gradlew -p forge/versions/1.19.2 build
./gradlew -p forge/versions/1.20.1 build
./gradlew -p forge/versions/1.20.4 build
./gradlew -p forge '-PtargetMc=1.21.8' build
./gradlew -p forge/modern '-Pminecraft=26.3' build

# Build a NeoForge target
./gradlew -p neoforge/versions/1.20.4 build
./gradlew -p neoforge '-PtargetMc=1.21.8' build
./gradlew -p neoforge/modern '-Pminecraft=26.3' build

# Build one target
./gradlew :1.20.4:build
./gradlew :modern:26.3:build

# Launch a specific development environment
./gradlew :1.20.4:runClient
./gradlew :1.20.4:runServer
./gradlew :1.20.4:runDatagen

# Existing tests and cleanup
./gradlew :1.20.4:test
./gradlew clean
```

In Windows PowerShell, replace `./gradlew` with `.\gradlew.bat`:

```powershell
.\gradlew.bat :1.20.4:build
```

### Build artifacts

Stonecutter places legacy outputs under `versions/<Minecraft-version>/build/libs/` and modern outputs under `modern/versions/<Minecraft-version>/build/libs/`. Filenames follow `mod-name-loader-Minecraft-version-mod-version`:

```text
versions/1.20.4/build/libs/area-hints-fabric-1.20.4-4.8.9.jar
forge/versions/1.20.4/build/libs/area-hints-forge-1.20.4-4.8.9.jar
neoforge/versions/1.20.4/build/libs/area-hints-neoforge-1.20.4-4.8.9.jar
versions/1.21.4/build/libs/area-hints-fabric-1.21.4-4.8.9.jar
modern/versions/26.3/build/libs/area-hints-fabric-26.3-4.8.9.jar
```

Install the regular JAR, not the `-sources.jar` or `-dev.jar`. The `mod_loader` property only affects artifact naming; changing it does not convert the Fabric mod into a Forge or NeoForge mod.

For manual checks, use `/areahint debug on`, `/areahint boundviz`, and `/areahint reload`. Check both client and server logs when inspecting hierarchy, altitude, synchronization, or permission behavior. Description data is in the current world's `database/` directory.

<a id="docs"></a>

## Further documentation

The following detailed guides and development notes are currently in **Simplified Chinese**:

| Document | Topic |
|---|---|
| [Java API v1](./api/README.md) · [Reference](./api/REFERENCE.md) · [Error codes](./api/ERRORS.md) | Queries, area events, custom fields, edits and client quick actions (Simplified Chinese) |
| [External approvals](./api/README.md#联动审批) · [API 1.7.0 example](./api/README.md#体验示例模组) · [Client diagnostics](./COMMAND_USAGE.md#联动模组的快捷操作) | Add a button to the main panel and check its status locally |
| [COMMAND_USAGE.md](./COMMAND_USAGE.md) | Editing commands, approvals, urbanization, and game modes |
| [LOG_FEATURE.md](./LOG_FEATURE.md) | Logging |
| [TITLESIZE_GUIDE.md](./TITLESIZE_GUIDE.md) | Title sizes |
| [TITLESTYLE_INTERACTIVE_GUIDE.md](./TITLESTYLE_INTERACTIVE_GUIDE.md) | Interactive title styles |
| [TRANSLATION_GUIDE.md](./TRANSLATION_GUIDE.md) | Translation maintenance |
| [TRANSLATION_REPORT.md](./TRANSLATION_REPORT.md) | Translation notes |
| [RECOLOR_REFACTOR_SUMMARY.md](./RECOLOR_REFACTOR_SUMMARY.md) | Color editing implementation |
| [REPLACEBUTTON_IMPLEMENTATION_SUMMARY.md](./REPLACEBUTTON_IMPLEMENTATION_SUMMARY.md) | Shared action key implementation |
| [REPLACEBUTTON_EXPANDAREA_SHRINKAREA_INTEGRATION.md](./REPLACEBUTTON_EXPANDAREA_SHRINKAREA_INTEGRATION.md) | Shared key and geometry editing |
| [SHRINKAREA_REFACTOR.md](./SHRINKAREA_REFACTOR.md) | Area shrinking implementation |
| [SHRINKAREA_CHANGES.md](./SHRINKAREA_CHANGES.md) | Area shrinking change notes |
| [CLAUDE.md](./CLAUDE.md) | Development and project structure notes |
| [Multi-version planning](./docs/plans/multiversion/README.md) | Porting plans and historical build records |

Historical design notes may describe planned work; use the current build configuration and source code for implemented behavior.

<a id="limitations"></a>

## Limitations

- Vulkan rendering is experimental and falls back to OpenGL without VulkanMod.
- Command availability depends on server settings, permission nodes, and area editing rules.
- Description commands modify description files independently of the area geometry.
- Safe teleportation may fail when no suitable landing position exists in the area's terrain.
- Manual JSON edits must preserve field names, valid geometry, and parent / level relationships.
- Use the artifact for your Minecraft version; a configured build target alone does not establish in-game compatibility with a particular modpack.

<a id="license"></a>

## License

This project is licensed under the [MIT License](./LICENSE).

[Back to top](#top) · [简体中文](./README.zh-CN.md)
