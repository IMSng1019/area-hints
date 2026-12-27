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
    // 公共字体和独立字体各用四页，后八页留给可变彩色图像，延迟绘制时也不覆盖文字。
    public static final int SLOTS = PAGES * 4;
    private static final FontRenderContext METRICS = new FontRenderContext(null, true, true);
    private static final int[] COLORS = {
            0x000000, 0x0000aa, 0x00aa00, 0x00aaaa, 0xaa0000, 0xaa00aa, 0xffaa00, 0xaaaaaa,
            0x555555, 0x5555ff, 0x55ff55, 0x55ffff, 0xff5555, 0xff55ff, 0xffff55, 0xffffff
    };
    private final Font font, eastAsian;
    private final int baseline, eastAsianBaseline;
    private final Map<Object, Glyph> glyphs = new HashMap<>();
    private Map<Object, Glyph> medium, large;
    private final Atlas atlas;

    TitleFont(Font source) {
        this(source, new Atlas(0));
    }

    TitleFont(Font source, Atlas atlas) {
        this(source, atlas, null);
    }

    TitleFont(Font source, Atlas atlas, Font alternate) {
        this.atlas = atlas;
        atlas.members.add(glyphs);
        font = fit(source);
        baseline = Math.round(font.getLineMetrics("Aa", METRICS).getAscent());
        eastAsian = alternate == null ? null : fit(alternate);
        eastAsianBaseline = eastAsian == null ? baseline : Math.round(eastAsian.getLineMetrics("域", METRICS).getAscent());
    }

    private static Font fit(Font source) {
        LineMetrics metrics = source.getLineMetrics("Aa", METRICS);
        return source.deriveFont(9f * SCALE / (metrics.getAscent() + metrics.getDescent()));
    }

    private Font face(int cp) {
        return eastAsian != null && cp >= 0x2e80 && eastAsian.canDisplay(cp) ? eastAsian : font;
    }

    public String name() {
        return font.getFontName();
    }

    // 只丢弃公共字体已栅格化的页，仍可继续使用原有字体和编辑器草稿。
    void releasePages() {
        glyphs.clear();
        atlas.page = null;
    }

    /** 同一批延迟提交的标题不能覆盖已测量或绘制的纹理；下一批允许继续轮换。 */
    public static final class Batch implements AutoCloseable {
        private static final ThreadLocal<Batch> ACTIVE = new ThreadLocal<>();
        private final Batch outer = ACTIVE.get();
        private int pinned = outer == null ? 0 : outer.pinned;

        public Batch() { ACTIVE.set(this); }

        private static Glyph pin(Glyph glyph) {
            Batch active = ACTIVE.get();
            if (active != null) active.pinned |= 1 << glyph.page.slot;
            return glyph;
        }

        @Override public void close() {
            if (outer == null) ACTIVE.remove();
            else {
                outer.pinned |= pinned;
                ACTIVE.set(outer);
            }
        }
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
        if (cached != null) return Batch.pin(cached);
        Font face = face(cp);
        if (!face.canDisplay(cp)) return null;
        return rasterize(cp, face.createGlyphVector(METRICS, Character.toChars(cp)));
    }

    // 已分组的字素整体塑形，缺少任一字形或带有原版文字样式时整簇交还原版绘制。
    public Glyph cluster(String text) {
        if (text.isEmpty() || text.indexOf('§') >= 0) return null;
        int cp = text.codePointAt(0);
        if (Character.charCount(cp) == text.length()) return glyph(cp);
        Glyph cached = glyphs.get(text);
        if (cached != null) return Batch.pin(cached);
        Font face = face(cp);
        if (face != font && face.canDisplayUpTo(text) != -1) face = font;
        if (face.canDisplayUpTo(text) != -1) return null;
        char[] chars = text.toCharArray();
        return rasterize(text, face.layoutGlyphVector(METRICS, chars, 0, chars.length, Font.LAYOUT_LEFT_TO_RIGHT));
    }

    public boolean detailed(float scale) {
        return eastAsian != null && scale >= 1.9f;
    }

    // 大字只加密绘制采样，测宽、逐字裁切和纹理坐标沿用原字形，跨越倍率阈值不会重新断行。
    public Glyph display(String text, float scale) {
        if (!detailed(scale)) return cluster(text);
        int factor = scale >= 4.5f ? 5 : 2;
        Map<Object, Glyph> cache = factor == 5 ? large : medium;
        if (cache == null) {
            cache = new HashMap<>();
            atlas.members.add(cache);
            if (factor == 5) large = cache;
            else medium = cache;
        }
        Glyph cached = cache.get(text);
        if (cached != null) return Batch.pin(cached);
        Glyph base = cluster(text);
        if (base == null || base.width == 0 || base.height == 0) return base;
        Font face = face(text.codePointAt(0));
        if (face != font && face.canDisplayUpTo(text) != -1) face = font;
        Font enlarged = face.deriveFont(face.getSize2D() * factor);
        char[] chars = text.toCharArray();
        GlyphVector vector = enlarged.layoutGlyphVector(METRICS, chars, 0, chars.length, Font.LAYOUT_LEFT_TO_RIGHT);
        Glyph glyph = rasterize(cache, text, vector, face == eastAsian ? eastAsianBaseline : baseline, factor, base.advance);
        return glyph == null ? base : glyph;
    }

    private Glyph rasterize(Object key, GlyphVector vector) {
        float advance = (float) vector.getLogicalBounds().getWidth() / SCALE;
        return rasterize(glyphs, key, vector, vector.getFont() == eastAsian ? eastAsianBaseline : baseline, 1, advance);
    }

    private Glyph rasterize(Map<Object, Glyph> cache, Object key, GlyphVector vector, int line, int factor, float advance) {
        Rectangle bounds = vector.getPixelBounds(METRICS, 0, 0);
        if (bounds.width > SIDE || bounds.height > SIDE || !Float.isFinite(advance)) return null;
        Page page = atlas.reserve(bounds);
        if (page == null) return null;
        Glyph result = new Glyph(page, bounds, line * factor, advance, SCALE * factor);
        page.add(vector, bounds);
        cache.put(key, result);
        return Batch.pin(result);
    }

    // 多个字体合用图集，每个字体保留自己的索引，换页只淘汰被替换槽位中的字形。
    static final class Atlas {
        private final List<Map<Object, Glyph>> members = new ArrayList<>();
        private final int first;
        private Page page;

        Atlas(int first) { this.first = first; }

        Page reserve(Rectangle bounds) {
            if (page == null || !page.fits(bounds)) {
                int slot = page == null ? first : first + (page.slot + 1) % PAGES;
                Batch batch = Batch.ACTIVE.get();
                if (batch != null) {
                    // 缓存命中也占用槽位。全部占用时让游戏字体接手，不能挤掉本帧前半段的字。
                    int start = slot;
                    while ((batch.pinned & (1 << slot)) != 0) {
                        slot = first + (slot + 1) % PAGES;
                        if (slot == start) return null;
                    }
                }
                page = new Page(slot);
                for (Map<Object, Glyph> map : members) map.values().removeIf(old -> old.page.slot == page.slot);
            }
            return page;
        }
    }

    public static final class Glyph {
        public final Page page;
        public final int u, v, width, height, dx, dy, pixelsPerUnit;
        public final float advance;

        // 子矩形只改变采样坐标，不再分配或写入图集，同一帧已提交的纹理保持只读。
        private Glyph(Glyph parent, int x, int y, int w, int h, boolean retainOffset) {
            page = parent.page;
            u = parent.u + x;
            v = parent.v + y;
            width = w;
            height = h;
            dx = retainOffset ? parent.dx + x : 0;
            dy = retainOffset ? parent.dy + y : 0;
            advance = parent.advance;
            pixelsPerUnit = parent.pixelsPerUnit;
        }

        public Glyph region(int x, int y, int w, int h, boolean retainOffset) {
            if (x < 0 || y < 0 || w < 1 || h < 1 || x > width - w || y > height - h) return null;
            return new Glyph(this, x, y, w, h, retainOffset);
        }

        private Glyph(Page page, Rectangle bounds, int baseline, float advance, int pixelsPerUnit) {
            this.pixelsPerUnit = pixelsPerUnit;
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

    /** 普通字形存白色，图片与剪贴字形存 ARGB，共用各平台上传和绘制逻辑。 */
    public static final class Page {
        public final int slot;
        private final BufferedImage image = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_ARGB);
        private int x, y, rowHeight, revision;

        Page(int slot) {
            this.slot = slot;
        }

        public int revision() {
            return revision;
        }

        public int[] pixels() {
            return ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        }

        // 彩色图集每帧从头排布，内容未变的矩形继续使用上一次上传的纹理。
        void rewind() { x = y = rowHeight = 0; }

        Glyph reserve(Rectangle bounds) {
            if (!fits(bounds)) return null;
            Glyph sprite = new Glyph(this, bounds, 0, 0, SCALE);
            x += bounds.width + 1;
            rowHeight = Math.max(rowHeight, bounds.height);
            return sprite;
        }

        void changed() { revision++; }

        // 旧版 NativeImage 和 OpenGL 字节缓冲以 ABGR 存储，红蓝只在上传时互换。
        public static int abgr(int color) {
            return (color & 0xff00ff00) | ((color & 255) << 16) | ((color >>> 16) & 255);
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
