package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Anchor;
import areahint.titleeditor.TitleTimeline.Clip;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 工作区下方的共享时间轴。只保存视口、工具和选择，时间全部从当前样式求得。 */
final class TitleTracksPanel {
    private static final String[] PAGES = {"tracks", "keys", "curve", "batch"};
    private static final int JOINT = 3;
    private static final String[] TOOLS = {"trim", "ripple", "roll", "stretch_time"};
    static final String[] BINDINGS = {"fixed_time", "start", "enter_end", "exit_start", "end", "ratio"};
    private static final String[] PHASES = {"enter", "hold", "exit"};
    private static final int[] COLORS = {0xff74baff, ACCENT, 0xffffb676};
    private static final int[] UNITS = {TitleTiming.TICK_MS, 1000, 1};
    private final TitleWorkspace work;
    final TitleKeyPanel keys;
    final TitleBatchPanel batch;
    private int page, tool, unit, scroll;
    private long start, span, dragSpan;
    private Layer focus;
    private Style current;
    private int laneHeight = 15, dropY, dropBottom, dropStep, viewportBottom;
    private TitleTrackAxis dropAxis, viewport;
    boolean snap = true;

    TitleTracksPanel(TitleWorkspace work) {
        this.work = work;
        keys = new TitleKeyPanel(work, this);
        batch = new TitleBatchPanel(work, this);
    }

    void keys(Property property) {
        page = 1;
        keys.insert(property);
    }

    void filterKeys() {
        page = 1;
        keys.animated = !keys.animated;
        work.property = keys.channel(0);
        scroll = 0;
    }

    boolean keyed(Property property) {
        Clip clip = work.clip();
        return clip != null && !clip.animation.keys(property).isEmpty();
    }

    boolean keysVisible() { return page != 0; }

    boolean jointVisible() { return (work.studio.audio() ? work.audio.page : page) == JOINT; }

    void joint() {
        if (work.studio.audio()) work.audio.page = JOINT;
        else page = JOINT;
    }

    // 由联合页进入实际拥有该点的片段，保留原有选择并让输入框、曲线和快捷键指向同一对象。
    void openKey(TitleKeyBatch.Lane lane, TitleAnimation.Key key) {
        if (lane.layer != null) {
            work.studio.timeline();
            page = 1;
            work.property = lane.property;
            keys.select(key);
        } else {
            work.studio.openAudio();
            work.audio.page = 1;
            work.audio.keys.select(key);
        }
        work.shortcuts.pressed("view_keys");
    }

    void tool(int next) {
        page = 0;
        focus = null;
        tool = next;
    }

    void zoomKey(int direction) {
        if (direction == 0) span = start = 0;
        else if (viewport != null) zoom(direction > 0 ? viewport.span / 2 : viewport.span * 2);
    }

    String unit() { return unit == 0 ? work.t("ticks") : unit == 1 ? "s" : "ms"; }
    String format(long ms) {
        return BigDecimal.valueOf(ms).divide(BigDecimal.valueOf(UNITS[unit])).toPlainString();
    }

    long parse(String raw) {
        if (!raw.matches("[0-9]*[.]?[0-9]+")) throw new IllegalArgumentException();
        try {
            return new BigDecimal(raw).multiply(BigDecimal.valueOf(UNITS[unit])).longValueExact();
        } catch (ArithmeticException invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }

    private long position() { return work.transport.position(); }
    void seek(long ms) {
        work.transport.seek(ms, work.style());
        if (span != 0 && !work.dragging() && (position() < start || position() > start + span))
            start = Math.max(0, position() - span / 2);
    }
    void freeze(TitleTrackAxis axis) { dragSpan = axis.span; }

    void draw(Canvas c, int x, int y, int w, int h) {
        Style style = work.style();
        if (style != current) {
            current = style;
            start = span = scroll = 0;
        }
        c.box(x, y, x + w, y + h, 0xff111b29);
        int header = Math.max(122, Math.min(194, w / 3));
        long extent = Math.max(TitleTiming.TICK_MS, style.totalMs());
        if (!work.dragging()) dragSpan = 0;
        long view = dragSpan > 0 ? dragSpan : span == 0 ? extent : span;
        if (dragSpan == 0) start = Math.min(start, Math.max(0, extent - view));
        TitleTrackAxis axis = new TitleTrackAxis(x + header + 3, x + w - 5, start, view, style, () -> snap && !work.alt);
        viewport = axis;
        viewportBottom = y + h;
        toolbar(c, x, y, w, axis);
        TitleAudioPanel audio = work.audio;
        boolean sound = work.studio.audio();
        dropAxis = null;
        if (jointVisible()) {
            batch.draw(c, x, y, w, h, header, axis);
            playhead(c, y, h, style, axis);
            return;
        }
        (sound ? audio.keys : keys).beginLanes();
        if (sound) {
            audio.timeline(c, x, y, w, h, header, axis);
            if (audio.page == 2) return;
        } else if (page == 0) clipTools(c, x, y + 16, w);
        else {
            keys.tools(c, x, y + 16, w);
            if (page == 2) {
                keys.graph(c, x, y + 32, w, h - 32);
                return;
            }
        }
        if (!sound) lanes(c, x, y, h, header, axis, style);
        int top = y + 46;
        (sound ? audio.keys : keys).overlay(c, top, y + h);
        playhead(c, y, h, style, axis);
    }

    private void playhead(Canvas c, int y, int h, Style style, TitleTrackAxis axis) {
        int top = y + 46;
        // 标记和播放头最后覆盖，拖动时能直接看出多轨是否对齐。
        for (long mark : style.markers) {
            if (!axis.visible(mark)) continue;
            int px = axis.pixel(mark);
            c.box(px - 2, top - 5, px + 3, top - 1, 0xffffc574);
            c.box(px, top, px + 1, y + h, 0x99ffc574);
        }
        if (axis.visible(position())) {
            int px = axis.pixel(position());
            c.box(px - 2, top - 14, px + 3, top - 11, WHITE);
            c.box(px, top - 11, px + 1, y + h, WHITE);
        }
    }

    private void lanes(Canvas c, int x, int y, int h, int header, TitleTrackAxis axis, Style style) {
        int rows = Math.max(1, (h - 46) / laneHeight);
        int count = page == 0 ? style.layers.size() + style.audio.size() : keys.count();
        if (page == 0 && work.layer() != focus) {
            focus = work.layer();
            int index = style.layers.size() - 1 - style.layers.indexOf(focus);
            if (index < scroll || index >= scroll + rows) scroll = Math.max(0, index - rows / 2);
        }
        scroll = Math.max(0, Math.min(scroll, count - rows));
        ruler(c, x, y + 32, header, axis, count, rows);
        int top = y + 46;
        int step = Math.min(Math.max(23, laneHeight), (h - 46) / Math.max(1, Math.min(rows, count)));
        if (page == 0) {
            dropAxis = axis;
            dropY = top;
            dropStep = step;
            dropBottom = y + h;
        }
        for (int i = 0; i < Math.min(count, rows); i++) {
            int ty = top + i * step;
            if (page == 0) {
                int index = style.layers.size() - 1 - i - scroll;
                if (index >= 0) lane(c, x, ty, header, step - 1, axis, index);
                else work.audio.lane(c, x, ty, header, step - 1, axis, -index - 1);
            } else keys.lane(c, x, ty, header, step - 1, axis, i);
        }
        if (page == 0 && work.audio.draggingAsset() && acceptsAudio(work.mouseX, work.mouseY)) {
            long ms = axis.snap(axis.time(work.mouseX), null, true);
            int px = Math.max(axis.x, Math.min(axis.right, axis.pixel(ms)));
            c.box(px, top, px + 2, y + h, ACCENT);
            work.hint(format(ms) + " " + unit());
        }
    }

    private boolean acceptsAudio(int x, int y) {
        return dropAxis != null && x >= dropAxis.x && x <= dropAxis.right && y >= dropY && y < dropBottom;
    }

    // 视觉行只提供对齐时间，投放时另建音轨；音频行则直接接纳新片段。
    void dropAudio(int x, int y) {
        if (!acceptsAudio(x, y)) return;
        int index = scroll + (y - dropY) / dropStep - work.style().layers.size();
        List<TitleAudio.Track> tracks = work.style().audio;
        work.audio.library.place(index < 0 || index >= tracks.size() ? null : tracks.get(index),
                dropAxis.snap(dropAxis.time(x), null, true));
    }

    private void toolbar(Canvas c, int x, int y, int w, TitleTrackAxis axis) {
        int tab = w * 11 / 100;
        boolean audio = work.studio.audio();
        for (int i = 0; i < PAGES.length; i++) {
            final int value = i;
            String label = !audio && i == 1 && keys.animated ? "◆ " + work.t("help_animated") : work.t(PAGES[i]);
            work.button(c, "view_" + PAGES[i], label, x + i * tab, y, tab - 1, 15,
                    (audio ? work.audio.page : page) == i, () -> {
                if (audio) {
                    work.audio.page = value;
                    if (value == 2) work.audio.keys.openCurve();
                    return;
                }
                page = value;
                if (page == 2) keys.openCurve();
                focus = null;
            });
        }
        int control = (w - tab * PAGES.length) / 6;
        int at = x + tab * PAGES.length;
        work.button(c, "unit", unit(), at, y, control - 1, 15, false, () -> unit = (unit + 1) % UNITS.length);
        work.button(c, "snap", work.t("snap"), at + control, y, control - 1, 15, snap, () -> snap = !snap);
        if (!work.panel.editingComponent()) work.button(c, "marker", work.t("marker"), at + control * 2, y,
                control - 1, 15, work.style().markers.contains(position()), this::marker);
        int tools = at + control * 3;
        int size = (x + w - tools) / 5;
        work.button(c, "pan_back", "<", tools, y, size - 1, 15, false, () -> start = Math.max(0, start - axis.span / 3));
        work.button(c, "zoom_out", "-", tools + size, y, size - 1, 15, false, () -> zoom(axis.span * 2));
        work.button(c, "fit", "=", tools + size * 2, y, size - 1, 15, span == 0, () -> span = start = 0);
        work.button(c, "zoom_in", "+", tools + size * 3, y, size - 1, 15, false, () -> zoom(axis.span / 2));
        work.button(c, "pan_next", ">", tools + size * 4, y, size - 1, 15, false, () -> start += axis.span / 3);
    }

    void panFrom(int x) {
        TitleTrackAxis axis = viewport;
        if (axis == null || x < axis.x || x > axis.right) return;
        work.drag((mx, my) -> start = Math.max(0, Math.min(Math.max(0, work.style().totalMs() - axis.span),
                axis.start - axis.delta(mx - x))));
    }

    private void wheel(int delta, int rulerY, int count, int rows) {
        TitleTrackAxis axis = viewport;
        int px = work.mouseX;
        boolean audio = work.studio.audio();
        if (work.shift) {
            start = Math.max(0, Math.min(Math.max(0, work.style().totalMs() - axis.span),
                    axis.start - delta * Math.max(1, axis.span / 6)));
        } else if (px >= axis.x && (work.ctrl || work.mouseY < rulerY + 14 || count <= rows)) {
            long point = axis.time(px);
            span = Math.min(TitleTimeline.MAX_END_MS, Math.max(10, Math.round(axis.span * Math.pow(.8, delta))));
            start = Math.max(0, point - Math.round((px - axis.x) * (double) span / (axis.right - axis.x)));
        } else if (jointVisible()) batch.scroll = Math.max(0, Math.min(count - rows, batch.scroll - delta));
        else if (!audio && page == 1) work.property = keys.channel(Math.floorMod(-delta, keys.count()));
        else if (audio) work.audio.scroll = Math.max(0, Math.min(count - rows, work.audio.scroll - delta));
        else scroll = Math.max(0, Math.min(count - rows, scroll - delta));
    }

    private void zoom(long requested) {
        // 允许缩小到作品以外，给末尾延长和新片段留出可拖动空间。
        span = Math.min(Math.max(10, requested), TitleTimeline.MAX_END_MS);
        start = Math.max(0, position() - span / 2);
    }

    void marker() {
        List<Long> markers = work.style().markers;
        if (!markers.remove(Long.valueOf(position())) && markers.size() < TitleTimeline.MAX_MARKERS
                && position() <= TitleTimeline.MAX_END_MS) {
            markers.add(position());
            Collections.sort(markers);
        }
    }

    void ruler(Canvas c, int x, int y, int header, TitleTrackAxis axis, int count, int rows) {
        work.panel.wheel("lanes", x, y, axis.right + 3 - x, viewportBottom - y, delta -> wheel(delta, y, count, rows));
        if (jointVisible()) {
            if (batch.scroll > 0) work.button(c, "tracks_up", "↑", x, y, 17, 13, false, () -> batch.scroll--);
            if (batch.scroll + rows < count)
                work.button(c, "tracks_down", "↓", x + header - 17, y, 17, 13, false, () -> batch.scroll++);
        } else if (work.studio.audio()) {
            TitleAudioPanel audio = work.audio;
            if (audio.scroll > 0) work.button(c, "tracks_up", "↑", x, y, 17, 13, false, () -> audio.scroll--);
            if (audio.scroll + rows < count)
                work.button(c, "tracks_down", "↓", x + header - 17, y, 17, 13, false, () -> audio.scroll++);
        } else if (page == 0) {
            if (scroll > 0) work.button(c, "tracks_up", "↑", x, y, 17, 13, false, () -> scroll--);
            if (scroll + rows < count) work.button(c, "tracks_down", "↓", x + header - 17, y, 17, 13, false, () -> scroll++);
        } else {
            work.button(c, "key_prev", "<", x, y, 17, 13, false, () -> keys.skip(-1));
            work.button(c, "key_next", ">", x + header - 17, y, 17, 13, false, () -> keys.skip(1));
        }
        String time = format(position());
        work.field(c, "seek", time + " / " + format(work.style().totalMs()), time,
                x + 18, y, header - 36, 13, raw -> seek(parse(raw)));
        Style s = work.style();
        long a = s.startMs;
        long[] phases = {a, a + s.timing.enterMs(), a + s.timing.exitStartMs(), a + s.timing.totalMs()};
        for (int i = 0; i < 3; i++) stripe(c, axis, phases[i], phases[i + 1], y + 10, COLORS[i]);
        for (long value : phases) {
            if (!axis.visible(value)) continue;
            int px = axis.pixel(value);
            c.box(px - 1, y + 9, px + 2, y + 14, MUTED);
        }
        // 根据窗口选择 1/2/5 的倍数作主刻度，仅绘制可见范围内的刻度。
        long stride = UNITS[unit];
        while (stride >= 10 && axis.delta(80) < stride) stride /= 10;
        long step = stride;
        int gap = Math.max(46, c.width(format(axis.start + axis.span)) + 8);
        while (step < axis.delta(gap)) {
            if (step == stride) step = 2 * stride;
            else if (step == 2 * stride) step = 5 * stride;
            else {
                stride *= 10;
                step = stride;
            }
        }
        for (long ms = (axis.start + step - 1) / step * step; axis.visible(ms); ms += step) {
            int px = axis.pixel(ms);
            c.box(px, y + 6, px + 1, y + 10, MUTED);
            String label = format(ms);
            if (px + 2 + c.width(label) < axis.right) c.text(label, px + 2, y + 1, MUTED);
        }
        if (work.mouseX >= axis.x && work.mouseX <= axis.right && work.mouseY >= y && work.mouseY < y + 14) {
            int handle = work.mouseY < y + 9 ? -1 : nearest(axis, phases, work.mouseX);
            String name = handle < 0 ? work.t("timeline_hint") : work.t(handle == 0 ? "start" : PHASES[handle - 1]);
            work.hint(name + " · " + format(handle < 0 ? axis.time(work.mouseX) : phases[handle]) + " " + unit());
        }
        work.region("ruler", axis.x - 2, y, axis.right - axis.x + 5, 14, () -> rulerPress(axis, phases, y));
    }

    private int nearest(TitleTrackAxis axis, long[] phases, int x) {
        int result = -1, distance = 4;
        for (int i = 0; i < phases.length; i++) {
            int delta = Math.abs(axis.pixel(phases[i]) - x);
            if (delta < distance) {
                result = i;
                distance = delta;
            }
        }
        return result;
    }

    // 标尺数字区定位；颜色条边界可拖动对应阶段，其余阶段时长保持不变。
    private void rulerPress(TitleTrackAxis axis, long[] phases, int y) {
        int x = work.mouseX;
        int edge = work.panel.editingComponent() || work.mouseY < y + 9 ? -1 : nearest(axis, phases, x);
        if (edge < 0) {
            seek(axis.snap(axis.time(x), null, true));
            work.drag((mx, my) -> seek(axis.snap(axis.time(mx), null, true)));
            return;
        }
        dragSpan = axis.span;
        Style style = work.style();
        TitleTiming initial = style.timing;
        seek(phases[edge]);
        work.drag((mx, my) -> {
            // 在原始时刻上计算位移，不能吸附到正在变动的分界点自身。
            long target = phases[edge] + axis.delta(mx - x);
            if (snap && !work.alt && mx != x) target = Math.round(target / (double) TitleTiming.TICK_MS) * TitleTiming.TICK_MS;
            if (edge == 0) {
                style.startMs = Math.max(0, Math.min(TitleTimeline.MAX_MS, target));
                seek(style.startMs);
            } else {
                long ms = Math.max(0, Math.min(TitleTiming.MAX_PHASE_MS, target - phases[edge - 1]));
                work.panel.draft().timing(new TitleTiming(edge == 1 ? ms : initial.enterMs(),
                        edge == 2 ? ms : initial.holdMs(), edge == 3 ? ms : initial.exitMs()));
                seek(phases[edge - 1] + ms);
            }
        });
    }

    private void stripe(Canvas c, TitleTrackAxis axis, long a, long b, int y, int color) {
        int l = Math.max(axis.x, axis.pixel(a));
        int r = Math.min(axis.right + 1, axis.pixel(b));
        if (l < r) c.box(l, y, r, y + 3, color);
    }

    private void clipTools(Canvas c, int x, int y, int w) {
        int size = w / 7;
        int button = Math.min(85, size);
        work.button(c, "track_height", work.t("track_height") + " " + laneHeight, x + w - button, y, button, 15,
                laneHeight > 15, () -> laneHeight = laneHeight == 15 ? 24 : laneHeight == 24 ? 40 : 15);
        work.button(c, "tool", work.t(TOOLS[tool]), x, y, size + size / 3 - 1, 15,
                tool != 0, () -> tool = (tool + 1) % TOOLS.length);
        Layer layer = work.layer();
        if (layer == null) return;
        int at = x + size + size / 3;
        if (layer.locked) {
            work.panel.label(c, work.t("lock"), at + 3, y + 3, size, MUTED);
            return;
        }
        Clip clip = work.clip();
        work.button(c, "new_clip", "+ " + work.t("clip"), at, y, size - 1, 15, false, () -> {
            if (layer.clips.size() >= TitleTimeline.MAX_CLIPS) return;
            Clip next = new Clip();
            next.move(work.style(), position());
            layer.clips.add(next);
            work.selectClip(next);
        });
        if (clip == null) return;
        work.button(c, "split", work.t("split"), at + size, y, size - 1, 15, false, this::split);
        work.button(c, "copy_clip", work.t("duplicate"), at + 2 * size, y, size - 1, 15, false, this::duplicateClip);
        work.button(c, "delete_clip", work.t("remove"), at + 3 * size, y, size - 1, 15, false, this::deleteClip);
        String label = format(clip.start(work.style())) + " → " + format(clip.end(work.style()))
                + " · " + format(clip.length(work.style()));
        work.panel.label(c, label, at + 4 * size + 2, y + 3, x + w - at - 4 * size - button - 3, ACCENT);
    }

    void split() {
        Layer layer = work.layer();
        if (layer == null || layer.locked || work.clip() == null) return;
        Clip right = TitleTimeline.split(work.style(), layer, work.clip(), position());
        if (right != null) work.selectClip(right);
    }

    void duplicateClip() {
        Layer layer = work.layer();
        if (layer == null || layer.locked || work.clip() == null || layer.clips.size() >= TitleTimeline.MAX_CLIPS) return;
        Clip next = work.clip().copy();
        long end = 0;
        for (Clip old : layer.clips) end = Math.max(end, old.end(work.style()));
        if (end > next.latestStart(work.style())) return;
        next.move(work.style(), end);
        layer.clips.add(next);
        work.selectClip(next);
    }

    void deleteClip() { deleteClip(tool == 1); }

    void deleteClip(boolean ripple) {
        Layer layer = work.layer();
        Clip clip = work.clip();
        if (layer == null || layer.locked || clip == null) return;
        int index = layer.clips.indexOf(clip);
        layer.clips.remove(clip);
        if (ripple) TitleTimeline.ripple(work.style(), clip, clip.end(work.style()), -clip.length(work.style()));
        if (!layer.clips.isEmpty()) work.selectClip(layer.clips.get(Math.max(0, index - 1)));
    }

    private void lane(Canvas c, int x, int y, int header, int h, TitleTrackAxis axis, int index) {
        Layer layer = work.style().layers.get(index);
        int toolW = Math.max(25, Math.min(33, header / 5));
        int nameW = header - toolW * 3;
        String label = (index + 1) + " " + work.t(TitleStudioPanel.SOURCES[layer.source.ordinal()]).replace("%s", Integer.toString(layer.n));
        if (layer.group != 0) label = "#" + layer.group + " " + label;
        work.button(c, "track_" + index, label, x, y, nameW - 1, h, work.selected.contains(layer), () -> {
            work.select(layer, work.multi);
            if (layer.locked) return;
            int my = work.mouseY;
            List<Layer> layers = work.style().layers;
            work.drag((mx, dy) -> {
                int target = index - Math.round((float) (dy - my) / (h + 1));
                target = Math.max(0, Math.min(target, layers.size() - 1));
                if (target != layers.indexOf(layer)) {
                    layers.remove(layer);
                    layers.add(target, layer);
                    TitleFormat.detach(layers);
                    work.studio.layerIndex(work.index());
                }
            });
        });
        int at = x + nameW;
        work.button(c, "lock_" + index, work.t("lock"), at, y, toolW - 1, h, layer.locked, () -> layer.locked = !layer.locked);
        work.button(c, "hide_" + index, work.t("hide"), at + toolW, y, toolW - 1, h, layer.hidden, () -> layer.hidden = !layer.hidden);
        work.button(c, "solo_" + index, work.t("solo"), at + 2 * toolW, y, toolW - 1, h, layer.solo, () -> layer.solo = !layer.solo);
        c.box(axis.x - 2, y, axis.right + 3, y + h, work.selected.contains(layer) ? 0xff263849 : 0xff1c2837);
        Clip selected = work.clip();
        boolean dim = layer.locked || !work.style().visible(layer);
        for (Clip clip : layer.clips) if (clip != selected) bar(c, y, h, axis, clip, false, dim);
        if (selected != null && layer.clips.contains(selected)) bar(c, y, h, axis, selected, true, dim);
        work.region("lane_" + index, axis.x - 2, y, axis.right - axis.x + 5, h, () -> press(axis, layer));
    }

    private void bar(Canvas c, int y, int h, TitleTrackAxis axis, Clip clip, boolean selected, boolean dim) {
        Style s = work.style();
        int left = axis.pixel(clip.start(s)), right = axis.pixel(clip.end(s));
        if (right < axis.x || left > axis.right) return;
        int l = Math.max(axis.x, left), r = Math.min(axis.right + 1, Math.max(left + 1, right));
        if (r <= l) return;
        c.box(l, y, r, y + h, dim ? 0xff3b4250 : selected ? 0xff245f63 : 0xff315071);
        TitleTiming timing = clip.playTiming(s);
        long a = clip.start(s), b = clip.end(s);
        long enter = Math.max(a, Math.min(b, clip.absolute(s, timing.enterMs())));
        long exit = Math.max(a, Math.min(b, clip.absolute(s, timing.exitStartMs())));
        stripe(c, axis, a, enter, y, COLORS[0]);
        stripe(c, axis, enter, exit, y, COLORS[1]);
        stripe(c, axis, exit, b, y, COLORS[2]);
        if (selected) c.box(l, y + h - 1, r, y + h, ACCENT);
        if (r - l > 31) {
            String text = format(a) + " → " + format(b) + " · " + format(b - a);
            work.panel.label(c, text, l + 6, y + (h - 8) / 2 + 1, r - l - 11, dim ? MUTED : WHITE);
        }
        if (left == l) c.box(l, y + 3, Math.min(r, l + 2), y + h - 2, selected ? WHITE : MUTED);
        if (right == r) c.box(Math.max(l, r - 2), y + 3, r, y + h - 2, selected ? WHITE : MUTED);
    }

    private void press(TitleTrackAxis axis, Layer layer) {
        Style s = work.style();
        int px = work.mouseX;
        Clip hit = null;
        for (Clip candidate : layer.clips) {
            if (axis.pixel(candidate.start(s)) <= px && axis.pixel(candidate.end(s)) >= px) {
                hit = candidate;
                if (candidate == work.clip()) break;
            }
        }
        if (!work.selected.contains(layer)) work.select(layer, work.multi);
        if (hit == null) {
            seek(axis.snap(axis.time(px), null, true));
            return;
        }
        work.selectClip(hit);
        if (layer.locked) return;
        int left = axis.pixel(hit.start(s)), right = axis.pixel(hit.end(s));
        int grip = Math.min(4, (right - left) / 4);
        int edge = px - left < grip ? -1 : right - px < grip ? 1 : 0;
        seek(position());
        dragSpan = axis.span;
        new Edit(layer, hit, edge).begin(axis, px);
    }

    // 每次拖动只记录会变动的片段时间，不复制字形、关键帧和动效。
    private final class Edit {
        final Style style = work.style();
        final Map<Clip, Clip> before = new LinkedHashMap<>();
        final Map<Clip, Long> origins = new LinkedHashMap<>();
        final Clip clip;
        final long a, b;
        final int edge;
        Clip neighbor;

        Edit(Layer layer, Clip clip, int edge) {
            this.clip = clip;
            this.edge = edge;
            a = clip.start(style);
            b = clip.end(style);
            save(clip);
            if (tool == 1) {
                for (Layer track : style.layers) {
                    if (track.locked) continue;
                    for (Clip item : track.clips) if (item.start(style) >= b) save(item);
                }
                for (TitleAudio.Track track : style.audio) {
                    if (track.locked) continue;
                    for (TitleAudio.Clip item : track.clips) if (item.time.start(style) >= b) save(item.time);
                }
            } else if (edge == 0 && work.selected.size() > 1) {
                for (Layer track : work.selected) {
                    if (track.locked) continue;
                    for (Clip item : track.clips) save(item);
                }
            } else if (tool == 2) {
                for (Clip item : layer.clips) {
                    if (item != clip && (edge < 0 ? item.end(style) == a : item.start(style) == b)) {
                        save(item);
                        neighbor = item;
                        break;
                    }
                }
            }
        }

        void save(Clip item) {
            Clip snapshot = new Clip();
            snapshot.restore(item);
            before.put(item, snapshot);
            if (edge == 0 || item != clip) origins.put(item, item.start(style));
        }

        void begin(TitleTrackAxis axis, int px) {
            work.drag((mx, my) -> {
                before.forEach(Clip::restore);
                if (px == mx || a == b) return;
                long origin = edge > 0 ? b : a;
                long target = axis.snap(origin + axis.delta(mx - px), clip, before.size() == 1);
                if (edge == 0) {
                    TitleTimeline.moveTogether(style, origins, target - a);
                } else if (tool == 2) {
                    if (neighbor == null) return;
                    TitleTimeline.roll(style, edge < 0 ? neighbor : clip, edge < 0 ? clip : neighbor, target);
                } else {
                    long left = edge < 0 ? Math.min(b - 1, target) : a;
                    long right = edge > 0 ? Math.max(a + 1, target) : b;
                    if (tool == 3) clip.stretch(style, left, right);
                    else clip.trim(style, left, right);
                    if (tool == 1) {
                        clip.move(style, a);
                        TitleTimeline.moveTogether(style, origins, clip.end(style) - b);
                    }
                }
            });
        }
    }

    // 视觉和音频共用同一组目标。× 为独立播放，? 表示原图层已被删除。
    void follow(Canvas c, String id, Clip clip, Layer owner, int x, int y, int w, int h) {
        Style style = work.style();
        List<Layer> layers = style.layers;
        int selected = layers.indexOf(clip.target);
        String label = work.t("layer") + (clip.linked ? " ?" : " ×");
        if (selected >= 0) {
            String type = work.t(TitleStudioPanel.SOURCES[clip.target.source.ordinal()]);
            label = "#" + (selected + 1) + " " + type.replace("%s", Integer.toString(clip.target.n));
        }
        work.button(c, id, label, x, y, w, h, clip.linked, () -> {
            for (int i = selected + 1; i < layers.size(); i++) {
                Layer next = layers.get(i);
                if (owner != null && !TitleFollow.accepts(layers, owner, next)) continue;
                clip.follow(style, next);
                return;
            }
            clip.follow(style, null);
        });
        if (work.mouseX >= x && work.mouseX < x + w && work.mouseY >= y && work.mouseY < y + h) {
            String offset = clip.offsetMs == 0 || clip.anchor == Anchor.FIXED ? ""
                    : (clip.offsetMs < 0 ? " " : " +") + format(clip.offsetMs) + " " + unit();
            work.hint(work.t("binding") + " · " + label + " · " + work.t(BINDINGS[clip.anchor.ordinal()])
                    + offset + " → " + format(clip.start(style)) + " " + unit());
        }
    }

    // 右侧显示整份素材的三段源时长，同时显示实际裁剪、拉伸后的片长与结束点。
    void clipProperties(Canvas c, int x, int y, int w, int h) {
        Layer layer = work.layer();
        Clip clip = work.clip();
        if (layer == null || clip == null) return;
        Style style = work.style();
        int step = h / 7, row = step - 1;
        int index = layer.clips.indexOf(clip);
        String label = work.t("clip") + " " + (index + 1) + "/" + layer.clips.size();
        work.button(c, "clip_prev", "<", x, y, 17, row, false, () -> work.selectClip(
                layer.clips.get(Math.floorMod(index - 1, layer.clips.size()))));
        work.button(c, "clip_next", ">", x + w - 17, y, 17, row, false, () -> work.selectClip(
                layer.clips.get((index + 1) % layer.clips.size())));
        work.panel.label(c, label, x + 19, y + (row - 8) / 2, w - 38, WHITE);
        if (layer.locked) {
            work.panel.label(c, work.t("lock"), x + 3, y + step + 2, w - 6, MUTED);
            return;
        }
        work.button(c, "clip_anchor", work.t("binding") + " · " + work.t(BINDINGS[clip.anchor.ordinal()]),
                x, y + step, w / 2 - 1, row, false, () -> {
                    Anchor next = Anchor.values()[(clip.anchor.ordinal() + 1) % Anchor.values().length];
                    clip.bind(style, next);
                    if (next != Anchor.FIXED && next != Anchor.RATIO) clip.offsetMs = 0;
                });
        follow(c, "clip_follow", clip, layer, x + w / 2, y + step, w - w / 2, row);
        Clip snapshot = new Clip();
        snapshot.restore(clip);
        String start = format(clip.start(style));
        work.field(c, "clip_start", work.t("start") + " " + start + " " + unit(), start, x, y + 2 * step, w, row, raw -> {
            long value = parse(raw);
            if (value > clip.latestStart(style)) throw new IllegalArgumentException();
            if (raw.equals(start)) clip.restore(snapshot);
            else clip.move(style, value);
        });
        TitleTiming original = clip.timing(style);
        long[] lengths = {original.enterMs(), original.holdMs(), original.exitMs()};
        for (int i = 0; i < 3; i++) {
            final int phase = i;
            String value = format(lengths[i]);
            int top = y + (3 + i) * step;
            work.field(c, "clip_" + PHASES[i], work.t(PHASES[i]) + " " + value + " " + unit(), value,
                    x, top, w, row, raw -> {
                        long ms = parse(raw);
                        if (raw.equals(value)) clip.restore(snapshot);
                        else clip.timing(new TitleTiming(phase == 0 ? ms : lengths[0],
                                phase == 1 ? ms : lengths[1], phase == 2 ? ms : lengths[2]));
                    });
        }
        String result = work.t("duration") + " " + format(clip.length(style)) + " · " + work.t("end") + " " + format(clip.end(style));
        work.panel.label(c, result, x + 2, y + step * 6 + (row - 8) / 2, w * 2 / 3 - 4, ACCENT);
        int split = w * 2 / 3;
        work.button(c, "clip_inherit", work.t("inherit"), x + split, y + step * 6, w - split, row,
                clip.timing == null, clip::inherit);
    }
}
