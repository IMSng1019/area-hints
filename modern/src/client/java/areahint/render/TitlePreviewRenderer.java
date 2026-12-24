package areahint.render;

import areahint.data.ConfigData;
import areahint.config.ClientConfig;
import areahint.font.TitleFont;
import areahint.font.TitleSprites;
import areahint.soundevent.TitleAudioClient;
import areahint.titleeditor.TitleMedia;
import areahint.titleeditor.TitleSound;
import areahint.titleeditor.TitlePlayback;
import areahint.titleeditor.TitleTiming;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleLayout;
import areahint.titleeditor.TitleSequence;
import java.util.List;
import java.util.function.Consumer;
import areahint.util.GuiMatrixCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 编辑器画布与游戏 HUD 使用相同的逻辑屏幕尺寸、字体测量和分行规则。 */
public final class TitlePreviewRenderer {
    private TitlePreviewRenderer() {}

    public static void releaseTextures(boolean preview) {
        TitleFontTexture.release(preview);
    }

    public static void drawSequence(GuiGraphicsExtractor context, int width, int height,
                                    List<TitleSequence.Frame> frames, String titleSize, String subtitleSize,
                                    boolean cpu, TitleFont font, boolean preview) {
        drawSequence(context, width, height, frames, titleSize, subtitleSize, cpu, font, preview, null);
    }

    // 只有可交互画布收集命中框，普通预览和 HUD 继续走原入口。
    public static void drawSequence(GuiGraphicsExtractor context, int width, int height,
                                    List<TitleSequence.Frame> frames, String titleSize, String subtitleSize,
                                    boolean cpu, TitleFont font, boolean preview, Consumer<TitleLayout.Bounds> bounds) {
        var renderer = Minecraft.getInstance().font;
        TitleLayout.Painter painter = new TitleLayout.Painter() {
            private TitleFont selected = font;
            private TitleSound assets;

            private TitleSound assets() {
                if (assets == null) assets = TitleAudioClient.current();
                return assets;
            }

            @Override public TitleFont typeface() { return selected; }
            @Override public TitleMedia media() { return assets().media(); }
            @Override public TitleSprites sprites() { return assets().sprites(preview); }

            // 图片自身保留彩色像素，片段透明度单独乘入，绘制矩阵与普通字形一致。
            @Override public void sprite(TitleFont.Glyph sprite, float x, float y, float scale, float alpha, boolean shadow) {
                GuiMatrixCompat.push(context);
                try {
                    GuiMatrixCompat.translate(context, x, y);
                    GuiMatrixCompat.scale(context, scale, scale);
                    TitleFontTexture.draw(context, sprite, 0, (Math.round(alpha * 255) << 24) | 0xffffff, preview, shadow);
                } finally {
                    GuiMatrixCompat.pop(context);
                }
            }

            @Override public void font(String id) {
                selected = ClientConfig.titleFonts().resolve(id, font);
            }

            @Override public Object metricsKey() { return selected == null ? renderer : selected; }

            @Override public boolean cpu() { return cpu; }

            @Override public List<String> wrap(String text, int available, float scale) {
                return TitleRenderHelper.buildSubtitleLinesNormalized(text, renderer, available, scale, selected);
            }

            @Override public float width(String text) {
                return selected == null ? renderer.width(text) : selected.width(text, renderer::width);
            }

            @Override public float advance(Part part) {
                TitleFont.Glyph glyph = selected == null ? null : selected.cluster(part.text);
                return glyph == null ? renderer.width(part.text) : glyph.advance;
            }

            @Override public void glyph(Part part, int index, float x, float y, float scale, float alpha, long millis,
                                        boolean shadow) {
                TitleRenderHelper.drawGlyph(context, renderer, selected, part, index, x, y, scale, alpha, millis, preview, shadow);
            }

            @Override public void box(float left, float top, float width, float height, int argb) {
                context.fill(Math.round(left), Math.round(top), Math.round(left + width), Math.round(top + height), argb);
            }

            @Override public void begin(float x, float y, float rotation, float stretch) {
                GuiMatrixCompat.push(context);
                GuiMatrixCompat.translate(context, x, y);
                GuiMatrixCompat.rotate(context, rotation);
                GuiMatrixCompat.scale(context, 1, stretch);
                GuiMatrixCompat.translate(context, -x, -y);
            }

            @Override public void end() { GuiMatrixCompat.pop(context); }

            @Override public void line(List<Part> parts, float x, float y, float scale, float alpha, long millis) {
                GuiMatrixCompat.push(context);
                try {
                    GuiMatrixCompat.translate(context, x, y);
                    TitleRenderHelper.drawParts(context, renderer, parts, scale, alpha, cpu, selected, millis, preview);
                } finally {
                    GuiMatrixCompat.pop(context);
                }
            }

            @Override public void decoration(float left, float top, float length, float alpha) {
                int y = Math.round(top);
                context.fill(Math.round(left), y, Math.round(left + length), y + 1, ((int) (alpha * 255) << 24) | 0xffffff);
            }
        };
        try (TitleFont.Batch ignored = new TitleFont.Batch()) {
            TitleLayout.draw(frames, width, height, ConfigData.getSizeScale(titleSize),
                    TitleRenderHelper.getSubtitleScale(titleSize, subtitleSize), renderer.lineHeight, painter, bounds);
        }
    }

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
        try (TitleFont.Batch ignored = new TitleFont.Batch()) {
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
