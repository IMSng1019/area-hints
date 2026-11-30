"""把 23.x 小地图的旧渲染回调接到共享几何层。"""

from pathlib import Path
import re
import shutil


def apply(package):
    minimap = package / "xaero/minimap"
    templates = Path(__file__).parent
    shutil.copyfile(templates / "XaeroMinimap1193Mixin.java", package / "mixin/client/XaeroMinimap1193Mixin.java")
    shutil.copyfile(templates / "XaeroMinimapBridge.java", minimap / "XaeroMinimapBridge.java")
    for name in ("AreaMinimapReader", "AreaMinimapProvider", "AreaMinimapRenderer"):
        file = minimap / (name + ".java")
        text = file.read_text("utf-8").replace("xaero.hud.minimap.element", "xaero.common.minimap.element")
        text = text.replace("import xaero.common.minimap.element.render.MinimapElementRenderInfo;", "")
        text = text.replace("MinimapElementRenderLocation location", "int location")
        if name == "AreaMinimapReader":
            text = re.sub(r"    @Override\s+public double getCoordinateScale.*?(?=    @Override public int getInteractionBoxLeft)", "", text, flags=re.S)
        if name == "AreaMinimapRenderer":
            text = text.replace("MinimapElementRenderInfo renderInfo, VertexConsumerProvider.Immediate immediate",
                                "int location, net.minecraft.entity.Entity entity, net.minecraft.entity.player.PlayerEntity player,\n"
                                "                          double cameraX, double cameraY, double cameraZ, xaero.common.AXaeroMinimap minimap, VertexConsumerProvider.Immediate immediate")
            text = text.replace("|| renderInfo == null || renderInfo.mapDimension == null || renderInfo.renderPos == null", "|| player == null")
            text = re.sub(r"context.dimensionId = .*?(?=        context.transform = )",
                          "context.dimensionId = areahint.util.DimensionIdCache.getId(client.world.getRegistryKey().getValue());\n"
                          "        context.renderX = cameraX;\n        context.renderY = cameraY;\n        context.renderZ = cameraZ;\n",
                          text, flags=re.S)
            text = re.sub(r"public boolean renderElement\(.*?Immediate immediate\)", """public boolean renderElement(int location, boolean outOfBounds, boolean highlighted, DrawContext drawContext,
                                 VertexConsumerProvider.Immediate immediate, net.minecraft.client.font.TextRenderer font,
                                 net.minecraft.client.gl.Framebuffer framebuffer, xaero.common.minimap.render.MinimapRendererHelper helper,
                                 net.minecraft.entity.Entity entity, net.minecraft.entity.player.PlayerEntity player,
                                 double cameraX, double cameraY, double cameraZ, int index, double depth, float optionalScale,
                                 AreaMinimapElement element, double partialX, double partialZ, boolean cave, float partialTicks)""",
                          text, flags=re.S)
        file.write_text(text, "utf-8")
