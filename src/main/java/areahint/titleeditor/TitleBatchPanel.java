package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleKeyBatch.Lane;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Anchor;
import areahint.titleeditor.TitleTimeline.Clip;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 联合页只列出已经打点的通道。选择归属片段，不从当前图层或播放头猜测操作目标。 */
final class TitleBatchPanel {
    private static final String[] SCOPES = {"batch_all", "layers", "audio", "batch_selected"};
    private static final Property[] PROPERTIES = Property.values();
    private final TitleWorkspace work;
    private final TitleTracksPanel tracks;
    private final Map<Key, Lane> selected = new LinkedHashMap<>();
    private final List<Lane> rows = new ArrayList<>();
    private Style style;
    private Key focus;
    private Key clicked;
    private long clickedAt;
    private int scope;
    private TitleKeyBatch.Clipboard clipboard;
    private Box box;
    int scroll;

    TitleBatchPanel(TitleWorkspace work, TitleTracksPanel tracks) {
        this.work = work;
        this.tracks = tracks;
    }

    private String t(String id) { return work.t(id); }

    private boolean includes(Layer layer) {
        if (layer == null) return scope == 0 || scope == 2;
        return scope != 2 && (scope != 3 || work.selected.contains(layer));
    }

    private void sync() {
        if (style != work.style()) {
            style = work.style();
            rows.clear();
            selected.clear();
            focus = null;
            clipboard = null;
            clicked = null;
            scroll = 0;
            box = null;
        }
        selected.entrySet().removeIf(entry -> {
            Lane lane = entry.getValue();
            Key key = entry.getKey();
            return !includes(lane.layer) || !lane.usable(style) || !lane.keys().contains(key) || lane.time(style, key) < 0;
        });
        refocus();
    }

    private void refocus() {
        if (!selected.containsKey(focus)) focus = selected.isEmpty() ? null : selected.keySet().iterator().next();
    }

    private void scan() {
        sync();
        rows.clear();
        for (int i = style.layers.size() - 1; i >= 0; i--) {
            Layer layer = style.layers.get(i);
            if (!includes(layer)) continue;
            for (Clip clip : layer.clips) {
                for (Property property : PROPERTIES) {
                    if (!clip.animation.channel(property).isEmpty() && TitleKeyPanel.supports(layer.source, property))
                        include(new Lane(layer, null, clip, property));
                }
            }
        }
        if (includes(null)) for (TitleAudio.Track track : style.audio) {
            for (TitleAudio.Clip clip : track.clips)
                if (!clip.time.animation.channel(Property.OPACITY).isEmpty())
                    include(new Lane(null, track, clip.time, Property.OPACITY));
        }
    }

    private void include(Lane lane) {
        for (Key key : lane.keys()) if (lane.time(style, key) >= 0) {
            rows.add(lane);
            break;
        }
    }

    // 只记录位置索引。撤销、重做及返回组件后重新找到新草稿中的键对象。
    int[] snapshot() {
        sync();
        if (selected.isEmpty()) return new int[0];
        int[] data = new int[1 + 4 * selected.size()];
        int offset = 1;
        for (Map.Entry<Key, Lane> entry : selected.entrySet()) {
            Lane lane = entry.getValue();
            if (entry.getKey() == focus) data[0] = offset;
            data[offset++] = lane.owner(style);
            data[offset++] = lane.index();
            data[offset++] = lane.property.ordinal();
            data[offset++] = lane.keys().indexOf(entry.getKey());
        }
        return data;
    }

    void restore(int[] data) {
        selected.clear();
        sync();
        for (int i = 1; i < data.length; i += 4) {
            int owner = data[i], clip = data[i + 1], point = data[i + 3];
            Layer layer = owner >= 0 ? style.layers.get(owner) : null;
            TitleAudio.Track track = owner < 0 ? style.audio.get(-1 - owner) : null;
            Clip item = layer == null ? track.clips.get(clip).time : layer.clips.get(clip);
            Lane lane = new Lane(layer, track, item, PROPERTIES[data[i + 2]]);
            if (point >= 0 && point < lane.keys().size() && includes(layer) && !lane.locked()) {
                Key key = lane.keys().get(point);
                if (i == data[0]) focus = key;
                selected.put(key, lane);
            }
        }
        refocus();
    }

    boolean clear() {
        boolean had = !selected.isEmpty();
        selected.clear();
        focus = null;
        return had;
    }

    void selectAll() {
        scan();
        clear();
        for (Lane lane : rows) if (!lane.locked()) addRow(lane);
        refocus();
    }

    void span(TitleTracksPanel.Span span) {
        sync();
        selected.forEach((point, lane) -> span.include(lane.time(style, point)));
        if (!span.valid() && focus != null) span.include(style, selected.get(focus).clip);
    }

    private void addRow(Lane lane) {
        for (Key key : lane.keys()) if (lane.time(style, key) >= 0) selected.put(key, lane);
    }

    private void rowPress(Lane lane) {
        if (lane.locked()) { work.panel.warn("lock"); return; }
        clicked = null;
        boolean additive = work.ctrl || work.shift, all = true;
        if (!additive) {
            clear();
            focusClip(lane);
        }
        for (Key key : lane.keys()) if (lane.time(style, key) >= 0 && !selected.containsKey(key)) all = false;
        if (additive && all) lane.keys().forEach(selected::remove);
        else addRow(lane);
        refocus();
    }

    void jump(int direction) {
        scan();
        long head = work.transport.position(), best = -1;
        int row = 0;
        for (int i = 0; i < rows.size(); i++) {
            Lane lane = rows.get(i);
            for (Key key : lane.keys()) {
                long at = lane.time(style, key);
                if (at < 0 || direction * (at - head) <= 0) continue;
                if (best < 0 || direction * (at - best) < 0) {
                    best = at;
                    row = i;
                }
            }
        }
        if (best >= 0) {
            scroll = row;
            tracks.seek(best);
        }
    }

    private void seekFocus() {
        if (focus != null) tracks.seek(selected.get(focus).time(style, focus));
    }

    private void focusClip(Lane lane) {
        if (lane.layer != null) work.selectClip(lane.clip);
        else work.audio.select(lane.track, lane.track.clips.get(lane.index()));
    }

    void nudge(int steps) {
        sync();
        if (focus == null) return;
        TitleKeyBatch batch = new TitleKeyBatch(style, selected);
        if (batch.setTime(batch.first + steps * (tracks.snap ? TitleTiming.TICK_MS : 1), false)) seekFocus();
        else work.panel.warn("key_conflict");
    }

    private void curve(Curve curve) { selected.keySet().forEach(key -> key.curve = curve); }

    private boolean paste(TitleKeyBatch.Clipboard source, long head) {
        Map<Key, Lane> result = source.paste(style, head);
        if (result == null) return false;
        clear();
        selected.putAll(result);
        refocus();
        tracks.seek(head);
        return true;
    }

    void shortcut(int key) {
        sync();
        if (key == 86) {
            if (clipboard != null) {
                if (!clipboard.matches(this::includes)) work.panel.warn("batch_filter_paste");
                else if (!paste(clipboard, work.transport.position())) work.panel.warn("batch_conflict");
            }
            return;
        }
        if (focus == null) return;
        if (key == 298) { curve(Curve.EASE); return; }
        if (key == 67 || key == 88 || key == 68) {
            TitleKeyBatch batch = new TitleKeyBatch(style, selected);
            TitleKeyBatch.Clipboard data = new TitleKeyBatch.Clipboard(style, selected, batch.first);
            if (key == 68) {
                long step = tracks.snap ? TitleTiming.TICK_MS : 1;
                if (!paste(data, work.transport.position()) && !paste(data, batch.last + step)
                        && !paste(data, batch.first + step) && !paste(data, batch.first - step))
                    work.panel.warn("batch_conflict");
                return;
            }
            clipboard = data;
        }
        if (key == 88 || key == 261) {
            selected.forEach((point, lane) -> lane.clip.animation.keys(lane.property).remove(point));
            clear();
        }
    }

    void release() { box = null; }

    private void menu(Lane lane, TitleTrackAxis axis) {
        if (lane.locked()) { work.panel.warn("lock"); return; }
        Key hit = tracks.keys.nearest(axis, lane.clip, lane.property);
        if (hit == null) { tracks.menu.ruler(tracks.cursorTime(axis)); return; }
        long at = lane.time(style, hit);
        tracks.menu.keys(at, hit.curve, selected.containsKey(hit) ? selected.size() : 1, () -> {
            work.shortcuts.pressed("view_batch");
            clicked = null;
            if (!selected.containsKey(hit)) clear();
            selected.put(hit, lane);
            focus = hit;
            focusClip(lane);
            tracks.seek(at);
        }, this::curve, () -> shortcut(68), () -> shortcut(261));
    }

    private void press(Lane lane, int row, int top, int step, int visible, TitleTrackAxis axis) {
        int px = work.mouseX;
        Key hit = tracks.keys.nearest(axis, lane.clip, lane.property);
        boolean toggle = work.ctrl || work.shift;
        if (hit == null) {
            clicked = null;
            if (!toggle) {
                clear();
                tracks.seek(axis.snap(axis.time(px), null, true));
            }
            box = new Box(row, top, step, visible, axis);
            work.drag(box::drag);
            return;
        }
        if (lane.locked()) { work.panel.warn("lock"); return; }
        long time = lane.time(style, hit);
        tracks.seek(time);
        if (toggle) {
            clicked = null;
            if (selected.remove(hit) == null) selected.put(hit, lane);
            refocus();
            return;
        }
        focusClip(lane);
        if (clicked == hit && work.now >= clickedAt && work.now - clickedAt < 320) {
            clicked = null;
            tracks.openKey(lane, hit);
            return;
        }
        clicked = hit;
        clickedAt = work.now;
        if (!selected.containsKey(hit)) clear();
        selected.put(hit, lane);
        focus = hit;
        TitleKeyBatch batch = new TitleKeyBatch(style, selected);
        boolean stretch = work.alt;
        work.drag((mx, my) -> {
            if (mx != px) clicked = null;
            long next = mx == px ? time : axis.snap(time + axis.delta(mx - px), null, true);
            if (!batch.drag(time, next, stretch)) {
                batch.setTime(batch.first, false);
                work.panel.warn("key_conflict");
            }
            seekFocus();
        });
    }

    /** 框选用完整行号记录起点。拖到列表边缘自动翻行，窄屏也能跨页选择。 */
    private final class Box {
        final Map<Key, Lane> prior = new LinkedHashMap<>(selected);
        final int x = work.mouseX, y = work.mouseY;
        final int row, top, step, visible;
        final TitleTrackAxis axis;
        int left, right, end;
        long nextScroll;
        boolean active;

        Box(int row, int top, int step, int visible, TitleTrackAxis axis) {
            this.row = row;
            this.top = top;
            this.step = step;
            this.visible = visible;
            this.axis = axis;
        }

        void drag(int mx, int my) {
            if (!active && Math.abs(x - mx) < 2 && Math.abs(y - my) < 2) return;
            active = true;
            left = Math.max(axis.x - 3, Math.min(x, mx));
            right = Math.min(axis.right + 3, Math.max(x, mx));
            end = Math.min(rows.size() - 1, scroll + Math.max(0, Math.min(visible - 1, (my - top) / step)));
            selected.clear();
            selected.putAll(prior);
            for (int i = Math.min(row, end); i <= Math.max(row, end); i++) {
                Lane lane = rows.get(i);
                if (lane.locked()) continue;
                for (Key key : lane.keys()) {
                    long time = lane.time(style, key);
                    if (time < 0 || !axis.visible(time)) continue;
                    int px = axis.pixel(time);
                    if (px < left || px > right) continue;
                    if (prior.containsKey(key)) selected.remove(key);
                    else selected.put(key, lane);
                }
            }
            refocus();
        }

        void scroll() {
            if (!active || work.now < nextScroll) return;
            if (work.mouseY < top && scroll > 0) scroll--;
            else if (work.mouseY >= top + visible * step && scroll + visible < rows.size()) scroll++;
            else return;
            nextScroll = work.now + 110;
            drag(work.mouseX, work.mouseY);
        }

        void draw(Canvas c) {
            if (!active) return;
            int t = top + Math.max(0, Math.min(row, end) - scroll) * step;
            int b = top + Math.min(visible, Math.max(row, end) - scroll + 1) * step;
            if (t < b) {
                c.box(left, t, right + 1, b, 0x4040bbdd);
                c.box(left, t, right + 1, t + 1, ACCENT);
                c.box(left, b - 1, right + 1, b, ACCENT);
                c.box(left, t, left + 1, b, ACCENT);
                c.box(right, t, right + 1, b, ACCENT);
            }
        }
    }

    private void field(Canvas c, int x, int y, int w, long value, boolean span) {
        String raw = tracks.format(value);
        TitleKeyBatch[] initial = new TitleKeyBatch[1];
        work.field(c, span ? "batch_span" : "batch_time", (span ? "↔ " : "→ ") + raw, raw, x, y, w, 15, input -> {
            if (initial[0] == null) initial[0] = new TitleKeyBatch(style, selected);
            if (!initial[0].setTime(tracks.parse(input), span)) throw new IllegalArgumentException();
            seekFocus();
        });
        if (work.mouseX >= x && work.mouseX < x + w && work.mouseY >= y && work.mouseY < y + 15)
            work.hint(t(span ? "key_span" : "start") + " · " + raw + " " + tracks.unit());
    }

    private void tools(Canvas c, int x, int y, int w) {
        int cell = w / 8;
        work.button(c, "batch_scope", t(SCOPES[scope]), x, y, cell - 1, 15, scope != 0, () -> {
            scope = (scope + 1) % SCOPES.length;
            scroll = 0;
            clear();
        });
        work.button(c, "batch_selection", focus == null ? t("select_all") : selected.size() + " ◆",
                x + cell, y, cell - 1, 15, focus != null, () -> { if (!clear()) selectAll(); });
        if (focus == null) {
            work.panel.label(c, t(rows.isEmpty() ? "batch_empty" : "batch_hint"), x + 2 * cell + 2, y + 3, w - 2 * cell - 3, MUTED);
            return;
        }
        work.button(c, "batch_duplicate", t("duplicate"), x + 2 * cell, y, cell - 1, 15, false, () -> shortcut(68));
        work.button(c, "batch_delete", t("remove"), x + 3 * cell, y, cell - 1, 15, false, () -> shortcut(261));
        work.button(c, "batch_curve", t(TitleKeyPanel.CURVES[focus.curve.ordinal()]),
                x + 4 * cell, y, cell - 1, 15, false,
                () -> curve(Curve.values()[(focus.curve.ordinal() + 1) % Curve.values().length]));
        work.button(c, "batch_anchor", t(TitleTracksPanel.BINDINGS[focus.anchor.ordinal()]),
                x + 5 * cell, y, cell - 1, 15, false, () -> {
                    Anchor next = Anchor.values()[(focus.anchor.ordinal() + 1) % Anchor.values().length];
                    if (!new TitleKeyBatch(style, selected).bind(next)) work.panel.warn("key_conflict");
                });
        long min = Long.MAX_VALUE, max = 0;
        for (Map.Entry<Key, Lane> entry : selected.entrySet()) {
            long time = entry.getValue().time(style, entry.getKey());
            min = Math.min(min, time);
            max = Math.max(max, time);
        }
        field(c, x + 6 * cell, y, cell - 1, min, false);
        if (max > min) field(c, x + 7 * cell, y, w - 7 * cell, max - min, true);
    }

    void draw(Canvas c, int x, int y, int w, int h, int header, TitleTrackAxis axis) {
        scan();
        int top = y + 46, count = rows.size();
        int visible = Math.max(1, (h - 46) / 13);
        int step = Math.min(23, (h - 46) / Math.max(1, Math.min(count, visible)));
        scroll = Math.max(0, Math.min(scroll, count - visible));
        if (box != null) box.scroll();
        tools(c, x, y + 16, w);
        tracks.ruler(c, x, y + 32, header, axis, count, visible);
        for (int i = 0; i < Math.min(visible, count); i++) {
            int row = i + scroll, ty = top + i * step, mid = ty + step / 2;
            Lane lane = rows.get(row);
            int owner = lane.owner(style), clip = lane.index();
            boolean audio = owner < 0, locked = lane.locked();
            String id = (audio ? "A" + (-1 - owner) : "V" + owner) + "_" + clip + (audio ? "" : "_" + lane.property);
            String name = (audio ? "A" + -owner : "V" + (owner + 1)) + " / " + (clip + 1)
                    + " · " + (audio ? t("volume") : tracks.keys.name(lane.property));
            String label = audio ? lane.track.label : lane.layer.label;
            if (!label.isEmpty()) name += " · " + label;
            boolean marked = false;
            for (Key key : lane.keys()) if (selected.containsKey(key)) { marked = true; break; }
            work.button(c, "batch_row_" + id, locked ? t("lock") + " " + name : name, x, ty, header - 1, step - 1,
                    marked, () -> rowPress(lane));
            c.box(axis.x - 2, ty, axis.right + 3, ty + step - 1, locked ? 0xff252932 : 0xff172535);
            int l = Math.max(axis.x, axis.pixel(lane.clip.start(style)));
            int r = Math.min(axis.right + 1, axis.pixel(lane.clip.end(style)) + 1);
            if (l < r) c.box(l, ty + 1, r, ty + step - 2, locked ? 0xff333842 : audio ? 0xff423459 : 0xff21445a);
            for (Key key : lane.keys()) {
                long time = lane.time(style, key);
                if (time < 0 || !axis.visible(time)) continue;
                int px = axis.pixel(time);
                int color = locked ? MUTED : selected.containsKey(key) ? 0xffffcd76 : audio ? 0xffd7a6ff : ACCENT;
                for (int n = -3; n <= 3; n++) c.box(px - 3 + Math.abs(n), mid + n, px + 4 - Math.abs(n), mid + n + 1, color);
                if (lane.property.color()) c.box(px - 1, mid - 1, px + 2, mid + 2, 0xff000000 | (int) key.value);
                if (Math.abs(px - work.mouseX) <= 4 && Math.abs(mid - work.mouseY) <= step / 2)
                    work.hint(name + " · " + tracks.format(time) + " " + tracks.unit() + " · "
                            + (lane.property.color() ? TitleColor.hex((int) key.value, false) : String.valueOf(key.value)));
            }
            work.panel.timelineRegion("batch_lane_" + id, axis.x - 3, ty, axis.right - axis.x + 7, step - 1,
                    () -> press(lane, row, top, step, visible, axis), () -> menu(lane, axis));
        }
        if (box != null) box.draw(c);
    }
}
