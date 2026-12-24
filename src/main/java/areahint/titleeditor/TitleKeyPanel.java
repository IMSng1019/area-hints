package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Clip;

import java.math.BigDecimal;
import java.util.List;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 关键帧存源时间，界面只显示工程时刻。裁切或拉伸后仍能修改原来的属性曲线。 */
final class TitleKeyPanel {
    static final String[] CURVES = {"linear", "step", "ease", "bezier", "elastic"};
    private static final String[] PROPERTIES = {"X", "Y", "scale", "rotation", "opacity",
            "spacing", "outline", "glow", "background", "reveal", "wave", "blur", "particles"};
    private final TitleWorkspace work;
    private final TitleTracksPanel tracks;
    private Key selected;

    TitleKeyPanel(TitleWorkspace work, TitleTracksPanel tracks) {
        this.work = work;
        this.tracks = tracks;
    }

    private boolean editable() { return work.clip() != null && work.layer() != null && !work.layer().locked; }
    private List<Key> list() { return work.clip().animation.keys(work.property); }

    private String name(Property p) {
        String id = PROPERTIES[p.ordinal()];
        if (p == Property.X || p == Property.Y) return id;
        return work.t(id) + (p == Property.BACKGROUND || p == Property.REVEAL ? " %" : "");
    }

    private static String number(float value) {
        return new BigDecimal(Float.toString(value)).stripTrailingZeros().toPlainString();
    }

    private static float parse(String raw, float min, float max) {
        float value = new BigDecimal(raw).floatValue();
        if (!(value >= min && value <= max)) throw new IllegalArgumentException();
        return value;
    }

    private long time(Key key) { return work.clip().absolute(work.style(), key.ms); }

    private long local(long absolute) {
        Clip clip = work.clip();
        Style style = work.style();
        return clip.source(style, Math.max(clip.start(style), Math.min(absolute, clip.end(style))));
    }

    private Key at(long ms) {
        for (Key key : list()) if (key.ms == ms) return key;
        return null;
    }

    private void select(Key key) {
        selected = key;
        tracks.seek(time(key));
    }

    // “+” 取当前插值建立控制点；重复点击已存在的点只进行选择。
    void insert() {
        if (!editable()) return;
        long ms = local(work.transport.position());
        Key key = at(ms);
        if (key == null) {
            if (list().size() >= TitleAnimation.MAX_KEYS) return;
            TitleAnimation animation = work.clip().animation;
            key = new Key(ms, animation.value(work.property, ms));
            animation.put(work.property, key);
        }
        select(key);
    }

    private Key current() {
        if (work.clip() == null || list().isEmpty()) return null;
        if (list().contains(selected)) return selected;
        Key nearest = null;
        for (Key key : list()) {
            if (nearest == null || Math.abs(time(key) - work.transport.position())
                    < Math.abs(time(nearest) - work.transport.position())) nearest = key;
        }
        return nearest;
    }

    void skip(int delta) {
        Key key = current();
        if (key != null) select(list().get(Math.floorMod(list().indexOf(key) + delta, list().size())));
    }

    // 用户通常在补完末帧后打开曲线，此时默认编辑末帧之前的有效区间。
    void openCurve() {
        Key key = current();
        if (key != null && list().size() > 1 && key == list().get(list().size() - 1)) {
            selected = list().get(list().size() - 2);
        }
    }

    void delete() {
        if (editable()) {
            list().remove(current());
            selected = null;
        }
    }

    void duplicate() {
        Key original = current();
        if (!editable() || original == null || list().size() >= TitleAnimation.MAX_KEYS) return;
        // 优先粘贴到播放头；已占用时向两边寻找空位，绝不覆盖已有的点。
        long head = work.transport.position();
        long ms = local(head);
        long step = tracks.snap ? TitleTiming.TICK_MS : 1;
        for (int i = 1; i <= list().size() + 1 && at(ms) != null; i++) {
            ms = local(head + i * step);
            if (at(ms) != null) ms = local(head - i * step);
        }
        if (at(ms) != null) return;
        Key copy = original.copy();
        copy.ms = ms;
        work.clip().animation.put(work.property, copy);
        select(copy);
    }

    private boolean move(Key key, long absolute) {
        long ms = local(absolute);
        if (ms != key.ms) {
            if (at(ms) != null) return false;
            list().remove(key);
            key.ms = ms;
            work.clip().animation.put(work.property, key);
        }
        select(key);
        return true;
    }

    void tools(Canvas c, int x, int y, int w) {
        int cell = w / 7;
        Property property = work.property;
        work.button(c, "key_property", name(property), x, y, cell - 1, 15, true,
                () -> work.property = Property.values()[(property.ordinal() + 1) % Property.values().length]);
        if (!editable()) return;
        work.button(c, "key_add", "+ " + work.t("keys"), x + cell, y, cell - 1, 15, false, this::insert);
        Key key = current();
        if (key == null) return;
        work.button(c, "key_duplicate", work.t("duplicate"), x + cell * 2, y, cell - 1, 15, false, this::duplicate);
        work.button(c, "key_delete", work.t("remove"), x + cell * 3, y, cell - 1, 15, false, this::delete);
        work.button(c, "key_curve", work.t(CURVES[key.curve.ordinal()]), x + cell * 4, y, cell - 1, 15, false,
                () -> key.curve = Curve.values()[(key.curve.ordinal() + 1) % Curve.values().length]);
        String position = tracks.format(time(key));
        long old = key.ms;
        work.field(c, "key_time", position + " " + tracks.unit(), position, x + cell * 5, y, cell - 1, 15, raw -> {
            // 在压缩的时间轴上，不同源毫秒可能显示为同一刻，取消输入必须复原源时刻。
            if (position.equals(raw)) {
                list().remove(key);
                key.ms = old;
                work.clip().animation.put(property, key);
                select(key);
                return;
            }
            long value = tracks.parse(raw);
            if (value < work.clip().start(work.style()) || value > work.clip().end(work.style())
                    || !move(key, value)) throw new IllegalArgumentException();
        });
        String value = number(key.value);
        work.field(c, "key_value", "= " + value, value, x + cell * 6, y, w - cell * 6, 15, raw -> {
            key.value = parse(raw, property.min, property.max);
            select(key);
        });
        if (work.mouseX >= x + cell * 6 && work.mouseX < x + w && work.mouseY >= y && work.mouseY < y + 15) {
            String operator = property == Property.SCALE || property == Property.OPACITY ? " × " : " + ";
            if (property == Property.REVEAL || property == Property.WAVE || property == Property.BLUR
                    || property == Property.PARTICLES) operator = " = ";
            work.hint(name(property) + operator + value + "  [" + number(property.min) + ", " + number(property.max) + "]");
        }
    }

    void lane(Canvas c, int x, int y, int header, int h, TitleTrackAxis axis, int row) {
        Clip clip = work.clip();
        if (clip == null) return;
        Property property = Property.values()[(work.property.ordinal() + row) % Property.values().length];
        String value = number(clip.animation.value(property, local(work.transport.position())));
        int width = header - 23;
        work.button(c, "channel_" + property, name(property) + " · " + value, x, y, width - 1, h,
                row == 0, () -> work.property = property);
        if (editable()) work.button(c, "point_" + property, "+", x + width, y, 22, h, false, () -> {
            work.property = property;
            insert();
        });
        c.box(axis.x - 2, y, axis.right + 3, y + h, row == 0 ? 0xff203647 : 0xff1c2837);
        int l = Math.max(axis.x, axis.pixel(clip.start(work.style())));
        int r = Math.min(axis.right, axis.pixel(clip.end(work.style())));
        int mid = y + h / 2;
        if (l < r) c.box(l, mid, r, mid + 1, MUTED);
        Key active = row == 0 ? current() : null;
        for (Key key : clip.animation.keys(property)) {
            long ms = time(key);
            if (!axis.visible(ms) || ms < clip.start(work.style()) || ms > clip.end(work.style())) continue;
            int px = axis.pixel(ms);
            int color = key == active ? 0xffffcd76 : ACCENT;
            for (int i = -3; i <= 3; i++) {
                c.box(px - 3 + Math.abs(i), mid + i, px + 4 - Math.abs(i), mid + i + 1, color);
            }
            if (work.mouseY >= y && work.mouseY < y + h && Math.abs(px - work.mouseX) <= 4) {
                work.hint(name(property) + " = " + number(key.value) + " · " + tracks.format(ms) + " " + tracks.unit());
            }
        }
        work.region("key_lane_" + property, axis.x - 3, y, axis.right - axis.x + 7, h, () -> {
            work.property = property;
            Key nearest = null;
            int best = 6;
            for (Key key : list()) {
                long ms = time(key);
                if (!axis.visible(ms) || ms < clip.start(work.style()) || ms > clip.end(work.style())) continue;
                int distance = Math.abs(axis.pixel(ms) - work.mouseX);
                if (distance < best) {
                    nearest = key;
                    best = distance;
                }
            }
            if (nearest == null) {
                tracks.seek(axis.snap(axis.time(work.mouseX), null, true));
                work.drag((mx, my) -> tracks.seek(axis.snap(axis.time(mx), null, true)));
            } else {
                Key target = nearest;
                select(target);
                if (editable()) work.drag((mx, my) -> move(target, axis.snap(axis.time(mx), null, true)));
            }
        });
    }

    // 选中点决定到下一点的插值。曲线图和实播调用同一个进度函数。
    void graph(Canvas c, int x, int y, int w, int h) {
        Key key = current();
        if (key == null) {
            work.panel.label(c, "+ " + work.t("keys"), x + 5, y + 5, w - 10, MUTED);
            return;
        }
        int controls = Math.min(206, w / 2);
        int step = Math.min(22, h / 3);
        int index = list().indexOf(key);
        work.button(c, "curve_prev", "<", x, y, 18, step - 1, false, () -> skip(-1));
        String caption = (index + 1) + "/" + list().size() + " · " + number(key.value);
        if (index + 1 < list().size()) caption += " → " + number(list().get(index + 1).value);
        work.panel.label(c, caption, x + 21, y + (step - 8) / 2, controls - 42, WHITE);
        work.button(c, "curve_next", ">", x + controls - 18, y, 18, step - 1, false, () -> skip(1));
        graph(work, c, x, y, w, h, key, editable(), "");
    }

    // 逐字单元和多轨关键帧共用取样曲线、控制点拖动和数值范围。
    static void graph(TitleWorkspace work, Canvas c, int x, int y, int w, int h, Key key, boolean editable, String prefix) {
        int controls = Math.min(206, w / 2);
        int plot = x + controls + 7;
        int right = x + w - 7;
        int top = y + 4, bottom = y + h - 5;
        int step = Math.min(22, h / 3);
        boolean bezier = key.curve == Curve.BEZIER;
        double low = bezier ? Math.min(-.2, Math.min(key.y1, key.y2)) : -.2;
        double high = bezier ? Math.max(1.2, Math.max(key.y1, key.y2)) : 1.5;
        double scale = (bottom - top) / (high - low);
        int base = top + (int) Math.round(high * scale);
        int last = top + (int) Math.round((high - 1) * scale);
        c.box(plot, top, right + 1, bottom + 1, 0xff1c2837);
        c.box(plot, base, right + 1, base + 1, 0xff3c5063);
        c.box(plot, last, right + 1, last + 1, 0xff3c5063);
        int previous = base;
        for (int px = plot; px <= right; px++) {
            double progress = key.progress((px - plot) / (double) (right - plot));
            int py = top + (int) Math.round((high - progress) * scale);
            c.box(px, Math.min(previous, py), px + 1, Math.max(previous, py) + 1, ACCENT);
            previous = py;
        }
        if (bezier) {
            for (int i = 0; i < 2; i++) {
                boolean first = i == 0;
                int color = first ? 0xff72aefa : 0xffffb676;
                float hx = first ? key.x1 : key.x2;
                float hy = first ? key.y1 : key.y2;
                int px = plot + Math.round(hx * (right - plot));
                int py = top + (int) Math.round((high - hy) * scale);
                int ox = first ? plot : right;
                int oy = first ? base : last;
                int dots = Math.max(Math.abs(px - ox), Math.abs(py - oy));
                for (int j = 0; j < dots; j += 3) {
                    int dx = ox + (px - ox) * j / dots;
                    int dy = oy + (py - oy) * j / dots;
                    c.box(dx, dy, dx + 1, dy + 1, color);
                }
                c.box(px - 3, py - 3, px + 4, py + 4, color);
                if (!editable) continue;
                work.region(prefix + "handle_" + i, px - 4, py - 4, 9, 9, () -> work.drag((mx, my) -> {
                    float tx = Math.max(0, Math.min(1, (mx - plot) / (float) (right - plot)));
                    float ty = (float) Math.max(-2, Math.min(3, high - (my - top) / scale));
                    if (first) {
                        key.x1 = tx;
                        key.y1 = ty;
                    } else {
                        key.x2 = tx;
                        key.y2 = ty;
                    }
                }));
                int row = y + step * (1 + i);
                int cell = controls / 2;
                c.box(x, row, x + 2, row + step - 1, color);
                work.field(c, prefix + "curve_x" + i, "X" + (i + 1) + " " + number(hx), number(hx),
                        x + 3, row, cell - 4, step - 1, raw -> {
                            float value = parse(raw, 0, 1);
                            if (first) key.x1 = value;
                            else key.x2 = value;
                        });
                work.field(c, prefix + "curve_y" + i, "Y" + (i + 1) + " " + number(hy), number(hy),
                        x + cell, row, cell, step - 1, raw -> {
                            float value = parse(raw, -2, 3);
                            if (first) key.y1 = value;
                            else key.y2 = value;
                        });
            }
        } else if (editable) {
            work.button(c, prefix + "to_bezier", work.t("bezier"), x, y + step, controls, step - 1, false,
                    () -> key.curve = Curve.BEZIER);
        }
    }
}
