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

平时做完一项适配，先构建该版本并跑整套实机用例。以下示例使用已有启动器目录 `L:\cs`。其他机器可改为含 `versions`、`libraries` 和 `assets` 的游戏根目录，或设置 `INGAME_MINECRAFT_DIR`。

```powershell
& $testPython tools/ingame-tests/run.py --loader fabric --mc 1.20.4 --minecraft-dir L:\cs --build --provision --accept-eula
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
- `--mc` 填真实运行的游戏版本。例如 Fabric 1.20.5 会定位到 1.20.6 基线产物，再在 1.20.5 客户端里验证。可以用 `--jar` 给单个目标指定历史发布包。
- 通过 `--mods <目录>` 提供自己要验证的第三方模组版本和依赖。可按 `fabric-1.20.4` 等目标名建立子目录，里面直接放 JAR。遇到同一目录有多个匹配版本时，程序会列出文件名。运行时依赖来自真实加载清单。缺少适用依赖会记录为未运行。
- 通过 `--servers-dir` 复用多个目标的专服模板，每个子目录以 `加载器-MC版本` 命名。单个目标也可用 `--server-template <目录>`。模板可提供 `server-command.json`，例如 `["{java}", "-Xmx2G", "-jar", "fabric-server-launch.jar", "nogui"]`。脚本也能识别 `server.args` 和 Forge 的平台启动参数文件。审批和权限场景在本机回环专服中以实际玩家身份运行。
- `--cache` 控制可复用的下载目录，`--output` 控制本轮世界及报告目录。跨版本批量运行会产生多个世界、日志和截图，可以将输出放到空间充足的磁盘。

## 读报告和维护用例

终端最后输出 `report.json` 的路径。每个目标记录实际 MC、加载器版本、Java 要求、待测 JAR 的 SHA-256 与本轮用例范围。`command_coverage` 列出该目标预期、实际发送和已通过行为断言的命令分支数量，以及仍未验证的路径。只运行注册清单对账时，行为验证数为零。每项用例记录通过、断言失败或未运行及原因。明确不适用的版本联动有单独说明。断言失败、适用功能未运行或游戏异常退出时，命令返回非零退出码。

每个环境下的 `results.json` 会在用例结束后更新。`client.log`、`game/logs/latest.log`、`game/ingame-test/steps.jsonl` 记录游戏和驱动活动，`game/ingame-test/evidence/` 保存截图，独立服控制台记录在 `server/console.log`。

专服会先接纳装有发布包的测试玩家，再用另一份缺少模组的同版本客户端连接并核对模组自身的拒绝说明。对应日志保存在该环境的 `guest/guest.log` 中。`gameplay.altitude-log` 验证跨出高度范围后的维度提示和域名进出日志，`network.sync` 验证服务端新增、重载域名以后客户端能显示正确标题。

新增或修改指令时，更新 `command_coverage.py` 的预期可执行分支，并在 `cases.py`、`editing_cases.py` 或 `approval_cases.py` 中补上玩家操作和结果断言。运行时注册对账负责发现新增、缺失或改名的路径。经典 Forge 还按其旧命令分发方式逐项验证。无命令的标题切换、绑定键等行为有自己的场景。联动的适用条件、所需模组和行为断言集中在 `integrations.py`。

```powershell
& $testPython -m unittest discover -s tools/ingame-tests
& $testPython -m unittest discover -s tools/ingame-tests/tests
```
