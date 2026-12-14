package areahint.gui.legacy;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.util.Window;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.opengl.GL11;

import java.util.ArrayDeque;

/** 将 DrawContext 的绘制操作映射到 1.18–1.19 的原版矩阵栈。 */
public final class LegacyGui {
    private static final ArrayDeque<int[]> SCISSORS = new ArrayDeque<>();

    private LegacyGui() {}

    public static void centered(MatrixStack matrices, TextRenderer font, Text text, int x, int y, int color) {
        font.drawWithShadow(matrices, text, x - font.getWidth(text) / 2, y, color);
    }

    public static void wrapped(MatrixStack matrices, TextRenderer font, Text text, int x, int y, int width, int color) {
        for (OrderedText line : font.wrapLines(text, width)) {
            font.draw(matrices, line, x, y, color);
            y += font.fontHeight;
        }
    }

    public static void texture(MatrixStack matrices, Identifier id, int x, int y, int u, int v, int w, int h) {
        texture(matrices, id, x, y, u, v, w, h, 256, 256);
    }

    public static void texture(MatrixStack matrices, Identifier id, int x, int y, int u, int v,
                               int w, int h, int textureWidth, int textureHeight) {
        RenderSystem.setShaderColor(1, 1, 1, 1);
        tintedTexture(matrices, id, x, y, u, v, w, h, textureWidth, textureHeight);
    }

    // 绘制白色字形图集时保留调用方设置的文字颜色和透明度。
    public static void tintedTexture(MatrixStack matrices, Identifier id, int x, int y, int u, int v,
                                     int w, int h, int textureWidth, int textureHeight) {
        RenderSystem.setShader(net.minecraft.client.render.GameRenderer::getPositionTexProgram);
        RenderSystem.setShaderTexture(0, id);
        DrawableHelper.drawTexture(matrices, x, y, u, v, w, h, textureWidth, textureHeight);
    }

    public static void enableScissor(int left, int top, int right, int bottom) {
        Window window = MinecraftClient.getInstance().getWindow();
        double scale = window.getScaleFactor();
        int x = (int) (left * scale);
        int y = (int) (window.getFramebufferHeight() - bottom * scale);
        int maxX = (int) (right * scale);
        int maxY = (int) (window.getFramebufferHeight() - top * scale);
        // Xaero 或原版列表可能已有裁剪框，嵌套时取交集并在离开后恢复。
        if (GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) {
            int[] previous = new int[4];
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, previous);
            SCISSORS.push(previous);
            x = Math.max(x, previous[0]);
            y = Math.max(y, previous[1]);
            maxX = Math.min(maxX, previous[0] + previous[2]);
            maxY = Math.min(maxY, previous[1] + previous[3]);
        } else {
            SCISSORS.push(new int[0]);
        }
        RenderSystem.enableScissor(x, y, Math.max(0, maxX - x), Math.max(0, maxY - y));
    }

    public static void disableScissor() {
        int[] previous = SCISSORS.pop();
        if (previous.length == 0) RenderSystem.disableScissor();
        else RenderSystem.enableScissor(previous[0], previous[1], previous[2], previous[3]);
    }
}
