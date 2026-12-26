package areahint.titleeditor;

import areahint.titleeditor.TitleArtwork.Plane;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.function.Function;

/** 画布和播放使用同一套整数像素合成。所有修改都在临时数组上完成，素材库的原图只读。 */
final class TitlePaintComposite {
    final int width, height;
    private final Function<String, BufferedImage> lookup;

    TitlePaintComposite(TitleArtwork art, Function<String, BufferedImage> lookup) {
        width = art.width;
        height = art.height;
        this.lookup = lookup;
    }

    BufferedImage image(int[] pixels) {
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        result.setRGB(0, 0, width, height, pixels, 0, width);
        return result;
    }

    // 即使替换为不同分辨率的源文件，笔迹、蒙版与图层的坐标系仍由原稿决定。
    int[] read(String id, int empty) {
        int[] pixels = new int[width * height];
        BufferedImage source = id.isEmpty() ? null : lookup.apply(id);
        if (source == null) {
            if (empty != 0 && id.isEmpty()) Arrays.fill(pixels, empty);
        } else if (source.getWidth() == width && source.getHeight() == height) {
            source.getRGB(0, 0, width, height, pixels, 0, width);
        } else {
            for (int y = 0; y < height; y++) {
                int sy = (2 * y + 1) * source.getHeight() / (height * 2);
                for (int x = 0; x < width; x++) {
                    int sx = (2 * x + 1) * source.getWidth() / (width * 2);
                    pixels[y * width + x] = source.getRGB(sx, sy);
                }
            }
        }
        return pixels;
    }

    // 与 Mapping.source 互逆。控制柄、路径运动和原稿像素用相同的镜像、透视、旋转顺序。
    static double target(Plane plane, int width, int height, double x, double y, boolean vertical) {
        double u = (x - (width - 1) * .5) * (plane.flipX ? -1 : 1);
        double v = (y - (height - 1) * .5) * (plane.flipY ? -1 : 1);
        u *= (1 + v * plane.perspective / (50.0 * height)) * plane.scaleX / 100;
        v *= plane.scaleY / 100.0;
        double angle = Math.toRadians(plane.rotation);
        return vertical ? plane.y + (height - 1) * .5 + u * Math.sin(angle) + v * Math.cos(angle)
                : plane.x + (width - 1) * .5 + u * Math.cos(angle) - v * Math.sin(angle);
    }

    // 逆变换同时用于绘图采样和鼠标命中，先按像素中心定位，再做最近邻采样。
    final class Mapping {
        private final Plane plane;
        private final double cos, sin;
        private final boolean identity;

        Mapping(Plane plane) {
            this.plane = plane;
            cos = Math.cos(Math.toRadians(plane.rotation));
            sin = Math.sin(Math.toRadians(plane.rotation));
            identity = plane.x == 0 && plane.y == 0 && plane.rotation == 0 && plane.perspective == 0
                    && plane.scaleX == 100 && plane.scaleY == 100 && !plane.flipX && !plane.flipY;
        }

        int source(int x, int y) {
            if (x < 0 || y < 0 || x >= width || y >= height) return -1;
            if (identity) return y * width + x;
            double dx = x - plane.x - (width - 1) * .5;
            double dy = y - plane.y - (height - 1) * .5;
            double v = (dy * cos - dx * sin) * 100 / plane.scaleY;
            double u = (dx * cos + dy * sin) * 100 / plane.scaleX;
            // 单点透视保持上下边界固定，使上沿或下沿随纵深变窄。
            double depth = 1 + v * plane.perspective / (50.0 * height);
            if (depth <= 0) return -1;
            int ix = (int) Math.floor(width * .5 + (plane.flipX ? -u : u) / depth);
            int iy = (int) Math.floor(height * .5 + (plane.flipY ? -v : v));
            return ix < 0 || iy < 0 || ix >= width || iy >= height ? -1 : iy * width + ix;
        }
    }

    static int alpha(int argb, int factor) {
        int a = ((argb >>> 24) * factor + 127) / 255;
        return a == 0 ? 0 : a << 24 | argb & 0xffffff;
    }

    static int mix(int a, int b, int weight) {
        int result = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int v = ((a >>> shift & 255) * (255 - weight) + (b >>> shift & 255) * weight + 127) / 255;
            result |= v << shift;
        }
        return result;
    }

    static int over(int bottom, int top, int blend) {
        int a = top >>> 24, b = bottom >>> 24;
        if (a == 0) return bottom;
        if (b == 0 || a == 255 && blend == 0) return top;
        int sum = a * 255 + (255 - a) * b;
        int result = ((sum + 127) / 255) << 24;
        for (int shift = 0; shift < 24; shift += 8) {
            int under = bottom >>> shift & 255, above = top >>> shift & 255, value = above;
            switch (blend) {
                case 1: value = (under * above + 127) / 255; break;
                case 2: value = 255 - ((255 - above) * (255 - under) + 127) / 255; break;
                case 3:
                    value = under < 128 ? (2 * under * above + 127) / 255
                            : 255 - (2 * (255 - above) * (255 - under) + 127) / 255;
                    break;
            }
            int combined = under * b * (255 - a) + above * a * (255 - b) + value * a * b;
            result |= (combined + sum / 2) / sum << shift;
        }
        return result;
    }

    private static int tone(int value, Plane p) {
        if (p.brightness == 0 && p.contrast == 0) return value;
        int result = value & 0xff000000;
        for (int shift = 0; shift < 24; shift += 8) {
            int v = (value >>> shift & 255) - 128;
            int n = 128 + (v * (100 + p.contrast) + p.brightness * 255) / 100;
            result |= Math.min(255, Math.max(0, n)) << shift;
        }
        return result;
    }

    // 在预乘空间做两个方向的滑动平均，避免透明区的 RGB 产生黑边。
    private int[] average(int[] src, int radius, boolean vertical) {
        int[] result = new int[src.length];
        int count = vertical ? height : width, lines = vertical ? width : height;
        int step = vertical ? width : 1;
        for (int row = 0; row < lines; row++) {
            int base = vertical ? row : row * width;
            int a = 0, r = 0, g = 0, b = 0;
            for (int i = -radius; i < count; i++) {
                int add = i + radius < count ? src[base + (i + radius) * step] : 0;
                int remove = i > radius ? src[base + (i - radius - 1) * step] : 0;
                int u = add >>> 24, v = remove >>> 24;
                a += u - v;
                r += u * (add >>> 16 & 255) - v * (remove >>> 16 & 255);
                g += u * (add >>> 8 & 255) - v * (remove >>> 8 & 255);
                b += u * (add & 255) - v * (remove & 255);
                if (i < 0 || a == 0) continue;
                int n = Math.min(count - 1, i + radius) - Math.max(0, i - radius) + 1;
                int coverage = (a + n / 2) / n;
                if (coverage > 0) result[base + i * step] = coverage << 24 | r / a << 16 | g / a << 8 | b / a;
            }
        }
        return result;
    }

    private int[] blur(int[] src, int radius) {
        return radius > 0 ? average(average(src, radius, false), radius, true) : src;
    }

    int[] raw(Plane plane) {
        return marks(plane, read(plane.source, 0));
    }

    // 只在同种路径之间做布尔运算，底图与像素笔迹始终独立，抗锯齿边缘按实际覆盖率合成。
    private int[] paths(Plane plane, TitlePath.Mode mode) {
        int[] result = null;
        for (int n = 0; n < plane.count(); n++) {
            TitlePath current = plane.path(n);
            if (current.hidden || current.mode != mode) continue;
            int[] source = current.raster(width, height);
            if (result == null) { result = source; continue; }
            for (int i = 0; i < result.length; i++) {
                int a = result[i], b = source[i];
                switch (current.operation) {
                    case ADD: result[i] = over(a, b, 0); break;
                    case SUBTRACT: result[i] = alpha(a, 255 - (b >>> 24)); break;
                    case INTERSECT: result[i] = alpha(a, b >>> 24); break;
                    case EXCLUDE: result[i] = exclude(a, b); break;
                }
            }
        }
        return result;
    }

    private static int exclude(int a, int b) {
        int left = (a >>> 24) * (255 - (b >>> 24)), right = (b >>> 24) * (255 - (a >>> 24));
        int sum = left + right;
        if (sum == 0) return 0;
        int result = (sum + 127) / 255 << 24;
        for (int i = 0; i <= 16; i += 8) {
            result |= (((a >>> i & 255) * left + (b >>> i & 255) * right + sum / 2) / sum) << i;
        }
        return result;
    }

    int[] marks(Plane plane, int[] pixels) {
        int[] path = paths(plane, TitlePath.Mode.DRAW);
        if (path != null) {
            for (int i = 0; i < pixels.length; i++) pixels[i] = over(pixels[i], path[i], 0);
        }
        if (!plane.ink.isEmpty()) {
            int[] ink = read(plane.ink, 0);
            for (int i = 0; i < pixels.length; i++) pixels[i] = over(pixels[i], ink[i], 0);
        }
        return pixels;
    }

    int[] mask(Plane plane) {
        int[] pixels = plane.mask.isEmpty() ? null : read(plane.mask, -1);
        int[] shape = paths(plane, TitlePath.Mode.MASK);
        if (shape == null) return pixels;
        if (pixels != null) {
            for (int i = 0; i < shape.length; i++) shape[i] = alpha(shape[i], coverage(pixels[i]));
        }
        return shape;
    }

    private int[] stylize(Plane plane, int[] pixels) {
        if (plane.outline == 0 && plane.shadow == 0) return pixels;
        int[] stroke = plane.outline > 0 ? blur(pixels, plane.outline) : null;
        int[] result = new int[pixels.length];
        int d = plane.shadow;
        for (int i = 0; i < pixels.length; i++) {
            int behind = 0;
            if (d > 0 && i % width >= d && i / width >= d)
                behind = ((pixels[i - d * (width + 1)] >>> 24) * 3 / 5) << 24;
            if (stroke != null && (stroke[i] >>> 24) > 0) behind = 0xff11141b;
            result[i] = over(behind, pixels[i], 0);
        }
        return result;
    }

    // 白色蒙版显示、黑色隐藏，透明区也隐藏。找不到蒙版时不能意外暴露被遮挡的原始内容。
    static int coverage(int mask) { return ((mask >>> 24) * (mask & 255) + 127) / 255; }

    int[] composite(TitleArtwork art, int frame) {
        int[] output = new int[width * height];
        int[] base = null;
        for (Plane plane : art.layers) {
            if (plane.hidden || plane.frame != -1 && plane.frame != frame) {
                if (!plane.clip && !plane.adjustment) base = null;
                continue;
            }
            Mapping map = new Mapping(plane);
            int[] mask = mask(plane);
            int opacity = (plane.opacity * 255 + 50) / 100;
            if (plane.adjustment) {
                int[] filtered = blur(output, plane.blur);
                for (int i = 0; i < output.length; i++) {
                    int j = map.source(i % width, i / width);
                    if (j < 0) continue;
                    int weight = mask == null ? opacity : opacity * coverage(mask[j]) / 255;
                    if (plane.clip) weight = base == null ? 0 : weight * (base[i] >>> 24) / 255;
                    output[i] = mix(output[i], tone(filtered[i], plane), weight);
                }
                continue;
            }
            int[] source = raw(plane);
            int[] transformed = new int[source.length];
            for (int i = 0; i < source.length; i++) {
                int j = map.source(i % width, i / width);
                if (j < 0 || (source[j] >>> 24) == 0) continue;
                int value = tone(source[j], plane);
                transformed[i] = mask == null ? value : alpha(value, coverage(mask[j]));
            }
            int[] top = stylize(plane, blur(transformed, plane.blur));
            for (int i = 0; i < output.length; i++) {
                if ((top[i] >>> 24) == 0) continue;
                int weight = plane.clip ? (base == null ? 0 : opacity * (base[i] >>> 24) / 255) : opacity;
                top[i] = alpha(top[i], weight);
                output[i] = over(output[i], top[i], plane.blend);
            }
            if (!plane.clip) base = top;
        }
        return output;
    }
}
