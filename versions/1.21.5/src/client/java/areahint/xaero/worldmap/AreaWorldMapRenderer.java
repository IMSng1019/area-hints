// 1.21.5 世界地图覆盖层沿用既有域名几何与比例计算，由新版 GPU 适配层提交实际绘制。

package areahint.xaero.worldmap;

import areahint.xaero.AreaOverlayColorResolver;
import areahint.xaero.AreaOverlayFillResolver.FillTriangle;
import areahint.xaero.AreaOverlayRepository.OverlayArea;
import areahint.xaero.AreaOverlayRepository.Point;
import areahint.xaero.OverlayRenderHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.text.Text;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import xaero.map.element.MapElementRenderLocation;
import xaero.map.element.MapElementRenderer;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;

import java.util.List;

final class AreaWorldMapRenderer extends MapElementRenderer<OverlayArea, AreaWorldMapRenderContext, AreaWorldMapRenderer> {
    private DrawContext batchDrawContext;

    AreaWorldMapRenderer() {
        this(new AreaWorldMapRenderContext());
    }

    private AreaWorldMapRenderer(AreaWorldMapRenderContext context) {
        super(context, new AreaWorldMapProvider(), new AreaWorldMapReader(context));
    }

    @Override
    public void beforeRender(int location, MinecraftClient client, DrawContext drawContext,
                             double cameraX, double cameraZ, double mouseX, double mouseZ, float partialTicks,
                             double mapScale, double optionalScale, TextureManager textureManager,
                             TextRenderer textRenderer, VertexConsumerProvider.Immediate immediate,
                             MultiTextureRenderTypeRendererProvider multiTextureProvider, boolean hoveredPass) {
        immediate.draw();
        batchDrawContext = drawContext;
        if (drawContext != null) {
            drawContext.draw();
        }
        context.mapScale = mapScale > 0.0D ? mapScale : 1.0D;
        context.coordinateScale = XaeroWorldMapBridge.getCurrentCoordinateScale();
    }

    @Override
    public void afterRender(int location, MinecraftClient client, DrawContext drawContext,
                            double cameraX, double cameraZ, double mouseX, double mouseZ, float partialTicks,
                            double mapScale, double optionalScale, TextureManager textureManager,
                            TextRenderer textRenderer, VertexConsumerProvider.Immediate immediate,
                            MultiTextureRenderTypeRendererProvider multiTextureProvider, boolean hoveredPass) {
        // Xaero 的批次回调可能传入空上下文，使用元素回调提供的上下文提交整批标签。
        DrawContext batch = batchDrawContext;
        batchDrawContext = null;
        if (batch != null) {
            batch.draw();
        }
    }

    @Override
    public void renderElementPre(int location, OverlayArea area, boolean hovered, MinecraftClient client,
                                 DrawContext drawContext, double cameraX, double cameraZ, double mouseX,
                                 double mouseZ, float partialTicks, double mapScale, double optionalScale,
                                 TextureManager textureManager, TextRenderer textRenderer,
                                 VertexConsumerProvider.Immediate immediate,
                                 MultiTextureRenderTypeRendererProvider multiTextureProvider,
                                 float boxScale, double partialX, double partialZ,
                                 boolean hoveredPass, float frameDelta) {
    }

    @Override
    public boolean renderElement(int location, OverlayArea area, boolean hovered, MinecraftClient client,
                                 DrawContext drawContext, double cameraX, double cameraZ, double mouseX,
                                 double mouseZ, float partialTicks, double mapScale, double optionalScale,
                                 TextureManager textureManager, TextRenderer textRenderer,
                                 VertexConsumerProvider.Immediate immediate,
                                 MultiTextureRenderTypeRendererProvider multiTextureProvider,
                                 int elementIndex, double depth, float boxScale, double partialX, double partialZ,
                                 boolean hoveredPass, float frameDelta) {
        if (batchDrawContext != drawContext) {
            // 提交上下文已有内容，再开始直接写入当前绘制目标的域名几何。
            drawContext.draw();
            batchDrawContext = drawContext;
        }
        MatrixStack matrices = drawContext.getMatrices();
        OverlayRenderHelper.beginOverlay();
        matrices.push();
        try {
            matrices.translate(partialX, partialZ, depth);
            // Xaero 只为元素中心应用地图缩放，相对顶点需要在元素局部矩阵中使用同一比例。
            float worldMapScale = (float) Math.max(0.0001D, context.mapScale);
            matrices.scale(worldMapScale, worldMapScale, 1.0F);
            Matrix4f matrix = matrices.peek().getPositionMatrix();
            double coordinateScale = context.coordinateScale <= 0.0D ? 1.0D : context.coordinateScale;

            // 域名中心与坐标比例在循环外只读一次，坐标数组由上下文缓冲复用
            context.resetScratch();
            List<float[]> triangles = context.triangles;
            double centerX = area.centerX();
            double centerZ = area.centerZ();
            for (FillTriangle triangle : context.fillPlan.trianglesFor(area)) {
                Point first = triangle.first();
                Point second = triangle.second();
                Point third = triangle.third();
                float[] slot = context.nextTriangle();
                slot[0] = relativeX(first.x(), centerX, coordinateScale);
                slot[1] = relativeZ(first.z(), centerZ, coordinateScale);
                slot[2] = relativeX(second.x(), centerX, coordinateScale);
                slot[3] = relativeZ(second.z(), centerZ, coordinateScale);
                slot[4] = relativeX(third.x(), centerX, coordinateScale);
                slot[5] = relativeZ(third.z(), centerZ, coordinateScale);
                triangles.add(slot);
            }

            List<float[]> lines = context.lines;
            List<Point> vertices = area.vertices();
            int vertexCount = vertices.size();
            for (int i = 0; i < vertexCount; i++) {
                Point first = vertices.get(i);
                Point second = vertices.get((i + 1) % vertexCount);
                float[] slot = context.nextLine();
                slot[0] = relativeX(first.x(), centerX, coordinateScale);
                slot[1] = relativeZ(first.z(), centerZ, coordinateScale);
                slot[2] = relativeX(second.x(), centerX, coordinateScale);
                slot[3] = relativeZ(second.z(), centerZ, coordinateScale);
                lines.add(slot);
            }

            int color = AreaOverlayColorResolver.resolve(area, System.currentTimeMillis());
            OverlayRenderHelper.drawTriangles(matrix, triangles, color, hovered ? 0.28F : 0.14F, 0.0F);
            OverlayRenderHelper.drawLines(matrix, lines, color, hovered ? 1.0F : 0.82F, 0.01F);
            renderName(drawContext, textRenderer, area, coordinateScale, color);
        } finally {
            OverlayRenderHelper.endOverlay();
            matrices.pop();
        }
        return true;
    }

    @Override
    public boolean shouldRender(int location, boolean hoveredPass) {
        return location == MapElementRenderLocation.WORLD_MAP;
    }

    @Override
    public int getOrder() {
        return 60;
    }

    @Override
    public boolean shouldBeDimScaled() {
        return true;
    }

    private void renderName(DrawContext drawContext, TextRenderer textRenderer, OverlayArea area,
                            double coordinateScale, int color) {
        double mapScale = context.mapScale;
        double screenWidth = (area.maxX() - area.minX()) / coordinateScale * mapScale;
        double screenHeight = (area.maxZ() - area.minZ()) / coordinateScale * mapScale;
        String name = area.displayName();
        int textWidth = textRenderer.getWidth(name);
        if (Math.max(screenWidth, screenHeight) < Math.max(36.0D, textWidth + 8.0D)) {
            return;
        }

        MatrixStack matrices = drawContext.getMatrices();
        matrices.push();
        try {
            float nameScale = (float) (OverlayRenderHelper.AREA_NAME_SCALE
                / Math.max(0.0001D, mapScale));
            matrices.scale(nameScale, nameScale, 1.0F);
            drawContext.drawTextWithShadow(textRenderer, Text.literal(name), -textWidth / 2, -4, 0xFF000000 | color);
        } finally {
            matrices.pop();
        }
    }

    private static float relativeX(double pointX, double centerX, double coordinateScale) {
        return (float) ((pointX - centerX) / coordinateScale);
    }

    private static float relativeZ(double pointZ, double centerZ, double coordinateScale) {
        return (float) ((pointZ - centerZ) / coordinateScale);
    }
}
