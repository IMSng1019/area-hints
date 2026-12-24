"""把旧版世界绘制、聊天和 Xaero 回调接入共享客户端。"""

import json
from pathlib import Path
import re
import shutil


TEMPLATES = Path(__file__).parent


def install_chat(root, version):
    package = root / "client/java/areahint"
    mixins = package / "mixin/client"
    shutil.copyfile(TEMPLATES / "LegacyChat.java", package / "util/LegacyChat.java")
    template = "chat118" if version < (1, 19) else "chat119" if version == (1, 19) else "chat1192"
    shutil.copyfile(TEMPLATES / template / "LegacyReceiveChatMixin.java", mixins / "LegacyReceiveChatMixin.java")
    source = (TEMPLATES / "LegacySendChatMixin.java").read_text("utf-8")
    if version >= (1, 19):
        source = source.replace("screen.Screen", "screen.ChatScreen").replace("@Mixin(Screen", "@Mixin(ChatScreen")
    if version >= (1, 19, 1):
        source = source.replace("String;Z)V", "String;Z)Z").replace("callback.CallbackInfo;", "callback.CallbackInfoReturnable;")
        source = source.replace("CallbackInfo info", "CallbackInfoReturnable<Boolean> info").replace("info.cancel()", "info.setReturnValue(true)")
    (mixins / "LegacySendChatMixin.java").write_text(source, "utf-8")


def adapt_world(source, version):
    if version >= (1, 19, 3):
        return source
    source = source.replace("org.joml.Matrix4f", "net.minecraft.util.math.Matrix4f")
    source = source.replace("getPositionColorProgram", "getPositionColorShader")
    source = source.replace("import net.minecraft.client.gl.ShaderProgram;", "import net.minecraft.client.render.Shader;")
    source = source.replace("ShaderProgram shader", "Shader shader")
    if "vpMatrix.set(proj).mul(view)" in source:
        # 旧版原版矩阵以列主序导出，逐项沿用共享剔除计算，复用同一个缓冲。
        source = source.replace("private static final Matrix4f vpMatrix", "private static final java.nio.FloatBuffer vp = org.lwjgl.BufferUtils.createFloatBuffer(16);\n    private static final Matrix4f vpMatrix")
        source = source.replace("Matrix4f vp = vpMatrix.set(proj).mul(view);",
                                "vpMatrix.load(proj);\n        vpMatrix.multiply(view);\n        vpMatrix.writeColumnMajor(vp);")
        source = re.sub(r"vp\.m([0-3])([0-3])\(\)", lambda m: f"vp.get({int(m[1]) * 4 + int(m[2])})", source)
    if "matrix.transformPosition(new Vector3f())" in source:
        source = source.replace("org.joml.Vector3f", "net.minecraft.util.math.Vector4f")
        source = source.replace("Vector3f origin = matrix.transformPosition(new Vector3f());",
                                "Vector4f origin = new Vector4f(0, 0, 0, 1);\n        origin.transform(matrix);")
        source = source.replace("origin.x ", "origin.getX() ").replace("origin.y ", "origin.getY() ")
    if version < (1, 19):
        source = source.replace("BufferRenderer.drawWithGlobalProgram(buffer.end());",
                                "buffer.end();\n        BufferRenderer.draw(buffer);")
    else:
        source = source.replace("BufferRenderer.drawWithGlobalProgram(", "BufferRenderer.drawWithShader(")
    return source


def adapt_chat(source, version):
    if version >= (1, 19, 3):
        return source
    source = source.replace("import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;",
                            "import areahint.util.LegacyChat;")
    source = source.replace("import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;",
                            "import areahint.util.LegacyChat;")
    source = source.replace("ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp)",
                            "LegacyChat.onReceive((message, sender)")
    source = source.replace("ClientSendMessageEvents.ALLOW_CHAT.register(", "LegacyChat.allowChat(")
    source = source.replace("ClientSendMessageEvents.ALLOW_COMMAND.register(", "LegacyChat.allowCommand(")
    if version < (1, 19):
        source = source.replace(".api.client.command.v2.", ".api.client.command.v1.")
        return source.replace("client.player.networkHandler.sendChatCommand(normalizedCommand)",
                              'client.player.sendChatMessage("/" + normalizedCommand)')
    # 双参数入口实际发送指令；旧版的单参数 sendCommand 只处理无需签名的指令。
    return source.replace("client.player.networkHandler.sendChatCommand(normalizedCommand)",
                          "client.player.sendCommand(normalizedCommand, null)")


def apply(root: Path, version: str):
    numbers = tuple(map(int, version.split(".")))
    package = root / "client/java/areahint"
    xaero = package / "xaero"
    mixin_names = []
    if numbers < (1, 19, 3):
        install_chat(root, numbers)
        mixin_names += ["LegacyReceiveChatMixin", "LegacySendChatMixin"]
    has_map_bridge = numbers == (1, 16, 5) or numbers >= (1, 18, 2)
    if not has_map_bridge:
        # 这些版本的旧地图没有本分支所用的覆盖层接口，编辑器继续使用坐标网格。
        for folder in ("minimap", "worldmap"):
            shutil.rmtree(xaero / folder)
        (xaero / "XaeroCompatImpl1201.java").unlink()
        factory = xaero / "XaeroCompatFactory.java"
        factory.write_text(factory.read_text("utf-8").replace("new XaeroCompatImpl1201()", "() -> {}"), "utf-8")
    if numbers in ((1, 19), (1, 19, 3)):
        from client import minimap1193
        minimap1193.apply(package)
        mixin_names.append("XaeroMinimap1193Mixin")
        if numbers == (1, 19):
            from client import worldmap119
            worldmap119.apply(package)
    config = root / "client/resources/areas-hint.client.mixins.json"
    metadata = json.loads(config.read_text("utf-8"))
    # 旧节点的原版调试绘制注入点签名不同，统一从各版 Fabric 已提供的世界渲染事件进入。
    metadata["client"].remove("WorldRendererMixin")
    (package / "mixin/client/WorldRendererMixin.java").unlink()
    if not has_map_bridge:
        metadata["client"].remove("XaeroWorldMapTooltipMixin")
        (package / "mixin/client/XaeroWorldMapTooltipMixin.java").unlink()
    metadata["client"].extend(mixin_names)
    config.write_text(json.dumps(metadata, indent=2) + "\n", "utf-8")
    for path in package.rglob("*.java"):
        original = path.read_text("utf-8")
        source = adapt_chat(adapt_world(original, numbers), numbers)
        if path.name == "TitleAudioClient.java" and numbers < (1, 19):
            # 1.18.2 以前获取资源时同时持有元数据流，随解码输入一并释放。
            source = source.replace("return client.getResourceManager().open(id);",
                                    """var resource = client.getResourceManager().getResource(id);
                return new java.io.FilterInputStream(resource.getInputStream()) {
                    @Override public void close() throws java.io.IOException { resource.close(); }
                };""")
        if path.name == "AreashintClient.java":
            source = source.replace("initBoundViz();", "initBoundViz();\n"
                                    "\t\tnet.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.LAST.register(context ->\n"
                                    "\t\t\tareahint.boundviz.BoundVizRenderer.render(context.matrixStack(), context.tickDelta()));")
        if not has_map_bridge and path.name == "AreasHintConfigScreen.java":
            source = re.sub(r'        this\.list\.addButton\("screen\.areahint\.config\.xaero_(?:minimap|world_map)_overlay".*?\n        \}\)\);\n',
                            "", source, flags=re.S)
        if numbers < (1, 19, 3):
            source = source.replace("net.minecraft.registry.tag.BlockTags", "net.minecraft.tag.BlockTags")
        if numbers < (1, 19):
            source = source.replace("client.world.getDimensionKey()", "client.world.getRegistryKey()")
        if numbers == (1, 16, 5) and path.name in {"BoundaryTerrainSource.java", "CrosshairTarget.java"}:
            # 旧世界的最低方块坐标固定为零，保留对已加载区块的地表采样。
            source = source.replace("world.getBottomY()", "0")
        if path.name == "XaeroCompatImpl1201.java":
            if numbers == (1, 16, 5):
                source = source.replace("25.3.2", "25.2.0")
            if numbers == (1, 19):
                source = source.replace("25.3.2", "22.12.0").replace("1.39.2", "1.26.1")
            if numbers == (1, 19, 3):
                source = source.replace("25.3.2", "23.9.3").replace("1.39.2", "1.37.8")
            if numbers == (1, 19, 4):
                source = source.replace("25.3.2", "25.2.10")
        if source != original:
            path.write_text(source, "utf-8")
