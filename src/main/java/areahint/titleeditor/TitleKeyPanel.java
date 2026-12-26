package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Anchor;
import areahint.titleeditor.TitleTimeline.Clip;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 关键帧存源时间，界面只显示工程时刻。裁切或拉伸后仍能修改原来的属性曲线。 */
final class TitleKeyPanel {
    static final String[] CURVES = {"linear", "step", "ease", "bezier", "elastic"};
    private static final String[] PROPERTIES = {"X", "Y", "scale", "rotation", "opacity",
            "spacing", "outline", "glow", "background", "reveal", "wave", "blur", "particles", "aperture", "color", "gradient", "ink"};
    private final TitleWorkspace work;
    private final TitleTracksPanel tracks;
    private final TitleAudioPanel audio;
    private Key selected, clipboard;
    private Property copiedProperty;

    TitleKeyPanel(TitleWorkspace work, TitleTracksPanel tracks) {
        this(work, tracks, null);
    }

    TitleKeyPanel(TitleWorkspace work, TitleTracksPanel tracks, TitleAudioPanel audio) {
        this.work = work;
        this.tracks = tracks;
        this.audio = audio;
    }

    // 音量包络只占一个 0–1 通道，源时间映射、插值和控制柄与视觉关键帧共用。
    private Clip clip() { return audio == null ? work.clip() : audio.clip() == null ? null : audio.clip().time; }
    private static final Property[] ALL = Property.values();
    boolean animated;
    private static final Property[] IMAGE = {Property.X, Property.Y, Property.SCALE, Property.ROTATION,
            Property.OPACITY, Property.REVEAL, Property.APERTURE};
    private Property[] channels() {
        Property[] base = work.layer() != null && work.layer().source == TitleProject.Source.IMAGE ? IMAGE : ALL;
        Clip clip = clip();
        if (!animated || clip == null) return base;
        int count = 0;
        for (Property property : base) if (!clip.animation.channel(property).isEmpty()) count++;
        if (count == 0 || count == base.length) return base;
        Property[] filtered = new Property[count];
        int at = 0;
        for (Property property : base) if (!clip.animation.channel(property).isEmpty()) filtered[at++] = property;
        return filtered;
    }
    int count() { return channels().length; }
    Property channel(int row) {
        Property[] all = channels();
        for (int i = 0; i < all.length; i++) if (all[i] == work.property) return all[(i + row) % all.length];
        return all[row % all.length];
    }
    private Property property() { return audio == null ? channel(0) : Property.OPACITY; }
    private boolean editable() {
        return clip() != null && (audio == null ? !work.layer().locked : !audio.track().locked);
    }
    private List<Key> list() { return clip().animation.keys(property()); }
    private TitleTiming timing() { return clip().playTiming(work.style()); }

    // 原始时间顺序用于保存，面板的跳转、曲线相邻点则取实际播放顺序。
    private List<Key> ordered() {
        TitleTiming timing = timing();
        List<Key> points = new ArrayList<>();
        for (Key key : list()) if (available(key)) points.add(key);
        points.sort((a, b) -> Long.compare(a.source(timing), b.source(timing)));
        return points;
    }

    private String name(Property p) {
        String id = PROPERTIES[p.ordinal()];
        if (p == Property.X || p == Property.Y) return id;
        return work.t(id) + (p == Property.BACKGROUND || p == Property.REVEAL || p == Property.APERTURE ? " %" : "");
    }

    private static String number(float value) {
        return new BigDecimal(Float.toString(value)).stripTrailingZeros().toPlainString();
    }

    private String display(Property property, float value) {
        return property.color() ? TitleColor.hex((int) value, false) : number(value);
    }

    private float value(Property property, long ms) {
        TitleAnimation animation = clip().animation;
        if (!property.color() || !animation.channel(property).isEmpty()) return animation.value(property, ms, timing());
        // 首个点沿用当前可见的静态色；尚未启用渐变时，从文字本色开始。
        TitleFormat format = work.layer().format;
        if (property == Property.INK) return TitleColor.display(format.ink) & 0xffffff;
        if (property == Property.GRADIENT && !format.gradient.isEmpty()) return TitleColor.display(format.gradient) & 0xffffff;
        return work.studio.displayColor(work.layer()) & 0xffffff;
    }

    private static float parse(String raw, float min, float max) {
        float value = new BigDecimal(raw).floatValue();
        if (!(value >= min && value <= max)) throw new IllegalArgumentException();
        return value;
    }

    private long time(Key key) { return clip().keyTime(work.style(), key); }

    private long local(long absolute) {
        Clip clip = clip();
        Style style = work.style();
        return clip.source(style, Math.max(clip.start(style), Math.min(absolute, clip.end(style))));
    }

    // 创作属性的色块随播放头取样。试色临时建立当前时刻的点，取消只回收这一个点。
    boolean swatch(Canvas canvas, Property property, String id, int x, int y, int w, int h) {
        Clip clip = clip();
        if (clip == null || !tracks.keyed(property)) return false;
        long ms = local(work.transport.position());
        int rgb = (int) value(property, ms);
        List<Key> channel = clip.animation.keys(property);
        Key found = null;
        for (Key key : channel) if (key.source(timing()) == ms) found = key;
        if (found == null && channel.size() == TitleAnimation.MAX_KEYS) {
            work.panel.label(canvas, work.t("limit"), x, y + (h - 8) / 2, w, MUTED);
            return true;
        }
        boolean adding = found == null;
        Key point = adding ? new Key(ms, rgb) : found;
        String label = name(property) + " · " + tracks.format(clip.absolute(work.style(), ms)) + " " + tracks.unit();
        work.panel.colors.swatch(canvas, id, label, x, y, w, h, 0xff000000 | rgb, false, value -> {
            if (adding && !channel.contains(point)) clip.animation.put(property, point);
            point.value = value & 0xffffff;
        }, () -> {
            if (adding) channel.remove(point);
            else point.value = rgb;
        }, () -> {
            if (channel.contains(point)) {
                work.property = property;
                select(point);
            }
        });
        return true;
    }

    private Key at(long ms) {
        TitleTiming timing = timing();
        for (Key key : list()) if (key.source(timing) == ms) return key;
        return null;
    }

    void select(Key key) {
        if (!available(key)) return;
        selected = key;
        tracks.seek(time(key));
    }

    // 从属性栏打点允许加入此前没有关键帧的通道，不能让筛选把第一次打点写进其他属性。
    void insert(Property property) {
        work.property = property;
        boolean previous = animated;
        animated = false;
        insert();
        animated = previous;
    }

    void ease() {
        if (!editable()) return;
        Key key = current();
        if (key != null) key.curve = Curve.EASE;
    }

    // “+” 取当前插值建立控制点；重复点击已存在的点只进行选择。
    void insert() {
        if (!editable()) return;
        long ms = local(work.transport.position());
        Key key = at(ms);
        if (key == null) {
            if (list().size() >= TitleAnimation.MAX_KEYS) return;
            TitleAnimation animation = clip().animation;
            key = new Key(ms, value(property(), ms));
            animation.put(property(), key);
        }
        select(key);
    }

    private boolean available(Key key) {
        return clip().containsSource(work.style(), key.source(timing()));
    }

    Key current() {
        if (clip() == null || list().isEmpty()) return null;
        if (list().contains(selected) && available(selected)) return selected;
        Key nearest = null;
        for (Key key : list()) {
            if (!available(key)) continue;
            if (nearest == null || Math.abs(time(key) - work.transport.position())
                    < Math.abs(time(nearest) - work.transport.position())) nearest = key;
        }
        return nearest;
    }

    // 按播放头找严格相邻的可见点，不依赖上一次选中的对象，也不循环跳回片段另一端。
    void jump(int direction) {
        if (clip() == null) return;
        long head = work.transport.position(), distance = Long.MAX_VALUE;
        Key found = null;
        for (Key key : list()) {
            long ms = time(key), delta = (ms - head) * direction;
            if (ms >= 0 && delta > 0 && delta < distance) {
                found = key;
                distance = delta;
            }
        }
        if (found != null) select(found);
    }

    void shortcut(int key) {
        if (!editable()) return;
        if (key == 67 || key == 88) {
            Key point = current();
            if (point == null) return;
            clipboard = point.copy();
            copiedProperty = property();
        }
        if (key == 261 || key == 88) delete();
        else if (key == 68) duplicate();
        else if (key == 86 && clipboard != null && copiedProperty == property()) paste(clipboard);
    }

    void skip(int delta) {
        Key key = current();
        if (key == null) return;
        List<Key> points = ordered();
        int index = Math.floorMod(points.indexOf(key) + delta, points.size());
        select(points.get(index));
    }

    // 用户通常在补完末帧后打开曲线，此时默认编辑末帧之前的有效区间。
    void openCurve() {
        Key key = current();
        if (key == null) return;
        List<Key> points = ordered();
        if (points.size() > 1 && key == points.get(points.size() - 1)) {
            selected = points.get(points.size() - 2);
        }
    }

    void delete() {
        if (editable()) {
            list().remove(current());
            selected = null;
        }
    }

    void duplicate() {
        paste(current());
    }

    private void paste(Key original) {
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
        copy.move(timing(), ms);
        clip().animation.put(property(), copy);
        select(copy);
    }

    boolean move(Key key, long absolute) {
        return moveSource(key, local(absolute));
    }

    boolean moveSource(Key key, long ms) {
        if (!editable() || !list().contains(key) || !available(key) || !clip().containsSource(work.style(), ms)) return false;
        if (ms != key.source(timing())) {
            if (at(ms) != null) return false;
            list().remove(key);
            key.move(timing(), ms);
            clip().animation.put(property(), key);
        }
        select(key);
        return true;
    }

    private void bind(Key key) {
        // 切换基准保持当前落点，改工程时刻或拖动即可设置偏移。跳过会覆盖重合点的选项。
        Key next = key.copy();
        Anchor[] anchors = Anchor.values();
        for (int i = 1; i < anchors.length; i++) {
            next.bind(timing(), anchors[(key.anchor.ordinal() + i) % anchors.length]);
            boolean occupied = false;
            for (Key other : list()) if (other != key && other.sameTime(next)) occupied = true;
            if (occupied) continue;
            list().remove(key);
            key.restoreTime(next);
            clip().animation.put(property(), key);
            select(key);
            return;
        }
    }

    void tools(Canvas c, int x, int y, int w) {
        int cell = w / 8;
        Property property = property();
        String prefix = audio == null ? "" : "audio_";
        if (audio == null)
            work.button(c, "key_property", name(property), x, y, cell - 1, 15, true,
                    () -> work.property = channel(1));
        else work.panel.label(c, work.t("volume") + " %", x + 2, y + 3, cell - 4, ACCENT);
        if (!editable()) return;
        work.button(c, prefix + "key_add", "+ " + work.t("keys"), x + cell, y, cell - 1, 15, false, this::insert);
        Key key = current();
        if (key == null) return;
        work.button(c, prefix + "key_duplicate", work.t("duplicate"), x + cell * 2, y, cell - 1, 15, false, this::duplicate);
        work.button(c, prefix + "key_delete", work.t("remove"), x + cell * 3, y, cell - 1, 15, false, this::delete);
        work.button(c, prefix + "key_curve", work.t(CURVES[key.curve.ordinal()]), x + cell * 4, y, cell - 1, 15, false,
                () -> key.curve = Curve.values()[(key.curve.ordinal() + 1) % Curve.values().length]);
        String position = tracks.format(time(key));
        String binding = work.t(TitleTracksPanel.BINDINGS[key.anchor.ordinal()]);
        work.button(c, prefix + "key_anchor", binding, x + cell * 5, y, cell - 1, 15,
                key.anchor != Anchor.FIXED, () -> bind(key));
        if (work.mouseX >= x + cell * 5 && work.mouseX < x + cell * 6 && work.mouseY >= y && work.mouseY < y + 15) {
            String offset = key.offsetMs == 0 ? "" : (key.offsetMs > 0 ? " +" : " ") + key.offsetMs + " ms";
            if (key.anchor == Anchor.RATIO) binding += " " + number(Math.round(key.ratio * 10000) / 100f) + "%";
            work.hint(work.t("binding") + " · " + binding + offset + " → " + position + " " + tracks.unit());
        }
        Key old = key.copy();
        int oldIndex = list().indexOf(key);
        work.field(c, prefix + "key_time", position + " " + tracks.unit(), position, x + cell * 6, y, cell - 1, 15, raw -> {
            // 在压缩的时间轴上，不同源毫秒可能显示为同一刻，取消输入必须复原源时刻。
            if (position.equals(raw)) {
                list().remove(key);
                key.restoreTime(old);
                list().add(oldIndex, key);
                select(key);
                return;
            }
            long value = tracks.parse(raw);
            if (value < clip().start(work.style()) || value > clip().end(work.style())
                    || !move(key, value)) throw new IllegalArgumentException();
        });
        if (property.color()) {
            int rgb = (int) key.value, left = x + cell * 7, chip = Math.min(17, cell / 3);
            String hex = TitleColor.hex(rgb, false);
            work.panel.colors.swatch(c, "key_value", name(property), left, y, chip, 15, 0xff000000 | rgb, false,
                    color -> key.value = color & 0xffffff, () -> key.value = rgb);
            work.field(c, "key_value", hex, hex, left + chip + 1, y, w - cell * 7 - chip - 1, 15, raw -> {
                key.value = TitleColor.parse(raw, false) & 0xffffff;
                select(key);
            });
            return;
        }
        int multiplier = audio == null ? 1 : 100;
        String value = number(key.value * multiplier);
        float original = key.value;
        work.field(c, prefix + "key_value", "= " + value + (audio == null ? "" : "%"), value,
                x + cell * 7, y, w - cell * 7, 15, raw -> {
            key.value = raw.equals(value) ? original : parse(raw, property.min, property.max * multiplier) / multiplier;
            select(key);
        });
        if (work.mouseX >= x + cell * 7 && work.mouseX < x + w && work.mouseY >= y && work.mouseY < y + 15) {
            String operator = property == Property.SCALE || property == Property.OPACITY ? " × " : " + ";
            if (property == Property.REVEAL || property == Property.WAVE || property == Property.BLUR
                    || property == Property.PARTICLES || property == Property.APERTURE) operator = " = ";
            if (audio == null) work.hint(name(property) + operator + value + "  [" + number(property.min) + ", " + number(property.max) + "]");
            else work.hint(work.t("volume") + " × " + value + "%  [0, 100]");
        }
    }

    void lane(Canvas c, int x, int y, int header, int h, TitleTrackAxis axis, int row) {
        Clip clip = work.clip();
        if (clip == null) return;
        Property property = channel(row);
        String value = display(property, value(property, local(work.transport.position())));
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
            if (ms < 0 || !axis.visible(ms)) continue;
            int px = axis.pixel(ms);
            int color = key == active ? 0xffffcd76 : ACCENT;
            for (int i = -3; i <= 3; i++) {
                c.box(px - 3 + Math.abs(i), mid + i, px + 4 - Math.abs(i), mid + i + 1, color);
            }
            if (property.color()) c.box(px - 1, mid - 1, px + 2, mid + 2, 0xff000000 | (int) key.value);
            if (work.mouseY >= y && work.mouseY < y + h && Math.abs(px - work.mouseX) <= 4) {
                work.hint(name(property) + " = " + display(property, key.value) + " · " + tracks.format(ms) + " " + tracks.unit());
            }
        }
        work.region("key_lane_" + property, axis.x - 3, y, axis.right - axis.x + 7, h, () -> {
            work.property = property;
            Key nearest = null;
            int best = 6;
            for (Key key : list()) {
                long ms = time(key);
                if (ms < 0 || !axis.visible(ms)) continue;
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
        List<Key> points = ordered();
        int index = points.indexOf(key);
        work.button(c, "curve_prev", "<", x, y, 18, step - 1, false, () -> skip(-1));
        String caption = (index + 1) + "/" + points.size() + " · " + display(property(), key.value);
        if (index + 1 < points.size()) caption += " → " + display(property(), points.get(index + 1).value);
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
