"""适配 1.19 的 Xaero 小地图 22.12 和世界地图 1.26 回调。"""

import re


def apply(package):
    world = package / "xaero/worldmap"
    mixin = package / "mixin/client/XaeroMinimap1193Mixin.java"
    mixin.write_text(mixin.read_text("utf-8").replace("double dimScale, ", ""), "utf-8")
    # 1.26 将洞穴和地表写进同一瓦片，无法单独识别地表水陆，边界笔交给已加载区块取样。
    (world / "XaeroBoundaryTerrain.java").unlink()
    editor = world / "VizEditXaeroBridge.java"
    source = editor.read_text("utf-8")
    source = source.replace("areahint.vizedit.BoundaryTerrainSource.install(XaeroBoundaryTerrain::open);", "")
    source = source.replace('resetCamera = field("shouldResetCameraPos"); ', "").replace("resetCamera.setBoolean(screen, false); ", "")
    editor.write_text(source, "utf-8")
    # 1.26 在所查看维度的方块坐标系中绘制和命中测试，尚无跨维度比例参数。
    reader = world / "AreaWorldMapReader.java"
    source = reader.read_text("utf-8").replace("xaero.map.gui.dropdown.rightclick.", "xaero.map.gui.")
    source = source.replace("double optionalScale, double dimensionScale,", "double optionalScale,")
    source = source.replace(" * dimensionScale", "").replace(" / dimensionScale", "")
    reader.write_text(source, "utf-8")
    renderer = world / "AreaWorldMapRenderer.java"
    source = re.sub(r"    @Override\n    public boolean shouldBeDimScaled\(\) \{.*?\n    \}\n", "",
                    renderer.read_text("utf-8"), flags=re.S)
    renderer.write_text(source, "utf-8")
    bridge = world / "XaeroWorldMapBridge.java"
    source = bridge.read_text("utf-8")
    source = re.sub(r"public static double getCurrentCoordinateScale\(\) \{.*?\n    \}",
                    "public static double getCurrentCoordinateScale() { return 1.0D; }", source, flags=re.S)
    source = re.sub(r'\n            fallbackDimensionField = GuiMap.*?coordinateScaleMethod.setAccessible\(true\);', "", source, flags=re.S)
    source = re.sub(r"\n            if \(key == null\) \{\s+key = readDimension\(map, fallbackDimensionField\);\s+\}", "", source)
    bridge.write_text(source, "utf-8")
