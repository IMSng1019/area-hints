package areahint.titleeditor;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 截图整屏定位。先找高反差笔画，再按颜色分别投影，避免底板将文字、边线和图标粘成一大块。 */
final class TitleLocator {
    private final int width, height;
    private final boolean automatic;
    private final Tone[] tones = new Tone[4096];
    private final List<Candidate> candidates = new ArrayList<>();
    private final int[] count, top, bottom;

    static final class Candidate {
        final Rectangle box;
        final int key;
        final double score;
        final boolean vertical;

        Candidate(Rectangle box, int key, double score, boolean vertical) {
            this.box = box;
            this.key = key;
            this.score = score;
            this.vertical = vertical;
        }
    }

    // 第一遍仅计数。第二遍只收集入选色阶的位置，不给每一种颜色分配一幅截图大小的掩码。
    private static final class Tone {
        final int key;
        int count, edges, start, right, first, last, used;
        int[] pixels;
        double strength;

        Tone(int key, int x, int y) {
            this.key = key;
            start = right = x;
            first = last = y;
        }
    }

    TitleLocator(BufferedImage image, boolean automatic) {
        this.automatic = automatic;
        width = image.getWidth();
        height = image.getHeight();
        count = new int[width];
        top = new int[width];
        bottom = new int[width];
        int[] prev = new int[width], row = new int[width];
        for (int y = 0; y < height; y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            for (int x = 0; x < width; x++) {
                int rgb = row[x];
                if ((rgb >>> 24) < 80) continue;
                int key = TitleSeparation.bin(rgb);
                Tone tone = tones[key];
                if (tone == null) tones[key] = tone = new Tone(key, x, y);
                tone.count++;
                tone.start = Math.min(x, tone.start);
                tone.right = Math.max(x, tone.right);
                tone.last = y;
                int contrast = Math.max(x == 0 ? 0 : TitleSeparation.distance(rgb, row[x - 1]),
                        y == 0 ? 0 : TitleSeparation.distance(rgb, prev[x]));
                if (contrast < 56) continue;
                tone.edges++;
                int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
                int chroma = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
                tone.strength += contrast * (1 + chroma / 160.0);
            }
            int[] swap = row;
            row = prev;
            prev = swap;
        }
        List<Tone> selected = new ArrayList<>();
        for (Tone tone : tones) {
            if (tone == null || tone.count < 6 || tone.edges < 5 || tone.count > width * height / (automatic ? 8 : 2)) continue;
            if (tone.right - tone.start > width * .88 && tone.last - tone.first > height * .68
                    && tone.count > width * height * .04) continue;
            tone.strength /= Math.sqrt(tone.count);
            selected.add(tone);
        }
        selected.sort((a, b) -> Double.compare(b.strength, a.strength));
        int budget = Math.min(1800000, width * height / 2);
        for (int i = 0; i < Math.min(32, selected.size()); i++) {
            Tone t = selected.get(i);
            if (t.count > budget) continue;
            t.pixels = new int[t.count];
            budget -= t.count;
        }
        if (selected.isEmpty()) return;
        for (int y = 0; y < height; y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            for (int x = 0; x < width; x++) {
                if ((row[x] >>> 24) < 80) continue;
                Tone t = tones[TitleSeparation.bin(row[x])];
                if (t.pixels != null) t.pixels[t.used++] = y * width + x;
            }
        }
        for (Tone t : selected) if (t.pixels != null) project(t);
    }

    private void project(Tone t) {
        int span = t.right - t.start + 1;
        boolean vertical = t.last - t.first > span * 1.6 && span <= width / 5;
        int gap = vertical ? Math.max(3, span) : Math.max(2, height / 150);
        int start = 0;
        for (int i = 1; i <= t.used; i++) {
            if (i < t.used && t.pixels[i] / width - t.pixels[i - 1] / width <= gap + 1) continue;
            if (i - start >= 6) columns(t, start, i, vertical);
            start = i;
        }
    }

    private void columns(Tone tone, int from, int to, boolean vertical) {
        int h = (tone.pixels[to - 1] / width - tone.pixels[from] / width) + 1;
        int gap = Math.max(4, vertical ? (tone.right - tone.start) / 3 : h * 5 / 4);
        Arrays.fill(count, 0);
        Arrays.fill(top, height);
        for (int i = from; i < to; i++) {
            int x = tone.pixels[i] % width, y = tone.pixels[i] / width;
            count[x]++;
            top[x] = Math.min(top[x], y);
            bottom[x] = y;
        }
        int start = -1, end = -1, min = height, max = 0, pixels = 0;
        for (int x = tone.start; x <= tone.right + 1; x++) {
            if (x <= tone.right && count[x] > 0) {
                if (start < 0) start = x;
                end = x;
                min = Math.min(min, top[x]);
                max = Math.max(max, bottom[x]);
                pixels += count[x];
            } else if (start >= 0 && (x > tone.right || x - end > gap)) {
                add(tone, new Rectangle(start, min, end - start + 1, max - min + 1), pixels, vertical);
                start = -1;
                min = height;
                max = pixels = 0;
            }
        }
    }

    private void add(Tone t, Rectangle b, int pixels, boolean vertical) {
        int area = b.width * b.height;
        if (pixels < Math.max(6, height / 45) || pixels < area / 22 || automatic && area > width * height / 5) return;
        double cx = b.getCenterX() / width, cy = b.getCenterY() / height;
        // 屏幕边角仍可入选。只排除贴底的快捷栏、小号聊天行、正中心的准星及右上方的大型方形地图。
        if (automatic && (cy > .90 && cx > .23 && cx < .77 && b.height < height * .14
                || b.x < width * .025 && cy > .63 && b.width < width * .46 && b.height < height * .04
                || Math.abs(cx - .5) < .006 && Math.abs(cy - .5) < .006 && b.width + b.height < height * .065
                || cx > .8 && cy < .22 && b.width > width * .08 && Math.abs(b.width - b.height) <= b.width * .25))
            return;
        double score = t.strength * Math.sqrt(pixels / (double) t.count);
        // 阴影往往只有一列像素露在笔画外侧，不能因边缘占比过高而盖过真正的字形。
        score *= Math.min(1, pixels * 4.0 / area);
        if (pixels > area * .83 && b.height > height / 60) score *= .40;
        if (b.height > height * .12 && b.width > b.height / 2 && b.width < 3 * b.height) score *= .3;
        candidates.add(new Candidate(b, t.key, score, vertical && b.height > b.width * 1.6));
    }

    List<Candidate> locate() {
        candidates.sort((a, b) -> Double.compare(b.score, a.score));
        List<Candidate> kept = new ArrayList<>();
        if (candidates.isEmpty()) return kept;
        Candidate strongest = candidates.get(0);
        Rectangle around = new Rectangle(strongest.box);
        around.grow(height / 9, height / 9);
        for (Candidate next : candidates) {
            if (kept.size() >= TitleSeparation.LIMIT || next.score < strongest.score / 16) break;
            // 优先保留标题附近的图标、细线和小字。孤立的弱边缘通常是远景、持物或 HUD。
            if (next.score < strongest.score / 4 && !around.intersects(next.box)) continue;
            boolean duplicate = false;
            for (Candidate previous : kept) {
                Rectangle overlap = next.box.intersection(previous.box);
                if (!overlap.isEmpty() && overlap.width * overlap.height > .56 *
                        Math.max(next.box.width * next.box.height, previous.box.width * previous.box.height)) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) kept.add(next);
        }
        kept.sort((a, b) -> a.box.y == b.box.y ? Integer.compare(a.box.x, b.box.x) : Integer.compare(a.box.y, b.box.y));
        return kept;
    }
}
