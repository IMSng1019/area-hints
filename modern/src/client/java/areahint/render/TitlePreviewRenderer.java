package areahint.render;

import areahint.data.ConfigData;
import areahint.font.TitleFont;
import areahint.titleeditor.TitlePlayback;
import areahint.titleeditor.TitleTiming;
import areahint.util.GuiMatrixCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 编辑器画布与游戏 HUD 使用相同的逻辑屏幕尺寸、字体测量和分行规则。 */
public final class TitlePreviewRenderer {
    private TitlePreviewRenderer() {}

    // 画布缩放交给外层矩阵，模拟屏幕内的字号和自动换行宽度不受面板宽度影响。
    public static void draw(GuiGraphicsExtractor context, int width, int height, String title, String color,
                            String subtitle, String subtitleColor, String titleSize, String subtitleSize,
                            boolean cpu, TitleTiming.Frame frame, long elapsedMs, TitleFont font) {
        if (!TitlePlayback.visible(frame)) return;
        drawFrame(context, width, height, title, color, TitleRenderHelper.normalizeSubtitleText(subtitle),
                subtitleColor, titleSize, subtitleSize, cpu, frame.alpha, frame.offsetY, elapsedMs, font, true);
    }

    // 实播只在切换域名时规范化副字幕；预览使用独立字形纹理槽，避免覆盖同帧 HUD。
    static void drawFrame(GuiGraphicsExtractor context, int width, int height, String title, String color,
                          String subtitle, String subtitleColor, String titleSize, String subtitleSize,
                          boolean cpu, float alpha, float offsetY, long colorTimeMs, TitleFont font, boolean preview) {
        var renderer = Minecraft.getInstance().font;
        GuiMatrixCompat.push(context);
        try {
            GuiMatrixCompat.translate(context, width / 2, height / 4 + offsetY);
            float titleScale = ConfigData.getSizeScale(titleSize);
            TitleRenderHelper.drawCenteredLine(context, renderer, title, color, alpha, titleScale, 0,
                    cpu, font, colorTimeMs, preview);
            if (!TitleRenderHelper.hasNormalizedSubtitle(subtitle)) return;
            float scale = TitleRenderHelper.getSubtitleScale(titleSize, subtitleSize);
            int y = TitleRenderHelper.getSubtitleStartY(renderer, titleScale);
            int step = TitleRenderHelper.getLineHeight(renderer, scale);
            for (String line : TitleRenderHelper.buildSubtitleLinesNormalized(subtitle, renderer, width, scale, font)) {
                TitleRenderHelper.drawCenteredLine(context, renderer, line, subtitleColor, alpha, scale, y,
                        cpu, font, colorTimeMs, preview);
                y += step;
            }
        } finally {
            GuiMatrixCompat.pop(context);
        }
    }
}
