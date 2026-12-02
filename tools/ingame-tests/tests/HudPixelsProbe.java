package areahint.testdriver;

import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;

/** 给真正的像素测量器送入同尺寸参考帧，并分别注入常见视觉回归。 */
public final class HudPixelsProbe {
    private static void glyphs(BufferedImage frame, int count, int scale, int x, int y, int rgb, boolean missing) {
        for (int i = 0; i < count; i++) {
            if (missing && i == 2) continue;
            int left = x + i * 6 * scale;
            for (int dy = 0; dy < 7 * scale; dy++) {
                for (int dx = 0; dx < 5 * scale; dx++) {
                    if (dx >= scale && dx < 4 * scale && dy / scale != 3) continue;
                    int px = left + dx;
                    if (px >= 0 && px < frame.getWidth()) frame.setRGB(px, y + dy, rgb);
                }
            }
        }
    }

    private static JsonObject measure(String variant) {
        BufferedImage[] frames = new BufferedImage[4];
        for (int i = 0; i < 4; i++) {
            frames[i] = new BufferedImage(960, 540, BufferedImage.TYPE_INT_RGB);
            if (i >= 2 && !variant.equals("stuck")) continue;
            int y = variant.equals("center-screen") ? 245 : 134;
            int x = variant.equals("clipped") ? -3 : 426;
            if (variant.equals("right")) x += 39;
            int scale = variant.equals("size") ? 2 : 3;
            glyphs(frames[i], 6, scale, x, y, 0x55FFFF, variant.equals("missing"));
            if (variant.equals("occluded")) {
                for (int dx = 0; dx < 5 * scale; dx++)
                    for (int dy = 0; dy < 3 * scale; dy++) frames[i].setRGB(x + 12 * scale + dx, y + dy, 0);
            }
            glyphs(frames[i], 4, 2, 456, variant.equals("overlap") ? y + 6 : y + 36, 0xFF55FF, false);
            glyphs(frames[i], 2, 2, 468, y + 58, 0xFF55FF, false);
        }
        return HudVisual.measure(frames);
    }

    public static void main(String[] args) {
        JsonObject results = new JsonObject();
        for (String key : new String[]{"reference", "center-screen", "right", "clipped", "size", "missing", "occluded", "overlap", "stuck"}) {
            results.add(key, measure(key));
        }
        System.out.println(results);
    }
}
