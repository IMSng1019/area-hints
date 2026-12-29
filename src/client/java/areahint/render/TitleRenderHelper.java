package areahint.render;

import areahint.config.ClientConfig;
import areahint.data.ConfigData;
import areahint.font.TitleFont;
import areahint.titleeditor.TitlePlayback;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleUnits;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import areahint.util.GuiMatrixCompat;
import net.minecraft.text.Text;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 标题和副字幕渲染辅助类。
 * <p>
 * 三套渲染路径（CPU/OpenGL/Vulkan）都要保持同样的字号、居中、换行和闪烁颜色规则，
 * 所以把纯计算和绘制细节集中到这里，避免以后只改了一套渲染器导致表现不一致。
 */
public final class TitleRenderHelper {
    private static final String[] SIZE_ORDER = {
        "extra_large", "large", "medium_large", "medium", "medium_small", "small", "extra_small"
    };
    /** 副字幕分行缓存上限，只保留最近使用的四组键，避免长时间游玩时无界增长。 */
    private static final int SUBTITLE_LINE_CACHE_LIMIT = 4;
    private static final Object SUBTITLE_LINE_CACHE_LOCK = new Object();
    private static final ArrayDeque<SubtitleLineCacheEntry> SUBTITLE_LINE_CACHE = new ArrayDeque<>();
    // 逐字变色每帧只更新颜色，复用最近几行的字素与内嵌格式解析结果。
    private static final Map<Part, List<TitleUnits.Glyph>> FLASH_GLYPHS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Part, List<TitleUnits.Glyph>> eldest) {
            return size() > 16;
        }
    };

    private TitleRenderHelper() {
    }

    /**
     * 获取主标题缩放比例。
     */
    public static float getTitleScale() {
        return getScaleForSize(ClientConfig.getTitleSize());
    }

    /**
     * 获取副字幕缩放比例。
     * <p>
     * subtitleSize 为 auto 时，副字幕始终使用当前标题大小的下一级；当标题已经是最小值时，
     * 副字幕保持最小值，避免继续缩小到难以阅读。
     */
    public static float getSubtitleScale() {
        return getSubtitleScale(ClientConfig.getTitleSize(), ClientConfig.getSubtitleSize());
    }

    // 草稿按自己的主字号推导 auto，不读取正在播放的域名设置。
    static float getSubtitleScale(String titleSize, String subtitleSize) {
        if ("auto".equals(subtitleSize)) {
            Float customTitleScale = ConfigData.getCustomSizeScale(titleSize);
            if (customTitleScale != null) {
                return Math.max(ConfigData.CUSTOM_SIZE_MIN, customTitleScale * 0.8f);
            }
            return getScaleForSize(getOneStepSmallerSize(titleSize));
        }
        return getScaleForSize(subtitleSize);
    }

    /**
     * 判断副字幕是否有可显示内容。
     */
    public static boolean hasSubtitle(String subtitle) {
        return normalizeSubtitleText(subtitle) != null;
    }

    /**
     * 判断已经归一化的副字幕是否还有可显示内容。
     * <p>
     * 渲染器保存的 currentSubtitle 就是 normalizeSubtitleText 的结果，直接复用它可以省掉每帧的 replace 开销。
     */
    public static boolean hasNormalizedSubtitle(String normalizedSubtitle) {
        return normalizedSubtitle != null && !normalizedSubtitle.isEmpty();
    }

    /**
     * 统一副字幕换行写法。
     * <p>
     * 玩家按需求输入的 /n 会转换成真正换行；同时兼容 \n，便于 JSON 手动编辑。
     */
    public static String normalizeSubtitleText(String subtitle) {
        return TitlePlayback.normalizeSubtitle(subtitle);
    }

    /**
     * 计算副字幕行。
     * <p>
     * 如果文本包含手动换行，就只按手动换行切分，不再自动换行；否则按屏幕宽度自动分行，
     * 并保持每一行独立居中。
     */
    public static List<String> buildSubtitleLines(String subtitle, TextRenderer textRenderer, int screenWidth, float subtitleScale) {
        String normalized = normalizeSubtitleText(subtitle);
        if (normalized == null) {
            return List.of();
        }
        return buildSubtitleLinesNormalized(normalized, textRenderer, screenWidth, subtitleScale);
    }

    /**
     * 计算已经归一化的副字幕行。
     * <p>
     * 渲染器保存的 currentSubtitle 就是归一化结果，直接传入可以省掉每帧的 replace；
     * 结果按（文本 + 副字幕缩放 + 屏幕宽度 + 字体）缓存，输入不变时直接复用上一帧的分行。
     */
    public static List<String> buildSubtitleLinesNormalized(String normalizedSubtitle, TextRenderer textRenderer,
                                                            int screenWidth, float subtitleScale) {
        return buildSubtitleLinesNormalized(normalizedSubtitle, textRenderer, screenWidth, subtitleScale,
                ClientConfig.titleFont());
    }

    static List<String> buildSubtitleLinesNormalized(String normalizedSubtitle, TextRenderer textRenderer,
                                                      int screenWidth, float subtitleScale, TitleFont font) {
        if (!hasNormalizedSubtitle(normalizedSubtitle)) {
            return List.of();
        }
        List<String> cached = findCachedSubtitleLines(textRenderer, normalizedSubtitle, screenWidth, subtitleScale, font);
        if (cached != null) {
            return cached;
        }
        List<String> lines = wrapSubtitleLines(normalizedSubtitle, textRenderer, screenWidth, subtitleScale, font);
        storeCachedSubtitleLines(textRenderer, normalizedSubtitle, screenWidth, subtitleScale, lines, font);
        return lines;
    }

    /**
     * 真正的分行计算，分行规则与原实现逐字保持一致。
     */
    private static List<String> wrapSubtitleLines(String normalized, TextRenderer textRenderer,
                                                   int screenWidth, float subtitleScale, TitleFont custom) {
        if (normalized.contains("\n")) {
            List<String> lines = new ArrayList<>();
            for (String line : normalized.split("\\R", -1)) {
                String cleanedLine = line.trim();
                if (!cleanedLine.isEmpty()) {
                    lines.add(cleanedLine);
                }
            }
            return List.copyOf(lines);
        }

        List<String> lines = new ArrayList<>();
        int maxUnscaledWidth = Math.max(80, (int) (screenWidth * 0.70f / Math.max(subtitleScale, 0.1f)));
        if (custom != null) return List.copyOf(custom.wrap(normalized, maxUnscaledWidth, textRenderer::getWidth));
        StringBuilder currentLine = new StringBuilder();

        for (int i = 0; i < normalized.length();) {
            int ch = normalized.codePointAt(i);
            i += Character.charCount(ch);
            int lengthBeforeChar = currentLine.length();
            currentLine.appendCodePoint(ch);

            // 先追加再测量，等价于原来的 currentLine + ch，但省掉每字符一次临时拼接
            if (lengthBeforeChar > 0 && textRenderer.getWidth(currentLine.toString()) > maxUnscaledWidth) {
                currentLine.setLength(lengthBeforeChar);
                lines.add(currentLine.toString().trim());
                currentLine.setLength(0);
                currentLine.appendCodePoint(ch);
            }
        }

        String tail = currentLine.toString().trim();
        if (!tail.isEmpty()) {
            lines.add(tail);
        }

        return List.copyOf(lines);
    }

    /**
     * 读取分行缓存，命中后把条目移到队首（最近使用）。
     */
    private static List<String> findCachedSubtitleLines(TextRenderer textRenderer, String normalizedText,
                                                        int screenWidth, float subtitleScale, TitleFont font) {
        synchronized (SUBTITLE_LINE_CACHE_LOCK) {
            Iterator<SubtitleLineCacheEntry> iterator = SUBTITLE_LINE_CACHE.iterator();
            while (iterator.hasNext()) {
                SubtitleLineCacheEntry entry = iterator.next();
                if (!entry.matches(textRenderer, normalizedText, screenWidth, subtitleScale, font)) {
                    continue;
                }
                iterator.remove();
                SUBTITLE_LINE_CACHE.addFirst(entry);
                return entry.lines();
            }
        }
        return null;
    }

    /**
     * 写入分行缓存并淘汰最久未使用的条目，保证缓存容量有上限。
     */
    private static void storeCachedSubtitleLines(TextRenderer textRenderer, String normalizedText,
                                                 int screenWidth, float subtitleScale, List<String> lines, TitleFont font) {
        synchronized (SUBTITLE_LINE_CACHE_LOCK) {
            SUBTITLE_LINE_CACHE.addFirst(new SubtitleLineCacheEntry(
                new WeakReference<>(textRenderer), font == null ? null : new WeakReference<>(font),
                normalizedText, screenWidth, subtitleScale, lines));
            while (SUBTITLE_LINE_CACHE.size() > SUBTITLE_LINE_CACHE_LIMIT) {
                SUBTITLE_LINE_CACHE.removeLast();
            }
        }
    }

    /**
     * 分行缓存条目；字体渲染器只弱引用，资源重载后不会被缓存长期持有。
     */
    private record SubtitleLineCacheEntry(WeakReference<TextRenderer> textRenderer, WeakReference<TitleFont> custom, String text,
                                          int screenWidth, float subtitleScale, List<String> lines) {
        private boolean matches(TextRenderer renderer, String candidateText, int candidateWidth, float candidateScale, TitleFont font) {
            // 已被回收的旧字体不能命中恢复默认后的分行缓存。
            return renderer != null && textRenderer.get() == renderer && screenWidth == candidateWidth
                && (font == null ? custom == null : custom != null && custom.get() == font)
                && Float.compare(subtitleScale, candidateScale) == 0 && text.equals(candidateText);
        }
    }

    /**
     * 副字幕第一行距离主标题顶部的像素偏移。
     */
    public static int getSubtitleStartY(TextRenderer textRenderer, float titleScale) {
        return Math.round(textRenderer.fontHeight * titleScale) + 4;
    }

    /**
     * 副字幕每一行之间的像素距离。
     */
    public static int getLineHeight(TextRenderer textRenderer, float scale) {
        return Math.max(1, Math.round((textRenderer.fontHeight + 2) * scale));
    }

    /**
     * 绘制一行居中文本。
     * @param drawBackground 是否绘制半透明背景，CPU 渲染模式沿用原有背景框效果
     */
    public static void drawCenteredLine(DrawContext drawContext, TextRenderer textRenderer,
                                        String line, String color, float alpha, float scale, int y, boolean drawBackground) {
        drawCenteredLine(drawContext, textRenderer, line, color, alpha, scale, y, drawBackground,
                ClientConfig.titleFont(), System.currentTimeMillis(), false);
    }

    static void drawCenteredLine(DrawContext drawContext, TextRenderer textRenderer, String line, String color,
                                 float alpha, float scale, int y, boolean drawBackground,
                                 TitleFont custom, long now, boolean preview) {
        if (line == null || line.isEmpty()) {
            return;
        }

        GuiMatrixCompat.push(drawContext);
        GuiMatrixCompat.translate(drawContext, 0, y);
        GuiMatrixCompat.scale(drawContext, scale, scale);

        Text text = Text.of(line);
        int textWidth = custom == null ? textRenderer.getWidth(text) : Math.round(custom.width(line, textRenderer::getWidth));
        int finalX = -textWidth / 2;
        int finalY = 0;

        if (drawBackground) {
            int bgColor = getAlphaColor(0x000000, alpha * 0.5f);
            drawContext.fill(finalX - 4, finalY - 2, finalX + textWidth + 4, finalY + textRenderer.fontHeight + 2, bgColor);
        }

        if (custom == null) {
            drawTextWithColor(drawContext, textRenderer, text, line, finalX, finalY, color, alpha, now);
        } else {
            drawCustom(drawContext, textRenderer, custom, line, -textWidth / 2f, color, alpha, preview, now);
        }
        GuiMatrixCompat.pop(drawContext);
    }

    // 同一字素的组合标记、描边和本体共用最终位置与闪烁索引，不额外绘制 CPU 底纹。
    static void drawGlyph(DrawContext context, TextRenderer renderer, TitleFont font, Part part, int index, float x, float y,
                          float scale, float alpha, long millis, boolean preview, boolean shadow) {
        int rgb = textColor(part.color, millis, index);
        int argb = getAlphaColor(rgb, alpha);
        if ((argb >>> 24) < 4 || scale <= 0) return;
        TitleFont.Glyph glyph = font == null ? null : font.display(part.text, scale);
        GuiMatrixCompat.push(context);
        try {
            GuiMatrixCompat.translate(context, x, y);
            GuiMatrixCompat.scale(context, scale, scale);
            if (glyph != null) TitleFontTexture.draw(context, glyph, 0, argb, preview, shadow);
            else if (shadow) context.drawTextWithShadow(renderer, Text.literal(part.text), 0, 0, argb);
            else context.drawText(renderer, Text.literal(part.text), 0, 0, argb, false);
        } finally {
            GuiMatrixCompat.pop(context);
        }
    }

    // 路径用各级自己的颜色与闪烁模式，整行只绘制一个背景。
    static void drawParts(DrawContext context, TextRenderer renderer, List<Part> parts, float scale,
                          float alpha, boolean cpu, TitleFont font, long millis, boolean preview) {
        if (parts.size() == 1) {
            Part part = parts.get(0);
            drawCenteredLine(context, renderer, part.text, part.color, alpha, scale, 0, cpu, font, millis, preview);
            return;
        }
        float width = 0;
        for (Part part : parts) width += font == null ? renderer.getWidth(part.text) : font.width(part.text, renderer::getWidth);
        GuiMatrixCompat.push(context);
        try {
            GuiMatrixCompat.scale(context, scale, scale);
            float left = font == null ? -(int) width / 2 : -width / 2;
            if (cpu) context.fill((int) left - 4, -2, Math.round(left + width) + 4, renderer.fontHeight + 2,
                    getAlphaColor(0, alpha * 0.5f));
            for (Part part : parts) {
                if (font == null) {
                    drawTextWithColor(context, renderer, Text.of(part.text), part.text, (int) left, 0,
                            part.color, alpha, millis);
                    left += renderer.getWidth(part.text);
                } else {
                    drawCustom(context, renderer, font, part.text, left, part.color, alpha, preview, millis);
                    left += font.width(part.text, renderer::getWidth);
                }
            }
        } finally {
            GuiMatrixCompat.pop(context);
        }
    }

    /** 预览与实际标题共用字形、缺字回退和阴影，预览不修改当前配置。 */
    public static void preview(DrawContext context, TextRenderer renderer, TitleFont custom,
                               String sample, int right, int y, int available) {
        if (custom == null || available < 15) return;
        float width = custom.width(sample, renderer::getWidth);
        if (width <= 0) return;
        float scale = Math.min(1.5f, available / width);
        GuiMatrixCompat.push(context);
        GuiMatrixCompat.translate(context, right - width * scale, y - 4.5f * scale);
        GuiMatrixCompat.scale(context, scale, scale);
        drawCustom(context, renderer, custom, sample, 0, "#FFFFFF", 1, true, 0);
        GuiMatrixCompat.pop(context);
    }

    private static void drawCustom(DrawContext context, TextRenderer renderer, TitleFont custom,
                                   String line, float left, String color, float alpha, boolean preview, long now) {
        boolean perChar = FlashColorHelper.isPerCharMode(color);
        int base = textColor(color, now, 0);
        custom.walk(line, renderer::getWidth, (glyph, missing, offset, rgb, index) -> {
            int tint = rgb != -1 ? rgb : perChar ? FlashColorHelper.getCharColor(color, now, index) : base;
            int argb = getAlphaColor(tint, alpha);
            if (glyph == null) {
                context.drawTextWithShadow(renderer, Text.literal(missing), Math.round(left + offset), 0, argb);
            } else {
                TitleFontTexture.draw(context, glyph, left + offset, argb, preview);
            }
        });
    }

    private static void drawTextWithColor(DrawContext drawContext, TextRenderer textRenderer, Text text,
                                          String rawText, int x, int y, String color, float alpha, long now) {
        if (!FlashColorHelper.isPerCharMode(color)) {
            drawContext.drawTextWithShadow(textRenderer, text, x, y, getAlphaColor(textColor(color, now, 0), alpha));
            return;
        }
        // 与标题编辑器共用字素划分，避免拆开代理对、组合文字或把 § 格式码当作可见字符。
        List<TitleUnits.Glyph> glyphs = FLASH_GLYPHS.computeIfAbsent(new Part(rawText, color),
                part -> TitleUnits.split(List.of(part)));
        int xOff = x;
        for (int i = 0; i < glyphs.size(); i++) {
            TitleUnits.Glyph glyph = glyphs.get(i);
            int rgb = textColor(glyph.color, now, i);
            drawContext.drawTextWithShadow(textRenderer, Text.of(glyph.text), xOff, y, getAlphaColor(rgb, alpha));
            xOff += textRenderer.getWidth(glyph.text);
        }
    }

    private static int textColor(String color, long now, int index) {
        return FlashColorHelper.isFlashMode(color) ? FlashColorHelper.getFlashColor(color, now, index)
                : parseHexColor(color);
    }

    private static String getOneStepSmallerSize(String size) {
        String normalizedSize = size != null ? size : "medium";
        for (int i = 0; i < SIZE_ORDER.length; i++) {
            if (SIZE_ORDER[i].equals(normalizedSize)) {
                return SIZE_ORDER[Math.min(i + 1, SIZE_ORDER.length - 1)];
            }
        }
        return "medium_small";
    }

    private static float getScaleForSize(String size) {
        return ConfigData.getSizeScale(size);
    }

    private static int parseHexColor(String hex) {
        try {
            if (hex != null && hex.startsWith("#") && hex.length() == 7) {
                return Integer.parseInt(hex.substring(1), 16);
            }
        } catch (Exception ignored) {
        }
        return 0xFFFFFF;
    }

    private static int getAlphaColor(int rgb, float alpha) {
        int a = Math.min(255, Math.max(0, (int) (alpha * 255))) << 24;
        return a | (rgb & 0x00FFFFFF);
    }
}
