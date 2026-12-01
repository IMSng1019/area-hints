"""将 1.20.1 的 Forge 客户端事件桥接到旧版 Forge。"""

from pathlib import Path
import shutil


TEMPLATES = Path(__file__).with_name("client")


def replace(path, changes):
    source = path.read_text("utf-8")
    for old, new in changes.items():
        if old not in source:
            raise ValueError(f"{path}: missing {old!r}")
        source = source.replace(old, new)
    path.write_text(source, "utf-8")


def adapt_118(forge):
    client = forge / "client"
    # 旧版配置界面仍通过 FML 的扩展点打开，按键在客户端设置阶段交给游戏线程注册。
    replace(forge / "AreasHintForge.java", {
        "ConfigScreenHandler": "ConfigGuiHandler",
        "ConfigScreenFactory": "ConfigGuiFactory",
    })
    replace(client / "ClientBootstrap.java", {
        "net.minecraftforge.client.event.RegisterKeyMappingsEvent": "net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent",
        "RegisterKeyMappingsEvent event": "FMLClientSetupEvent event",
        "new AreashintClient().onInitializeClient();\n        KeyBindingHelper.registerAll(event);":
            "event.enqueueWork(() -> {\n            new AreashintClient().onInitializeClient();\n"
            "            KeyBindingHelper.registerAll();\n        });",
    })
    replace(client / "KeyBindingHelper.java", {
        "net.minecraftforge.client.event.RegisterKeyMappingsEvent": "net.minecraftforge.client.ClientRegistry",
        "registerAll(RegisterKeyMappingsEvent event)": "registerAll()",
        "event::register": "ClientRegistry::registerKeyBinding",
    })
    replace(client / "ClientPlayConnectionEvents.java", {
        ".LoggingIn ": ".LoggedInEvent ", ".LoggingOut ": ".LoggedOutEvent ",
    })
    # Post 也用于每一个 HUD 图层，只在整体 HUD 绘制完成时显示一次域名。
    replace(client / "HudRenderCallback.java", {
        "RenderGuiEvent": "RenderGameOverlayEvent",
        "event) ->\n            callback.render(event.getPoseStack(), event.getPartialTick()));":
            "event) -> {\n            if (event.getType() == RenderGameOverlayEvent.ElementType.ALL)\n"
            "                callback.render(event.getMatrixStack(), event.getPartialTicks());\n        });",
    })
    replace(client / "ScreenCallback.java", {
        "ScreenEvent.Init.": "ScreenEvent.InitScreenEvent.",
        "ScreenEvent.Closing": "LegacyScreenClosing",
    })
    replace(client / "ScreenEvents.java", {
        "ScreenEvent.Init.": "ScreenEvent.InitScreenEvent.",
        "ScreenEvent.Render.": "ScreenEvent.DrawScreenEvent.",
        "ScreenEvent.Closing": "LegacyScreenClosing",
        "event.getPartialTick()": "event.getPartialTicks()",
    })
    replace(client / "ScreenMouseEvents.java", {
        "ScreenEvent.MouseButtonPressed.": "ScreenEvent.MouseClickedEvent.",
        "ScreenEvent.MouseButtonReleased.": "ScreenEvent.MouseReleasedEvent.",
        "ScreenEvent.MouseScrolled.": "ScreenEvent.MouseScrollEvent.",
    })
    replace(client / "ScreenKeyboardEvents.java", {
        "ScreenEvent.KeyPressed.": "ScreenEvent.KeyboardKeyPressedEvent.",
        "ScreenEvent.KeyReleased.": "ScreenEvent.KeyboardKeyReleasedEvent.",
    })
    shutil.copyfile(TEMPLATES / "LegacyScreenClosing.java", client / "LegacyScreenClosing.java")
    shutil.copyfile(TEMPLATES / "ScreenCloseMixin.java", forge / "mixin/ScreenCloseMixin.java")


def apply(root: Path, version: tuple):
    package = root / "areahint"
    forge = package / "forge"
    client = forge / "client"
    # Forge 在地形绘制后、第一人称手部绘制前发布此事件，各版本都能提供当帧的视图和投影。
    replace(package / "AreashintClient.java", {
        "net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.LAST.register(context ->\n"
        "\t\t\tareahint.boundviz.BoundVizRenderer.render(context.matrixStack(), context.tickDelta()));":
            "net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(\n"
            "\t\t\t(net.minecraftforge.client.event.RenderLevelLastEvent event) -> "
            "areahint.boundviz.BoundVizRenderer.render(\n"
            "\t\t\t\tevent.getPoseStack(), event.getPoseStack().peek().getPositionMatrix(), event.getProjectionMatrix()));",
    })
    for name in ("HudRenderCallback", "ScreenEvents"):
        replace(client / (name + ".java"), {
            "net.minecraft.client.gui.DrawContext": "net.minecraft.client.util.math.MatrixStack",
            "DrawContext context": "MatrixStack context",
            "event.getGuiGraphics()": "event.getPoseStack()",
        })
    if version in ((1, 19), (1, 19, 3)):
        # Forge 版 Xaero 22.x 和 23.x 以接口传入小地图，独立入口保存当前实例。
        minimap = package / "xaero/minimap"
        replace(minimap / "AreaMinimapRenderer.java", {
            "xaero.common.AXaeroMinimap": "xaero.common.IXaeroMinimap",
        })
        replace(minimap / "XaeroMinimapBridge.java", {
            "import xaero.common.AXaeroMinimap;": "import xaero.minimap.XaeroMinimap;",
            "AXaeroMinimap.INSTANCE": "XaeroMinimap.instance",
        })
    if version < (1, 19, 3):
        # 这些版本的原版聊天入口已由共享旧版 Mixin 接管，避免二次派发同一次输入。
        for name in ("ClientReceiveMessageEvents", "ClientSendMessageEvents"):
            (client / (name + ".java")).unlink()
        (forge / "mixin/ClientCommandMixin.java").unlink()
    if version < (1, 19):
        adapt_118(forge)
