package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleTimeline.Clip;
import areahint.titleeditor.TitleGradientLibrary.Entry;
import areahint.vizedit.geometry.DraftHistory;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;

import static areahint.titleeditor.TitleEditorPanel.*;
import static areahint.titleeditor.TitleGradient.*;

/** 文字、渐变画笔和路径填充共用独立的色标页，内层调色器只改变当前色标。 */
final class TitleGradientPanel {
    private final TitleEditorPanel panel;
    private final Layer layer;
    private final TitlePaint paint;
    private final TitlePath path;
    private final TitleGradient original;
    private final String originalStart, originalEnd;
    private final boolean wasFilled, wasGradient, startKeyed, endKeyed;
    private final int a, b;
    private TitleGradient ramp;
    private int start, end, index, otherIndex;
    private boolean alphaMode;
    private boolean inheritStart, inheritEnd;
    private TitleInput field;
    private TitleGradientGallery gallery;
    private final DraftHistory<State> history = new DraftHistory<>(48, item -> item);
    private State before;

    // 内部历史只保存色标、继承开关及焦点，整页确认仍只占工程或原稿历史的一步。
    private final class State {
        final int first = start, last = end, focus = index;
        final int other = otherIndex;
        final boolean alpha = alphaMode;
        final boolean linkedStart = inheritStart, linkedEnd = inheritEnd;
        final TitleGradient data = ramp.copy();

        boolean changed() {
            return first != start || last != end || linkedStart != inheritStart || linkedEnd != inheritEnd
                    || !data.sameAs(ramp);
        }

        void restore() {
            start = first;
            end = last;
            index = focus;
            otherIndex = other;
            alphaMode = alpha;
            inheritStart = linkedStart;
            inheritEnd = linkedEnd;
            ramp = data.copy();
            preview();
        }
    }

    void finish() {
        if (field != null || before == null) return;
        if (before.changed()) history.push(before);
        before = null;
    }

    private void restore(boolean redo) {
        before = null;
        if (redo ? history.canRedo() : history.canUndo())
            (redo ? history.redo(new State()) : history.undo(new State())).restore();
    }

    private void preset(Entry entry) {
        gallery = null;
        if (entry == null) return;
        // 文字忽略画笔色号内的 A 通道，保留独立的不透明度曲线与端色动画。
        ramp = entry.ramp.copy();
        if (layer != null) {
            ramp.geometry = Geometry.LINEAR;
            for (Stop stop : ramp.stops) stop.argb |= 0xff000000;
        }
        if (!startKeyed) {
            inheritStart = false;
            start = layer == null ? entry.start : entry.start | 0xff000000;
        }
        if (!endKeyed) {
            inheritEnd = false;
            end = layer == null ? entry.end : entry.end | 0xff000000;
        }
        index = otherIndex = 0;
        preview();
    }

    TitleGradientPanel(TitleEditorPanel panel, Layer layer, TitlePaint paint, TitlePath path) {
        this.panel = panel;
        this.layer = layer;
        this.paint = paint;
        this.path = path;
        originalStart = layer == null ? null : layer.color;
        originalEnd = layer == null ? null : layer.format.gradient;
        wasFilled = path != null && path.fill;
        wasGradient = path != null && path.gradient;
        original = layer != null ? layer.format.ramp : path == null ? paint.ramp : path.ramp;
        ramp = original.copy();
        Clip clip = panel.workspace.clip();
        startKeyed = layer != null && panel.workspace.tracks.keyed(Property.COLOR);
        endKeyed = layer != null && panel.workspace.tracks.keyed(Property.GRADIENT);
        if (layer != null) {
            inheritStart = !startKeyed && originalStart == null;
            inheritEnd = !endKeyed && originalEnd.isEmpty();
            long time = clip == null ? 0 : clip.source(panel.draft().style(), panel.workspace.transport.position());
            TitleTiming timing = clip == null ? null : clip.playTiming(panel.draft().style());
            start = startKeyed ? 0xff000000 | (int) clip.animation.value(Property.COLOR, time, timing)
                    : panel.workspace.studio.displayColor(layer);
            end = endKeyed ? 0xff000000 | (int) clip.animation.value(Property.GRADIENT, time, timing)
                    : originalEnd.isEmpty() ? start : TitleColor.display(originalEnd);
        } else {
            start = path == null || !wasGradient ? paint.color : path.color;
            end = path == null || !wasGradient ? paint.secondary : path.end;
        }
        a = path == null ? start : path.color;
        b = path == null ? end : path.end;
        if (path != null) preview();
    }

    private String t(String id) { return panel.t(id); }
    private List<? extends Point> points() { return alphaMode ? ramp.opacity : ramp.stops; }
    private int last() { return points().size() + 1; }
    private boolean interior() { return index > 0 && index < last(); }
    private int at(int i) { return i == 0 ? 0 : i == last() ? SCALE : points().get(i - 1).at; }
    private int at() { return at(index); }
    private int screen(int at) { return ramp.reverse ? SCALE - at : at; }
    private int color() { return index == 0 ? start : index == last() ? end : ramp.stops.get(index - 1).argb; }
    private boolean locked() { return !alphaMode && (index == 0 && startKeyed || index == last() && endKeyed); }

    private void mode(boolean alpha) {
        if (alphaMode == alpha) return;
        alphaMode = alpha;
        int previous = index;
        index = Math.min(last(), otherIndex);
        otherIndex = previous;
    }

    private void reset() {
        if (alphaMode) {
            ramp.opacity.clear();
            ramp.startAlpha = ramp.endAlpha = 100;
            ramp.alphaCurve = Curve.LINEAR;
            ramp.alphaMidpoint = 50;
        } else if (!ramp.usesOpacity()) ramp = new TitleGradient();
        else {
            ramp.stops.clear();
            ramp.curve = Curve.LINEAR;
            ramp.midpoint = 50;
        }
        index = 0;
        preview();
    }

    private void alpha(int value) {
        ramp.alpha(index, value);
        preview();
    }

    // 界面总是优先编辑右侧区间，选中最右端时编辑左侧区间。
    private int interval() { return ramp.reverse ? Math.max(0, index - 1) : Math.min(last() - 1, index); }

    private int bias() {
        int i = interval();
        int mid = i > 0 ? points().get(i - 1).midpoint : alphaMode ? ramp.alphaMidpoint : ramp.midpoint;
        return ramp.reverse ? 100 - mid : mid;
    }

    private void bias(int value) {
        if (value < 1 || value > 99) throw new IllegalArgumentException();
        int mid = ramp.reverse ? 100 - value : value;
        int i = interval();
        if (i > 0) points().get(i - 1).midpoint = mid;
        else if (alphaMode) ramp.alphaMidpoint = mid;
        else ramp.midpoint = mid;
        preview();
    }

    private void preview() {
        if (layer != null) {
            // 未固定的起色取自当前域名，末色跟随起色。添加色标时也要用这对实时端点插值。
            layer.color = inheritStart ? null : startKeyed || start == a && originalStart != null
                    ? originalStart : TitleColor.hex(start, false);
            if (inheritStart) start = panel.workspace.studio.displayColor(layer);
            layer.format.gradient = inheritEnd ? "" : endKeyed || end == b && !originalEnd.isEmpty()
                    ? originalEnd : TitleColor.hex(end, false);
            if (inheritEnd) end = start;
            layer.format.ramp = ramp;
        } else if (path != null) {
            path.fill = path.gradient = true;
            path.color = start;
            path.end = end;
            path.ramp = ramp;
            paint.revision++;
        } else {
            paint.color = start;
            paint.secondary = end;
            paint.ramp = ramp;
        }
    }

    private void close(boolean accept) {
        if (accept && field != null && field.invalid) return;
        if (path != null) {
            // 先恢复编辑前的原稿，让绘画的逐笔历史只为确认后的整套渐变建一次快照。
            path.fill = wasFilled;
            path.gradient = wasGradient;
            path.color = a;
            path.end = b;
            path.ramp = original;
            paint.revision++;
            if (accept) paint.change(this::preview);
        } else if (!accept && layer != null) {
            layer.color = originalStart;
            layer.format.gradient = originalEnd;
            layer.format.ramp = original;
        } else if (!accept) {
            start = a;
            end = b;
            ramp = original;
            preview();
        }
        panel.gradient = null;
        panel.endPicker();
    }

    private void ink(int value) { ink(value, false); }

    private void ink(int value, boolean inherited) {
        if (locked()) return;
        if (index == 0) {
            start = value;
            inheritStart = inherited;
        } else if (index == last()) {
            end = value;
            inheritEnd = inherited;
        } else ramp.stops.get(index - 1).argb = value;
        preview();
    }

    private void add(int at) {
        int added = alphaMode ? ramp.addAlpha(at, (int) Math.round(ramp.opacityAt(at) * 100))
                : ramp.add(at, ramp.color(start, end, at));
        if (added > 0) {
            index = added;
            preview();
        }
    }

    private void midpoint() {
        int best = 0, gap = 0;
        for (int i = 1; i <= last(); i++) {
            int room = at(i) - at(i - 1);
            if (room > gap) { gap = room; best = at(i - 1) + room / 2; }
        }
        add(best);
    }

    private void duplicate() {
        if (points().size() >= LIMIT) return;
        // 优先放到视觉右侧的相邻间隙，贴边时改用另一侧。
        int direction = ramp.reverse ? -1 : 1;
        for (int i = 0; i < 2; i++, direction = -direction) {
            int other = index + direction;
            if (other < 0 || other > last() || Math.abs(at(other) - at()) < 2) continue;
            int target = (at() + at(other)) / 2;
            index = alphaMode ? ramp.addAlpha(target, ramp.alpha(index)) : ramp.add(target, color());
            preview();
            break;
        }
    }

    private void remove() {
        if (!interior()) return;
        points().remove(index - 1);
        index = Math.min(index, last());
        preview();
    }

    private void move(int desired, boolean clamp) {
        if (!interior()) return;
        int low = at(index - 1) + 1, high = at(index + 1) - 1;
        if (!clamp && (desired < low || desired > high)) throw new IllegalArgumentException();
        points().get(index - 1).at = Math.max(low, Math.min(high, desired));
        preview();
    }

    private void cycle(int delta) {
        index = Math.floorMod(index + (ramp.reverse ? -delta : delta), last() + 1);
    }

    private int position(int px, int x, int w) {
        int step = panel.workspace.shift ? 500 : 1;
        return screen((int) Math.round((px - x) * (double) SCALE / ((w - 1) * step)) * step);
    }

    private static int heightValue(int py, int y, int h) {
        return Math.max(0, Math.min(100, (int) Math.round(100.0 * (y + h - 1 - py) / (h - 1))));
    }

    private void pressBar(int x, int y, int w, int h) {
        int px = panel.workspace.mouseX, py = panel.workspace.mouseY;
        int nearest = -1, best = 6;
        for (int i = 0; i <= last(); i++) {
            int distance = Math.abs(px - x - (int) Math.round(screen(at(i)) * (w - 1.0) / SCALE));
            if (distance < best) { nearest = i; best = distance; }
        }
        if (nearest >= 0) index = nearest;
        else if (points().size() < LIMIT) {
            add(position(px, x, w));
            if (!before.changed()) return;
        } else return;
        if (nearest >= 0 && panel.workspace.alt && points().size() < LIMIT) {
            int source = index, value = alphaMode ? ramp.alpha(index) : color();
            TitleGradient base = ramp.copy();
            panel.workspace.drag((mx, my) -> {
                ramp = base.copy();
                int at = position(mx, x, w);
                int added = Math.abs(mx - px) < 2 ? -1 : alphaMode ? ramp.addAlpha(at, value) : ramp.add(at, value);
                index = added < 0 ? source : added;
                preview();
            });
        } else if (alphaMode && py < y + h) {
            // 图内拖点可同时改位置与高度，下方方块只改位置，端点始终固定在首尾。
            int initial = ramp.alpha(index);
            boolean grab = nearest >= 0 && Math.abs(y + h - 1 - Math.round(initial * (h - 1) / 100f) - py) <= 4;
            if (!grab) alpha(heightValue(py, y, h));
            int anchor = at();
            panel.workspace.drag((mx, my) -> {
                if (interior()) move(mx == px ? anchor : position(mx, x, w), true);
                int value = grab ? Math.max(0, Math.min(100, initial + Math.round((py - my) * 100f / (h - 1))))
                        : heightValue(my, y, h);
                alpha(value);
            });
        } else if (interior()) panel.workspace.drag((mx, my) -> move(position(mx, x, w), true));
    }

    boolean press(String id) {
        if (field != null && field.invalid && id.equals("ramp_ok")) return false;
        field = null;
        finish();
        before = new State();
        return true;
    }

    boolean key(int key, boolean ctrl, boolean shift) {
        if (panel.workspace.dragging()) {
            if (key == 256) {
                panel.workspace.release();
                if (field == null && before != null) {
                    before.restore();
                    before = null;
                }
            }
            return true;
        }
        if (field != null) {
            if (key == 256) { field.cancel(); field = null; }
            else if (key == 257 || key == 335) {
                if (!field.invalid) field = null;
            } else field.key(panel, key, ctrl, shift);
            finish();
            return true;
        }
        if (gallery != null) {
            before = new State();
            gallery.key(key);
            finish();
            return true;
        }
        if (ctrl && (key == 90 || key == 89)) {
            restore(key == 89 || shift);
            return true;
        }
        before = new State();
        if (key == 256) close(false);
        else if (key == 257 || key == 335) close(true);
        else if (key == 258) cycle(shift ? -1 : 1);
        else if (key == 65 && !ctrl) mode(!alphaMode);
        else if (alphaMode && (key == 265 || key == 264)) {
            int value = ramp.alpha(index) + (key == 265 ? 1 : -1) * (shift ? 10 : 1);
            alpha(Math.max(0, Math.min(100, value)));
        }
        else if (ctrl && key == 68) duplicate();
        else if (key == 261 || key == 259) remove();
        else if (key == 260 || key == 334 || key == 61) midpoint();
        else if (key == 262 || key == 263) {
            int delta = (key == 262 ? 1 : -1) * (ctrl ? 1 : shift ? 1000 : 100);
            move(at() + (ramp.reverse ? -delta : delta), true);
        } else if (ctrl && key == 67) panel.copy(alphaMode ? String.valueOf(ramp.alpha(index)) : TitleColor.hex(color(), paint != null));
        else if (ctrl && key == 86 && !locked()) {
            String pasted = panel.paste();
            if (pasted != null && pasted.length() <= 12) {
                try {
                    if (alphaMode) alpha(Integer.parseInt(pasted.trim()));
                    else ink(TitleColor.parse(pasted.trim(), paint != null));
                }
                catch (IllegalArgumentException invalid) { panel.hint(t("invalid")); }
            }
        }
        finish();
        return true;
    }

    boolean type(int cp) { return field != null && field.type(cp); }

    private void button(Canvas c, String id, String text, int x, int y, int w, int h, Runnable action) {
        panel.option(c, "ramp_" + id, text, x, y, w, h, false, action);
    }

    private void input(Canvas c, String id, String label, String raw, int x, int y, int w, int h, Consumer<String> edit) {
        if (field != null && field.id.equals("ramp_" + id)) panel.editBox(c, field, x, y, w, h);
        else button(c, id, label, x, y, w, h, () -> field = new TitleInput("ramp_" + id, raw, 10, edit));
    }

    private void bar(Canvas c, int x, int y, int w, int h) {
        for (int i = 0; i < w; i++) {
            int argb = ramp.sample(start, end, i / (double) (w - 1));
            if (argb >>> 24 == 255) c.box(x + i, y, x + i + 1, y + h, argb);
            else for (int j = 0; j < h; j += 5) {
                int base = (i / 5 + j / 5) % 2 == 0 ? 0xff566780 : 0xffcbd6e1;
                c.box(x + i, y + j, x + i + 1, y + Math.min(h, j + 5), TitlePaintComposite.over(base, argb, 0));
            }
        }
        if (alphaMode) {
            int previous = 0;
            for (int i = 0; i < w; i++) {
                int at = ramp.position(i / (double) (w - 1));
                int py = y + h - 1 - (int) Math.round((h - 1) * ramp.opacityAt(at));
                int top = i == 0 ? py : Math.min(py, previous);
                int bottom = i == 0 ? py : Math.max(py, previous);
                c.box(x + i, top - 1, x + i + 1, bottom + 2, 0xff08111d);
                c.box(x + i, top, x + i + 1, bottom + 1, WHITE);
                previous = py;
            }
        }
        for (int n = 0; n <= last() + 1; n++) {
            int i = n > last() ? index : n;
            int l = x + (int) Math.round(screen(at(i)) * (w - 1.0) / SCALE);
            int color = i == index ? 0xffffc574 : WHITE;
            if (alphaMode) {
                int py = y + h - 1 - Math.round(ramp.alpha(i) * (h - 1) / 100f);
                c.box(l - 3, py - 3, l + 4, py + 4, 0xff061321);
                c.box(l - 2, py - 2, l + 3, py + 3, color);
            }
            c.box(l, y + h - 2, l + 1, y + h + 3, color);
            c.box(l - 4, y + h + 2, l + 5, y + h + 11, color);
            int rgb = alphaMode ? Math.round(ramp.alpha(i) * 2.55f) * 0x10101
                    : i == 0 ? start : i == last() ? end : ramp.stops.get(i - 1).argb;
            c.box(l - 3, y + h + 3, l + 4, y + h + 10, rgb | 0xff000000);
        }
        panel.region(alphaMode ? "ramp_alpha_graph" : "ramp_bar", x - 4, y, w + 8, h + 11, () -> pressBar(x, y, w, h));
        panel.wheel("ramp_bar", x - 4, y, w + 8, h + 11, delta -> {
            if (field == null) cycle(-delta);
        });
    }

    void draw(Canvas c, int width, int height) {
        int w = Math.min(556, width - 24), h = Math.min(294, height - 18);
        int x = (width - w) / 2, y = (height - h) / 2, bottom = y + h;
        c.box(0, 0, width, height, 0xf90b121d);
        c.box(x - 7, y - 5, x + w + 7, bottom + 5, 0xff152335);
        if (gallery != null) {
            gallery.draw(c, x, y, w, h, layer != null);
            return;
        }
        int action = w / 4, step = Math.min(57, w / 9);
        int tools = x + w - 2 * (action + step);
        panel.label(c, t("ramp") + " · " + (index + 1) + " / " + (last() + 1), x, y + 4, tools - x - 2, ACCENT);
        if (history.canUndo()) button(c, "undo", t("undo"), tools, y, step - 2, 17, () -> restore(false));
        if (history.canRedo()) button(c, "redo", t("redo"), tools + step, y, step - 2, 17, () -> restore(true));
        button(c, "cancel", t("cancel"), x + w - 2 * action, y, action - 2, 17, () -> close(false));
        button(c, "ok", t("project_confirm"), x + w - action, y, action, 17, () -> close(true));
        int bh2 = alphaMode ? Math.min(60, h / 5) : Math.min(32, h / 8);
        int room = h - 58 - bh2, top = y + 21, col = Math.min(w / 2, 204), rx = x + w - col;
        int row = Math.min(26, room / 5), bh = row - 2;
        c.box(x, top, rx - 5, top + room, 0xff080f19);
        if (layer == null && path == null) {
            // 在实际落笔之前对照线性、径向与对称方向，限制大屏时的预览提交量。
            int pw = rx - 7 - x, ph = room - 2;
            int cols = Math.min(100, pw), rows = ramp.geometry == Geometry.RADIAL ? Math.min(64, ph) : 1;
            for (int j = 0; j < rows; j++) for (int i = 0; i < cols; i++) {
                double u = i / (double) (cols - 1);
                double t = ramp.geometry == Geometry.LINEAR ? u : Math.abs(2 * u - 1);
                if (ramp.geometry == Geometry.RADIAL) t = Math.hypot(t, 2.0 * j / (rows - 1) - 1);
                int value = paint.mask && ramp.usesOpacity() ? 0xff000000 | (int) Math.round(255 * ramp.opacityAt(ramp.position(t))) * 0x10101
                        : TitlePaintComposite.over(0xff35465a, ramp.sample(start, end, t), 0);
                c.box(x + 1 + i * pw / cols, top + 1 + j * ph / rows, x + 1 + (i + 1) * pw / cols,
                        top + 1 + (j + 1) * ph / rows, value);
            }
        } else panel.colorPreview(c, x + 1, top + 1, rx - 7 - x, room - 2, width, height);
        int half = col / 2;
        panel.option(c, "ramp_colors", t("color"), rx, top, half - 1, bh, !alphaMode, () -> mode(false));
        panel.option(c, "ramp_opacity", t("opacity") + (ramp.usesOpacity() ? " ◆" : ""),
                rx + half, top, col - half, bh, alphaMode, () -> mode(true));
        top += row;
        int arrow = Math.min(23, col / 6);
        button(c, "prev", "<", rx, top, arrow, bh, () -> cycle(-1));
        button(c, "next", ">", rx + col - arrow, top, arrow, bh, () -> cycle(1));
        String position = BigDecimal.valueOf(screen(at()), 2).stripTrailingZeros().toPlainString();
        if (interior()) input(c, "position", position + "%", position, rx + arrow + 2, top, col - 2 * arrow - 4, bh,
                text -> {
                    if (!text.matches("[0-9]{1,3}([.][0-9]{0,2})?")) throw new IllegalArgumentException();
                    move(screen(new BigDecimal(text).movePointRight(2).intValueExact()), false);
                });
        else panel.label(c, position + "%", rx + arrow + 10, top + (bh - 8) / 2, col - 2 * arrow - 12, WHITE);
        int value = alphaMode ? ramp.alpha(index) : color(), line = top + row;
        boolean inherited = index == 0 ? inheritStart : index == last() && inheritEnd;
        if (alphaMode) {
            String raw = String.valueOf(value);
            input(c, "alpha", t("opacity") + " " + raw + "%", raw, rx, line, col, bh, text -> {
                if (!text.matches("[0-9]{1,3}")) throw new IllegalArgumentException();
                alpha(Integer.parseInt(text));
            });
        } else if (locked()) panel.label(c, "◆ " + t("keys") + " · " + TitleColor.hex(value, false), rx, line + 3, col, MUTED);
        else {
            panel.colors.swatch(c, "ramp", t("ramp"), rx, line, bh, bh, value, paint != null, this::ink, () -> ink(value, inherited));
            String hex = TitleColor.hex(value, paint != null);
            input(c, "hex", hex, hex, rx + bh + 2, line, col - bh - 2, bh, raw -> {
                if (raw.equals(hex)) ink(value, inherited);
                else ink(TitleColor.parse(raw, paint != null));
            });
        }
        String[] curves = {"linear", "ease", "step"};
        Curve current = alphaMode ? ramp.alphaCurve : ramp.curve;
        button(c, "curve", t(curves[current.ordinal()]), rx, top + 2 * row, current == Curve.HOLD ? col : half - 1, bh, () -> {
            Curve next = Curve.values()[(current.ordinal() + 1) % Curve.values().length];
            if (alphaMode) ramp.alphaCurve = next;
            else ramp.curve = next;
            preview();
        });
        if (current != Curve.HOLD) {
            String mid = String.valueOf(bias());
            String label = (screen(at()) == SCALE ? "← " : "→ ") + t("ramp_midpoint") + " " + mid + "%";
            input(c, "midpoint", label, mid, rx + half, top + 2 * row, col - half, bh, text -> {
                if (!text.matches("[0-9]{1,2}")) throw new IllegalArgumentException();
                bias(Integer.parseInt(text));
            });
        }
        if (alphaMode) {
            button(c, "alpha_invert", t("ramp_invert_alpha"), rx, top + 3 * row, col, bh, () -> {
                for (int i = 0; i <= last(); i++) ramp.alpha(i, 100 - ramp.alpha(i));
                preview();
            });
        } else if (paint != null) {
            String[] modes = {"linear", "ramp_radial", "ramp_reflect"};
            button(c, "geometry", t(modes[ramp.geometry.ordinal()]), rx, top + 3 * row, col, bh, () -> {
                ramp.geometry = Geometry.values()[(ramp.geometry.ordinal() + 1) % Geometry.values().length];
                preview();
            });
        } else if (!interior() && !locked()) {
            String source = t("inherit") + " · " + t(index == 0 ? "color" : "gradient");
            panel.option(c, "ramp_inherit", source, rx, top + 3 * row, col, bh, inherited,
                    () -> ink(value, !inherited));
        } else panel.label(c, t("ramp_hint"), rx, top + 3 * row + 3, col, MUTED);
        if (room >= 5 * row + 16) panel.label(c, alphaMode ? t("ramp_alpha_hint") : paint == null ? "Tab  ·  ← →  ·  Ctrl+C/V" : t("ramp_hint"),
                rx, top + 4 * row + 4, col, MUTED);
        bar(c, x, bottom - 33 - bh2, w, bh2);
        int part = w / 5;
        String point = t(alphaMode ? "ramp_alpha_stop" : "ramp_stop");
        button(c, "add", "+ " + point, x, bottom - 18, part - 1, 18, this::midpoint);
        button(c, "remove", "− " + point, x + part, bottom - 18, part - 1, 18, this::remove);
        button(c, "reverse", t("ramp_reverse"), x + part * 2, bottom - 18, part - 1, 18,
                () -> { ramp.reverse = !ramp.reverse; preview(); });
        button(c, "gallery", t("ramp_gallery"), x + part * 3, bottom - 18, part - 1, 18,
                () -> gallery = new TitleGradientGallery(panel, new Entry(start, end, ramp), this::preset));
        button(c, "reset", t("clear"), x + part * 4, bottom - 18, w - part * 4, 18, this::reset);
        if (field != null && field.invalid) panel.hint(t("invalid"));
        else if (points().size() >= LIMIT) panel.hint(point + " · " + t("limit") + " 16");
    }
}
