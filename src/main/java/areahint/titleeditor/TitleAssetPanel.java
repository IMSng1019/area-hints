package areahint.titleeditor;

import areahint.titleeditor.TitleAudio.Clip;
import areahint.titleeditor.TitleAudio.Track;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleSound.Asset;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 素材库只保存筛选与选择。素材文件独立于草稿，撤销只改变工程引用。 */
final class TitleAssetPanel {
    private final TitleAudioPanel audio;
    private final TitleWorkspace work;
    private final List<String> categories = new ArrayList<>();
    private final List<Asset> filtered = new ArrayList<>();
    private int category, selected;
    private TitleSound source;
    private String search = "", message;
    private long until;
    private Asset clicked;
    private long clickedAt;

    TitleAssetPanel(TitleAudioPanel audio) {
        this.audio = audio;
        work = audio.work;
    }

    private String t(String id) { return work.t(id); }
    private String kind() { return categories.get(category); }

    void error(String id) {
        message = t(id);
        until = work.now + 5500;
    }

    String status() {
        if (work.now < until) return message;
        return !categories.isEmpty() && kind().equals("image") ? t("image_only") : null;
    }

    void importFailed() {
        refresh(null);
        error("asset_error");
    }

    private String categoryName() {
        switch (kind()) {
            case "local": return t("local_audio");
            case "sound": case "font": case "image": case "component": case "motion": return t(kind());
            default: return work.panel.category(kind());
        }
    }

    void importFiles(List<Path> paths) {
        audio.stopAudition();
        work.tracks.seek(work.transport.position());
        String id = null;
        boolean failed = false;
        java.util.Set<String> reserved;
        try {
            reserved = work.panel.reservedForImport();
        } catch (IOException | RuntimeException unavailable) {
            importFailed();
            return;
        }
        for (Path file : paths) {
            try {
                id = work.panel.sound().add(file, reserved);
            } catch (IOException | RuntimeException badFile) {
                failed = true;
            }
        }
        refresh(id);
        if (failed) error("asset_error");
        else until = 0;
        audio.inspector = false;
    }

    // 游戏目录按宿主顺序添加，音阶和本地文件放在相邻页，方便交替试听。
    void refresh(String selectId) {
        source = work.panel.sound();
        categories.clear();
        categories.addAll(Arrays.asList("note_block", "local"));
        Asset chosen = null;
        if (source != null) for (Asset asset : source.assets()) {
            if (!categories.contains(asset.category)) categories.add(asset.category);
            if (asset.id.equals(selectId)) chosen = asset;
            if (asset.category.equals("font") && !work.panel.fonts.contains(asset.name)) work.panel.fonts.add(asset.name);
        }
        categories.add("component");
        categories.add("motion");
        category = chosen == null ? 0 : categories.indexOf(chosen.category);
        filter("");
        if (chosen != null) selected = Math.max(0, filtered.indexOf(chosen));
    }

    private void filter(String text) {
        search = text;
        selected = 0;
        filtered.clear();
        if (source == null) return;
        String query = text.toLowerCase(Locale.ROOT);
        for (Asset asset : source.assets()) {
            if (!kind().equals(asset.category)) continue;
            if (query.isEmpty() || display(asset).toLowerCase(Locale.ROOT).contains(query)
                    || asset.id.toLowerCase(Locale.ROOT).contains(query)) filtered.add(asset);
        }
    }

    private String display(Asset asset) {
        String id = asset.name;
        if (id.startsWith("minecraft:")) id = id.substring(10);
        if (asset.note < 0) return id;
        if (id.startsWith("block.note_block.")) id = id.substring("block.note_block.".length());
        return asset.note + "  ·  " + id;
    }

    private void cycle(int delta) {
        category = Math.floorMod(category + delta, categories.size());
        filter("");
    }

    private int count() {
        if (kind().equals("component")) return work.project().components.size();
        if (kind().equals("motion")) return work.project().animations.size();
        return filtered.size();
    }

    private Asset asset() {
        return selected < filtered.size() ? filtered.get(selected) : null;
    }

    private boolean audioFile() {
        return asset() != null && !kind().equals("font") && !kind().equals("image");
    }

    void place(Track track, long ms) {
        if (!audioFile()) return;
        Clip clip = source.clip(asset());
        if (clip == null) error("asset_missing");
        else if (!audio.insert(clip, track, ms)) error(track != null && track.locked ? "lock" : "limit");
    }

    private void insert() {
        switch (kind()) {
            case "component":
                work.insert(work.project().components.get(selected), true);
                work.studio.openProperties(TitleInspector.CONTENT);
                break;
            case "motion":
                work.clip().animation = work.project().animations.get(selected).copy();
                work.studio.openProperties(TitleInspector.CONTENT);
                break;
            case "font":
                work.layer().format.font = asset().name;
                work.project().legacyFont = false;
                work.studio.openProperties(TitleInspector.TYPOGRAPHY);
                break;
            default: place(audio.track(), work.transport.position());
        }
    }

    private void replace() {
        Clip clip = audio.clip();
        if (source.clip(asset()) == null) {
            error("asset_missing");
            return;
        }
        // 替换只改素材引用和音阶，旧素材的切点、锚点、淡化和包络均保持不变。
        clip.id = asset().id;
        clip.pitch = asset().pitch;
    }

    void draw(Canvas c, int x, int y, int w, int h) {
        if (categories.isEmpty() || source != work.panel.sound()) refresh(null);
        c.box(x, y, x + w, y + h, 0xff182638);
        int lines = Math.max(5, h / 17), row = h / lines, bh = row - 1;
        int arrow = Math.min(20, w / 8);
        work.button(c, "audio_category_prev", "<", x, y, arrow, bh, false, () -> cycle(-1));
        String label = t("library") + " · " + categoryName();
        work.button(c, "audio_category", c.width(label) <= w - 2 * arrow - 6 ? label : categoryName(),
                x + arrow + 1, y, w - 2 * arrow - 2, bh, true, () -> cycle(1));
        work.button(c, "audio_category_next", ">", x + w - arrow, y, arrow, bh, false, () -> cycle(1));
        int searchWidth = w * 2 / 3;
        boolean projectAsset = kind().equals("component") || kind().equals("motion");
        if (!projectAsset)
            work.field(c, "audio_search", search.isEmpty() ? t("search") : search, search, x, y + row,
                    searchWidth - 1, bh, this::filter);
        if (source != null) {
            work.button(c, "audio_import", t("import_audio"), x + searchWidth, y + row, w - searchWidth, bh, false, () -> {
                work.tracks.seek(work.transport.position());
                source.choose();
            });
            if (work.mouseX >= x + searchWidth && work.mouseX < x + w
                    && work.mouseY >= y + row && work.mouseY < y + 2 * row) work.hint(t("audio_format"));
        }
        int count = count(), slots = lines - 4;
        selected = Math.max(0, Math.min(count - 1, selected));
        int first = selected / slots * slots;
        for (int i = 0; i < slots && first + i < count; i++) {
            int index = first + i;
            String name = projectAsset ? categoryName() + " " + (index + 1) : display(filtered.get(index));
            work.button(c, "asset_" + i, name, x, y + (i + 2) * row, w, bh, index == selected, () -> {
                selected = index;
                if (kind().equals("image")) {
                    if (clicked == asset() && work.now - clickedAt < 320) {
                        clicked = null;
                        work.panel.paint(asset().id, false);
                    } else {
                        clicked = asset();
                        clickedAt = work.now;
                    }
                }
                if (audioFile()) audio.beginDrag();
            });
        }
        if (count == 0) {
            work.panel.label(c, kind().equals("local") ? t("audio_format") : "—", x + 3, y + row * 2 + 2, w - 6, MUTED);
            return;
        }
        int nav = y + (lines - 2) * row;
        int remaining = slots - Math.min(slots, count - first);
        if (remaining >= 2 && kind().equals("local")) {
            work.panel.label(c, t("audio_format"), x + 3, nav - row, w - 6, MUTED);
            long length = source.duration(asset().id);
            String duration = length == 0 ? t("asset_missing") : t("duration") + "  " + length + " ms";
            work.panel.label(c, duration, x + 3, nav - row * 2, w - 6, ACCENT);
        }
        work.button(c, "asset_prev", "<", x, nav, arrow, bh, false,
                () -> selected = first == 0 ? count - 1 : first - slots);
        work.button(c, "asset_next", ">", x + w - arrow, nav, arrow, bh, false,
                () -> selected = first + slots >= count ? 0 : first + slots);
        String page = (first + 1) + "–" + Math.min(first + slots, count) + " / " + count;
        work.panel.label(c, page, x + arrow + 4, nav + (bh - 8) / 2, w - 2 * arrow - 8, MUTED);
        int bottom = nav + row;
        if (audioFile()) {
            boolean canReplace = audio.clip() != null && !audio.track().locked;
            int part = canReplace ? w * 3 / 10 : w / 2;
            work.button(c, "audio_audition", t("audition"), x, bottom, part - 1, bh, false, () -> audio.audition(asset()));
            work.button(c, "audio_insert", t("insert"), x + part, bottom, part - 1, bh, false, this::insert);
            if (canReplace)
                work.button(c, "audio_replace", t("swap_asset"), x + part * 2, bottom, w - part * 2, bh, false, this::replace);
        } else if (kind().equals("image")) {
            // PNG 只有经玩家选入的原稿才随工程保存，移除引用不删除素材库文件。
            List<String> images = work.panel.draft().images;
            String id = asset().id;
            boolean included = images.contains(id);
            work.button(c, "asset_paint", t("paint"), x, bottom, w / 3 - 1, bh, false, () -> work.panel.paint(id, false));
            work.button(c, "asset_insert", t(included ? "detach_image" : "attach_image"), x + w / 3, bottom, w - w / 3, bh, included, () -> {
                if (included) images.remove(id);
                else if (images.size() < TitleDocument.MAX_IMAGES) images.add(id);
                else error("limit");
            });
        } else if (kind().equals("component") || work.layer() != null && !work.layer().locked
                && (kind().equals("font") || kind().equals("motion") && work.clip() != null)) {
            work.button(c, "asset_insert", t("insert") + " · " + categoryName(), x, bottom, w, bh, false, this::insert);
        }
    }
}
