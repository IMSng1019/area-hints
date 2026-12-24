package areahint.font;

import areahint.font.TitleFont.Glyph;
import areahint.font.TitleFont.Page;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import static areahint.font.TitleFont.SIDE;

/** 每次绘制独立排布，图片和逐字剪贴均复用平台现有的字形上传通道。 */
public final class TitleSprites {
    public interface Resources {
        InputStream open(String path) throws IOException;
    }

    private final TitleGlyphMasks masks;
    private final Page[] pages = new Page[TitleFont.SLOTS - 2 * TitleFont.PAGES];
    private final List<Stamp> stamps = new ArrayList<>();
    private final Map<BufferedImage, Glyph> images = new WeakHashMap<>();
    private int index, imageSlot, glyphSlot, imagePages, maxSide;

    public TitleSprites(Resources files) { masks = new TitleGlyphMasks(files); }

    // 图片与剪贴文字分区排布，至少留两页给文字。大图过多时缩小上传尺寸，原稿与屏幕几何不变。
    public void begin(int count) {
        if (index < stamps.size()) stamps.subList(index, stamps.size()).clear();
        images.clear();
        imagePages = Math.min(count, pages.length - 2);
        int columns = (int) Math.ceil(Math.sqrt((double) count / Math.max(1, imagePages)));
        maxSide = Math.max(1, (SIDE + 1) / Math.max(1, columns) - 1);
        glyphSlot = imagePages;
        imageSlot = index = 0;
        for (Page page : pages) if (page != null) page.rewind();
    }

    public Glyph image(BufferedImage image, float reveal) {
        if (reveal == 1 && images.containsKey(image)) return images.get(image);
        int width = Math.round(image.getWidth() * Math.min(1, reveal));
        if (width <= 0) return null;
        float fit = Math.min(1, maxSide / (float) Math.max(image.getWidth(), image.getHeight()));
        Rectangle bounds = new Rectangle(0, 0, Math.max(1, Math.round(width * fit)),
                Math.max(1, Math.round(image.getHeight() * fit)));
        Glyph sprite = put(image, null, width, 0, bounds);
        if (reveal == 1) images.put(image, sprite);
        return sprite;
    }

    // u/v 为字素基准点在原稿中的位置，字形有负边距时也向相邻纹理无缝平铺。
    public Glyph clip(BufferedImage image, TitleFont face, String text, int u, int v) {
        Glyph mask = face == null ? null : face.cluster(text);
        if (mask == null) mask = masks.find(text);
        if (mask == null) return null;
        return put(image, mask, Math.floorMod(u + mask.dx, image.getWidth()),
                Math.floorMod(v + mask.dy, image.getHeight()), new Rectangle(mask.dx, mask.dy, mask.width, mask.height));
    }

    private Glyph put(BufferedImage image, Glyph mask, int u, int v, Rectangle size) {
        if (size.width <= 0 || size.height <= 0 || size.width > SIDE || size.height > SIDE || index >= 8192) return null;
        // 延迟提交的版本不能在同一帧内循环复用页，超出预算时由排版端回退普通文字。
        int slot = mask == null ? imageSlot : glyphSlot;
        while (slot < (mask == null ? imagePages : pages.length)) {
            Page page = pages[slot];
            if (page == null) page = pages[slot] = new Page(2 * TitleFont.PAGES + slot);
            Glyph out = page.reserve(size);
            if (out == null) {
                if (mask == null) imageSlot = ++slot;
                else glyphSlot = ++slot;
                continue;
            }
            if (index == stamps.size()) stamps.add(new Stamp());
            Stamp stamp = stamps.get(index++);
            if (stamp.matches(out, image, mask, u, v)) return stamp.glyph;
            int[] pixels = page.pixels();
            if (mask == null && out.width == u && out.height == image.getHeight()) {
                image.getRGB(0, 0, out.width, out.height, pixels, out.v * SIDE + out.u, SIDE);
            } else if (mask == null) {
                for (int y = 0; y < out.height; y++) {
                    int target = (out.v + y) * SIDE + out.u;
                    int ty = (2 * y + 1) * image.getHeight() / (2 * out.height);
                    for (int x = 0; x < out.width; x++) {
                        int tx = (2 * x + 1) * u / (2 * out.width);
                        pixels[target + x] = image.getRGB(tx, ty);
                    }
                }
            } else {
                int[] alpha = mask.page.pixels();
                for (int y = 0; y < out.height; y++) {
                    int source = (mask.v + y) * SIDE + mask.u;
                    int target = (out.v + y) * SIDE + out.u;
                    int ty = (v + y) % image.getHeight();
                    for (int x = 0; x < out.width; x++) {
                        int coverage = alpha[source + x] >>> 24;
                        int sample = image.getRGB((u + x) % image.getWidth(), ty);
                        int a = (coverage * (sample >>> 24) + 127) / 255;
                        pixels[target + x] = a == 0 ? 0 : (a << 24) | (sample & 0xffffff);
                    }
                }
            }
            page.changed();
            stamp.update(out, image, mask, u, v);
            return out;
        }
        return null;
    }

    // 仅弱引用外部像素和字形，撤销、更换字体或切换工程时不会保留旧图像。
    private static final class Stamp {
        private WeakReference<BufferedImage> image;
        private WeakReference<Glyph> mask;
        private Glyph glyph;
        private int u, v;

        boolean matches(Glyph out, BufferedImage source, Glyph matte, int x, int y) {
            return glyph != null && glyph.page == out.page && glyph.u == out.u && glyph.v == out.v
                    && glyph.width == out.width && glyph.height == out.height && u == x && v == y
                    && image.get() == source && (mask == null ? matte == null : matte != null && mask.get() == matte);
        }

        void update(Glyph out, BufferedImage source, Glyph matte, int x, int y) {
            image = new WeakReference<>(source);
            mask = matte == null ? null : new WeakReference<>(matte);
            glyph = out;
            u = x;
            v = y;
        }
    }
}
