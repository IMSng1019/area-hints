package areahint.titleeditor;

import areahint.titleeditor.TitleAudio.Track;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleTimeline.Clip;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 按当前样式查找视觉层和音轨。预览文字只在窗口内用于检索，不作为默认备注写进工程。 */
final class TitleTrackFinder {
    private final TitleWorkspace work;
    private final List<Item> rows = new ArrayList<>();
    private TitleInput search, name;
    private Item editing;
    private int selected, pageSize = 1;

    TitleTrackFinder(TitleWorkspace work) { this.work = work; }

    private String t(String id) { return work.t(id); }
    boolean visible() { return search != null || editing != null; }

    private final class Item {
        final Layer layer;
        final Track audio;
        final String code;
        String detail;
        Clip clip;
        TitleAudio.Clip sound;
        long distance = Long.MAX_VALUE;

        Item(Layer layer, Track audio, int index) {
            this.layer = layer;
            this.audio = audio;
            code = (layer == null ? "A" : "V") + (index + 1);
        }

        String label() { return layer == null ? audio.label : layer.label; }
        boolean locked() { return layer == null ? audio.locked : layer.locked; }

        // 优先选择播放头命中的片段，其次取最近的有效片段。按音频文件名查找时只考虑命中的文件。
        void consider(Clip time, TitleAudio.Clip cue) {
            long at = work.transport.position(), start = time.start(work.style()), end = time.end(work.style());
            if (end <= start) return;
            long d = at < start ? start - at : at >= end ? at - end + 1 : 0;
            if (d < distance) {
                clip = time;
                sound = cue;
                distance = d;
            }
        }

        boolean matches(String query) {
            String kind;
            if (layer != null) {
                kind = t(TitleStudioPanel.SOURCES[layer.source.ordinal()]).replace("%s", Integer.toString(layer.n));
                if (layer.source == Source.IMAGE && layer.art != null)
                    kind += " " + layer.art.width + "×" + layer.art.height;
                else if (layer.source != Source.COMPONENT) {
                    String text = work.studio.context().value(layer);
                    if (text != null && !text.isEmpty()) kind += " · " + text.replace('\n', ' ');
                    else if (layer.source == Source.SUBTITLE) kind += " · " + t("no_sub");
                }
                for (Clip part : layer.clips) consider(part, null);
            } else kind = t("audio_track");
            String status = locked() ? t("lock") + " · " : "";
            if (layer != null && !work.style().visible(layer)) status += t("hide") + " · ";
            if (audio != null && (audio.muted || !audio.solo && TitleAudio.soloing(work.style()))) status += t("mute") + " · ";
            detail = status + (label().isEmpty() ? "" : label() + " · ") + kind;
            boolean match = (code + " " + detail).toLowerCase(Locale.ROOT).contains(query);
            if (audio != null) {
                for (TitleAudio.Clip part : audio.clips) {
                    if (match || part.id.toLowerCase(Locale.ROOT).contains(query)) consider(part.time, part);
                }
                if (sound != null) detail += " · " + sound.id;
            }
            return match || audio != null && sound != null;
        }

        void reveal() {
            // 定位到片段内部，避开入场透明首帧；已经处在片段中则保留原来的精确时刻。
            if (clip != null && distance > 0) work.tracks.seek(clip.start(work.style()) + clip.length(work.style()) / 2);
            if (layer != null) {
                work.studio.timeline();
                work.select(layer, false);
                if (clip != null) work.selectClip(clip);
                work.shortcuts.pressed("track_" + work.index());
            } else {
                work.panel.openAudio();
                work.audio.select(audio, sound);
                work.audio.revealTrack();
                work.shortcuts.pressed("audio_track_" + work.style().audio.indexOf(audio));
            }
            work.clipTool(0);
        }
    }

    void open() {
        work.panel.pauseProject();
        editing = null;
        name = null;
        search = new TitleInput("track_search", "", 128, this::filter);
        filter("");
        for (int i = 0; i < rows.size(); i++) {
            Item item = rows.get(i);
            if (work.studio.audio() ? item.audio != null && item.audio == work.audio.track()
                    : item.layer != null && item.layer == work.layer()) selected = i;
        }
    }

    private void filter(String value) {
        rows.clear();
        selected = 0;
        String query = value.trim().toLowerCase(Locale.ROOT);
        List<Layer> layers = work.style().layers;
        if (!work.studio.legacy()) for (int i = layers.size() - 1; i >= 0; i--) {
            Item item = new Item(layers.get(i), null, i);
            if (item.matches(query)) rows.add(item);
        }
        for (int i = 0; i < work.style().audio.size(); i++) {
            Item item = new Item(null, work.style().audio.get(i), i);
            if (item.matches(query)) rows.add(item);
        }
        // 输入完整编号时优先精确匹配，避免 V1 被排在更靠上的 V10 之后。
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).code.equalsIgnoreCase(query)) {
            selected = i;
            break;
        }
    }

    void rename(Layer layer, Track track) {
        if (layer == null && track == null) return;
        int index = layer != null ? work.style().layers.indexOf(layer) : work.style().audio.indexOf(track);
        if (index >= 0) rename(new Item(layer, track, index));
    }

    private void rename(Item item) {
        if (item.locked()) { work.panel.warn("lock"); return; }
        work.panel.pauseProject();
        editing = item;
        name = new TitleInput("track_label", item.label(), TitleProject.MAX_TRACK_LABEL, value -> {
            if (!TitleProject.validTrackLabel(value)) throw new IllegalArgumentException();
        });
    }

    private void save(String value) {
        Item target = editing;
        if (target.locked() || !TitleProject.validTrackLabel(value)) return;
        work.panel.menuAction(() -> {
            if (target.layer != null) target.layer.label = value;
            else target.audio.label = value;
        });
        if (search == null) close();
        else {
            open();
            for (int i = 0; i < rows.size(); i++) if (rows.get(i).code.equals(target.code)) selected = i;
        }
    }

    private void close() {
        rows.clear();
        search = name = null;
        editing = null;
    }

    private void back() {
        if (editing == null) close();
        else { editing = null; name = null; }
    }

    private void go() {
        if (rows.isEmpty()) return;
        rows.get(selected).reveal();
        close();
    }

    private void step(int delta) {
        selected = Math.max(0, Math.min(rows.size() - 1, selected + delta));
    }

    void key(int key, boolean ctrl, boolean shift) {
        if (key == 256) {
            if (editing == null && !search.value().isEmpty()) open();
            else back();
        } else if (key == 257 || key == 335) {
            if (editing == null) go();
            else if (!name.invalid) save(name.value().trim());
        } else if (editing != null) name.key(work.panel, key, ctrl, shift);
        else if (ctrl && key == 70) search.selectAll();
        else if (ctrl && key == 82 && !rows.isEmpty()) rename(rows.get(selected));
        else if (key >= 264 && key <= 267)
            step(key == 264 ? 1 : key == 265 ? -1 : key == 266 ? -pageSize : pageSize);
        else search.key(work.panel, key, ctrl, shift);
    }

    void type(int cp) { (editing == null ? search : name).type(cp); }

    void draw(Canvas c, int width, int height) {
        int total = work.style().audio.size() + (work.studio.legacy() ? 0 : work.style().layers.size());
        pageSize = Math.max(1, Math.min(12, (height - 101) / 18));
        boolean pages = rows.size() > pageSize;
        int w = Math.min(468, width - 24);
        int h = editing == null ? (pages ? 81 : 63) + Math.min(pageSize, Math.max(2, rows.size())) * 18 : 102;
        // 搜索结果变少时收起多余的空间，保持搜索框不动，避免光标随列表跳动。
        int full = (total > pageSize ? 81 : 63) + Math.min(pageSize, Math.max(2, total)) * 18;
        int x = (width - w) / 2, y = (height - (editing == null ? full : h)) / 2, bottom = y + h, third = w / 3;
        c.box(0, 0, width, height, 0xf00b1019);
        c.box(x - 5, y - 4, x + w + 5, bottom + 4, 0xff142134);
        c.box(x - 5, y - 4, x - 2, y + 15, ACCENT);
        work.button(c, "track_back", t("project_back"), x, bottom - 18, third - 2, 18, false, this::back);
        if (editing != null) {
            work.panel.label(c, editing.code + " · " + t("track_rename"), x + 3, y + 4, w - 6, WHITE);
            work.panel.editBox(c, name, x, y + 23, w, 20);
            work.panel.label(c, t(name.invalid ? "track_label_error" : "track_label_hint"),
                    x + 3, y + 52, w - 6, name.invalid ? 0xffff9285 : MUTED);
            work.button(c, "track_label_reset", t("clear"), x + third, bottom - 18, third - 2, 18, false, () -> save(""));
            if (!name.invalid) work.button(c, "track_label_ok", t("project_confirm"), x + 2 * third, bottom - 18,
                    w - 2 * third, 18, true, () -> save(name.value().trim()));
            return;
        }
        String found = rows.size() + " / " + total;
        work.panel.label(c, t("find_track") + "  Ctrl+F", x + 3, y + 4, w - c.width(found) - 12, WHITE);
        c.text(found, x + w - c.width(found) - 3, y + 4, MUTED);
        work.panel.editBox(c, search, x, y + 19, w - 22, 18);
        work.button(c, "track_search_clear", "×", x + w - 20, y + 19, 20, 18, false, this::open);
        if (search.value().isEmpty()) work.panel.label(c, t("track_query"), x + 7, y + 24, w - 32, MUTED);
        if (rows.isEmpty()) {
            work.panel.label(c, t("track_no_match"), x + 3, y + 51, w - 6, MUTED);
            return;
        }
        int first = selected / pageSize * pageSize;
        for (int i = 0; i < pageSize && first + i < rows.size(); i++) {
            int index = first + i, top = y + 40 + i * 18;
            Item row = rows.get(index);
            boolean hover = work.mouseX >= x && work.mouseX < x + w && work.mouseY >= top && work.mouseY < top + 17;
            c.box(x, top, x + w, top + 17, index == selected ? 0xff20545d : hover ? 0xff364e6b : 0xff1e3147);
            work.panel.label(c, row.code, x + 4, top + 4, 30, row.audio == null ? ACCENT : 0xffffcd76);
            String time = row.clip == null ? t("no_clip") : work.tracks.format(row.clip.start(work.style()))
                    + "–" + work.tracks.format(row.clip.end(work.style())) + " " + work.tracks.unit();
            int tail = Math.min(w / 3, c.width(time) + 8);
            work.panel.label(c, row.detail, x + 38, top + 4, w - 42 - tail, WHITE);
            work.panel.label(c, time, x + w - tail, top + 4, tail - 4, MUTED);
            if (hover && c.width(row.detail) > w - 42 - tail) work.hint(row.detail);
            work.region("track_result_" + i, x, top, w, 17, () -> selected = index);
        }
        work.panel.wheel("track_search", x, y + 39, w, h - 59, delta -> step(-delta));
        if (pages) {
            work.button(c, "track_find_prev", "<", x, bottom - 38, 32, 17, false, () -> step(-pageSize));
            work.button(c, "track_find_next", ">", x + w - 32, bottom - 38, 32, 17, false, () -> step(pageSize));
            String count = (first + 1) + "–" + Math.min(first + pageSize, rows.size()) + " / " + rows.size();
            work.panel.label(c, count, x + (w - c.width(count)) / 2, bottom - 34, w - 68, MUTED);
        }
        Item target = rows.get(selected);
        if (!target.locked()) work.button(c, "track_rename", t("project_rename") + "  Ctrl+R", x + third,
                bottom - 18, third - 2, 18, false, () -> rename(target));
        work.button(c, "track_go", t("track_go") + "  Enter", x + 2 * third, bottom - 18,
                w - 2 * third, 18, true, this::go);
    }
}
