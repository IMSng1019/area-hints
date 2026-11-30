"""将 1.16.5 的世界边界与临时顶点接入固定功能渲染管线。"""

from pathlib import Path
import re
import shutil


def adapt_bounds(source):
    source = source.replace("import com.mojang.blaze3d.systems.RenderSystem;",
                            "import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;\n"
                            "import net.minecraft.util.math.Box;\nimport org.lwjgl.opengl.GL11;")
    source = source.replace("double aabbMinX, aabbMaxX, aabbMinZ, aabbMaxZ;",
                            "double aabbMinX, aabbMaxX, aabbMinZ, aabbMaxZ;\n        Box bounds;")
    source = source.replace("ca.blockIntersections = null;",
                            "ca.bounds = new Box(ca.aabbMinX, ca.minY, ca.aabbMinZ, ca.aabbMaxX, ca.maxY, ca.aabbMaxZ);\n"
                            "        ca.blockIntersections = null;", 1)
    # LAST 提供当帧视锥，直接使用原版相机的裁剪结果。
    start = source.index("    // 视锥平面")
    end = source.index("    // 可见性缓存", start)
    source = source[:start] + source[end:]
    start = source.index("    //? if <1.21.6")
    end = source.index("        BoundVizManager manager =", start)
    source = source[:start] + "    public static void render(WorldRenderContext context) {\n" + source[end:]
    source = source.replace("extractFrustumPlanes(viewMatrix, projectionMatrix);",
                            "Vec3d cameraPos = context.camera().getPos();")
    # LAST 回调已将相机旋转载入 OpenGL，顶点只需减去相机位置。
    source = source.replace("BufferCompat.beginWorld();", "var state = new areahint.render.ClassicRenderState();\n"
                            "        try {\n            areahint.render.ClassicRenderState.prepare(true);")
    start = source.index("        matrices.push();")
    end = source.index("        matrices.pop();", start)
    body = source[start:end].replace("matrices.push();", "MatrixStack matrices = new MatrixStack();").strip("\n")
    source = source[:start] + "\n".join("    " + line if line else "" for line in body.splitlines()) + "\n" + source[end:]
    source = source.replace("        matrices.pop();\n        BufferCompat.endWorld();",
                            "        } finally {\n            state.restore();\n        }")
    start = source.index("    // ========== 视锥剔除")
    end = source.index("    // ========== 缓存管理", start)
    source = source[:start] + source[end:]
    source = source.replace("renderCachedAreas(matrix, cameraPos)", "renderCachedAreas(matrix, cameraPos, context.frustum())")
    source = source.replace("renderCachedAreas(Matrix4f matrix, Vec3d cam)",
                            "renderCachedAreas(Matrix4f matrix, Vec3d cam, Frustum frustum)")
    source = re.sub(r"visibleFlags\[i\] = isAABBInFrustum\([^;]+\);",
                    "visibleFlags[i] = frustum == null || frustum.isVisible(ca.bounds);", source)
    source = source.replace(".getPositionMatrix()", ".getModel()")
    source = source.replace("VertexFormat.DrawMode.TRIANGLES", "GL11.GL_TRIANGLES")
    return source.replace("VertexFormat.DrawMode.DEBUG_LINES", "GL11.GL_LINES")


def apply(root):
    package = root / "client/java/areahint"
    entry = package / "AreashintClient.java"
    entry.write_text(entry.read_text("utf-8").replace(
        "BoundVizRenderer.render(context.matrixStack(), context.tickDelta())",
        "BoundVizRenderer.render(context)"), "utf-8")
    bounds = package / "boundviz/BoundVizRenderer.java"
    bounds.write_text(adapt_bounds(bounds.read_text("utf-8")), "utf-8")
    buffer = package / "render/BufferCompat.java"
    source = buffer.read_text("utf-8").replace("VertexFormat.DrawMode mode", "int mode")
    source = source.replace("import net.minecraft.client.render.GameRenderer;\n", "").replace(
        "import com.mojang.blaze3d.systems.RenderSystem;\n", "")
    start = source.index("    // 世界边界保留")
    end = source.index("    // 本版本仍由", start)
    source = source[:start] + source[end:]
    buffer.write_text(source, "utf-8")
    shutil.copyfile(Path(__file__).with_name("ClassicRenderState.java"), buffer.with_name("ClassicRenderState.java"))
    xaero = package / "xaero"
    overlay = xaero / "OverlayRenderer1201.java"
    source = overlay.read_text("utf-8").replace("import net.minecraft.client.render.Shader;",
                                               "import areahint.render.ClassicRenderState;")
    source = source.replace("import net.minecraft.client.render.GameRenderer;\n", "")
    source = source.replace("RenderSnapshot state = RenderSnapshot.capture();", "var state = new ClassicRenderState();")
    source = source.replace("return state;", "return state::restore;")
    start = source.index("        RenderSystem.enableBlend();")
    end = source.index("\n    }", start)
    source = source[:start] + "        ClassicRenderState.prepare(false);" + source[end:]
    source = source.replace("VertexFormat.DrawMode.TRIANGLES", "GL11.GL_TRIANGLES")
    source = source.replace("VertexFormat.DrawMode.DEBUG_LINES", "GL11.GL_LINES")
    source = source[:source.index("    // 快照只持有")] + "}\n"
    overlay.write_text(source, "utf-8")
    for path in (xaero / "minimap/AreaMinimapRenderer.java", xaero / "worldmap/AreaWorldMapRenderer.java"):
        source = path.read_text("utf-8").replace(".getPositionMatrix()", ".getModel()")
        source = source.replace("        textRenderer.drawWithShadow(", "        com.mojang.blaze3d.systems.RenderSystem.enableTexture();\n"
                                "        textRenderer.drawWithShadow(")
        path.write_text(source, "utf-8")
    bridge = xaero / "worldmap/VizEditXaeroBridge.java"
    source = bridge.read_text("utf-8").replace(
        "var matrices = context;\n                matrices.push(); matrices.loadIdentity(); matrices.translate(0, 0, 600);\n"
        "                try { editor.render(context, mouseX, mouseY, delta); }\n                finally { matrices.pop(); }",
        "var matrices = new net.minecraft.client.util.math.MatrixStack();\n"
        "                matrices.translate(0, 0, 600);\n                editor.render(matrices, mouseX, mouseY, delta);")
    bridge.write_text(source, "utf-8")
