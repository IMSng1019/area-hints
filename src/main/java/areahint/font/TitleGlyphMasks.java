package areahint.font;

import areahint.font.TitleFont.Glyph;
import areahint.font.TitleFont.Page;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static areahint.font.TitleFont.SIDE;

/** 只在剪贴原版字形时读取本机资源。资源包未提供对应位图时让游戏正常绘制该字素。 */
final class TitleGlyphMasks {
    private final TitleSprites.Resources files;
    private final Map<Integer, BufferedImage> sheets = new LinkedHashMap<>();
    private final Map<Integer, Glyph> masks = new HashMap<>();
    private Page page;
    private HexFont hex;

    TitleGlyphMasks(TitleSprites.Resources files) { this.files = files; }

    Glyph find(String text) {
        // 原版样式码、连字及复杂字素不能拆成独立字母猜测轮廓。
        if (text.isEmpty() || text.indexOf('§') >= 0) return null;
        int cp = text.codePointAt(0);
        if (Character.charCount(cp) != text.length() || Character.isSpaceChar(cp)) return null;
        if (masks.containsKey(cp)) return masks.get(cp);
        Glyph glyph;
        if (cp >= 33 && cp < 127) {
            glyph = bitmap(-1, cp);
        } else {
            if (hex == null) hex = new HexFont(files);
            glyph = hex.lookup(cp, this);
            if (glyph == null && cp < 65536 && hex.data == null) glyph = bitmap(cp >>> 8, cp & 255);
        }
        if (masks.size() >= 1024) masks.clear();
        masks.put(cp, glyph);
        return glyph;
    }

    // 游戏位图统一换算到自定义字体的四倍采样坐标。只缓存一页已取出的遮罩。
    private Glyph reserve(int width) {
        Rectangle bounds = new Rectangle(0, 0, width, 8 * TitleFont.SCALE);
        Glyph glyph = page == null ? null : page.reserve(bounds);
        if (glyph == null) {
            page = new Page(-1);
            masks.clear();
            glyph = page.reserve(bounds);
        }
        return glyph;
    }

    private BufferedImage sheet(String path) {
        ImageReader reader = ImageIO.getImageReadersByFormatName("png").next();
        try (InputStream resource = files.open(path)) {
            if (resource == null) return null;
            try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(resource)) {
                reader.setInput(in, true, true);
                int width = reader.getWidth(0);
                if (width < 16 || width > 1024 || width % 16 != 0 || reader.getHeight(0) != width) return null;
                return reader.read(0);
            }
        } catch (IOException | RuntimeException invalid) {
            return null;
        } finally {
            reader.dispose();
        }
    }

    private Glyph bitmap(int group, int code) {
        if (!sheets.containsKey(group)) {
            if (sheets.size() == 4) sheets.remove(sheets.keySet().iterator().next());
            sheets.put(group, sheet(group == -1 ? "textures/font/ascii.png"
                    : String.format(Locale.ROOT, "textures/font/unicode_page_%02x.png", group)));
        }
        BufferedImage image = sheets.get(group);
        if (image == null) return null;
        int side = image.getWidth() / 16, u = (code % 16) * side, v = (code / 16) * side;
        int first = 0;
        if (group != -1) {
            first = side;
            for (int y = 0; y < side; y++) for (int x = 0; x < first; x++)
                if ((image.getRGB(u + x, v + y) >>> 24) != 0) first = x;
        }
        if (first == side) return null;
        Glyph glyph = reserve(8 * TitleFont.SCALE);
        int[] pixels = page.pixels();
        boolean ink = false;
        for (int y = 0; y < glyph.height; y++) {
            for (int x = 0; x < glyph.width; x++) {
                int dx = first + x * side / glyph.width;
                int argb = dx >= side ? 0 : image.getRGB(u + dx, v + y * side / glyph.height);
                pixels[(glyph.v + y) * SIDE + glyph.u + x] = argb;
                ink |= (argb >>> 24) != 0;
            }
        }
        return ink ? glyph : null;
    }

    // 新版把汉字放在 Unifont 的十六进制字库中，首次需要时建立分段索引，重载时整体释放。
    private static final class HexFont {
        private static final int LIMIT = 12 * 1024 * 1024;
        private final int[][] index = new int[0x1100][];
        private byte[] data;

        HexFont(TitleSprites.Resources files) {
            try (InputStream input = files.open("font/unifont.zip")) {
                if (input == null) return;
                try (ZipInputStream zip = new ZipInputStream(input)) {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    byte[] block = new byte[8192];
                    int total = 0, count = 0;
                    for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                        if (++count > 64) return;
                        boolean include = entry.getName().endsWith(".hex");
                        for (int n; (n = zip.read(block)) >= 0; ) {
                            if ((total += n) > LIMIT) return;
                            if (include) bytes.write(block, 0, n);
                        }
                        if (include) bytes.write('\n');
                    }
                    if (bytes.size() == 0) return;
                    data = bytes.toByteArray();
                }
                int start = 0;
                for (int i = 0; i < data.length; i++) {
                    if (data[i] != '\n') continue;
                    add(start, i);
                    start = i + 1;
                }
            } catch (IOException | RuntimeException invalid) {
                data = null;
            }
        }

        private void add(int start, int end) {
            int cp = 0, pos = start;
            while (pos < end && data[pos] != ':') {
                if (pos - start >= 6) return;
                int digit = Character.digit(data[pos++], 16);
                if (digit < 0) return;
                cp = cp * 16 + digit;
            }
            if (cp > 0x10ffff || pos++ >= end) return;
            if (data[end - 1] == '\r') end--;
            int size = end - pos;
            if (size < 32 || size > 128 || size % 32 != 0) return;
            if (index[cp >>> 8] == null) index[cp >>> 8] = new int[256];
            index[cp >>> 8][cp & 255] = (size << 24) | pos;
        }

        Glyph lookup(int cp, TitleGlyphMasks target) {
            int[] group = index[cp >>> 8];
            if (data == null || group == null) return null;
            int key = group[cp & 255];
            if (key == 0) return null;
            int size = key >>> 24, offset = key & 0xffffff, width = size / 4;
            int[] rows = new int[16];
            int all = 0;
            for (int i = 0; i < size; i++) {
                int digit = Character.digit(data[offset + i], 16);
                if (digit < 0) return null;
                int row = i * 16 / size;
                rows[row] = (rows[row] << 4) | digit;
                if ((i + 1) % (size / 16) == 0) all |= rows[row];
            }
            if (all == 0) return null;
            // 中日韩全角字保留左右留白，窄字从第一列笔画起绘。
            boolean full = cp >= 0x3001 && cp <= 0x30ff || cp >= 0x3200 && cp <= 0x9fff
                    || cp >= 0xac00 && cp <= 0xd7af || cp >= 0xf900 && cp <= 0xfaff;
            int first = full ? 0 : Integer.numberOfLeadingZeros(all) - (32 - width);
            Glyph glyph = target.reserve((width - first) * 2);
            int[] pixels = glyph.page.pixels();
            for (int y = 0; y < glyph.height; y++) for (int x = 0; x < glyph.width; x++) {
                int bit = (rows[y / 2] >>> (width - first - 1 - x / 2)) & 1;
                pixels[(glyph.v + y) * SIDE + glyph.u + x] = -bit;
            }
            return glyph;
        }
    }
}
