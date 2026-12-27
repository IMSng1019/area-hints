package areahint.titleeditor;

import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleProject.Visit;
import areahint.titleeditor.TitleSamples.Kind;

import java.io.IOException;
import java.util.List;

import static areahint.titleeditor.TitleEditorPanel.*;
import static areahint.titleeditor.TitlePresets.IDS;

/** 预设浏览器拥有独立的工程、播放头和模拟条件。试播不占用当前草稿的撤销栈。 */
final class TitlePresetPanel {
    private static final Kind[] SAMPLES = {Kind.THREE, Kind.LONG, Kind.EMPTY, Kind.MULTILINE, Kind.LANGUAGES};
    private static final String[] LABELS = {"example", "long_name", "no_sub", "multiline", "languages"};
    private final TitleEditorPanel panel;
    private final TitleContext live;
    private TitleContext context;
    private TitleDocument candidate;
    private Style style;
    private PreviewTransport transport;
    private Visit visit = Visit.FIRST;
    private int selected, sample, rows;
    private long now;
    private boolean expanded;

    TitlePresetPanel(TitleEditorPanel panel, TitleContext live) {
        this.panel = panel;
        this.live = live;
        sample = live != null && panel.useLive() ? -1 : 0;
        select(0);
    }

    private String t(String key) { return panel.t(key); }
    private String name(int i) { return t("preset_" + IDS.get(i)); }

    private void select(int index) {
        selected = Math.floorMod(index, IDS.size());
        try {
            candidate = TitlePresets.read(IDS.get(selected));
            refresh();
        } catch (IOException | RuntimeException invalid) {
            // 单个资源缺失只禁用本项，仍可浏览其他预设并返回原稿。
            candidate = null;
        }
    }

    private void refresh() {
        context = sample < 0 ? live.withStyle(candidate.titleStyle)
                : panel.presetSample(SAMPLES[sample], candidate.titleStyle);
        TitleProject project = candidate.project;
        int match = project.match(context, visit);
        style = project.styles.get(match < 0 ? 0 : project.rules.get(match).style);
        transport = new PreviewTransport(style);
        transport.loop = true;
    }

    private void cycleSample() {
        if (++sample == SAMPLES.length) sample = live == null ? 0 : -1;
        refresh();
    }

    private void cycleVisit() {
        visit = visit == Visit.FIRST ? Visit.RETURN : Visit.FIRST;
        refresh();
    }

    List<TitleSequence.Frame> frames(long ms) {
        return TitleSequence.preview(style, context, ms, candidate.project.legacyFont);
    }

    // 预设只替换视觉工程，保留玩家公共提示音。工程名还要能作为各平台的导出文件名。
    TitleDocument copy(TitleDraft current) {
        if (candidate == null) return null;
        TitleDocument doc = candidate.copy();
        String title = name(selected).replace(':', '：');
        if (TitleDocument.validName(title)) doc.name = title;
        doc.soundEvent = current.soundEvent();
        doc.pitch = current.pitch();
        doc.volume = current.volume();
        return doc;
    }

    boolean collapse() {
        if (!expanded) return false;
        expanded = false;
        return true;
    }

    void key(int key) {
        if (key == 265 || key == 263) select(selected - 1);
        else if (key == 264 || key == 262) select(selected + 1);
        else if (key == 266 || key == 267) select(selected + (key == 266 ? -rows : rows));
        else if (key == 268 || key == 269) select(key == 268 ? 0 : IDS.size() - 1);
        else if (candidate != null) {
            if (key == 32) transport.toggle(now, style);
            else if (key == 258) cycleSample();
        }
    }

    private void button(Canvas c, String id, String label, int x, int y, int w, Runnable click) {
        panel.option(c, id, label, x, y, w, 18, false, click);
    }

    private void preview(Canvas c, int x, int y, int w, int h) {
        transport.advance(now, style);
        long ms = transport.position();
        panel.scene.draw(c, x, y, w, h, false);
        c.preview(x, y, w, h, candidate.titleSize, candidate.subtitleSize, style.timing.at(ms), ms);
        int controls = expanded ? 26 : 0;
        panel.region("preset_preview", x, y + controls, w, h - controls, () -> expanded = !expanded);
    }

    void draw(Canvas c, int width, int height, long nowMs) {
        now = nowMs;
        if (expanded && candidate != null) {
            preview(c, 0, 0, width, height);
            button(c, "preset_play", t(transport.playing() ? "pause" : "play"), 6, 5, 66,
                    () -> transport.toggle(now, style));
            button(c, "preset_collapse", t("collapse"), width - 96, 5, 90, this::collapse);
            return;
        }
        int w = Math.min(width - 18, 720), h = Math.min(height - 16, 400);
        int x = (width - w) / 2, y = (height - h) / 2, bottom = y + h;
        int left = Math.min(206, w * 36 / 100), right = x + left + 7, room = w - left - 7;
        c.box(0, 0, width, height, 0xf00b1019);
        c.box(x - 5, y - 4, x + w + 5, bottom + 4, 0xff141e2c);
        c.box(x - 5, y - 4, x - 2, y + 15, ACCENT);
        panel.label(c, t("game_presets"), x + 3, y + 4, left - 5, ACCENT);
        int expand = candidate == null ? 0 : Math.min(room / 3, c.width(t("expand")) + 12);
        panel.label(c, name(selected), right, y + 4, room - expand - 4, WHITE);
        if (expand > 0) button(c, "preset_expand", t("expand"), x + w - expand, y - 2, expand, () -> expanded = true);
        int top = y + 18, end = bottom - 23;
        // 常用窗口一次列完；小窗平分页数，避免最后一页只剩一条。
        int capacity = Math.max(1, (end - top) / 16);
        int pages = (IDS.size() + capacity - 1) / capacity;
        rows = (IDS.size() + pages - 1) / pages;
        int first = selected / rows * rows;
        int step = (end - top) / rows;
        panel.wheel("presets", x, top, left, end - top, delta -> select(selected - delta));
        for (int i = first; i < Math.min(first + rows, IDS.size()); i++) {
            int index = i;
            panel.option(c, "preset_" + IDS.get(i), name(i), x, top + (i - first) * step,
                    left, step - 1, i == selected, () -> select(index));
        }
        int arrow = Math.min(left / 4, 34);
        button(c, "preset_prev", "<", x, bottom - 19, arrow,
                () -> select(pages == 1 ? selected - 1 : first == 0 ? IDS.size() - 1 : first - rows));
        button(c, "preset_next", ">", x + left - arrow, bottom - 19, arrow,
                () -> select(pages == 1 ? selected + 1 : first + rows >= IDS.size() ? 0 : first + rows));
        String position = (selected + 1) + " / " + IDS.size();
        panel.label(c, position, x + (left - c.width(position)) / 2, bottom - 14, left, MUTED);

        int half = room / 2;
        button(c, "project_back", t("project_back"), right, bottom - 19, half - 1, null);
        if (candidate == null) {
            panel.label(c, t("package_error"), right, top + 10, room, 0xffff9285);
            return;
        }
        int space = end - top - 26;
        float k = Math.min((room - 2f) / width, (space - 2f) / height);
        int pw = Math.max(1, Math.round(width * k)), ph = Math.max(1, Math.round(height * k));
        c.box(right, top, right + room, top + space, 0xff090f18);
        preview(c, right + (room - pw) / 2, top + (space - ph) / 2, pw, ph);
        int track = top + space;
        c.box(right, track, right + room, track + 2, 0xff405776);
        int filled = (int) (room * transport.position() / Math.max(1, style.totalMs()));
        if (filled > 0) c.box(right, track, right + filled, track + 2, ACCENT);

        boolean visits = candidate.project.rules.stream().anyMatch(rule -> rule.visit != Visit.ANY);
        int part = visits ? room / 3 : half;
        button(c, "preset_play", t(transport.playing() ? "pause" : "play"), right, end - 19, part - 1,
                () -> transport.toggle(now, style));
        if (visits) button(c, "preset_visit", t(visit == Visit.FIRST ? "first" : "repeat"),
                right + part, end - 19, part - 1, this::cycleVisit);
        int start = visits ? part * 2 : part;
        button(c, "preset_sample", t(sample < 0 ? "live" : LABELS[sample]), right + start, end - 19,
                room - start, this::cycleSample);
        button(c, "preset_use", t("preset_use"), right + half + 1, bottom - 19, room - half - 1, null);
    }
}
