package areahint.testdriver;

import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

/** 通过游戏自己的截图接口读取当前渲染目标，异步下载完成后再发布 PNG。 */
final class FrameCapture {
    private FrameCapture() {}

    static Path file(String name) throws IOException {
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,100}") || name.contains("..")) {
            throw new IllegalArgumentException("Invalid screenshot filename: " + name);
        }
        Path directory = TestDriver.directory().resolve("evidence");
        Files.createDirectories(directory);
        return directory.resolve(name.endsWith(".png") ? name : name + ".png");
    }

    static String capture(Object mc, JsonObject request) throws Exception {
        Path target = file(request.get("name").getAsString());
        if (Files.exists(target)) throw new IOException("Screenshot already exists: " + target);
        Class<?> helper = Reflect.type("net.minecraft.client.Screenshot", "net.minecraft.class_318",
                "net.minecraft.client.util.ScreenshotRecorder", "net.minecraft.client.util.ScreenshotUtils",
                "net.minecraft.util.ScreenShotHelper");
        Object buffer;
        try {
            buffer = Reflect.call(mc, new String[]{"getMainRenderTarget", "getFramebuffer", "mainRenderTarget",
                    "method_1522", "m_91385_", "func_147110_a"});
        } catch (NoSuchMethodException oldOwner) {
            // 26.3 将最终画面交给了游戏渲染器。
            Object renderer = Reflect.field(mc, "gameRenderer", "field_1773");
            buffer = Reflect.call(renderer, new String[]{"mainRenderTarget"});
        }
        try {
            if (!captureNative(helper, buffer, target)) captureLegacy(helper, buffer, target);
        } catch (ReflectiveOperationException error) {
            Throwable cause = error;
            while (cause instanceof java.lang.reflect.InvocationTargetException && cause.getCause() != null) {
                cause = cause.getCause();
            }
            throw new IllegalStateException("无法从游戏帧缓冲写出截图：" + cause, cause);
        }
        return target.toAbsolutePath().toString();
    }

    private static boolean captureNative(Class<?> helper, Object buffer, Path target) throws Exception {
        for (Method method : helper.getDeclaredMethods()) {
            if (!Modifier.isStatic(method.getModifiers()) || !Modifier.isPublic(method.getModifiers())) continue;
            Class<?>[] parameters = method.getParameterTypes();
            if (parameters.length == 1 && parameters[0].isInstance(buffer) && method.getReturnType() != void.class) {
                save(method.invoke(null, buffer), target);
                return true;
            }
            if (parameters.length == 2 && parameters[0].isInstance(buffer) && parameters[1] == Consumer.class) {
                Consumer<Object> callback = image -> {
                    try {
                        save(image, target);
                    } catch (Exception problem) {
                        try {
                            Files.write(target.resolveSibling(target.getFileName() + ".error"),
                                    problem.toString().getBytes(StandardCharsets.UTF_8));
                        } catch (IOException error) {
                            problem.addSuppressed(error);
                        }
                        System.err.println("Areas Hint screenshot failed: " + problem);
                    }
                };
                method.invoke(null, buffer, callback);
                return true;
            }
        }
        return false;
    }

    private static void captureLegacy(Class<?> helper, Object buffer, Path target) throws Exception {
        int width = ((Number) Reflect.field(buffer, "framebufferWidth", "viewWidth", "textureWidth",
                "field_147622_a", "field_1482", "field_147621_c")).intValue();
        int height = ((Number) Reflect.field(buffer, "framebufferHeight", "viewHeight", "textureHeight",
                "field_147620_b", "field_1481", "field_147618_d")).intValue();
        for (Method method : helper.getDeclaredMethods()) {
            if (!Modifier.isStatic(method.getModifiers()) || !Modifier.isPublic(method.getModifiers())) continue;
            Class<?>[] parameters = method.getParameterTypes();
            if (parameters.length == 3 && parameters[0] == int.class && parameters[1] == int.class
                    && parameters[2].isInstance(buffer) && method.getReturnType() != void.class) {
                save(method.invoke(null, width, height, buffer), target);
                return;
            }
            if (parameters.length == 5 && parameters[0] == File.class && parameters[1] == String.class
                    && parameters[2] == int.class && parameters[3] == int.class && parameters[4].isInstance(buffer)) {
                // 1.7/1.8 的接口只能向指定目录下面的 screenshots 文件夹写入。
                String name = target.getFileName().toString();
                method.invoke(null, target.getParent().toFile(), name, width, height, buffer);
                publish(target.getParent().resolve("screenshots").resolve(name), target);
                return;
            }
        }
        throw new NoSuchMethodException(helper.getName() + " screenshot(" + buffer.getClass().getName() + ")");
    }

    private static void save(Object image, Path target) throws Exception {
        Path temporary = Files.createTempFile(target.getParent(), "capture-", ".png");
        try {
            if (image instanceof BufferedImage) {
                if (!ImageIO.write((BufferedImage) image, "PNG", temporary.toFile())) {
                    throw new IOException("PNG encoder unavailable");
                }
            } else {
                // 仅文件参数的 PNG 编码方法，各代的原版/SRG/intermediary 名称。
                Reflect.call(image, new String[]{"writeToFile", "writeTo", "writeFile", "write", "method_4325",
                        "m_85056_", "func_209271_a", "func_195710_a"}, temporary.toFile());
            }
            publish(temporary, target);
        } finally {
            Files.deleteIfExists(temporary);
            if (image instanceof AutoCloseable) ((AutoCloseable) image).close();
        }
    }

    private static void publish(Path temporary, Path target) throws IOException {
        try {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(temporary, target);
        }
    }

    static JsonObject compare(JsonObject request) throws IOException {
        BufferedImage[] frames = new BufferedImage[4];
        for (int i = 0; i < frames.length; i++) {
            frames[i] = ImageIO.read(file(request.getAsJsonArray("frames").get(i).getAsString()).toFile());
            if (frames[i] == null) throw new IOException("Not a PNG screenshot");
        }
        int rgb = request.get("rgb").getAsInt();
        JsonObject result = overlayPixels(frames, request.get("minimap").getAsBoolean(), rgb);
        if (request.has("glyph")) {
            result.addProperty("glyphScore", glyphScore(frames, rgb, request.get("glyph").getAsString().charAt(0)));
        }
        return result;
    }

    /** 按当前客户端的原版 ASCII 图集匹配实际开启覆盖层后出现的字形，直线和色块不能充当文字。 */
    private static double glyphScore(BufferedImage[] frames, int rgb, char letter) throws IOException {
        BufferedImage font = ImageIO.read(TestDriver.directory().resolve("map-test-ascii.png").toFile());
        int cell = font.getWidth() / 16;
        int glyphWidth = 0, glyphHeight = 0, inkCount = 0;
        boolean[][] glyph = new boolean[cell][cell];
        for (int y = 0; y < cell; y++) {
            for (int x = 0; x < cell; x++) {
                int alpha = font.getRGB(letter % 16 * cell + x, letter / 16 * cell + y) >>> 24;
                if (alpha <= 127) continue;
                glyph[y][x] = true;
                glyphWidth = Math.max(glyphWidth, x + 1);
                glyphHeight = Math.max(glyphHeight, y + 1);
                inkCount++;
            }
        }
        if (inkCount == 0 || !glyph[0][0]) throw new IOException("测试字形必须在左上角有墨迹：" + letter);
        int width = frames[0].getWidth(), height = frames[0].getHeight();
        boolean[] ink = new boolean[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int on = frames[1].getRGB(x, y);
                ink[y * width + x] = distance(on, rgb) <= 35 && distance(on, frames[3].getRGB(x, y)) <= 8
                        && distance(on, frames[0].getRGB(x, y)) > 35 && distance(on, frames[2].getRGB(x, y)) > 35;
            }
        }
        double best = 0;
        for (int scale = 1; scale <= 5; scale++) {
            for (int y = 0; y + glyphHeight * scale <= height; y++) {
                for (int x = 0; x + glyphWidth * scale <= width; x++) {
                    if (!ink[y * width + x]) continue;
                    int overlap = 0, union = inkCount;
                    for (int gy = 0; gy < glyphHeight; gy++) {
                        for (int gx = 0; gx < glyphWidth; gx++) {
                            if (!ink[(y + gy * scale) * width + x + gx * scale]) continue;
                            if (glyph[gy][gx]) overlap++;
                            else union++;
                        }
                    }
                    best = Math.max(best, overlap / (double) union);
                    if (best == 1) return best;
                }
            }
        }
        return best;
    }

    /** 比较同一视角下的标题稳定帧和淡出后的帧，只统计上方标题区的蓝色字形。 */
    static int titlePixels(JsonObject request) throws IOException {
        BufferedImage active = ImageIO.read(file(request.get("active").getAsString()).toFile());
        BufferedImage idle = ImageIO.read(file(request.get("idle").getAsString()).toFile());
        if (active == null || idle == null || active.getWidth() != idle.getWidth()
                || active.getHeight() != idle.getHeight()) throw new IOException("Incomparable title screenshots");
        int ink = 0;
        int width = active.getWidth(), height = active.getHeight();
        for (int y = height * 16 / 100; y < height * 36 / 100; y++) {
            for (int x = width / 4; x < width * 3 / 4; x++) {
                int color = active.getRGB(x, y);
                if (blue(color) - red(color) > 58 && blue(color) - green(color) > 15
                        && distance(color, idle.getRGB(x, y)) > 26) ink++;
            }
        }
        return ink;
    }

    // 前后两轮开关都须可重复，且颜色须朝目标域名色混合；风景动画和聊天文字不计为覆盖层。
    static JsonObject overlayPixels(BufferedImage[] frames, boolean minimap, int rgb) {
        int width = frames[0].getWidth(), height = frames[0].getHeight();
        for (BufferedImage image : frames) {
            if (image.getWidth() != width || image.getHeight() != height) {
                throw new IllegalArgumentException("Resolution changed between captures");
            }
        }
        int fill = 0, edge = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (minimap && ((x > width * .42 && x < width * .58)
                        || (y > height * .45 && y < height * .55))) continue;
                int off = frames[0].getRGB(x, y), on = frames[1].getRGB(x, y);
                if (distance(off, frames[2].getRGB(x, y)) > 6 || distance(on, frames[3].getRGB(x, y)) > 6) continue;
                int dr = red(rgb) - red(off), dg = green(rgb) - green(off), db = blue(rgb) - blue(off);
                int r = red(on) - red(off), g = green(on) - green(off), b = blue(on) - blue(off);
                int norm = dr * dr + dg * dg + db * db;
                if (norm < 1400 || Math.max(Math.max(Math.abs(r), Math.abs(g)), Math.abs(b)) < 8) continue;
                double alpha = (r * dr + g * dg + b * db) / (double) norm;
                if (alpha < .06 || alpha > 1.12 || Math.abs(r - alpha * dr) > 14
                        || Math.abs(g - alpha * dg) > 14 || Math.abs(b - alpha * db) > 14) continue;
                if (alpha < .60) fill++;
                else edge++;
            }
        }
        JsonObject result = new JsonObject();
        result.addProperty("fillPixels", fill);
        result.addProperty("edgePixels", edge);
        result.addProperty("width", width);
        result.addProperty("height", height);
        return result;
    }

    private static int red(int rgb) { return (rgb >> 16) & 255; }
    private static int green(int rgb) { return (rgb >> 8) & 255; }
    private static int blue(int rgb) { return rgb & 255; }
    private static int distance(int a, int b) {
        return Math.max(Math.abs(red(a) - red(b)), Math.max(Math.abs(green(a) - green(b)), Math.abs(blue(a) - blue(b))));
    }
}
