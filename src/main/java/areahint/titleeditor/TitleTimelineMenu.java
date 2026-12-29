package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleEditorPanel.Canvas;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 时间轴就地菜单。只在执行命令时改变选择和草稿，按 Esc 不影响原先的多选。 */
final class TitleTimelineMenu {
    private static final class Item {
        final String id, label;
        final boolean active;
        final Runnable action;

        Item(String id, String label, boolean active, Runnable action) {
            this.id = id;
            this.label = label;
            this.active = active;
            this.action = action;
        }
    }

    private final TitleWorkspace work;
    private final List<Item> items = new ArrayList<>();
    private String title;
    private int anchorX, anchorY, x, y, width, height, columns, focus;
    private static final int ROW = 15, HEADER = 15;

    TitleTimelineMenu(TitleWorkspace work) { this.work = work; }
    boolean visible() { return !items.isEmpty(); }
    void close() { items.clear(); }

    void open(String subject, long time) {
        close();
        anchorX = work.mouseX;
        anchorY = work.mouseY;
        focus = -1;
        title = subject + " · " + work.tracks.format(time) + " " + work.tracks.unit();
    }

    void add(String id, String label, Runnable action) {
        items.add(new Item(id, label, false, action));
    }

    void ruler(long time) {
        TitleTracksPanel tracks = work.tracks;
        open(work.t("tracks"), time);
        if (!work.panel.editingComponent() && time <= work.style().totalMs()) {
            boolean marked = work.style().markers.contains(time);
            if (marked || work.style().markers.size() < TitleTimeline.MAX_MARKERS)
                add("marker", (marked ? "− " : "+ ") + work.t("marker"), () -> {
                    tracks.seek(time);
                    tracks.marker();
                });
        }
        if (time < work.style().totalMs())
            add("range_in", work.t("range_in") + "  I", () -> tracks.markRange(true, time));
        if (time > 0) add("range_out", work.t("range_out") + "  O", () -> tracks.markRange(false, time));
        if (work.transport.ranged()) add("range_clear", work.t("range_clear"), work.transport::clearRange);
        add("zoom", "+ " + work.t("zoom"), () -> { tracks.seek(time); tracks.zoomKey(1); });
        add("fit", work.t("fit_auto"), () -> tracks.zoomKey(0));
        items.add(new Item("snap", work.t("snap"), tracks.snap, () -> tracks.snap = !tracks.snap));
    }

    void clip(String name, long time, TitleTimeline.Clip target, boolean locked, boolean sound, Runnable select) {
        TitleTracksPanel tracks = work.tracks;
        if (tracks.clips.groupMove(target)) { tracks.clips.menu(time); return; }
        TitleAudioPanel audio = work.audio;
        java.util.function.Function<Runnable, Runnable> command = action -> () -> {
            tracks.clips.reset();
            select.run();
            action.run();
            if (sound) audio.focusOnTimeline();
        };
        open(name + (locked ? " · " + work.t("lock") : ""), time);
        add("properties", work.t("properties"), command.apply(() -> {
            if (sound) {
                work.panel.openAudio();
                audio.page = 0;
                audio.inspector = true;
            } else work.showProperties(TitleInspector.CLIP);
        }));
        add("loop_selection", work.t("loop_selection"), () -> tracks.loopClip(target));
        if (locked) return;
        if (target.start(work.style()) < time && time < target.end(work.style())) {
            add("split", work.t("split_here"), command.apply(() -> {
                tracks.seek(time);
                if (sound) audio.split();
                else tracks.split();
            }));
            add("split_all", work.t("help_split_all"), command.apply(() -> {
                tracks.seek(time);
                work.shortcuts.splitAll();
            }));
        }
        if (sound) add("mute", work.t("mute"), command.apply(() -> audio.clip().muted = !audio.clip().muted));
        add("duplicate", work.t("duplicate"), command.apply(sound ? () -> audio.shortcut(68) : tracks::duplicateClip));
        add("remove", work.t("remove"), command.apply(sound ? () -> audio.shortcut(261) : () -> tracks.deleteClip(false)));
        add("ripple", work.t("help_ripple_delete"), command.apply(sound ? audio::rippleDelete : () -> tracks.deleteClip(true)));
    }

    void keys(long at, Curve curve, int count, Runnable select, Consumer<Curve> apply, Runnable duplicate, Runnable remove) {
        open(work.t("keys") + (count > 1 ? " × " + count : ""), at);
        if (count > 1) add("loop_selection", work.t("loop_selection"), work.tracks::loopSelection);
        for (Curve value : Curve.values()) {
            String id = TitleKeyPanel.CURVES[value.ordinal()];
            items.add(new Item(id, work.t(id), value == curve, () -> { select.run(); apply.accept(value); }));
        }
        add("duplicate", work.t("duplicate"), () -> { select.run(); duplicate.run(); });
        add("remove", work.t("remove"), () -> { select.run(); remove.run(); });
    }

    // 限制在时间轴范围内，小窗口自动分列，避免预览渲染器或延迟提交的底层文字穿过菜单。
    Canvas underlay(Canvas canvas, int left, int top, int w, int h) {
        int rows = Math.max(1, (h - HEADER - 2) / ROW);
        columns = (items.size() + rows - 1) / rows;
        int cell = 92;
        for (Item item : items) cell = Math.max(cell, canvas.width(item.label) + 14);
        width = Math.min(w, Math.max(canvas.width(title) + 36, cell * columns + 2));
        height = HEADER + 2 + ROW * ((items.size() + columns - 1) / columns);
        x = anchorX + 6 + width <= left + w ? anchorX + 6 : Math.max(left, anchorX - 6 - width);
        y = Math.max(top, Math.min(top + h - height, anchorY - HEADER - ROW / 2));
        return new Canvas() {
            @Override public void box(int l, int t, int r, int b, int color) { canvas.box(l, t, r, b, color); }
            @Override public void text(String s, int l, int t, int color) {
                if (l >= x + width || t >= y + height || t + 10 <= y || l + width(s) + 1 <= x)
                    canvas.text(s, l, t, color);
            }
            @Override public int width(String s) { return canvas.width(s); }
            @Override public void preview(int l, int t, int w, int h, String main, String sub, TitleTiming.Frame frame, long ms) {
                canvas.preview(l, t, w, h, main, sub, frame, ms);
            }
        };
    }

    void draw(Canvas c) {
        c.box(x, y, x + width, y + height, 0xff0c1521);
        c.box(x, y, x + width, y + 1, ACCENT);
        work.panel.label(c, title, x + 5, y + 4, width - 29, ACCENT);
        work.button(c, "context_close", "×", x + width - 19, y + 1, 18, HEADER - 2, false, null);
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            int l = x + 1 + (width - 2) * (i % columns) / columns;
            int r = x + 1 + (width - 2) * (i % columns + 1) / columns;
            int t = y + HEADER + ROW * (i / columns);
            boolean hover = work.mouseX >= l && work.mouseX < r && work.mouseY >= t && work.mouseY < t + ROW;
            boolean danger = item.id.equals("remove") || item.id.equals("ripple");
            c.box(l, t, r - 1, t + ROW - 1, hover || i == focus ? 0xff38556f : 0xff22344a);
            if (item.active) c.box(l, t + 2, l + 2, t + ROW - 3, ACCENT);
            work.panel.label(c, item.label, l + 5, t + 3, r - l - 9, danger ? 0xffffb29a : item.active ? ACCENT : WHITE);
            if (hover && c.width(item.label) > r - l - 9) work.hint(item.label);
            work.region("context_" + item.id, l, t, r - l, ROW, item.action);
        }
    }

    Runnable key(int key) {
        if (key == 256) close();
        else if (key == 257 || key == 335) return focus < 0 ? null : items.get(focus).action;
        else if (key >= 262 && key <= 265) {
            int delta = key == 262 ? 1 : key == 263 ? -1 : key == 264 ? columns : -columns;
            focus = focus < 0 ? (delta > 0 ? 0 : items.size() - 1) : Math.floorMod(focus + delta, items.size());
        }
        return null;
    }
}
