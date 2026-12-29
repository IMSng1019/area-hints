package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Anchor;
import areahint.titleeditor.TitleTimeline.Clip;

import java.math.BigDecimal;
import java.util.Collection;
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
    static final int RAZOR = 4;
    static final String[] BINDINGS = {"fixed_time", "start", "enter_end", "exit_start", "end", "ratio"};
    private static final String[] PHASES = {"enter", "hold", "exit"};
    private static final int[] COLORS = {0xff74baff, ACCENT, 0xffffb676};
    private static final int[] UNITS = {TitleTiming.TICK_MS, 1000, 1};
    private final TitleWorkspace work;
    final TitleKeyPanel keys;
    final TitleBatchPanel batch;
    final TitleTimelineMenu menu;
    final TitleClipSelection clips;
    private int page, tool, unit, scroll;
    private long start, span, dragSpan;
    private long guide = -1;
    private String dragLabel;
    private Layer focus;
    private Style current;
    private int laneHeight = 15, dropY, dropBottom, dropStep, viewportBottom;
    private TitleTrackAxis dropAxis, viewport;
    boolean snap = true;
    boolean razor;

    TitleTracksPanel(TitleWorkspace work) {
        this.work = work;
        keys = new TitleKeyPanel(work, this);
        batch = new TitleBatchPanel(work, this);
        menu = new TitleTimelineMenu(work);
        clips = new TitleClipSelection(work, this);
    }

    void keys(Property property) {
        razor = false;
        page = 1;
        keys.insert(property);
    }

    void filterKeys() {
        razor = false;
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
        razor = false;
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
        clips.reset();
        if (work.studio.audio()) work.audio.page = 0;
        else page = 0;
        focus = null;
        razor = next == RAZOR;
        tool = razor ? 0 : next;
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

    // 以工程绝对时间汇总，跨轨选择保留中间的空隙。区间不会裁切素材，也不改变选区。
    static final class Span {
        long first = Long.MAX_VALUE, last = -1;
        void include(long ms) {
            if (ms < 0) return;
            first = Math.min(first, ms);
            last = Math.max(last, ms);
        }
        void include(Style style, Clip clip) {
            if (clip == null) return;
            include(clip.start(style));
            include(clip.end(style));
        }
        boolean valid() { return first < last; }
    }

    void markRange(boolean in, long at) {
        if (!work.transport.mark(in, at, work.style())) work.panel.warn("range_empty");
    }

    void loopClip(Clip clip) {
        Span range = new Span();
        range.include(work.style(), clip);
        playRange(range);
    }

    void loopSelection() {
        Span range = new Span();
        boolean audio = work.studio.audio();
        if (jointVisible()) batch.span(range);
        else if (audio ? work.audio.page != 0 : keysVisible()) (audio ? work.audio.keys : keys).span(range);
        else if (clips.active()) clips.span(range);
        else if (!audio) range.include(work.style(), work.clip());
        else if (work.audio.clip() != null) range.include(work.style(), work.audio.clip().time);
        playRange(range);
    }

    private void playRange(Span range) {
        if (!range.valid() || !work.transport.loopRange(range.first, range.last, work.now, work.style())) {
            work.panel.warn("range_empty");
            return;
        }
        if (span > 0 && (range.first < start || range.first >= start + span))
            start = Math.max(0, range.first - span / 8);
    }

    private static final int RANGE = 0xffbd9bff;

    // 范围条与阶段条、标记分层。缩放后即使只剩区间的一小段也不在视口边缘伪造端点。
    static void rangeBar(Canvas c, int left, int right, int y, int first, int last) {
        int a = Math.max(left, first), b = Math.min(right, last);
        if (a > b) return;
        c.box(a, y, b + 1, y + 2, RANGE);
        if (first >= left) c.box(a, y, Math.min(b + 1, a + 2), y + 5, RANGE);
        if (last <= right) c.box(Math.max(a, b - 1), y, b + 1, y + 5, RANGE);
    }

    void rangeButton(Canvas c, int x, int y, int w, int h, String fallback) {
        PreviewTransport head = work.transport;
        String bounds = format(head.start()) + "–" + format(head.end(work.style().totalMs()));
        String caption = fallback == null ? bounds + " ×" : fallback + "  ×";
        if (fallback == null && c.width(caption) + 6 > w) caption = "I/O ×";
        if (c.width(caption) + 4 > w && fallback == null) caption = "×";
        work.button(c, "range_clear", caption, x, y, w, h, true, head::clearRange);
        c.box(x, y + h - 2, x + w, y + h, RANGE);
        if (work.mouseX >= x && work.mouseX < x + w && work.mouseY >= y && work.mouseY < y + h)
            work.hint(bounds + " " + unit() + " · " + work.t("range_clear") + "  Alt+X");
    }

    // 同一样式撤销只替换数据实例，保留玩家当前的缩放和平移。
    void restored(Style previous) {
        if (current == previous) {
            current = work.style();
            focus = work.layer();
        }
    }

    void endDrag() {
        clips.release();
        guide = -1;
        dragLabel = null;
        dragSpan = 0;
    }

    // 先完成裁切、源区间及组边界限制，再显示真正落到的时间，碰到上限时不画虚假的吸附线。
    void feedback(TitleTrackAxis.Alignment match, Clip clip, int edge) {
        feedback(match, clip.start(work.style()), clip.end(work.style()), edge, "");
    }

    void feedback(TitleTrackAxis.Alignment match, long left, long right, int edge, String prefix) {
        guide = (edge <= 0 && match.guide == left || edge >= 0 && match.guide == right) ? match.guide : -1;
        dragLabel = prefix + format(left) + " → " + format(right) + " · " + format(right - left) + " " + unit();
    }

    void draw(Canvas c, int x, int y, int w, int h) {
        work.studio.fieldGroup();
        if (menu.visible()) c = menu.underlay(c, x, y, w, h);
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
        clips.prepare((sound ? audio.page : page) == 0);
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
        } else if (page == 0) {
            if (clips.hasPicks() && !razor) clips.tools(c, x, y + 16, w);
            else clipTools(c, x, y + 16, w);
        }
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
        clips.overlay(c);
        playhead(c, y, h, style, axis);
    }

    private void playhead(Canvas c, int y, int h, Style style, TitleTrackAxis axis) {
        int top = y + 46;
        if (work.transport.ranged()) rangeBar(c, axis.x, axis.right, top - 15,
                axis.pixel(work.transport.start()), axis.pixel(work.transport.end(style.totalMs())));
        // 标记和播放头最后覆盖，拖动时能直接看出多轨是否对齐。
        for (long mark : style.markers) {
            if (!axis.visible(mark)) continue;
            int px = axis.pixel(mark);
            // 标记与三色阶段条分开，和阶段边界重合时仍可分别抓取。
            c.box(px - 3, top - 11, px + 4, top - 7, 0xffffc574);
            c.box(px - 1, top - 7, px + 2, top - 5, 0xffffc574);
            c.box(px, top, px + 1, y + h, 0x99ffc574);
        }
        if (axis.visible(position())) {
            int px = axis.pixel(position());
            c.box(px - 2, top - 14, px + 3, top - 11, WHITE);
            c.box(px, top - 11, px + 1, y + h, WHITE);
        }
        if (dragLabel != null) {
            if (axis.visible(guide)) {
                int px = axis.pixel(guide);
                c.box(px - 1, top - 14, px + 1, y + h, ACCENT);
            }
            work.hint((guide < 0 ? "" : work.t("snap") + " · " + format(guide) + "  ") + dragLabel);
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
        int top = y + 46;
        int step = Math.min(Math.max(23, laneHeight), (h - 46) / Math.max(1, Math.min(rows, count)));
        if (page == 0) {
            scroll = clips.layout(top, step, Math.min(count, rows), scroll, count);
            dropAxis = axis;
            dropY = top;
            dropStep = step;
            dropBottom = y + h;
        }
        ruler(c, x, y + 32, header, axis, count, rows);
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
        int tab = (w - 16) * 11 / 100;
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
        boolean ranged = work.transport.ranged();
        int finder = x + tab * PAGES.length;
        work.button(c, "find_track", "", finder, y, 15, 15, false, work.finder::open);
        TitleWorkspace.icon(c, "find_track", finder + 3, y + 3, WHITE);
        if (work.mouseX >= finder && work.mouseX < finder + 15 && work.mouseY >= y && work.mouseY < y + 15)
            work.hint(work.t("find_track") + "  Ctrl+F");
        int at = finder + 16;
        int control = (x + w - at) / (ranged ? 7 : 6);
        work.button(c, "unit", unit(), at, y, control - 1, 15, false, () -> unit = (unit + 1) % UNITS.length);
        work.button(c, "snap", work.t("snap"), at + control, y, control - 1, 15, snap, () -> snap = !snap);
        if (!work.panel.editingComponent()) work.button(c, "marker", work.t("marker"), at + control * 2, y,
                control - 1, 15, work.style().markers.contains(position()), this::marker);
        int tools = at + control * 3;
        if (ranged) {
            rangeButton(c, tools, y, control - 1, 15, null);
            tools += control;
        }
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
        work.studio.fieldGroup();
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
            long mark = markerAt(axis, y);
            int handle = work.mouseY < y + 9 ? -1 : nearest(axis, phases, work.mouseX);
            String name = mark >= 0 ? work.t("marker_drag")
                    : handle < 0 ? work.t("timeline_hint") : work.t(handle == 0 ? "start" : PHASES[handle - 1]);
            work.hint(name + " · " + format(mark >= 0 ? mark : handle < 0 ? axis.time(work.mouseX) : phases[handle]) + " " + unit());
        }
        work.panel.timelineRegion("ruler", axis.x - 2, y, axis.right - axis.x + 5, 14,
                () -> rulerPress(axis, phases, y), () -> {
                    long mark = markerAt(axis, y);
                    menu.ruler(mark >= 0 ? mark : cursorTime(axis));
                });
    }

    private long markerAt(TitleTrackAxis axis, int y) {
        if (work.panel.editingComponent() || work.mouseY < y + 2 || work.mouseY >= y + 9) return -1;
        long best = -1;
        int distance = 5;
        for (long mark : work.style().markers) {
            int d = Math.abs(axis.pixel(mark) - work.mouseX);
            if (axis.visible(mark) && d < distance) {
                best = mark;
                distance = d;
            }
        }
        return best;
    }

    private void moveMarker(TitleTrackAxis axis, long origin) {
        int x = work.mouseX;
        Style style = work.style();
        long head = position() == origin ? -1 : position();
        List<Long> markers = style.markers;
        long[] current = {origin};
        seek(origin);
        work.drag((mx, my) -> {
            // 按原始偏移计算，来回拖过其他标记不交换身份，重合时保留两个原始位置。
            TitleTrackAxis.Alignment match = axis.align(origin + axis.delta(mx - x), 0, head, Collections.emptySet(), current[0]);
            long target = Math.abs(mx - x) < 2 ? origin : Math.min(style.totalMs(), match.time);
            if (target != current[0] && markers.contains(target)) target = origin;
            if (target != current[0]) {
                markers.set(markers.indexOf(current[0]), target);
                Collections.sort(markers);
                current[0] = target;
            }
            seek(target);
            guide = match.guide == target ? target : -1;
            dragLabel = work.t("marker") + " · " + format(target) + " " + unit();
        });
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
        long mark = markerAt(axis, y);
        if (mark >= 0) {
            moveMarker(axis, mark);
            return;
        }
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

    void razorButton(Canvas c, int x, int y, int w) {
        String label = work.t("razor");
        boolean icon = c.width(label) + 5 > w;
        work.button(c, "razor", icon ? "" : label, x, y, w, 15, razor,
                () -> work.clipTool(razor ? 0 : RAZOR));
        if (icon) TitleWorkspace.icon(c, "razor", x + w / 2 - 4, y + 3, razor ? ACCENT : WHITE);
        if (work.mouseX >= x && work.mouseX < x + w && work.mouseY >= y && work.mouseY < y + 15)
            work.hint(label + " (C) · " + work.t("razor_hint"));
    }

    private void clipTools(Canvas c, int x, int y, int w) {
        int size = w / 7;
        int button = Math.min(85, size);
        work.button(c, "track_height", work.t("track_height") + " " + laneHeight, x + w - button, y, button, 15,
                laneHeight > 15, () -> laneHeight = laneHeight == 15 ? 24 : laneHeight == 24 ? 40 : 15);
        int at = x + size + size / 3;
        int blade = Math.min(53, (at - x) * 2 / 5);
        work.button(c, "tool", work.t(TOOLS[tool]), x, y, at - x - blade - 1, 15,
                tool != 0, () -> tool(razor ? 0 : (tool + 1) % TOOLS.length));
        razorButton(c, at - blade, y, blade - 1);
        Layer layer = work.layer();
        if (layer == null) return;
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
        String label = (index + 1) + " " + work.layerLabel(layer);
        if (layer.group != 0) label = "#" + layer.group + " " + label;
        work.panel.option(c, "track_" + index, label, x, y, nameW - 1, h, work.selected.contains(layer), () -> {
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
        }, () -> work.finder.rename(layer, null));
        int at = x + nameW;
        work.button(c, "lock_" + index, work.t("lock"), at, y, toolW - 1, h, layer.locked, () -> layer.locked = !layer.locked);
        work.button(c, "hide_" + index, work.t("hide"), at + toolW, y, toolW - 1, h, layer.hidden, () -> layer.hidden = !layer.hidden);
        work.button(c, "solo_" + index, work.t("solo"), at + 2 * toolW, y, toolW - 1, h, layer.solo, () -> layer.solo = !layer.solo);
        c.box(axis.x - 2, y, axis.right + 3, y + h, work.selected.contains(layer) ? 0xff263849 : 0xff1c2837);
        Clip selected = work.clip();
        boolean dim = layer.locked || !work.style().visible(layer);
        for (Clip clip : layer.clips) if (clip != selected) bar(c, y, h, axis, clip, false, dim);
        if (selected != null && layer.clips.contains(selected)) bar(c, y, h, axis, selected, true, dim);
        if (hovered(axis, y, h)) previewClip(c, axis, y, h, hit(axis, layer), layer.locked, false);
        work.panel.timelineRegion("lane_" + index, axis.x - 2, y, axis.right - axis.x + 5, h,
                () -> press(axis, layer), () -> {
                    Clip target = hit(axis, layer);
                    if (target == null) { menu.ruler(cursorTime(axis)); return; }
                    String name = "V" + (index + 1) + " / " + (layer.clips.indexOf(target) + 1);
                    menu.clip(name, cursorTime(axis), target, layer.locked, false, () -> {
                        work.shortcuts.pressed("lane_" + index);
                        work.selectClip(target);
                    });
                });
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
        if (clips.chosen(clip)) clips.highlight(c, l, y, r, h);
        else if (selected && !clips.active()) c.box(l, y + h - 1, r, y + h, ACCENT);
        if (r - l > 31) {
            String text = format(a) + " → " + format(b) + " · " + format(b - a);
            work.panel.label(c, text, l + 6, y + (h - 8) / 2 + 1, r - l - 11, dim ? MUTED : WHITE);
        }
        if (left == l) c.box(l, y + 3, Math.min(r, l + 2), y + h - 2, selected ? WHITE : MUTED);
        if (right == r) c.box(Math.max(l, r - 2), y + 3, r, y + h - 2, selected ? WHITE : MUTED);
    }

    boolean hovered(TitleTrackAxis axis, int y, int h) {
        return !work.dragging() && work.mouseY >= y && work.mouseY < y + h
                && work.mouseX >= axis.x - 2 && work.mouseX <= axis.right + 2;
    }

    // 与绘制顺序相同，重叠片段优先选中最上方的片段。
    private Clip hit(TitleTrackAxis axis, Layer layer) {
        Clip hit = null;
        for (Clip candidate : layer.clips) {
            if (axis.pixel(candidate.start(work.style())) <= work.mouseX && axis.pixel(candidate.end(work.style())) >= work.mouseX) {
                hit = candidate;
                if (candidate == work.clip()) break;
            }
        }
        return hit;
    }

    long cursorTime(TitleTrackAxis axis) {
        long at = axis.align(axis.time(work.mouseX), 0, position(), Collections.emptySet(), -1).time;
        return Math.min(work.style().totalMs(), at);
    }

    private boolean inside(Clip clip, long ms) {
        return clip != null && clip.start(work.style()) < ms && ms < clip.end(work.style());
    }

    // 悬停提示与按下时共用边缘判定，短片段中间仍留出可拖移的范围。
    int edge(TitleTrackAxis axis, long start, long end) {
        int left = axis.pixel(start), right = axis.pixel(end);
        int grip = Math.min(4, (right - left) / 4);
        return work.mouseX - left < grip ? -1 : right - work.mouseX < grip ? 1 : 0;
    }

    void previewClip(Canvas c, TitleTrackAxis axis, int y, int h, Clip clip, boolean locked, boolean sound) {
        if (clip == null) return;
        if (locked) { work.hint(work.t("lock")); return; }
        if (!razor) {
            long a = clip.start(work.style()), b = clip.end(work.style());
            int edge = clips.groupMove(clip) ? 0 : edge(axis, a, b);
            if (edge == 0) work.hint(format(a) + " → " + format(b) + " " + unit() + " · " + work.t("clip_pick"));
            else {
                long ms = edge < 0 ? a : b;
                int px = axis.pixel(ms);
                c.box(px - 1, y, px + 2, y + h, 0xffffb676);
                work.hint(work.t(TOOLS[sound ? 0 : tool]) + " · " + work.t(edge < 0 ? "start" : "end")
                        + " " + format(ms) + " " + unit());
            }
            return;
        }
        long at = cursorTime(axis);
        if (!inside(clip, at) || !axis.visible(at)) return;
        int x = axis.pixel(at);
        c.box(x - 1, y, x + 1, y + h, 0xffffb676);
        work.hint(work.t("razor") + " · " + format(at) + " " + unit() + " · " + work.t("razor_hint"));
    }

    // 只响应片段内部的点击，空白处、已有切点和锁定轨道都不会意外切开其他轨道。
    void cut(TitleTrackAxis axis, Clip clip, boolean locked, Runnable split) {
        if (locked) { work.panel.warn("lock"); return; }
        long at = cursorTime(axis);
        if (!inside(clip, at)) return;
        seek(at);
        if (work.shift) work.shortcuts.splitAll();
        else split.run();
    }

    private void press(TitleTrackAxis axis, Layer layer) {
        Style s = work.style();
        int px = work.mouseX;
        Clip hit = hit(axis, layer);
        if (razor) {
            clips.reset();
            if (hit != null) work.selectClip(hit);
            cut(axis, hit, layer.locked, this::split);
            return;
        }
        if (clips.press(axis, layer, hit)) return;
        if (!work.selected.contains(layer)) work.select(layer, work.multi);
        if (hit == null) {
            seek(axis.snap(axis.time(px), null, true));
            return;
        }
        work.selectClip(hit);
        if (layer.locked) return;
        int edge = edge(axis, hit.start(s), hit.end(s));
        work.transport.seek(position(), s);
        dragSpan = axis.span;
        new Edit(layer, hit, edge).begin(axis, px);
    }

    void moveSelection(TitleTrackAxis axis, Clip hit, Collection<Clip> selection) {
        work.transport.seek(position(), work.style());
        freeze(axis);
        Edit edit = new Edit(hit, 0);
        for (Clip item : selection) if (item != hit) edit.save(item);
        edit.begin(axis, work.mouseX);
    }

    // 每次拖动只记录会变动的片段时间，不复制字形、关键帧和动效。
    private final class Edit {
        final Style style = work.style();
        final Map<Clip, Clip> before = new LinkedHashMap<>();
        final Map<Clip, Long> origins = new LinkedHashMap<>();
        final Clip clip;
        final long a, b;
        final int edge;
        boolean moved;
        Clip neighbor;

        Edit(Clip clip, int edge) {
            this.clip = clip;
            this.edge = edge;
            a = clip.start(style);
            b = clip.end(style);
            save(clip);
        }

        Edit(Layer layer, Clip clip, int edge) {
            this(clip, edge);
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
            long head = position();
            work.drag((mx, my) -> {
                if (!moved && !work.alt && Math.abs(mx - px) < 2) return;
                moved = true;
                before.forEach(Clip::restore);
                guide = -1;
                dragLabel = null;
                if (px == mx || a == b) return;
                long origin = edge > 0 ? b : a;
                TitleTrackAxis.Alignment match = axis.align(origin + axis.delta(mx - px),
                        edge == 0 ? b - a : 0, head, before.keySet(), -1);
                long target = match.time;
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
                feedback(match, clip, edge);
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
            label = "#" + (selected + 1) + " " + work.layerLabel(clip.target);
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
        String start = format(clip.start(style));
        work.studio.clipField(c, "clip_start", work.t("start") + " " + start + " " + unit(),
                x, y + 2 * step, w, row, clip, () -> format(clip.start(style)), raw -> {
            long value = parse(raw);
            if (value > clip.latestStart(style)) throw new IllegalArgumentException();
            clip.move(style, value);
        });
        TitleTiming original = clip.timing(style);
        long[] lengths = {original.enterMs(), original.holdMs(), original.exitMs()};
        for (int i = 0; i < 3; i++) {
            final int phase = i;
            String value = format(lengths[i]);
            int top = y + (3 + i) * step;
            work.studio.clipField(c, "clip_" + PHASES[i], work.t(PHASES[i]) + " " + value + " " + unit(),
                    x, top, w, row, clip, () -> {
                        TitleTiming t = clip.timing(style);
                        return format(phase == 0 ? t.enterMs() : phase == 1 ? t.holdMs() : t.exitMs());
                    }, raw -> {
                        TitleTiming t = clip.timing(style);
                        long ms = parse(raw);
                        clip.timing(new TitleTiming(phase == 0 ? ms : t.enterMs(),
                                phase == 1 ? ms : t.holdMs(), phase == 2 ? ms : t.exitMs()));
                    });
        }
        String result = work.t("duration") + " " + format(clip.length(style)) + " · " + work.t("end") + " " + format(clip.end(style));
        work.panel.label(c, result, x + 2, y + step * 6 + (row - 8) / 2, w * 2 / 3 - 4, ACCENT);
        int split = w * 2 / 3;
        work.button(c, "clip_inherit", work.t("inherit"), x + split, y + step * 6, w - split, row,
                clip.timing == null, clip::inherit);
    }
}
