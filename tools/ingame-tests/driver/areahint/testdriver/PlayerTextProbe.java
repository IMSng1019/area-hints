package areahint.testdriver;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.BitSet;
import java.util.List;
import javax.imageio.ImageIO;

/** 用原版动作栏建立当前游戏字体的独立字样；只从 PNG 读取模组最终绘制的字形。 */
final class PlayerTextProbe {
    private PlayerTextProbe() {}

    static Object inspect(Object mc, JsonObject q) throws Exception {
        switch (q.get("action").getAsString()) {
            case "text-uniform": return uniform(mc, q);
            case "text-lines": return expectedLines(mc, q);
            case "text-reference": reference(mc, q.get("text").getAsString()); return true;
            case "text-ink": return ink(q);
            case "text-argb": return argb(q);
            case "text-gallery": return gallery(q);
            default: throw new IllegalArgumentException("未知的玩家文字测量");
        }
    }

    private static Object font(Object mc) throws ReflectiveOperationException {
        return Reflect.field(mc, "textRenderer", "font", "fontRenderer", "fontRendererObj",
                "field_1772", "f_91062_", "field_71466_p");
    }

    private static boolean uniform(Object mc, JsonObject q) throws Exception {
        Object opts = Reflect.field(mc, "options", "gameSettings", "field_1690", "f_91066_", "field_71474_y");
        String[] fields = {"forceUnicodeFont", "field_1819", "f_92008_", "field_151455_aw", "field_211842_aO"};
        Object setting;
        try {
            setting = Reflect.get(opts, "getForceUnicodeFont", "forceUnicodeFont", "method_42437", "m_231819_");
        } catch (NoSuchMethodException legacy) {
            setting = Reflect.field(opts, fields);
        }
        boolean current = setting instanceof Boolean ? (Boolean) setting :
                (Boolean) Reflect.get(setting, "get", "getValue", "method_41753", "m_231551_");
        if (!q.has("enabled") || q.get("enabled").getAsBoolean() == current) return current;
        boolean desired = q.get("enabled").getAsBoolean();
        if (!(setting instanceof Boolean)) {
            // 使用语言设置界面的 OptionInstance/SimpleOption，保留原版字体重载回调。
            Reflect.call(setting, new String[]{"set", "setValue", "method_41748", "m_231514_"}, desired);
        } else {
            try {
                Class<?> choice = Reflect.type("net.minecraft.client.settings.GameSettings$Options");
                Object option = Reflect.field(choice, "FORCE_UNICODE_FONT");
                Reflect.call(opts, new String[]{"setOptionValue", "func_74306_a"}, option, 1);
                Reflect.call(font(mc), new String[]{"setUnicodeFlag", "func_78264_a"}, desired);
            } catch (ClassNotFoundException beforeOptionInstance) {
                // 中间世代的选项保存在 boolean 字段；通过原版资源重载重新创建字体。
                Reflect.set(opts, desired, fields);
                Reflect.get(mc, "reloadResources", "reloadResourcePacks", "refreshResources",
                        "method_1521", "m_91391_", "func_213237_g");
            }
        }
        Reflect.get(opts, "write", "save", "saveOptions", "method_1640", "m_92101_", "func_74303_b");
        return desired;
    }

    private static int width(Object font, String text) throws ReflectiveOperationException {
        return ((Number) Reflect.call(font, new String[]{"getWidth", "width", "getStringWidth",
                "method_1727", "m_92895_", "func_78256_a"}, text)).intValue();
    }

    private static JsonObject line(Object font, String text) throws ReflectiveOperationException {
        JsonArray edges = new JsonArray();
        edges.add(new JsonPrimitive(0));
        for (int end = 0; end < text.length();) {
            end += Character.charCount(text.codePointAt(end));
            edges.add(new JsonPrimitive(width(font, text.substring(0, end))));
        }
        JsonObject line = new JsonObject();
        line.addProperty("text", text);
        line.add("offsets", edges);
        return line;
    }

    private static JsonArray expectedLines(Object mc, JsonObject q) throws Exception {
        Object font = font(mc);
        JsonArray result = new JsonArray();
        result.add(line(font, q.get("title").getAsString()));
        String subtitle = q.get("subtitle").getAsString();
        if (subtitle.contains("\n")) {
            for (String s : subtitle.split("\n")) if (!s.trim().isEmpty()) result.add(line(font, s.trim()));
        } else {
            int max = Math.max(80, q.get("guiWidth").getAsInt() * 7 / 10);
            int[] points = subtitle.codePoints().toArray();
            // 用原版字体宽度二分寻找符合公开 70% 行宽的最长前缀；不读取模组分行缓存。
            for (int start = 0; start < points.length;) {
                int lo = 1, hi = points.length - start;
                while (lo < hi) {
                    int mid = (lo + hi + 1) / 2;
                    if (width(font, new String(points, start, mid)) <= max) lo = mid;
                    else hi = mid - 1;
                }
                result.add(line(font, new String(points, start, lo)));
                start += lo;
            }
        }
        return result;
    }

    private static void reference(Object mc, String text) throws Exception {
        Object hud = Reflect.field(mc, "inGameHud", "gui", "ingameGUI", "field_1705", "f_91065_", "field_71456_v");
        try { hud = Reflect.field(hud, "hud"); } catch (NoSuchFieldException before262) { /* 原版 HUD 所在类随版本改变。 */ }
        String colored = text.isEmpty() ? "" : "§e" + text;
        String[] names = {"setOverlayMessage", "setRecordPlaying", "method_1758", "m_93063_", "func_110326_a", "func_175188_a"};
        try {
            Reflect.call(hud, names, colored, false);
            return;
        } catch (NoSuchMethodException componentApi) { /* 新版本动作栏接受原版文本组件。 */ }
        Object component;
        try {
            Class<?> base = Reflect.type("net.minecraft.network.chat.Component", "net.minecraft.class_2561", "net.minecraft.text.Text");
            component = Reflect.call(base, new String[]{"literal", "of", "method_43470", "m_237113_"}, colored);
        } catch (ClassNotFoundException | NoSuchMethodException oldText) {
            component = Reflect.type("net.minecraft.util.text.StringTextComponent", "net.minecraft.util.text.TextComponentString",
                    "net.minecraft.class_2585", "net.minecraft.text.LiteralText").getConstructor(String.class).newInstance(colored);
        }
        Reflect.call(hud, names, component, false);
    }

    private static int distance(int a, int b) {
        return Math.max(Math.abs((a >>> 16 & 255) - (b >>> 16 & 255)), Math.max(
                Math.abs((a >>> 8 & 255) - (b >>> 8 & 255)), Math.abs((a & 255) - (b & 255))));
    }

    private static BufferedImage image(String name) throws IOException {
        BufferedImage image = ImageIO.read(FrameCapture.file(name).toFile());
        if (image == null) throw new IOException("无法解码文字证据 " + name);
        return image;
    }

    // 只读本次证据 PNG 或测试脚本从归档取出的单层原稿，截取小范围像素用于独立比较笔画与蒙版。
    private static String argb(JsonObject query) throws IOException {
        BufferedImage frame = query.has("frame") ? image(query.get("frame").getAsString())
                : ImageIO.read(TestDriver.directory().resolve("title-plane.png").toFile());
        int x = query.get("x").getAsInt(), y = query.get("y").getAsInt();
        int w = query.get("width").getAsInt(), h = query.get("height").getAsInt();
        if (frame == null || x < 0 || y < 0 || w < 1 || h < 1 || (long) w * h > 256 * 1024
                || x > frame.getWidth() - w || y > frame.getHeight() - h)
            throw new IllegalArgumentException("截图采样超出边界");
        java.nio.ByteBuffer bytes = java.nio.ByteBuffer.allocate(4 * w * h);
        for (int pixel : frame.getRGB(x, y, w, h, null, 0, w)) bytes.putInt(pixel);
        return Base64.getEncoder().encodeToString(bytes.array());
    }

    private static JsonArray regions(int[][] pixels, int w, int h, int color, boolean actionbar, int scale) {
        BitSet[] rows = new BitSet[h];
        int first = -1, last = -1;
        JsonArray regions = new JsonArray();
        for (int y = actionbar ? h/2 : 0; y <= h; y++) {
            if (y < h) {
                BitSet row = rows[y] = new BitSet();
                for (int x = 0, i = y * w; x < w; x++, i++) {
                    if (distance(pixels[0][i], color) <= 50 && distance(pixels[1][i], color) <= 50 &&
                            distance(pixels[0][i], pixels[2][i]) >= 50 &&
                            distance(pixels[1][i], pixels[3][i]) >= 50) row.set(x);
                }
                if (!row.isEmpty()) {
                    if (first < 0) first = y;
                    last = y;
                }
            }
            if (first >= 0 && (y == h || y - last > Math.max(0, scale - 1))) {
                regions.add(region(rows, first, last + 1));
                first = -1;
            }
        }
        return regions;
    }

    private static JsonObject region(BitSet[] rows, int top, int bottom) {
        BitSet cols = new BitSet();
        for (int y = top; y < bottom; y++) cols.or(rows[y]);
        int left = cols.nextSetBit(0), right = cols.length(), width = right - left;
        byte[] bits = new byte[((bottom - top) * width + 7) / 8];
        for (int y = top; y < bottom; y++) {
            for (int x = rows[y].nextSetBit(left); x >= 0; x = rows[y].nextSetBit(x + 1)) {
                int index = (y - top) * width + x - left;
                bits[index / 8] |= 1 << (index % 8);
            }
        }
        JsonArray bounds = new JsonArray();
        for (int a : new int[]{left, top, right, bottom}) bounds.add(new JsonPrimitive(a));
        JsonObject result = new JsonObject();
        result.add("bounds", bounds);
        result.addProperty("bits", Base64.getEncoder().encodeToString(bits));
        return result;
    }

    // 图册的文字可能在屏幕任意位置、换行或竖排，整幅取色后保留绝对坐标和笔画空隙。
    private static JsonObject gallery(JsonObject q) throws IOException {
        BufferedImage frame = image(q.get("frame").getAsString());
        int w = frame.getWidth(), h = frame.getHeight();
        int[] data = frame.getRGB(0, 0, w, h, null, 0, w);
        JsonObject result = new JsonObject();
        for (int color : new int[]{0x55ffff, 0xff55ff}) {
            BitSet[] rows = new BitSet[h];
            int first = h, end = 0;
            for (int y = 0; y < h; y++) {
                BitSet row = rows[y] = new BitSet();
                for (int x = 0; x < w; x++) if (distance(data[y * w + x], color) <= 8) row.set(x);
                if (!row.isEmpty()) {
                    first = Math.min(first, y);
                    end = y + 1;
                }
            }
            if (end > first) result.add(color == 0x55ffff ? "title" : "subtitle", region(rows, first, end));
        }
        return result;
    }

    private static JsonObject ink(JsonObject q) throws IOException {
        JsonArray names = q.getAsJsonArray("frames");
        List<int[]> data = new ArrayList<>();
        int w = 0, h = 0;
        for (int i = 0; i < names.size(); i++) {
            BufferedImage image = image(names.get(i).getAsString());
            if (i > 0 && (w != image.getWidth() || h != image.getHeight())) throw new IOException("文字截图尺寸变化");
            w = image.getWidth();
            h = image.getHeight();
            data.add(image.getRGB(0, 0, w, h, null, 0, w));
        }
        if (data.size() != 4) throw new IllegalArgumentException("需要四张稳定与淡出对照帧");
        int[][] pixels = data.toArray(new int[0][]);
        int scale = q.get("scale").getAsInt();
        JsonObject result = new JsonObject();
        result.add("title", regions(pixels, w, h, 0x55FFFF, false, scale));
        result.add("subtitle", regions(pixels, w, h, 0xFF55FF, false, scale));
        JsonArray references = new JsonArray();
        for (com.google.gson.JsonElement name : q.getAsJsonArray("references")) {
            BufferedImage ref = image(name.getAsString());
            if (w != ref.getWidth() || h != ref.getHeight()) throw new IOException("字体参考图尺寸变化");
            int[] ink = ref.getRGB(0, 0, w, h, null, 0, w);
            references.add(regions(new int[][]{ink, ink, pixels[2], pixels[3]}, w, h, 0xFFFF55, true, scale));
        }
        result.add("references", references);
        return result;
    }
}
