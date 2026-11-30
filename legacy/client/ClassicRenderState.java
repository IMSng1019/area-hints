package areahint.render;

import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/** 保存原版和 Xaero 在 1.16 固定功能管线中交给域名几何的绘制状态。 */
public final class ClassicRenderState {
    private final boolean textured = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
    private final boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
    private final boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
    private final boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
    private final boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
    private final boolean alphaTest = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
    private final int sourceRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
    private final int destinationRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
    private final int sourceAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
    private final int destinationAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
    private final int shadeModel = GL11.glGetInteger(GL11.GL_SHADE_MODEL);
    private final float[] color = new float[4];

    public ClassicRenderState() {
        GL11.glGetFloatv(GL11.GL_CURRENT_COLOR, color);
    }

    public static void prepare(boolean inWorld) {
        RenderSystem.disableTexture();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableAlphaTest();
        RenderSystem.shadeModel(GL11.GL_SMOOTH);
        if (inWorld) RenderSystem.enableDepthTest();
        else RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
    }

    public void restore() {
        RenderSystem.blendFuncSeparate(sourceRgb, destinationRgb, sourceAlpha, destinationAlpha);
        if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        if (alphaTest) RenderSystem.enableAlphaTest(); else RenderSystem.disableAlphaTest();
        if (textured) RenderSystem.enableTexture(); else RenderSystem.disableTexture();
        RenderSystem.depthMask(depthWrite);
        RenderSystem.shadeModel(shadeModel);
        RenderSystem.color4f(color[0], color[1], color[2], color[3]);
    }
}
