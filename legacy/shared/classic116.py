"""转换 1.16.5 的世界、日志及 Gson 2.8.0 接口。"""

import re


JSON = "areahint.util.LegacyJson"
# 编辑器复制的值来自字段、getter 和索引调用，保留接收表达式以维持原类型。
CALL = r"(?:\((?:[^()\n]|\([^()\n]*\))*\))?"
RECEIVER = re.compile(rf"\b(\w+{CALL}(?:\.\w+{CALL})*)\.deepCopy\(\)")


def gson(source, name):
    source = re.sub(r"(?:com\.google\.gson\.)?JsonParser\.parse(?:String|Reader)\(",
                    "new com.google.gson.JsonParser().parse(", source)
    source = RECEIVER.sub(rf"{JSON}.copy(\1)", source)
    for expr in ("altitude.getAsJsonObject()", "fields", "json"):
        source = source.replace(expr + ".keySet()", f"{JSON}.keys({expr})")
    if name == "ApprovalManager.java":
        source = source.replace("new HashSet<>(before.keySet());\n        keys.addAll(after.keySet());",
                                f"new HashSet<>({JSON}.keys(before));\n        keys.addAll({JSON}.keys(after));")
    # 旧 Gson 的 JsonArray 只提供 size；其它同名集合继续用原接口。
    arrays = {
        "ApprovalManager.java": ("added", "removed", "newAfter", "prepared.after()"),
        "VizEditChangeService.java": ("before", "after"),
        "VizEditChangeServiceTest.java": ("changed.before()", "changed.after()"),
    }
    for expr in arrays.get(name, ()):
        source = source.replace(f"{expr}.isEmpty()", f"({expr}.size() == 0)")
    return source


def adapt(source, name, server):
    source = gson(source, name)
    source = source.replace("org.slf4j.Logger;", "org.apache.logging.log4j.Logger;")
    source = source.replace("org.slf4j.LoggerFactory;", "org.apache.logging.log4j.LogManager;")
    source = source.replace("LoggerFactory.getLogger(", "LogManager.getLogger(")
    if server:
        source = source.replace("source.getServer()", "source.getMinecraftServer()")
        if name == "PacketByteBufHandle.java":
            # 无参 readString 在 1.16.5 仅存在于客户端，服务端显式传入同一长度限制。
            source = source.replace("buf.readString()", "buf.readString(32767)")
        if name == "ServerModHandshake.java":
            # 旧版 withUnderline 仅存在于客户端，握手失败的下载链接用通用格式接口。
            source = source.replace(".withUnderline(true)", ".withFormatting(Formatting.UNDERLINE)")
        source = source.replace("player.changeGameMode(", "player.setGameMode(")
        source = source.replace("(ServerWorld) player.getWorld()", "player.getServerWorld()")
        if name == "MobProtectionHooks.java":
            source = source.replace("entity.getWorld()", "entity.getEntityWorld()")
        if name == "ServerMobSpawnMixin.java":
            source = source.replace('"spawnNewEntityAndPassengers"', '"shouldCreateNewEntityWithPassenger"')
        source = source.replace("player.getYaw()", "player.yaw").replace("player.getPitch()", "player.pitch")
        # 1.16 的世界从 Y=0 开始，最大建筑高度由维度通过 BlockView 提供。
        source = source.replace("world.getBottomY()", "0").replace("world.getTopY()", "world.getHeight()")
        source = source.replace("                || state.isOf(Blocks.POWDER_SNOW)\n", "")
    return source
