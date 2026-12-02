package areahint.testdriver;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Arrays;
import java.util.BitSet;
import javax.imageio.ImageIO;

/** 在游戏自己的帧缓冲截图中测量字形，坐标原点为 PNG 左上角。 */
public final class HudVisual {
    private static final int CYAN = 0x55FFFF;
    private static final int MAGENTA = 0xFF55FF;

    private HudVisual() {}

    public static Object inspect(Object mc, JsonObject request) throws Exception {
        switch (request.get("action").getAsString()) {
            case "font":
                return font(mc, request.has("classicCpu") && request.get("classicCpu").getAsBoolean());
            case "clear-chat":
                clearChat(mc);
                return true;
            case "remaining":
                return remaining();
            case "capture":
                Object screen = GameClient.screen(mc);
                if (screen != null) {
                    String type = screen.getClass().getSimpleName();
                    if (Arrays.asList("GameMenuScreen", "PauseScreen", "GuiIngameMenu", "IngameMenuScreen", "class_433").contains(type)) {
                        GameClient.close(mc);
                        return null;
                    }
                    throw new IllegalStateException("HUD 被界面遮住 " + screen.getClass().getName());
                }
                return FrameCapture.capture(mc, request);
            case "measure":
                JsonArray names = request.getAsJsonArray("frames");
                if (names.size() != 4) throw new IllegalArgumentException("需要两张稳定帧与两张淡出后的帧");
                BufferedImage[] frames = new BufferedImage[4];
                for (int i = 0; i < frames.length; i++) {
                    frames[i] = ImageIO.read(FrameCapture.file(names.get(i).getAsString()).toFile());
                    if (frames[i] == null) throw new IOException("无法读取 HUD PNG");
                }
                return measure(frames);
            default:
                throw new IllegalArgumentException("未知 HUD 观察动作");
        }
    }

    private static JsonObject font(Object mc, boolean classicCpu) throws Exception {
        JsonObject result = new JsonObject();
        Object font = Reflect.field(mc, "textRenderer", "font", "fontRenderer", "fontRendererObj",
                "field_1772", "f_91062_", "field_71466_p");
        result.addProperty("fontHeight", (Number) Reflect.field(font, "fontHeight", "lineHeight", "FONT_HEIGHT",
                "field_2000", "f_92710_", "field_78288_b"));
        if (classicCpu && usesSystemFont()) {
            // 旧构建的 CPU 后端使用系统字体，新构建和主版均按游戏字体取样。
            Font physical = new Font(Font.SANS_SERIF, Font.BOLD, 32);
            FontRenderContext context = new FontRenderContext(null, true, true);
            result.addProperty("advance", Math.ceil(physical.getStringBounds("H", context).getWidth()) / 4.0);
            Graphics2D graphics = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
            try {
                int ascent = graphics.getFontMetrics(physical).getAscent();
                Rectangle ink = physical.createGlyphVector(context, "H").getPixelBounds(context, 1, ascent);
                result.addProperty("inkHeight", ink.height / 4.0);
                result.addProperty("inkTop", ink.y / 4.0);
            } finally {
                graphics.dispose();
            }
        } else {
            result.addProperty("advance", (Number) Reflect.call(font, new String[]{"getWidth", "width",
                    "getStringWidth", "method_1727", "m_92895_", "func_78256_a"}, "H"));
        }
        return result;
    }

    private static boolean usesSystemFont() {
        try {
            Class.forName("areahint.classic.ClassicCpuTitle",false,HudVisual.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException nativeFont) { return false; }
    }

    private static long remaining() throws ReflectiveOperationException {
        // 这个时钟只确定切换是否赶在旧动画自然结束之前，可见性仍以截图为准。
        try {
            Object manager = Reflect.get(Reflect.type("areahint.AreashintClient"), "getRenderManager");
            Object render = Reflect.field(manager, "currentRender");
            String phase = String.valueOf(Reflect.field(render, "animationState"));
            long since = System.currentTimeMillis() - ((Number) Reflect.field(render, "animationStartTime")).longValue();
            if ("IN".equals(phase)) return Math.max(0L, 500L - since) + 3300;
            if ("STAY".equals(phase)) return Math.max(0L, 3000L - since) + 300;
            return "OUT".equals(phase) ? Math.max(0L, 300L - since) : 0;
        } catch (ClassNotFoundException classic) {
            Class<?> owner = Reflect.type("areahint.classic.LegacyPersonal", "areahint.classic.fml.ClientPresentation");
            long since = (System.nanoTime() - ((Number) Reflect.field(owner, "started")).longValue()) / 1_000_000;
            long duration=usesSystemFont() ? (owner.getSimpleName().equals("LegacyPersonal") ? 4250 : 3500) : 3800;
            return Math.max(0,duration-since);
        }
    }

    private static void clearChat(Object mc) throws ReflectiveOperationException {
        // 清除本实例为切换设置/准备场地打印的聊天回显，避免彩色聊天文字的自然淡出污染全屏测量。
        Object gui = Reflect.field(mc, "inGameHud", "gui", "ingameGUI", "field_1705", "f_91065_", "field_71456_v");
        try {
            gui = Reflect.field(gui, "hud");
        } catch (NoSuchFieldException before262) { /* 老版本由根 HUD 提供聊天组件。 */ }
        Object chat = Reflect.get(gui, "getChatHud", "getChat", "getChatGUI", "method_1743", "m_93076_", "func_146158_b");
        String[] names = {"clear", "clearMessages", "clearChatMessages", "method_1808", "m_93795_", "func_146231_a"};
        try {
            Reflect.call(chat, names, false);
        } catch (NoSuchMethodException legacy) {
            Reflect.get(chat, names);
        }
    }

    static JsonObject measure(BufferedImage[] frames) {
        int width = frames[0].getWidth(), height = frames[0].getHeight();
        for (BufferedImage frame : frames) {
            if (width != frame.getWidth() || height != frame.getHeight()) {
                throw new IllegalStateException("HUD 采样期间实际帧缓冲尺寸改变");
            }
        }
        // 保留全屏的位置，跑到正中央、贴边或漂到其它区域的字形也会出现在报告里。
        int[][] pixels = new int[4][];
        for (int i = 0; i < 4; i++) pixels[i] = frames[i].getRGB(0, 0, width, height, null, 0, width);
        JsonObject result = new JsonObject();
        result.addProperty("width", width);
        result.addProperty("height", height);
        result.add("title", bands(pixels, width, height, CYAN));
        result.add("subtitle", bands(pixels, width, height, MAGENTA));
        return result;
    }

    private static int difference(int first, int second) {
        int red = Math.abs((first >> 16 & 255) - (second >> 16 & 255));
        int green = Math.abs((first >> 8 & 255) - (second >> 8 & 255));
        int blue = Math.abs((first & 255) - (second & 255));
        return Math.max(red, Math.max(green, blue));
    }

    private static JsonArray bands(int[][] pixels, int width, int height, int color) {
        BitSet[] ink = new BitSet[height];
        JsonArray lines = new JsonArray();
        int top = -1;
        for (int y = 0; y <= height; y++) {
            if (y < height) {
                BitSet row = new BitSet();
                for (int x = 0, i = y * width; x < width; x++, i++) {
                    if (difference(pixels[0][i], color) <= 40 && difference(pixels[1][i], color) <= 40
                            && difference(pixels[0][i], pixels[2][i]) >= 50
                            && difference(pixels[1][i], pixels[3][i]) >= 50) row.set(x);
                }
                ink[y] = row;
                if (row.cardinality() >= 2) {
                    if (top == -1) top = y;
                    continue;
                }
            }
            if (top >= 0 && y - top >= 2) lines.add(line(ink, pixels, color, width, top, y));
            top = -1;
        }
        return lines;
    }

    private static JsonObject line(BitSet[] ink, int[][] pixels, int color, int width, int top, int bottom) {
        BitSet columns = new BitSet();
        int count = 0;
        for (int y = top; y < bottom; y++) {
            columns.or(ink[y]);
            count += ink[y].cardinality();
        }
        int left = columns.nextSetBit(0), right = columns.length();
        JsonArray bounds = new JsonArray();
        for (int edge : new int[]{left, top, right, bottom}) bounds.add(new JsonPrimitive(edge));
        JsonArray glyphs = new JsonArray();
        for (int start = left; start >= 0;) {
            int end = columns.nextClearBit(start);
            int middle = (start + end - 1) / 2;
            int bridgeRows = 0;
            int glyphTop = bottom, glyphBottom = top;
            for (int y = top; y < bottom; y++) {
                int first = ink[y].nextSetBit(start);
                if (first >= 0 && first < end) {
                    glyphTop = Math.min(glyphTop, y);
                    glyphBottom = y + 1;
                }
            }
            int upper = top + (bottom - top) / 4, lower = bottom - 1 - (bottom - top) / 4;
            for (int y = upper; y <= lower; y++) if (ink[y].get(middle)) bridgeRows++;
            JsonObject glyph = new JsonObject();
            glyph.addProperty("width", end - start);
            glyph.addProperty("height", glyphBottom - glyphTop);
            glyph.addProperty("crossbar", bridgeRows > 0 && !ink[top].get(middle) && !ink[bottom - 1].get(middle));
            glyphs.add(glyph);
            start = columns.nextSetBit(end);
        }
        int residual = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int i = y * width + x;
                if (difference(pixels[2][i], color) <= 40 || difference(pixels[3][i], color) <= 40) residual++;
            }
        }
        JsonObject result = new JsonObject();
        result.add("bounds", bounds);
        result.add("glyphs", glyphs);
        result.addProperty("pixels", count);
        result.addProperty("residualPixels", residual);
        return result;
    }
}
