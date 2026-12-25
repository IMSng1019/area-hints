package areahint.titleeditor;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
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
    private final ArrayDeque<List<Part>> history = new ArrayDeque<>();

    TitleSeparation(BufferedImage image) {
        this.image = image;
        width = image.getWidth();
        height = image.getHeight();
        locate(new Rectangle(0, 0, width, height), true);
    }

    static int distance(int a, int b) {
        int r = Math.abs((a >> 16 & 255) - (b >> 16 & 255));
        int g = Math.abs((a >> 8 & 255) - (b >> 8 & 255));
        return Math.max(r, Math.max(g, Math.abs((a & 255) - (b & 255))));
    }

    static int bin(int rgb) {
        return (rgb >> 12 & 0xf00) | (rgb >> 8 & 0xf0) | (rgb >> 4 & 15);
    }

    private static int light(int rgb) {
        return Math.max(rgb >> 16 & 255, Math.max(rgb >> 8 & 255, rgb & 255));
    }

    // 结构操作替换候选对象，历史里只保留原候选列表，不复制整张截图。
    private void record() {
        if (history.size() == 12) history.removeFirst();
        List<Part> before = new ArrayList<>();
        for (Part part : parts) before.add(new Part(part));
        history.addLast(before);
    }

    boolean canUndo() { return !history.isEmpty(); }

    void undo() {
        if (history.isEmpty()) return;
        parts.clear();
        parts.addAll(history.removeLast());
    }

    private void locate(Rectangle region, boolean automatic) {
        BufferedImage area = image.getSubimage(region.x, region.y, region.width, region.height);
        for (TitleLocator.Candidate candidate : new TitleLocator(area, automatic).locate()) {
            boolean[] keep = new boolean[4096];
            keep[candidate.key] = true;
            candidate.box.translate(region.x, region.y);
            Part part = new Part(candidate.box, keep, candidate.vertical);
            part.score = candidate.score;
            parts.add(part);
        }
        // 容纳文字的整片底色单独作为底纹，不把它与上面的字合并成一层。
        for (Part p : parts) {
            for (Part child : parts) {
                if (p != child && p.kind != Kind.ICON && child.kind == Kind.TEXT && p.box.contains(child.box)
                        && p.box.width * p.box.height > 1.5 * child.box.width * child.box.height) {
                    p.kind = Kind.BACKING;
                    break;
                }
            }
        }
        parts.sort((a, b) -> Boolean.compare(b.kind == Kind.TEXT, a.kind == Kind.TEXT));
        if (parts.isEmpty()) {
            if (!automatic) parts.add(new Part(region, null));
            return;
        }
        Part main = parts.get(0);
        for (Part p : parts) if (p.kind == Kind.TEXT && p.score > main.score) main = p;
        for (Part p : parts) {
            p.subtitle = p != main && p.kind == Kind.TEXT && p.size <= main.size && (main.vertical
                    ? p.box.x > main.box.x && Math.abs(p.box.getCenterY() - main.box.getCenterY()) < main.box.height
                    : p.box.y > main.box.y && Math.abs(p.box.getCenterX() - main.box.getCenterX()) < main.box.width);
        }
    }

    // 重框后只向重叠度足够的候选传递文字绑定。图片选区只要变化就必须重新确认。
    void analyze(Rectangle box) {
        record();
        parts.clear();
        locate(box, false);
        for (Part old : history.getLast()) {
            if (old.binding == TitleProject.Source.IMAGE || !old.edited()) continue;
            Part match = null;
            double best = .3;
            for (Part candidate : parts) {
                if (candidate.edited()) continue;
                Rectangle overlap = old.box.intersection(candidate.box);
                if (overlap.isEmpty()) continue;
                double area = overlap.width * overlap.height;
                double score = area / (old.box.width * old.box.height + candidate.box.width * candidate.box.height - area);
                if (score > best) {
                    best = score;
                    match = candidate;
                }
            }
            if (match != null) match.inherit(old);
        }
    }

    final class Part {
        final Rectangle box;
        Kind kind;
        final boolean[] foreground;
        int rgb, spacing, size, x, y, outline;
        double score;
        boolean shadow, blocky, style, raw, vertical, subtitle, corrected;
        String text = "", ink, font;
        TitleProject.Source binding;
        // 对照页打开期间时间轴不变，负数表示插入新层。
        int target = -1;

        Part(Rectangle box, boolean[] keep) {
            this(box, keep, false);
        }

        // 截图、边界和前景掩码不变，候选上的文字、目标层和校正参数必须各自独立。
        Part(Part original) {
            box = original.box;
            kind = original.kind;
            foreground = original.foreground;
            rgb = original.rgb;
            blocky = original.blocky;
            raw = original.raw;
            subtitle = original.subtitle;
            score = original.score;
            copySettings(original);
        }

        Part(Rectangle box, boolean[] keep, boolean vertical) {
            this.vertical = vertical;
            this.box = box;
            this.x = (int) Math.round(box.getCenterX());
            this.y = box.y;
            size = vertical ? box.width : box.height;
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
            int gaps = 0, count = 0, previous = -1, step = 0, hard = 0, up = 0, down = 0, ends = 0;
            boolean[] rows = vertical ? new boolean[h] : null;
            for (int x = l; x < l + w; x++) {
                int occupied = 0;
                for (int y = t; y < t + h; y++) {
                    if (!matches(x, y)) continue;
                    occupied++;
                    if (vertical) rows[y - t] = true;
                    if (y > 0 && !matches(x, y - 1)) {
                        int next = image.getRGB(x, y - 1);
                        if (distance(next, rgb) > 90) hard++;
                        if (light(next) < 64) up++;
                        step++;
                    }
                    if (y + 1 < height && !matches(x, y + 1) && light(image.getRGB(x, y + 1)) < 85) down++;
                }
                if ((x == l || x == l + w - 1) && occupied >= h * .9) ends++;
                if (!vertical && occupied > 0) {
                    if (previous >= 0 && x > previous + 1) { gaps += x - previous - 1; count++; }
                    previous = x;
                }
            }
            if (vertical) for (int y = 0; y < h; y++) {
                if (!rows[y]) continue;
                if (previous >= 0 && y > previous + 1) { gaps += y - previous - 1; count++; }
                previous = y;
            }
            spacing = count == 0 ? 0 : gaps / count;
            outline = up > step * .6 && down > step * .6 ? 1 : 0;
            shadow = down > up * 1.25 && down > step * .25;
            blocky = step > 0 && hard > step * .75;
            ink = color();
            kind = Math.max(w, h) >= 5 * Math.min(w, h) && Math.min(w, h) <= Math.max(4, height / 80) ? Kind.LINE
                    : best > w * h * .78 && Math.max(w, h) > 2 * Math.min(w, h) ? Kind.BACKING
                    : !vertical && w > h * 4 && count < 2 && h < height / 25 ? Kind.PATTERN
                    : vertical || count > 0 || w > h * 2 || ends == 2 && best < w * h * .65 ? Kind.TEXT
                    : w >= .55 * h && w < h * 1.6 ? Kind.ICON : Kind.PATTERN;
        }

        boolean edited() { return binding != null || !text.isEmpty() || style || corrected; }

        void inherit(Part original) {
            if (original.binding == TitleProject.Source.IMAGE) return;
            if (original.corrected) copySettings(original);
            else copyBinding(original);
        }

        private void copyBinding(Part original) {
            binding = original.binding;
            target = original.target;
            text = original.text;
            style = original.style;
        }

        private void copySettings(Part original) {
            copyBinding(original);
            corrected = original.corrected;
            x = original.x;
            y = original.y;
            size = original.size;
            spacing = original.spacing;
            outline = original.outline;
            shadow = original.shadow;
            ink = original.ink;
            font = original.font;
            vertical = original.vertical;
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
        record();
        Part first = parts.get(index), second = parts.remove(index + 1);
        boolean[] colors = first.foreground.clone();
        for (int i = 0; i < colors.length; i++) colors[i] |= second.foreground[i];
        Part merged = new Part(first.box.union(second.box), colors);
        merged.raw = first.raw && second.raw;
        merged.inherit(first.edited() ? first : second);
        parts.set(index, merged);
    }

    void split(int index, boolean horizontal) {
        Rectangle a = new Rectangle(parts.get(index).box), b = new Rectangle(a);
        if (parts.size() >= LIMIT || (horizontal ? a.height : a.width) < 2) return;
        record();
        if (horizontal) { a.height /= 2; b.y += a.height; b.height -= a.height; }
        else { a.width /= 2; b.x += a.width; b.width -= a.width; }
        Part original = parts.get(index);
        Part left = new Part(a, original.foreground), right = new Part(b, original.foreground);
        left.raw = right.raw = original.raw;
        left.inherit(original);
        parts.set(index, left);
        parts.add(index + 1, right);
    }

    void crop(Rectangle box) {
        if (parts.size() < LIMIT) {
            record();
            Part part = new Part(box, null);
            part.raw = true;
            parts.add(part);
        }
    }
}
