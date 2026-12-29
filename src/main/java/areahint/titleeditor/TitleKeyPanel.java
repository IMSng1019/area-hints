package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Anchor;
import areahint.titleeditor.TitleTimeline.Clip;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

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
    private Clip owner;
    private final Map<Key, Property> chosen = new LinkedHashMap<>();
    private final List<Mark> marks = new ArrayList<>();
    private TitleKeyGroup.Clipboard groupClipboard;
    private int[] marquee;
    private boolean deselected;
    private boolean rejected;

    private static final class Mark {
        final Key key;
        final Property property;
        final int x, y;
        Mark(Key key, Property property, int x, int y) {
            this.key = key;
            this.property = property;
            this.x = x;
            this.y = y;
        }
    }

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
    private static final Property[] INSTANCE = {Property.X, Property.Y, Property.SCALE, Property.ROTATION, Property.OPACITY};
    private static final Property[] IMAGE = {Property.X, Property.Y, Property.SCALE, Property.ROTATION,
            Property.OPACITY, Property.REVEAL, Property.APERTURE};
    private static Property[] channels(Source source) {
        return source == Source.IMAGE ? IMAGE : source == Source.COMPONENT ? INSTANCE : ALL;
    }

    // 列表、粘贴和素材库统一使用当前类型真正可以编辑和播放的通道。
    static boolean supports(Source source, Property property) {
        for (Property item : channels(source)) if (item == property) return true;
        return false;
    }

    static boolean supports(Source source, TitleAnimation animation) {
        if (channels(source) == ALL) return true;
        if (!animation.units.empty()) return false;
        for (Property property : ALL)
            if (!supports(source, property) && !animation.channel(property).isEmpty()) return false;
        return true;
    }

    private Property[] channels() {
        Property[] base = channels(work.layer() == null ? null : work.layer().source);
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

    String name(Property p) {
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

    private void sync() {
        Clip active = clip();
        if (owner != active) {
            chosen.clear();
            owner = active;
            selected = null;
            deselected = false;
            rejected = false;
        }
        if (active == null || chosen.isEmpty()) return;
        chosen.entrySet().removeIf(e -> !active.animation.channel(e.getValue()).contains(e.getKey())
                || !available(e.getKey()) || audio == null && !supports(work.layer().source, e.getValue()));
        if (!chosen.containsKey(selected)) selected = chosen.isEmpty() ? null : chosen.keySet().iterator().next();
    }

    void beginLanes() {
        sync();
        marks.clear();
    }

    boolean chosen(Key key) { return chosen.containsKey(key); }

    void span(TitleTracksPanel.Span span) {
        sync();
        for (Key key : chosen.keySet()) span.include(time(key));
        if (!span.valid()) span.include(work.style(), clip());
    }

    int[] snapshot() {
        sync();
        int[] state = new int[chosen.size() * 2 + 1];
        state[0] = deselected ? -1 : 0;
        int i = 1;
        for (Map.Entry<Key, Property> item : chosen.entrySet()) {
            if (item.getKey() == selected) state[0] = i;
            state[i++] = item.getValue().ordinal();
            state[i++] = owner.animation.channel(item.getValue()).indexOf(item.getKey());
        }
        return state;
    }

    void restore(int[] state) {
        chosen.clear();
        owner = clip();
        selected = null;
        rejected = false;
        deselected = state[0] < 0;
        if (owner == null) return;
        for (int i = 1; i < state.length; i += 2) {
            Property property = ALL[state[i]];
            List<Key> list = owner.animation.channel(property);
            int index = state[i + 1];
            if (index < 0 || index >= list.size()) continue;
            Key key = list.get(index);
            chosen.put(key, property);
            if (i == state[0]) selected = key;
        }
        if (audio == null && selected != null) work.property = chosen.get(selected);
    }

    private void clear(boolean explicit) {
        owner = clip();
        selected = null;
        chosen.clear();
        deselected = explicit;
        rejected = false;
    }

    void selectAll() {
        if (!editable()) return;
        clear(true);
        Property[] all = audio == null ? channels() : new Property[]{Property.OPACITY};
        for (Property property : all) {
            for (Key key : clip().animation.channel(property)) if (available(key)) chosen.put(key, property);
        }
        focusFirst();
    }

    // 通道名上的修饰键选择该行裁切范围内的全部点，已有完整选择则仅移除这一行。
    private void channelPress(Property property) {
        if (!(work.ctrl || work.shift) || !editable()) {
            clear(false);
            work.property = property;
            return;
        }
        sync();
        boolean all = true;
        for (Key key : clip().animation.channel(property)) {
            if (available(key) && !chosen.containsKey(key)) { all = false; break; }
        }
        if (all) chosen.values().removeIf(p -> p == property);
        else for (Key key : clip().animation.channel(property)) if (available(key)) chosen.put(key, property);
        focusFirst();
    }

    void nudge(int delta) {
        if (!editable()) return;
        sync();
        if (chosen.isEmpty()) return;
        TitleKeyGroup group = group();
        long step = tracks.snap ? TitleTiming.TICK_MS : 1;
        if (!group.setTime(group.first + delta * step, false)) {
            work.panel.warn("key_conflict");
            return;
        }
        tracks.seek(time(selected));
    }

    private void focusFirst() {
        deselected = chosen.isEmpty();
        selected = deselected ? null : chosen.keySet().iterator().next();
        if (audio == null && selected != null) work.property = chosen.get(selected);
    }

    private void toggle(Key key, Property property) {
        if (!editable()) return;
        sync();
        if (chosen.remove(key) == null) chosen.put(key, property);
        focusFirst();
        tracks.seek(time(key));
    }

    private boolean multiple() {
        sync();
        return chosen.size() > 1;
    }

    boolean dropSelection() {
        if (!multiple()) return false;
        clear(true);
        return true;
    }

    private TitleKeyGroup group() {
        return new TitleKeyGroup(work.style(), clip(), chosen);
    }

    void select(Key key) {
        if (!available(key)) return;
        clear(false);
        selected = key;
        chosen.put(key, property());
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
        curve(Curve.EASE);
    }

    private void curve(Curve curve) {
        if (!editable()) return;
        if (multiple()) chosen.keySet().forEach(key -> key.curve = curve);
        else {
            Key key = current();
            if (key != null) key.curve = curve;
        }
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
        sync();
        if (clip() == null || deselected || list().isEmpty()) return null;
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
        if (key == 65) { selectAll(); return; }
        if (key == 86 && groupClipboard != null) {
            pasteGroup(groupClipboard, work.transport.position());
            return;
        }
        if (key == 67 || key == 88) {
            if (multiple()) {
                groupClipboard = new TitleKeyGroup.Clipboard(group());
                clipboard = null;
                if (key == 88) delete();
                return;
            }
            Key point = current();
            if (point == null) return;
            groupClipboard = null;
            clipboard = point.copy();
            copiedProperty = property();
        }
        if (key == 261 || key == 88) delete();
        else if (key == 68) duplicate();
        else if (key == 86 && clipboard != null && copiedProperty == property()) paste(clipboard);
    }

    private boolean pasteGroup(TitleKeyGroup.Clipboard data, long position) {
        if (audio == null && !data.supports(work.layer().source)) {
            work.panel.warn("motion_unsupported");
            return false;
        }
        Map<Key, Property> result = data.paste(work.style(), clip(), position);
        if (result == null) { rejected = true; return false; }
        clear(false);
        chosen.putAll(result);
        focusFirst();
        tracks.seek(position);
        return true;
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
            Key previous = points.get(points.size() - 2);
            // 切换曲线只移动属性焦点，播放头仍在末点。多选时不能顺带选中原来未选的点。
            if (multiple()) {
                if (chosen.containsKey(previous)) selected = previous;
            } else {
                clear(false);
                chosen.put(previous, property());
                selected = previous;
            }
        }
    }

    void delete() {
        if (editable()) {
            if (multiple()) chosen.forEach((key, p) -> clip().animation.keys(p).remove(key));
            else list().remove(current());
            clear(false);
        }
    }

    void duplicate() {
        if (editable() && multiple()) {
            TitleKeyGroup group = group();
            TitleKeyGroup.Clipboard data = new TitleKeyGroup.Clipboard(group);
            long step = tracks.snap ? TitleTiming.TICK_MS : 1;
            if (!pasteGroup(data, work.transport.position()) && !pasteGroup(data, group.last + step))
                pasteGroup(data, group.first - step - (group.last - group.first));
            return;
        }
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

    // 批量操作面板同时展示点数、第一点时刻和整组跨度，避免把属性值输入框误当批量改值。
    private void groupTools(Canvas c, int x, int y, int w, int cell, String prefix) {
        Key focus = selected;
        String count = chosen.size() + " ◆";
        work.button(c, prefix + "key_selection", count, x, y, cell - 1, 15, true, () -> {
            if (audio == null) work.property = chosen.get(focus);
            select(focus);
        });
        work.button(c, prefix + "key_all", work.t("select_all"), x + cell, y, cell - 1, 15, false, this::selectAll);
        work.button(c, prefix + "key_duplicate", work.t("duplicate"), x + cell * 2, y, cell - 1, 15, false, this::duplicate);
        work.button(c, prefix + "key_delete", work.t("remove"), x + cell * 3, y, cell - 1, 15, false, this::delete);
        work.button(c, prefix + "key_curve", work.t(CURVES[focus.curve.ordinal()]), x + cell * 4, y, cell - 1, 15, false, () -> {
            Curve next = Curve.values()[(focus.curve.ordinal() + 1) % Curve.values().length];
            chosen.keySet().forEach(k -> k.curve = next);
        });
        work.button(c, prefix + "key_anchor", work.t(TitleTracksPanel.BINDINGS[focus.anchor.ordinal()]),
                x + cell * 5, y, cell - 1, 15, false,
                () -> rejected = !group().bind(Anchor.values()[(focus.anchor.ordinal() + 1) % Anchor.values().length]));
        long low = Long.MAX_VALUE, high = 0;
        for (Key key : chosen.keySet()) {
            long ms = time(key);
            low = Math.min(low, ms);
            high = Math.max(high, ms);
        }
        groupField(c, prefix + "key_time", low, x + cell * 6, y, cell - 1, false);
        if (high > low) groupField(c, prefix + "key_span", high - low, x + cell * 7, y, w - 7 * cell, true);
        if (work.mouseX >= x && work.mouseX < x + cell && work.mouseY >= y && work.mouseY < y + 15)
            work.hint(work.t("key_batch"));
    }

    private void groupField(Canvas c, String id, long ms, int x, int y, int w, boolean span) {
        String raw = tracks.format(ms);
        // 仅在开始输入时创建时间快照。输入中每次重绘保留最初那份快照。
        TitleKeyGroup[] start = new TitleKeyGroup[1];
        work.field(c, id, (span ? "↔ " : "→ ") + raw, raw, x, y, w, 15, value -> {
            if (start[0] == null) start[0] = group();
            if (!start[0].setTime(tracks.parse(value), span)) throw new IllegalArgumentException();
            tracks.seek(time(selected));
        });
        if (work.mouseX >= x && work.mouseX < x + w && work.mouseY >= y && work.mouseY < y + 15)
            work.hint(work.t(span ? "key_span" : "start") + " · " + raw + " " + tracks.unit());
    }

    void tools(Canvas c, int x, int y, int w) {
        int cell = w / 8;
        Property property = property();
        String prefix = audio == null ? "" : "audio_";
        if (rejected) work.hint(work.t("key_conflict"));
        if (multiple() && editable()) {
            groupTools(c, x, y, w, cell, prefix);
            return;
        }
        if (audio == null)
            work.button(c, "key_property", name(property), x, y, cell - 1, 15, true,
                    () -> { clear(false); work.property = channel(1); });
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
                row == 0, () -> channelPress(property));
        if (work.mouseX >= x && work.mouseX < x + width && work.mouseY >= y && work.mouseY < y + h)
            work.hint(name(property) + " · " + work.t("key_select_channel"));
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
            marks.add(new Mark(key, property, px, mid));
            int color = chosen.containsKey(key) ? 0xffffcd76 : key == active ? WHITE : ACCENT;
            for (int i = -3; i <= 3; i++) {
                c.box(px - 3 + Math.abs(i), mid + i, px + 4 - Math.abs(i), mid + i + 1, color);
            }
            if (property.color()) c.box(px - 1, mid - 1, px + 2, mid + 2, 0xff000000 | (int) key.value);
            if (work.mouseY >= y && work.mouseY < y + h && Math.abs(px - work.mouseX) <= 4) {
                work.hint(name(property) + " = " + display(property, key.value) + " · " + tracks.format(ms) + " " + tracks.unit());
            }
        }
        work.panel.timelineRegion("key_lane_" + property, axis.x - 3, y, axis.right - axis.x + 7, h, () -> {
            Key nearest = nearest(axis, clip, property);
            if (nearest == null) {
                if (!work.ctrl && !work.shift) tracks.seek(axis.snap(axis.time(work.mouseX), null, true));
                if (editable()) boxSelect(axis, new ArrayList<>(marks));
            } else if (!pressPoint(nearest, property, axis, 0)) {
                work.property = property;
                select(nearest);
                if (!editable()) return;
                int x0 = work.mouseX;
                long source = nearest.source(timing()), start = time(nearest);
                // 保留抓取点和菱形中心的偏移，纯竖向拖动不把变速片段中的源时刻重新取整。
                work.drag((mx, my) -> {
                    if (mx == x0) moveSource(nearest, source);
                    else move(nearest, axis.snap(start + axis.delta(mx - x0), null, true));
                });
            }
        }, () -> {
            if (editable()) menu(axis, clip, property, () -> work.shortcuts.pressed("view_keys"));
            else work.panel.warn("lock");
        });
    }

    // 右击未选中的音频片段时也按该片段的裁切范围命中，不能读取上一条音轨的点。
    Key nearest(TitleTrackAxis axis, Clip target, Property property) {
        Key nearest = null;
        int best = 6;
        for (Key key : target.animation.channel(property)) {
            long ms = target.keyTime(work.style(), key);
            if (ms < 0 || !axis.visible(ms)) continue;
            int distance = Math.abs(axis.pixel(ms) - work.mouseX);
            if (distance < best) {
                nearest = key;
                best = distance;
            }
        }
        return nearest;
    }

    void menu(TitleTrackAxis axis, Clip target, Property property, Runnable focus) {
        Key hit = nearest(axis, target, property);
        TitleTimelineMenu menu = tracks.menu;
        if (hit == null) {
            long at = tracks.cursorTime(axis);
            if (at < target.start(work.style()) || at > target.end(work.style())) { menu.ruler(at); return; }
            menu.open(audio == null ? name(property) : work.t("volume"), at);
            if (target.animation.channel(property).size() < TitleAnimation.MAX_KEYS)
                menu.add("add_key", "+ " + work.t("keys"), () -> {
                    focus.run();
                    tracks.seek(at);
                    if (audio == null) insert(property);
                    else insert();
                });
            else work.panel.warn("key_conflict");
            return;
        }
        int count = chosen.containsKey(hit) ? chosen.size() : 1;
        menu.keys(target.keyTime(work.style(), hit), hit.curve, count, () -> {
            focus.run();
            if (audio == null) work.property = property;
            if (count == 1) select(hit);
            else {
                selected = hit;
                tracks.seek(time(hit));
            }
        }, this::curve, this::duplicate, this::delete);
    }

    boolean pressPoint(Key key, Property property, TitleTrackAxis axis, int gainHeight) {
        rejected = false;
        if (work.ctrl || work.shift) {
            toggle(key, property);
            return true;
        }
        if (!multiple() || !chosen.containsKey(key) || !editable()) return false;
        selected = key;
        TitleKeyGroup group = group();
        long start = group.absolute(key);
        boolean stretch = work.alt;
        int x0 = work.mouseX, y0 = work.mouseY;
        tracks.seek(start);
        work.drag((mx, my) -> {
            long target = mx == x0 ? start : axis.snap(start + axis.delta(mx - x0), null, true);
            rejected = !group.drag(key, target, stretch);
            if (rejected) group.drag(key, start, false);
            if (gainHeight > 0) group.gain(rejected ? 0 : (y0 - my) / (float) gainHeight);
            tracks.seek(time(key));
        });
        return true;
    }

    void audioBox(TitleTrackAxis axis, int row, int h) {
        List<Mark> visible = new ArrayList<>();
        for (Key key : list()) {
            long at = time(key);
            if (at >= 0 && axis.visible(at)) visible.add(new Mark(key, Property.OPACITY,
                    axis.pixel(at), row + h - 4 - Math.round((h - 8) * key.value)));
        }
        boxSelect(axis, visible);
    }

    private void boxSelect(TitleTrackAxis axis, List<Mark> visible) {
        int left = work.mouseX, top = work.mouseY;
        boolean add = work.ctrl || work.shift;
        sync();
        if (!add) clear(true);
        Map<Key, Property> previous = new LinkedHashMap<>(chosen);
        work.drag((mx, my) -> {
            if (marquee == null && Math.abs(mx - left) < 2 && Math.abs(my - top) < 2) return;
            int l = Math.max(axis.x - 3, Math.min(mx, left)), r = Math.min(axis.right + 3, Math.max(mx, left));
            int t = Math.min(top, my), b = Math.max(top, my);
            marquee = new int[]{l, t, r, b};
            chosen.clear();
            chosen.putAll(previous);
            for (Mark mark : visible) {
                if (mark.x < l || mark.x > r || mark.y < t - 3 || mark.y > b + 3) continue;
                if (add && previous.containsKey(mark.key)) chosen.remove(mark.key);
                else chosen.put(mark.key, mark.property);
            }
            selected = chosen.isEmpty() ? null : chosen.keySet().iterator().next();
            deselected = chosen.isEmpty();
        });
    }

    void overlay(Canvas c, int top, int bottom) {
        if (marquee == null) return;
        int l = marquee[0], t = Math.max(top, marquee[1]), r = marquee[2] + 1, b = Math.min(bottom, marquee[3]+1);
        if (l >= r || t >= b) return;
        c.box(l, t, r, b, 0x4040bbdd);
        c.box(l, t, r, t + 1, ACCENT);
        c.box(l, b - 1, r, b, ACCENT);
        c.box(l, t, l + 1, b, ACCENT);
        c.box(r - 1, t, r, b, ACCENT);
    }

    void release() {
        if (marquee != null) focusFirst();
        marquee = null;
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
