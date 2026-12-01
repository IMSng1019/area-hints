"""把 1.20.1 的 Forge 服务端适配层接到旧版游戏、事件与权限接口。"""

from pathlib import Path
import shutil


def apply(root: Path, version: tuple):
    package = root / "areahint"
    if version < (1, 19, 4):
        payloads = package / "forge/NetworkPayloads.java"
        source = payloads.read_text("utf-8").replace("net.minecraft.network.packet.Packet;",
                                                     "net.minecraft.network.Packet;")
        payloads.write_text(source, "utf-8")
    if version >= (1, 19):
        return

    events = package / "forge/ServerEvents.java"
    source = events.read_text("utf-8").replace("import net.minecraft.command.CommandRegistryAccess;\n", "")
    source = source.replace("event.getEntity()", "event.getPlayer()")
    # Forge 38–40 的服务器刻事件不携带服务器实例，生命周期钩子在该阶段已经就绪。
    source = source.replace("listener.accept(event.getServer());",
                            "listener.accept(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer());")
    source = source.replace("Callback<CommandDispatcher<ServerCommandSource>, CommandRegistryAccess,\n"
                            "                CommandManager.RegistrationEnvironment>",
                            "BiConsumer<CommandDispatcher<ServerCommandSource>, Boolean>")
    source = source.replace("e.getBuildContext(), e.getCommandSelection()",
                            "e.getEnvironment() == CommandManager.RegistrationEnvironment.DEDICATED")
    events.write_text(source, "utf-8")

    commands = package / "command/ServerCommands.java"
    source = commands.read_text("utf-8").replace("net.fabricmc.fabric.api.command.v1.CommandRegistrationCallback",
                                                "areahint.forge.ServerEvents.CommandRegistrationCallback")
    commands.write_text(source, "utf-8")
    permissions = package / "permission/LuckPermsCompat.java"
    source = permissions.read_text("utf-8").replace("source.getPlayer()", "areahint.util.LegacyCommandSource.player(source)")
    if version < (1, 18, 2):
        # 将 39 的事件类型完全隔离，以便同一发行包在 Forge 38 上使用原版节点登记接口。
        source = "\n".join(line for line in source.split("\n") if not line.startswith("import net.minecraftforge.server.permission"))
        start = source.index("    public static void gatherNodes(")
        end = source.index("    public static void registerPermissionNodes(", start)
        source = source[:start] + source[end:]
        entry = package / "forge/AreasHintForge.java"
        startup = entry.read_text("utf-8").replace("import areahint.permission.LuckPermsCompat;",
                                                  "import areahint.permission.LegacyPermissionRegistration;")
        startup = startup.replace("MinecraftForge.EVENT_BUS.addListener(LuckPermsCompat::gatherNodes);",
                                  "LegacyPermissionRegistration.install(modBus);")
        entry.write_text(startup, "utf-8")
        shutil.copyfile(Path(__file__).with_name("server") / "LegacyPermissionRegistration.java",
                        package / "permission/LegacyPermissionRegistration.java")
    permissions.write_text(source, "utf-8")
