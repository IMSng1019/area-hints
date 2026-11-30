"""把共享命令、网络与文本代码映射到旧版 Fabric 的同等接口。"""

from pathlib import Path
import json
import re
import shutil
from shared import classic116


LEGACY_SOURCE = "areahint.util.LegacyCommandSource"


def command_v1(source):
    # 1.18 的命令注册事件只传 dispatcher 和 dedicated，子命令均无需注册表。
    source = source.replace("api.command.v2.CommandRegistrationCallback",
                            "api.command.v1.CommandRegistrationCallback")
    source = source.replace("import net.minecraft.command.CommandRegistryAccess;\n", "")
    source = re.sub(r"CommandRegistryAccess registryAccess,\s*"
                    r"CommandManager\.RegistrationEnvironment environment", "boolean dedicated", source)
    return source.replace("(dispatcher, registryAccess, environment)", "(dispatcher, dedicated)")


def adapt(source, name, server, version):
    if server:
        source = source.replace(".sendFeedback(() -> ", ".sendFeedback(")
        source = source.replace("getDefaultGamemode().asString()", "getDefaultGamemode().getName()")
        if name == "ServerConfig.java":
            source = source.replace("mode.asString()", "mode.getName()")
        # 使用连接持有的玩家，兼容旧版 Yarn 尚无 getPlayer 名称的网络处理器。
        source = source.replace("handler.getPlayer()", "handler.player")
        if version < (1, 19, 1):
            source = source.replace("source.sendMessage(", LEGACY_SOURCE + ".message(source, ")
    if version < (1, 19, 3):
        source = source.replace("net.minecraft.registry.RegistryKeys.WORLD",
                                "net.minecraft.util.registry.Registry.WORLD_KEY")
        source = source.replace("net.minecraft.registry.RegistryKey", "net.minecraft.util.registry.RegistryKey")
        source = source.replace("net.minecraft.registry.Registries", "net.minecraft.util.registry.Registry")
        source = source.replace("Registries.SOUND_EVENT", "Registry.SOUND_EVENT")
    if version < (1, 19):
        if name == "ClientNetworking.java":
            source = source.replace("player.sendMessage(message);", "player.sendMessage(message, false);")
        # 同时匹配完整包名，保留普通 Text.of 的可空字符串语义。
        source = re.sub(r"\b(?:net\.minecraft\.text\.)?Text\.literal\(", "new net.minecraft.text.LiteralText(", source)
        source = re.sub(r"\b(?:net\.minecraft\.text\.)?Text\.translatable\(", "new net.minecraft.text.TranslatableText(", source)
        source = re.sub(r"\b(?:net\.minecraft\.text\.)?Text\.empty\(\)", 'new net.minecraft.text.LiteralText("")', source)
        if server:
            source = command_v1(source)
            for receiver in ("source", "context.getSource()"):
                source = source.replace(receiver + ".getPlayer()", LEGACY_SOURCE + ".player(" + receiver + ")")
            source = source.replace(".getPlayerOrThrow()", ".getPlayer()")
            source = source.replace("source.isExecutedByPlayer()", "(" + LEGACY_SOURCE + ".player(source) != null)")
            source = source.replace("source.getWorld().getDimensionKey()", "source.getWorld().getRegistryKey()")
            if name == "RenameAreaCommand.java":
                source = re.sub(r"(player\.sendMessage\([^\n]*?)\);", r"\1, false);", source)
    if version == (1, 16, 5):
        source = classic116.adapt(source, name, server)
    return source


def apply(root: Path, version: str):
    target = tuple(map(int, version.split(".")))
    for folder in ("main/java", "client/java", "test/java"):
        for path in (root / folder).rglob("*.java"):
            original = path.read_text(encoding="utf-8")
            updated = adapt(original, path.name, folder == "main/java", target)
            if updated != original:
                path.write_text(updated, encoding="utf-8")
    if target < (1, 19, 1):
        shutil.copyfile(Path(__file__).with_name("LegacyCommandSource.java"),
                        root / "main/java/areahint/util/LegacyCommandSource.java")
    if target == (1, 16, 5):
        shutil.copyfile(Path(__file__).with_name("LegacyJson.java"),
                        root / "main/java/areahint/util/LegacyJson.java")
    if target < (1, 18, 2):
        # 1.18/1.18.1 的玩家发行包不含 datagen，模组的空生成器也无需注册。
        (root / "client/java/areahint/AreashintDataGenerator.java").unlink()
        metadata = root / "main/resources/fabric.mod.json"
        description = json.loads(metadata.read_text(encoding="utf-8"))
        description["entrypoints"].pop("fabric-datagen", None)
        metadata.write_text(json.dumps(description, ensure_ascii=False, indent="\t") + "\n", encoding="utf-8")
