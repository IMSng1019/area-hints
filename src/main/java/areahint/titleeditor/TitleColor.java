package areahint.titleeditor;

import java.awt.Color;
import java.util.Locale;

/** 调色时保留连续的 HSV 值。仅在输出到文字或原稿时转换到 8 位通道。 */
final class TitleColor {
    static final int[] PALETTE = {
            0xff111827, 0xff475569, 0xffb6c6da, 0xffffffff, 0xff8b4819, 0xffd98637, 0xffffce57, 0xffffefa3,
            0xffeb4050, 0xffff8c91, 0xffa477ff, 0xff4c6de0, 0xff4bb8ff, 0xff67e5c4, 0xff208469, 0xff8ecb40
    };
    static final int H = 0, S = 1, V = 2, R = 3, G = 4, B = 5, A = 6;
    float hue, saturation, brightness;
    int argb;

    TitleColor(int color) { rgb(color); }
    TitleColor(TitleColor other) {
        hue = other.hue;
        saturation = other.saturation;
        brightness = other.brightness;
        argb = other.argb;
    }

    static String hex(int argb, boolean alpha) {
        return String.format(Locale.ROOT, alpha ? "#%08X" : "#%06X", alpha ? argb : argb & 0xffffff);
    }

    // RGB 三通道独立插值。弹性曲线可越过端点，逐通道裁到显示范围，不能跨位进位。
    static int mix(int a, int b, double progress) {
        int result = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int from = a >>> shift & 255, to = b >>> shift & 255;
            int value = (int) Math.round(from + (to - from) * progress);
            result |= Math.max(0, Math.min(255, value)) << shift;
        }
        return result;
    }

    static String rgb(int rgb, boolean uppercase) {
        String code = "#" + Integer.toHexString((rgb & 0xffffff) | 0x1000000).substring(1);
        return uppercase ? code.toUpperCase(Locale.ROOT) : code;
    }

    static int parse(String raw, boolean alpha) {
        String hex = raw.startsWith("#") ? raw.substring(1) : raw;
        if (hex.length() != 6 && !(alpha && hex.length() == 8) || !hex.matches("[0-9a-fA-F]+"))
            throw new IllegalArgumentException();
        return (int) Long.parseLong(hex, 16) | (hex.length() == 6 ? 0xff000000 : 0);
    }

    // 动态闪烁色在没有固定 RGB 的情况下保持继承，只有明确选色才写入覆盖。
    static int display(String value) {
        if (value == null || value.isEmpty()) return -1;
        try { return parse(value, false); }
        catch (IllegalArgumentException dynamic) { return -1; }
    }

    void rgb(int color) {
        argb = color;
        float[] hsb = Color.RGBtoHSB(component(R), component(G), component(B), null);
        if (hsb[1] > 0) hue = hsb[0];
        if (hsb[2] > 0) saturation = hsb[1];
        brightness = hsb[2];
    }

    void hsv(float h, float s, float v) {
        hue = h;
        saturation = s;
        brightness = v;
        argb = argb & 0xff000000 | Color.HSBtoRGB(h, s, v) & 0xffffff;
    }

    static int max(int channel) { return channel == H ? 360 : channel <= V ? 100 : 255; }
    private static int shift(int channel) { return channel == A ? 24 : (B - channel) * 8; }

    int component(int channel) {
        switch (channel) {
            case H: return Math.round(hue * 360);
            case S: return Math.round(saturation * 100);
            case V: return Math.round(brightness * 100);
            default: return argb >>> shift(channel) & 255;
        }
    }

    void component(int channel, int value) {
        if (value < 0 || value > max(channel)) throw new IllegalArgumentException();
        switch (channel) {
            case H: hsv(value / 360f, saturation, brightness); break;
            case S: hsv(hue, value / 100f, brightness); break;
            case V: hsv(hue, saturation, value / 100f); break;
            case A: argb = argb & 0xffffff | value << 24; break;
            default: rgb(argb & ~(255 << shift(channel)) | value << shift(channel));
        }
    }
}
