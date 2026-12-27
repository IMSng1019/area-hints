package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleSound.Asset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 快捷页选择器只修改当前草稿，样式选择与触发分配完全独立。 */
final class TitleQuickPanel {
    static final int STYLE = 0, FORMAT = 1, FONT = 2, SOUND = 3;
    private static final String[] TABS = {"edit_style", "public_format", "public_font", "public_sound"};
    private final TitleWorkspace work;
    private final TitleEditorPanel panel;
    private final List<Asset> events = new ArrayList<>();
    private int page = -1, first;
    private String query = "", warning;

    TitleQuickPanel(TitleWorkspace work) {
        this.work = work;
        panel = work.panel;
    }

    boolean visible() { return page >= 0; }
    boolean fonts() { return page == FONT; }
    private String t(String key) { return panel.t(key); }

    void open(int next) {
        page = next;
        warning = null;
        first = 0;
        if (next == SOUND) search("");
    }

    void close() {
        page = -1;
        events.clear();
        panel.updateInfo();
        if (panel.sound() != null) panel.sound().stop();
    }

    // 拖入与文件选择共用缺件保护；只添加到字体列表，由玩家点选后再改公共字体。
    void importFonts(List<java.nio.file.Path> files) {
        try {
            java.util.Set<String> reserved = panel.reservedForImport();
            for (java.nio.file.Path file : files) {
                String id = file.getFileName().toString();
                if (!TitleMedia.validId(id) || !".ttf".equals(TitleResources.extension(id))) throw new java.io.IOException();
                id = panel.sound().add(file, reserved);
                if (!panel.fonts.contains(id)) panel.fonts.add(id);
                first = panel.fonts.indexOf(id) + 1;
            }
            warning = null;
        } catch (java.io.IOException | RuntimeException invalid) { warning = t("asset_error"); }
    }

    private void search(String input) {
        query = input;
        first = 0;
        events.clear();
        String filter = input.toLowerCase(Locale.ROOT);
        if (panel.sound() == null) return;
        for (Asset asset : panel.sound().assets()) {
            if (TitleSound.validEvent(asset.id) && asset.id.contains(filter)) events.add(asset);
        }
    }

    void draw(Canvas c, int width, int height) {
        int w = Math.min(480, width - 12), h = Math.min(348, height - 12);
        int x = (width - w) / 2, y = (height - h) / 2, bottom = y + h;
        TitleDraft draft = panel.draft();
        c.box(0, 0, width, height, 0xeb0b1019);
        c.box(x - 2, y - 2, x + w + 2, bottom + 2, 0xff182638);
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            work.button(c, TABS[i], t(TABS[i]), x + i * w / 4, y, w / 4 - 1, 18, page == i, () -> open(index));
        }
        y += 22;
        int half = w / 2;
        String label = work.studio.styleName(draft.styleIndex());
        if (page == FORMAT) {
            String[] modes = {"full", "simple", "mixed"};
            for (int i = 0; i < modes.length; i++) {
                String id = modes[i];
                work.button(c, "format_" + id, work.studio.styleLabel(id), x, y + i * 22, w, 20,
                        draft.titleStyle().equals(id), () -> { draft.titleStyle(id); close(); });
            }
            if (draft.project().hasCustomLayout()) {
                boolean legacy = draft.project().legacyLayout;
                work.button(c, "public_layout", t(legacy ? "restore" : "legacy"), x, y + 68, w, 20, legacy,
                        () -> { draft.project().legacyLayout = !legacy; close(); });
            }
        } else {
            int count = draft.project().styles.size();
            if (page == STYLE && !work.studio.legacy()) {
                work.button(c, "scale_to_screen", t("scale_to_screen"), x, y, w, 18, draft.style().scaleToScreen,
                        () -> { draft.style().scaleToScreen = !draft.style().scaleToScreen; close(); });
                y += 20;
            } else if (page == FONT) {
                count = panel.fonts.size() + 1;
                label = t("public_font") + " · " + (draft.fontId().isEmpty() ? t("default") : draft.fontId());
                if (panel.sound() != null)
                    work.button(c, "public_import", t("import_audio") + " TTF", x, y, half - 1, 18, false, panel.sound()::choose);
                if (work.studio.legacy()) {
                    // 旧主行下创作属性页不可用，在此切换副字幕的字体继承，保留图层原始引用。
                    if (draft.project().hasCustomFonts()) {
                        boolean common = draft.project().legacyFont;
                        work.button(c, "public_font_mode", t(common ? "layer_fonts" : "common_font"),
                                x + half, y, half, 18, false, () -> draft.project().legacyFont = !common);
                    }
                } else work.button(c, "local_font", t("layer_fonts"), x + half, y, half, 18, false,
                        () -> { close(); panel.openFonts(); });
                y += 20;
            } else if (page == SOUND) {
                count = events.size();
                label = draft.soundEvent();
                work.field(c, "event_search", query.isEmpty() ? t("search") : query, query, x, y, half - 1, 18, this::search);
                work.button(c, "event_none", t("mute"), x + half, y, w / 4 - 1, 18,
                        ConfigData.SOUND_EVENT_NONE.equals(label), () -> chooseSound(ConfigData.SOUND_EVENT_NONE, 1));
                work.button(c, "event_tracks", t("audio"), x + half + w / 4, y, w / 4, 18, false,
                        () -> { close(); panel.openAudio(); });
                y += 20;
                work.audio.master(c, x, y, half - 1, 18);
                String pitch = Float.toString(draft.pitch());
                work.field(c, "event_pitch", t("pitch") + " " + pitch, pitch, x + half, y, half, 18, raw -> {
                    float value = Float.parseFloat(raw);
                    if (!Float.isFinite(value) || ConfigData.clampSoundPitch(value) != value) throw new IllegalArgumentException();
                    draft.sound(draft.soundEvent(), value);
                    panel.updateInfo();
                });
                y += 20;
            }
            int rows = Math.max(1, (bottom - 24 - y) / 19);
            int pages = Math.max(1, (count + rows - 1) / rows);
            first = Math.min(pages - 1, first / rows) * rows;
            for (int i = first; i < Math.min(first + rows, count); i++) {
                int pos = y + (i - first) * 19, index = i;
                if (page == STYLE) {
                    work.button(c, "quick_style_" + i, work.studio.styleName(i), x, pos, w, 17, draft.styleIndex() == i,
                            () -> { if (draft.styleIndex() != index) work.studio.selectStyle(index); close(); });
                } else if (page == FONT) {
                    String id = i == 0 ? "minecraft" : panel.fonts.get(i - 1);
                    work.button(c, "public_font_" + i, i == 0 ? "Minecraft" : id, x, pos, w, 17, draft.fontId().equals(id),
                            () -> { draft.fontId(id); close(); });
                } else {
                    Asset asset = events.get(i);
                    String name = asset.id + " ×" + asset.pitch;
                    work.button(c, "public_event_" + i, name, x, pos, w * 4 / 5 - 1, 17,
                            asset.id.equals(draft.soundEvent()) && asset.pitch == draft.pitch(),
                            () -> chooseSound(asset.id, asset.pitch));
                    work.button(c, "event_listen_" + i, t("audition"), x + w * 4 / 5, pos, w / 5, 17, false, () -> {
                        work.tracks.seek(work.transport.position());
                        panel.sound().audition(asset, draft.volume());
                    });
                }
            }
            if (pages > 1) {
                work.button(c, "public_prev", "<", x, bottom - 20, 20, 18, false,
                        () -> first = Math.floorMod(first / rows - 1, pages) * rows);
                work.button(c, "public_next", ">", x + 72, bottom - 20, 20, 18, false,
                        () -> first = (first / rows + 1) % pages * rows);
                panel.label(c, (first / rows + 1) + "/" + pages, x + 24, bottom - 15, 46, WHITE);
            }
        }
        panel.label(c, warning == null ? label : warning, x + 96, bottom - 15, w - 192, warning == null ? MUTED : WHITE);
        work.button(c, "public_back", t("project_back"), x + w - 92, bottom - 20, 92, 18, false, this::close);
    }

    private void chooseSound(String id, float pitch) {
        TitleDraft draft = panel.draft();
        draft.sound(id, pitch);
        if (draft.project().hasCustomSound()) draft.project().legacySound = true;
        close();
    }
}
