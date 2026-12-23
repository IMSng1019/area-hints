package areahint.font;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.LineMetrics;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/** 各加载器共享的标题排版。按原版九像素行高排版，放大四倍采样，保留笔画细节。 */
public final class TitleFont {
    public static final int SCALE = 4;
    public static final int SIDE = 512;
    public static final int PAGES = 4;
    private static final FontRenderContext METRICS = new FontRenderContext(null, true, true);
    private static final int[] COLORS = {
            0x000000, 0x0000aa, 0x00aa00, 0x00aaaa, 0xaa0000, 0xaa00aa, 0xffaa00, 0xaaaaaa,
            0x555555, 0x5555ff, 0x55ff55, 0x55ffff, 0xff5555, 0xff55ff, 0xffff55, 0xffffff
    };
    private final Font font;
    private final int baseline;
    private final Map<Integer, Glyph> glyphs = new HashMap<>();
    private Page page;

    TitleFont(Font source) {
        LineMetrics metrics = source.getLineMetrics("Aa", METRICS);
        font = source.deriveFont(9f * SCALE / (metrics.getAscent() + metrics.getDescent()));
        baseline = Math.round(font.getLineMetrics("Aa", METRICS).getAscent());
    }

    public String name() {
        return font.getFontName();
    }

    public interface Visitor {
        // 缺字时 glyph 为空，由当前游戏字体绘制 text；rgb 为 -1 时使用域名自身的颜色。
        void draw(Glyph glyph, String text, float x, int rgb, int index);
    }

    public float width(String line, ToIntFunction<String> fallback) {
        return walk(line, fallback, null);
    }

    public float walk(String line, ToIntFunction<String> fallback, Visitor visitor) {
        float x = 0;
        int color = -1;
        int index = 0;
        for (int i = 0; i < line.length();) {
            int cp = line.codePointAt(i);
            int start = i;
            i += Character.charCount(cp);
            // 完整域名路径在各级名称和分隔符前嵌有原版颜色码。
            if (cp == '§' && i < line.length()) {
                char code = Character.toLowerCase(line.charAt(i++));
                int digit = Character.digit(code, 16);
                if (digit >= 0) color = COLORS[digit];
                else if (code == 'r') color = -1;
                continue;
            }
            Glyph glyph = glyph(cp);
            String missing = glyph == null ? line.substring(start, i) : null;
            if (visitor != null) visitor.draw(glyph, missing, x, color, index);
            x += glyph == null ? fallback.applyAsInt(missing) : glyph.advance;
            index++;
        }
        return x;
    }

    /** 只用于自动分行，按码点累加字宽，换行时延续颜色。 */
    public List<String> wrap(String text, int limit, ToIntFunction<String> fallback) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        String style = "";
        float used = 0;
        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            int start = i;
            i += Character.charCount(cp);
            if (cp == '§' && i < text.length()) {
                style = text.substring(start, ++i);
                line.append(style);
                continue;
            }
            Glyph glyph = glyph(cp);
            float advance = glyph == null ? fallback.applyAsInt(text.substring(start, i)) : glyph.advance;
            if (used > 0 && used + advance > limit) {
                lines.add(line.toString().trim());
                line.setLength(0);
                line.append(style);
                used = 0;
            }
            line.appendCodePoint(cp);
            used += advance;
        }
        if (used > 0) lines.add(line.toString().trim());
        return lines;
    }

    private Glyph glyph(int cp) {
        Glyph cached = glyphs.get(cp);
        if (cached != null) return cached;
        if (!font.canDisplay(cp)) return null;
        GlyphVector vector = font.createGlyphVector(METRICS, Character.toChars(cp));
        Rectangle bounds = vector.getPixelBounds(METRICS, 0, 0);
        float advance = (float) vector.getLogicalBounds().getWidth() / SCALE;
        if (bounds.width > SIDE || bounds.height > SIDE || !Float.isFinite(advance)) return null;
        if (page == null || !page.fits(bounds)) {
            // 循环复用四张图集，长时间探索新域名时限制缓存占用。
            page = new Page(page == null ? 0 : (page.slot + 1) % PAGES);
            glyphs.values().removeIf(old -> old.page.slot == page.slot);
        }
        Glyph result = new Glyph(page, bounds, baseline, advance);
        page.add(vector, bounds);
        glyphs.put(cp, result);
        return result;
    }

    public static final class Glyph {
        public final Page page;
        public final int u, v, width, height, dx, dy;
        public final float advance;

        private Glyph(Page page, Rectangle bounds, int baseline, float advance) {
            this.page = page;
            u = page.x;
            v = page.y;
            width = bounds.width;
            height = bounds.height;
            dx = bounds.x;
            dy = baseline + bounds.y;
            this.advance = advance;
        }
    }

    /** 图集仅存白色字形，透明度、闪烁和阴影由各版本在绘制时着色。 */
    public static final class Page {
        public final int slot;
        private final BufferedImage image = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_ARGB);
        private int x, y, rowHeight, revision;

        private Page(int slot) {
            this.slot = slot;
        }

        public int revision() {
            return revision;
        }

        public int[] pixels() {
            return ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        }

        private boolean fits(Rectangle bounds) {
            if (x + bounds.width > SIDE) {
                x = 0;
                y += rowHeight + 1;
                rowHeight = 0;
            }
            return y + bounds.height <= SIDE;
        }

        private void add(GlyphVector vector, Rectangle bounds) {
            Graphics2D graphics = image.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                graphics.setColor(Color.WHITE);
                graphics.drawGlyphVector(vector, x - bounds.x, y - bounds.y);
            } finally {
                graphics.dispose();
            }
            x += bounds.width + 1;
            rowHeight = Math.max(rowHeight, bounds.height);
            revision++;
        }
    }
}
