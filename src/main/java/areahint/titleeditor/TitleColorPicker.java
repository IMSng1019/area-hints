package areahint.titleeditor;

import areahint.titleeditor.TitleEditorPanel.Canvas;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntBinaryOperator;

import static areahint.titleeditor.TitleColor.*;
import static areahint.titleeditor.TitleEditorPanel.*;

/** 共用调色器。底层继续按真实草稿绘制，弹窗独占输入，取消时恢复包括继承关系在内的原值。 */
final class TitleColorPicker {
    private static final String[] CHANNEL = {"h", "s", "v", "r", "g", "b", "a", "hex"};
    private static final String[] LABEL = {"H", "S", "V", "R", "G", "B", "A"};
    private static final int HEX = 7;
    private final TitleEditorPanel panel;
    private final List<Integer> recent = new ArrayList<>(), project = new ArrayList<>();
    private String label;
    private boolean alpha, changed, sampling, expanded;
    private int original, projectOffset;
    private TitleColor color;
    private TitleInput field;
    TitleSwatches favorites = new TitleSwatches(null);
    private int favoriteOffset;
    private String error;
    private int channel;
    private IntConsumer preview;
    private Runnable reset, commit;
    private IntBinaryOperator sampler;
    private int left, top, width, height;
    private int mx, my;

    TitleColorPicker(TitleEditorPanel panel) { this.panel = panel; }
    boolean active() { return preview != null; }
    boolean sampling() { return sampling; }
    private String t(String id) { return panel.t(id); }

    void swatch(Canvas c, String id, String title, int x, int y, int w, int h, int value, boolean withAlpha,
                IntConsumer update, Runnable restore) {
        swatch(c, id, title, x, y, w, h, value, withAlpha, update, restore, null);
    }

    void swatch(Canvas c, String id, String title, int x, int y, int w, int h, int value, boolean withAlpha,
                IntConsumer update, Runnable restore, Runnable confirm) {
        chip(c, x, y, w, h, value, hover(x, y, w, h));
        panel.region("swatch_" + id, x, y, w, h, () -> open(title, value, withAlpha, update, restore, confirm));
        if (hover(x, y, w, h)) panel.hint(t("picker") + " · " + title + "  " + hex(value, withAlpha));
    }

    void pointer(int x, int y) {
        mx = x;
        my = y;
        sampler = null;
    }

    void source(int x, int y, int w, int h, IntBinaryOperator read) {
        if (!active() || w <= 0 || h <= 0) return;
        left = x;
        top = y;
        width = w;
        height = h;
        sampler = read;
    }

    void open(String title, int value, boolean withAlpha, IntConsumer update, Runnable restore, Runnable confirm) {
        panel.pauseProject();
        label = title;
        error = null;
        favoriteOffset = 0;
        alpha = withAlpha;
        original = value;
        color = new TitleColor(value);
        preview = update;
        reset = restore;
        commit = confirm;
        field = null;
        channel = HEX;
        expanded = sampling = changed = false;
        // 只在打开时收集实际使用的固定色，不逐帧遍历工程，也不解析素材文件。
        project.clear();
        projectOffset = 0;
        panel.draft().project().eachLayer(layer -> {
            if (layer.color != null) addProject(display(layer.color));
            for (TitleGradient.Stop stop : layer.format.ramp.stops) addProject(stop.argb);
            if (!layer.format.gradient.isEmpty()) addProject(display(layer.format.gradient));
            if (layer.format.background > 0 || layer.format.outline > 0) addProject(display(layer.format.ink));
            for (TitleTimeline.Clip clip : layer.clips) {
                if (!clip.animation.colors() || project.size() >= 128) continue;
                for (TitleAnimation.Property property : TitleAnimation.Property.values()) {
                    if (property.color()) for (TitleAnimation.Key key : clip.animation.channel(property))
                        addProject(0xff000000 | (int) key.value);
                }
            }
            if (layer.art != null) for (TitleArtwork.Plane plane : layer.art.layers) {
                for (int i = 0; i < plane.count(); i++) {
                    TitlePath path = plane.path(i);
                    if (path.mode != TitlePath.Mode.DRAW) continue;
                    if (path.fill) addProject(path.color);
                    if (path.gradient) addProject(path.end);
                    for (TitleGradient.Stop stop : path.ramp.stops) addProject(stop.argb);
                    if (path.size > 0) addProject(path.stroke);
                }
            }
        });
    }

    private void addProject(int value) {
        int rgb = alpha ? value : value | 0xff000000;
        if (project.size() < 128 && !project.contains(rgb)) project.add(rgb);
    }

    void remember(int value) {
        recent.remove(Integer.valueOf(value));
        recent.add(0, value);
        if (recent.size() > 8) recent.remove(8);
    }

    private void close(boolean accept) {
        if (accept && field != null && field.invalid) return;
        if (!accept) reset.run();
        else {
            if (changed) remember(color.argb);
            if (commit != null) commit.run();
        }
        field = null;
        sampling = false;
        preview = null;
        reset = commit = null;
        sampler = null;
        panel.endPicker();
    }

    private void apply() {
        error = null;
        changed = true;
        preview.accept(color.argb);
    }

    private void select(int value) {
        field = null;
        color.rgb(alpha ? value : value | 0xff000000);
        apply();
    }

    private void revert() {
        field = null;
        color = new TitleColor(original);
        changed = false;
        reset.run();
    }

    private String raw(int index) {
        return index == HEX ? hex(color.argb, alpha) : String.valueOf(color.component(index));
    }

    private void focus(int index) {
        channel = index;
        TitleColor start = new TitleColor(color);
        String initial = raw(index);
        boolean touched = changed;
        field = new TitleInput("picker_" + CHANNEL[index], initial, index == HEX ? 9 : 3, value -> {
            color = new TitleColor(start);
            if (value.equals(initial)) {
                if (touched) apply();
                else { changed = false; reset.run(); }
                return;
            }
            if (index == HEX) color.rgb(parse(value, alpha));
            else color.component(index, Integer.parseInt(value));
            apply();
        });
    }

    private void adjust(int index, int delta) {
        field = null;
        color.component(index, Math.max(0, Math.min(max(index), color.component(index) + delta)));
        apply();
    }

    boolean key(int key, boolean ctrl, boolean shift) {
        if (expanded) {
            if (key == 256 || key == 257 || key == 335) expanded = false;
        } else if (key == 256) {
            if (sampling) sampling = false;
            else close(false);
        } else if (sampling) return true;
        else if (key == 258) {
            if (field == null || !field.invalid) {
                int next = channel;
                do { next = Math.floorMod(next + (shift ? -1 : 1), CHANNEL.length); } while (!alpha && next == A);
                focus(next);
            }
        } else if (field != null) {
            if (key == 257 || key == 335) {
                if (!field.invalid) field = null;
            } else if ((key == 264 || key == 265) && channel != HEX) {
                adjust(channel, (key == 265 ? 1 : -1) * (shift ? 10 : 1));
                focus(channel);
            } else field.key(panel, key, ctrl, shift);
        } else if (ctrl && key == 67) panel.copy(raw(HEX));
        else if (ctrl && key == 86) {
            focus(HEX);
            field.key(panel, key, true, false);
            if (!field.invalid) field = null;
        } else if (key == 257 || key == 335) close(true);
        else if (key == 73 && sampler != null) sampling = true;
        return true;
    }

    boolean type(int cp) { return !sampling && field != null && field.type(cp); }
    boolean wheel(String id, int delta) {
        if (field != null && field.invalid || sampling) return true;
        for (int i = H; i <= A; i++) {
            if (id.equals("picker_" + CHANNEL[i]) || i == H && id.equals("picker_hue")) {
                adjust(i, delta);
                break;
            }
        }
        return true;
    }

    boolean press(String id) {
        if (field != null && field.invalid && ("picker_ok".equals(id) || "picker_star".equals(id)
                || "picker_preview".equals(id))) return false;
        field = null;
        return true;
    }

    private boolean hover(int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static void chip(Canvas c, int x, int y, int w, int h, int argb, boolean active) {
        c.box(x, y, x + w, y + h, active ? WHITE : 0xff667d93);
        if ((argb >>> 24) == 255) {
            c.box(x + 1, y + 1, x + w - 1, y + h - 1, argb);
            return;
        }
        for (int j = 1; j < h - 1; j += 4) for (int i = 1; i < w - 1; i += 4) {
            int base = (i / 4 + j / 4) % 2 == 0 ? 0xff566780 : 0xffcbd6e1;
            c.box(x + i, y + j, x + Math.min(w - 1, i + 4), y + Math.min(h - 1, j + 4),
                    TitlePaintComposite.over(base, argb, 0));
        }
    }

    private void button(Canvas c, String id, String text, int x, int y, int w, int h, Runnable action) {
        panel.option(c, "picker_" + id, text, x, y, w, h, false, action);
    }

    private void number(Canvas c, int index, int x, int y, int w, int h) {
        if (field != null && channel == index) panel.editBox(c, field, x, y, w, h);
        else {
            String text = index == HEX ? raw(HEX) : LABEL[index] + " " + raw(index)
                    + (index == H ? "°" : index <= V ? "%" : "");
            button(c, CHANNEL[index], text, x, y, w, h, () -> focus(index));
        }
        if (hover(x, y, w, h)) {
            String info = index == HEX ? (alpha ? "#AARRGGBB" : "#RRGGBB")
                    : t("picker_" + CHANNEL[index]) + "  0–" + max(index);
            panel.hint(info + " · " + (index == HEX ? "Ctrl+C / Ctrl+V" : "↑ ↓ · Shift ×10"));
        }
    }

    private void choose(int x, int y, int w, int h, int control) {
        panel.workspace.drag((px, py) -> {
            float u = Math.max(0, Math.min(1, (px - x) / (w - 1f)));
            float v = Math.max(0, Math.min(1, (py - y) / (h - 1f)));
            if (control == H) color.hsv(v, color.saturation, color.brightness);
            else if (control == A) color.component(A, Math.round(255 * u));
            else color.hsv(color.hue, u, 1 - v);
            apply();
        });
        panel.workspace.move(panel.workspace.mouseX, panel.workspace.mouseY);
    }

    // 两个正交渐变相乘，绘制次数与边长成正比，避免每帧为每个像素单独提交矩形。
    private void spectrum(Canvas c, int x, int y, int w, int h) {
        int bar = x + w + 6, bw = 13;
        for (int i = 0; i < w; i++)
            c.box(x + i, y, x + i + 1, y + h, Color.HSBtoRGB(color.hue, i / (w - 1f), 1));
        for (int i = 0; i < h; i++) {
            float v = i / (h - 1f);
            if (i > 0) c.box(x, y + i, x + w, y + i + 1, Math.round(v * 255) << 24);
            c.box(bar, y + i, bar + bw, y + i + 1, Color.HSBtoRGB(v, 1, 1));
        }
        int sx = x + Math.round(color.saturation * (w - 1));
        int sy = y + Math.round((1 - color.brightness) * (h - 1));
        int hy = y + Math.round(color.hue * (h - 1));
        c.box(sx - 3, sy - 3, sx + 4, sy + 4, 0xff050a10);
        c.box(sx - 2, sy - 2, sx + 3, sy + 3, WHITE);
        c.box(sx - 1, sy - 1, sx + 2, sy + 2, color.argb | 0xff000000);
        c.box(bar - 2, hy - 1, bar + bw + 2, hy + 2, 0xff050a10);
        c.box(bar - 2, hy, bar + bw + 2, hy + 1, WHITE);
        panel.region("picker_sv", x, y, w, h, () -> choose(x, y, w, h, S));
        panel.region("picker_hue", bar, y, bw, h, () -> choose(bar, y, bw, h, H));
        if (!alpha) return;
        int ay = y + h + 5;
        for (int i = 0; i < w; i++) {
            int value = color.argb & 0xffffff | Math.round(255f * i / (w - 1)) << 24;
            for (int j = 0; j < 2; j++) {
                int base = (i / 5 + j) % 2 == 0 ? 0xff566780 : 0xffcbd6e1;
                c.box(x + i, ay + 5 * j, x + i + 1, ay + 5 * j + 5, TitlePaintComposite.over(base, value, 0));
            }
        }
        int ax = x + Math.round(color.component(A) * (w - 1) / 255f);
        c.box(ax - 1, ay - 1, ax + 2, ay + 11, 0xff050a10);
        c.box(ax, ay - 1, ax + 1, ay + 11, WHITE);
        panel.region("picker_alpha", x, ay, w, 10, () -> choose(x, ay, w, 10, A));
    }

    private void palette(Canvas c, String name, List<Integer> items, int offset, int x, int y, int w) {
        int labelWidth = Math.min(66, w / 3);
        String title = t("picker_" + name);
        if (items.size() > 8) button(c, "next", title + " >", x, y, labelWidth - 2, 13, () ->
                projectOffset = offset + 8 < items.size() ? offset + 8 : 0);
        else panel.label(c, title, x, y + 2, labelWidth - 2, MUTED);
        x += labelWidth;
        w -= labelWidth;
        for (int i = 0; i < 8; i++) {
            int l = x + i * w / 8, r = x + (i + 1) * w / 8 - 1;
            if (offset + i < items.size()) choice(c, name + "_" + i, items.get(offset + i), l, y, r - l);
            else c.box(l, y, r, y + 13, 0xff25364b);
        }
    }

    private void choice(Canvas c, String id, int value, int x, int y, int w) {
        boolean hover = hover(x, y, w, 13);
        int argb = alpha ? value : value | 0xff000000;
        chip(c, x, y, w, 13, argb, hover || color.argb == argb);
        panel.region("picker_" + id, x, y, w, 13, () -> select(argb));
        if (hover) panel.hint(hex(argb, alpha));
    }

    // 在调色页独立绘制原稿。网格、选区和洋葱皮不参与取色，大图只缩减预览绘制量。
    void artwork(Canvas c, int x, int y, int w, int h, int iw, int ih, IntBinaryOperator read) {
        double scale = Math.min((double) w / iw, (double) h / ih);
        int pw = Math.max(1, (int) Math.round(iw * scale)), ph = Math.max(1, (int) Math.round(ih * scale));
        int l = x + (w - pw) / 2, t = y + (h - ph) / 2;
        source(l, t, pw, ph, (a, b) -> read.applyAsInt((a - l) * iw / pw, (b - t) * ih / ph));
        int cols = Math.min(180, Math.min(pw, iw)), rows = Math.min(120, Math.min(ph, ih));
        for (int j = 0; j < rows; j++) {
            int previous = 0, start = 0;
            for (int i = 0; i < cols; i++) {
                int argb = read.applyAsInt(i * iw / cols, j * ih / rows);
                int tile = (i / 3 + j / 3) % 2 == 0 ? 0xff566780 : 0xff35465a;
                int current = TitlePaintComposite.over(tile, argb, 0);
                if (i > 0 && previous != current) {
                    c.box(l + start * pw / cols, t + j * ph / rows, l + i * pw / cols, t + (j + 1) * ph / rows, previous);
                    start = i;
                }
                previous = current;
            }
            c.box(l + start * pw / cols, t + j * ph / rows, l + pw, t + (j + 1) * ph / rows, previous);
        }
    }

    private void toggleFavorite() {
        try {
            if (favorites.values().size() == TitleSwatches.LIMIT && !favorites.values().contains(color.argb)) {
                error = t("limit") + " " + TitleSwatches.LIMIT;
                return;
            }
            favorites.toggle(color.argb);
            favoriteOffset = 0;
            error = null;
        } catch (java.io.IOException | SecurityException failure) {
            error = t("project_write_error");
        }
    }

    private void reference(Canvas c, int x, int y, int w, int h, int screenW, int screenH) {
        int end = y + h;
        c.box(x - 4, y - 5, x + w + 4, end + 5, 0xff121e2e);
        panel.label(c, t("color") + "  " + raw(HEX), x + 1, y + 2, w - 1, ACCENT);
        c.box(x, y + 17, x + w, end - 54, 0xff08111e);
        panel.colorPreview(c, x + 1, y + 18, w - 2, h - 73, screenW, screenH);
        panel.region("picker_preview", x, y + 17, w, h - 71, () -> expanded = true);
        if (hover(x, y + 17, w, h - 71)) panel.hint(t("expand"));
        List<Integer> saved = favorites.values();
        boolean marked = saved.contains(color.argb);
        int next = saved.size() > 8 ? 24 : 0;
        panel.option(c, "picker_star", (marked ? "★ " : "☆ ") + t("asset_favorites"), x, end - 49, w - next, 17,
                marked, this::toggleFavorite);
        if (next > 0) button(c, "favorites_next", ">", x + w - next + 1, end - 49, next - 1, 17,
                () -> favoriteOffset = favoriteOffset + 8 < saved.size() ? favoriteOffset + 8 : 0);
        for (int i = 0; i < 8; i++) {
            int index = i + favoriteOffset;
            int l = x + (i % 4) * w / 4, r = x + (i % 4 + 1) * w / 4 - 1;
            int top = end - 29 + i / 4 * 16;
            if (index < saved.size()) choice(c, "favorite_" + i, saved.get(index), l, top, r - l);
            else c.box(l, top, r, top + 13, 0xff243449);
        }
        if (error != null) panel.hint(error);
    }

    private void sample(Canvas c, int screenW, int screenH) {
        if (sampler == null) { sampling = false; return; }
        int y = my < 30 ? screenH - 21 : 3;
        c.box(3, y, screenW - 3, y + 18, 0xf0121c2b);
        String hint = t("picker_sample") + " · Esc";
        if (hover(left, top, width, height)) {
            int value = sampler.applyAsInt(mx, my);
            hint = hex(value, alpha) + "   " + hint;
            chip(c, 6, y + 2, 25, 14, value, true);
        }
        panel.label(c, hint, 35, y + 5, screenW - 43, WHITE);
        panel.region("picker_source", left, top, width, height, () -> {
            select(sampler.applyAsInt(panel.workspace.mouseX, panel.workspace.mouseY));
            sampling = false;
        });
    }

    void draw(Canvas c, int screenW, int screenH) {
        c.box(0, 0, screenW, screenH, 0xf90b121d);
        if (expanded) {
            panel.colorPreview(c, 0, 0, screenW, screenH, screenW, screenH);
            panel.region("picker_restore", 0, 0, screenW, screenH, () -> expanded = false);
            panel.label(c, "Esc  ·  " + t("collapse"), 6, screenH - 16, screenW - 12, WHITE);
            return;
        }
        if (sampling) {
            panel.colorPreview(c, 5, 24, screenW - 10, screenH - 48, screenW, screenH);
            if (sampler != null) { sample(c, screenW, screenH); return; }
            sampling = false;
        }
        int window = Math.min(880, screenW), offset = (screenW - window) / 2;
        int w = Math.min(380, Math.max(222, window * 61 / 100)), h = Math.min(266, screenH - 16);
        int x = offset + window - w - 10, y = (screenH - h) / 2, bottom = y + h;
        reference(c, offset + 8, y, window - w - 34, h, screenW, screenH);
        int pad = w * 49 / 100, rx = x + pad + 7, rw = w - pad - 7;
        c.box(x - 6, y - 6, x + w + 6, bottom + 6, 0xff546a80);
        c.box(x - 5, y - 5, x + w + 5, bottom + 5, 0xff121e2e);
        c.box(x - 5, y - 5, x + 1, y + 12, ACCENT);
        panel.label(c, t("picker") + " · " + label, x + 6, y + 2, pad - 6, ACCENT);
        int first = y + 17, room = h - 70;
        spectrum(c, x, first, pad - 20, room - (alpha ? 15 : 0));
        int half = rw / 2, step = Math.min(26, room / 5);
        int bh = step - 2;
        panel.label(c, t("picker_old"), rx, y + 2, half - 3, MUTED);
        panel.label(c, t("picker_new"), rx + half, y + 2, half - 3, WHITE);
        chip(c, rx, first, half - 1, bh, original, hover(rx, first, half, bh));
        panel.region("picker_original", rx, first, half - 1, bh, this::revert);
        chip(c, rx + half, first, rw - half, bh, color.argb, true);
        if (hover(rx, first, half, bh)) panel.hint(t("picker_old") + " · " + hex(original, alpha));
        for (int i = 0; i < 3; i++) {
            int row = first + (i + 1) * step;
            number(c, i, rx, row, half - 1, bh);
            number(c, R + i, rx + half, row, rw - half, bh);
        }
        int last = first + 4 * step, split = alpha ? Math.min(56, rw * 38 / 100) : 0;
        if (alpha) number(c, A, rx, last, split - 1, bh);
        number(c, HEX, rx + split, last, rw - split, bh);
        int info = first + 5 * step;
        if (bottom - 50 - info >= 13)
            panel.label(c, field != null && field.invalid ? t("invalid") : "Ctrl+C / Ctrl+V  ·  Tab", rx, info + 2, rw,
                    field != null && field.invalid ? 0xffff897e : MUTED);
        for (int i = 0; i < PALETTE.length; i++) {
            int l = x + i * w / PALETTE.length, r = x + (i + 1) * w / PALETTE.length;
            choice(c, "preset_" + i, PALETTE[i], l, bottom - 50, r - l - 1);
        }
        palette(c, "recent", recent, 0, x, bottom - 35, w / 2 - 3);
        palette(c, "project", project, projectOffset, x + w / 2 + 2, bottom - 35, w - w / 2 - 2);
        int part = w / 3;
        if (sampler != null) button(c, "sample", t("paint_pick") + "  I", x, bottom - 18, part - 2, 18,
                () -> sampling = true);
        else panel.label(c, alpha ? "#AARRGGBB" : "#RRGGBB", x + 2, bottom - 13, part - 5, MUTED);
        button(c, "cancel", t("cancel"), x + part, bottom - 18, part - 2, 18, () -> close(false));
        button(c, "ok", t("project_confirm"), x + 2 * part, bottom - 18, w - 2 * part, 18, () -> close(true));
    }
}
