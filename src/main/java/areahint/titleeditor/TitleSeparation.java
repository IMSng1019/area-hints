package areahint.titleeditor;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** 本地截图分析。以高反差且重复出现的边缘颜色定位标题行，再按空列拆出图标与饰线。 */
final class TitleSeparation {
    enum Kind { TEXT, ICON, LINE, PATTERN, BACKING, BACKGROUND }
    static final int LIMIT = 24;
    final BufferedImage image;
    final int width, height;
    final List<Part> parts = new ArrayList<>();
    private final int[] histogram = new int[4096];
    private final int[] palette = new int[4096];

    TitleSeparation(BufferedImage image) {
        this.image = image;
        width = image.getWidth();
        height = image.getHeight();
        analyze(new Rectangle(width / 10, height / 9, width - 2 * (width / 10), Math.max(1, height * 4 / 9)));
    }

    static int distance(int a, int b) {
        int r = Math.abs((a >> 16 & 255) - (b >> 16 & 255));
        int g = Math.abs((a >> 8 & 255) - (b >> 8 & 255));
        return Math.max(r, Math.max(g, Math.abs((a & 255) - (b & 255))));
    }

    private static int bin(int rgb) {
        return (rgb >> 12 & 0xf00) | (rgb >> 8 & 0xf0) | (rgb >> 4 & 15);
    }

    private static int light(int rgb) {
        return Math.max(rgb >> 16 & 255, Math.max(rgb >> 8 & 255, rgb & 255));
    }

    // 在图像内保留原始坐标。重新分析仅在拖框结束后发生，绘制和 HUD 不会重跑识别。
    void analyze(Rectangle box) {
        parts.clear();
        int l = box.x, t = box.y, r = l + box.width, b = t + box.height;
        int[] votes = new int[4096], area = new int[4096], last = new int[4096], lines = new int[4096];
        for (int y = t; y < b; y++) {
            for (int x = l; x < r; x++) {
                int rgb = image.getRGB(x, y), key = bin(rgb);
                area[key]++;
                if (last[key] != y + 1) {
                    last[key] = y + 1;
                    lines[key]++;
                }
                if ((rgb >>> 24) < 80) continue;
                int contrast = Math.max(x == l ? 0 : distance(rgb, image.getRGB(x - 1, y)),
                        y == t ? 0 : distance(rgb, image.getRGB(x, y - 1)));
                if (contrast < 56) continue;
                int weight = light(rgb) >= 170 ? 4 : 1;
                if (Math.abs(x - width / 2) < width / 5) weight *= 2;
                votes[key] += weight;
                palette[key] = rgb;
            }
        }
        // 石砖、天空等大面积色块会同时占据许多行，即使有强边缘也不应吞掉中间的文字。
        int peak = 0;
        for (int i = 0; i < votes.length; i++) {
            if (lines[i] > box.height * .82 && area[i] > box.width * box.height * .04
                    || area[i] > box.width * box.height * .35) votes[i] = 0;
            if (light(palette[i]) >= 170) peak = Math.max(peak, votes[i]);
        }
        boolean[] keep = new boolean[4096];
        int first = 0;
        for (int n = 0; n < 10; n++) {
            int best = -1, score = 0;
            for (int i = 0; i < votes.length; i++) {
                if (peak > 24 && light(palette[i]) < 140) continue;
                if (votes[i] > score) {
                    score = votes[i];
                    best = i;
                }
            }
            if (best < 0 || score < Math.max(6, first / 10)) break;
            if (n == 0) first = score;
            keep[best] = true;
            votes[best] = 0;
        }
        int[] rows = new int[height];
        for (int y = t; y < b; y++) {
            for (int x = l; x < r; x++) if (keep[bin(image.getRGB(x, y))]) rows[y]++;
        }
        int start = -1;
        for (int y = t; y <= b && parts.size() < LIMIT; y++) {
            if (y < b && rows[y] >= Math.max(2, box.width / 180)) {
                if (start == -1) start = y;
            } else if (start >= 0) {
                columns(l, start, r, y, keep);
                start = -1;
            }
        }
        // 没有稳定轮廓时保留整框，仍允许人工拆分、取色、改绑和抠图。
        if (parts.isEmpty()) parts.add(new Part(box, null));
    }

    private void columns(int left, int top, int right, int bottom, boolean[] keep) {
        int start = -1, last = -1, gap = Math.max(4, (bottom - top) * 2 / 3);
        for (int x = left; x <= right && parts.size() < LIMIT; x++) {
            boolean occupied = false;
            if (x < right) for (int y = top; y < bottom; y++) {
                if (keep[bin(image.getRGB(x, y))]) { occupied = true; break; }
            }
            if (occupied) {
                if (start < 0) start = x;
                last = x;
            } else if (start >= 0 && (x == right || x - last > gap)) {
                if ((last - start + 1) * (bottom - top) >= 6)
                    parts.add(new Part(new Rectangle(start, top, last - start + 1, bottom - top), keep));
                start = -1;
            }
        }
    }

    final class Part {
        final Rectangle box;
        final Kind kind;
        final boolean[] foreground;
        int rgb, spacing;
        boolean outline, shadow, blocky, style, raw;
        String text = "";
        TitleProject.Source binding;
        // 对照页打开期间时间轴不变，负数表示插入新层。
        int target = -1;

        Part(Rectangle box, boolean[] keep) {
            this.box = box;
            int l = box.x, t = box.y, w = box.width, h = box.height;
            Arrays.fill(histogram, 0);
            int best = 0;
            for (int y = t; y < t + h; y++) for (int x = l; x < l + w; x++) {
                int c = image.getRGB(x, y), i = bin(c);
                if ((keep == null || keep[i]) && ++histogram[i] > best) {
                    rgb = c;
                    best = histogram[i];
                }
            }
            // 再框选和拆分后沿用已识别的前景候选，避免背景占比变大时黑白颠倒。
            foreground = new boolean[4096];
            if (keep == null) foreground[bin(rgb)] = true;
            else for (int i = 0; i < keep.length; i++) foreground[i] = keep[i] && histogram[i] > 0;
            int gaps = 0, count = 0, previous = -1, step = 0, hard = 0, up = 0, down = 0;
            for (int x = l; x < l + w; x++) {
                boolean on = false;
                for (int y = t; y < t + h; y++) {
                    if (!matches(x, y)) continue;
                    on = true;
                    if (y > 0 && !matches(x, y - 1)) {
                        int next = image.getRGB(x, y - 1);
                        if (distance(next, rgb) > 90) hard++;
                        if (light(next) < 64) up++;
                        step++;
                    }
                    if (y + 1 < height && !matches(x, y + 1) && light(image.getRGB(x, y + 1)) < 85) down++;
                }
                if (on) {
                    if (previous >= 0 && x > previous + 1) { gaps += x - previous - 1; count++; }
                    previous = x;
                }
            }
            spacing = count == 0 ? 0 : gaps / count;
            outline = up > step * .6 && down > step * .6;
            shadow = down > up * 1.25 && down > step * .25;
            blocky = step > 0 && hard > step * .75;
            kind = w >= 5 * h && h <= Math.max(4, height / 80) ? Kind.LINE
                    : best > w * h * .85 && w > h * 2 ? Kind.BACKING
                    : count > 0 || w > h * 2 ? Kind.TEXT
                    : w >= .55 * h && w < h * 1.6 ? Kind.ICON : Kind.PATTERN;
        }

        String color() { return String.format(Locale.ROOT, "#%06X", rgb & 0xffffff); }
        boolean matches(int x, int y) {
            int color = image.getRGB(x, y);
            return foreground[bin(color)] || distance(color, rgb) <= 42;
        }

        // 仅保存确认过的局部，非目标像素清零，避免蒙版下夹带未选择的游戏画面。
        BufferedImage pixels() {
            double ratio = Math.max(1, Math.max(box.width, box.height) / 512.0);
            int w = Math.max(1, (int) Math.round(box.width / ratio)), h = Math.max(1, (int) Math.round(box.height / ratio));
            BufferedImage result = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int sx = box.x + x * box.width / w, sy = box.y + y * box.height / h;
                if (raw || matches(sx, sy)) result.setRGB(x, y, image.getRGB(sx, sy));
            }
            return result;
        }
    }

    void merge(int index) {
        if (index + 1 >= parts.size()) return;
        Part first = parts.get(index), second = parts.remove(index + 1);
        boolean[] colors = first.foreground.clone();
        for (int i = 0; i < colors.length; i++) colors[i] |= second.foreground[i];
        Part merged = new Part(first.box.union(second.box), colors);
        merged.raw = first.raw && second.raw;
        parts.set(index, merged);
    }

    void split(int index, boolean horizontal) {
        Rectangle a = new Rectangle(parts.get(index).box), b = new Rectangle(a);
        if (parts.size() >= LIMIT || (horizontal ? a.height : a.width) < 2) return;
        if (horizontal) { a.height /= 2; b.y += a.height; b.height -= a.height; }
        else { a.width /= 2; b.x += a.width; b.width -= a.width; }
        Part original = parts.get(index);
        Part left = new Part(a, original.foreground), right = new Part(b, original.foreground);
        left.raw = right.raw = original.raw;
        parts.set(index, left);
        parts.add(index + 1, right);
    }

    void crop(Rectangle box) {
        if (parts.size() < LIMIT) {
            Part part = new Part(box, null);
            part.raw = true;
            parts.add(part);
        }
    }
}
