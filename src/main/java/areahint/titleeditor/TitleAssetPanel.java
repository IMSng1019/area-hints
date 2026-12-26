package areahint.titleeditor;

import areahint.titleeditor.TitleAudio.Clip;
import areahint.titleeditor.TitleAudio.Track;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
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
    private boolean dragging;
    private int dropX, dropY;
    private TitleAssetIndex index;
    private boolean starred;
    private String folder = "", editFolder;
    private final java.util.Map<String, int[]> thumbnails = new java.util.LinkedHashMap<>();

    TitleAssetPanel(TitleAudioPanel audio) {
        this.audio = audio;
        work = audio.work;
    }

    private String t(String id) { return work.t(id); }
    private String kind() { return categories.get(category); }
    private boolean collection() { return starred || !folder.isEmpty(); }
    private String selectedKind() { return asset() == null ? kind() : asset().category; }

    void abort() { dragging = false; clicked = null; }

    void release() {
        if (!dragging) return;
        dragging = false;
        clicked = null;
        if (!work.studio.audio() && work.canvas.contains(dropX, dropY)) {
            if (asset() != null && "image".equals(asset().category)) placeImage(true);
            else insert();
        }
    }

    private void placeImage(boolean drop) {
        if (work.style().layers.size() >= TitleProject.MAX_LAYERS) { error("limit"); return; }
        String id = asset().id;
        java.awt.image.BufferedImage image = source.media().image(id);
        if (image == null) { error("asset_missing"); return; }
        Layer layer = new Layer(Source.IMAGE);
        layer.art = TitleArtPanel.image(id, image);
        layer.floating = true;
        if (drop) work.canvas.positionImage(layer, dropX, dropY);
        else layer.y = 32;
        TitleDraft trial = new TitleDraft(work.panel.draft());
        trial.style().layers.add(layer);
        if (TitleResources.files(new TitleDocument("preview", trial)).size() > TitleDocument.MAX_IMAGES
                || TitleProject.read(trial.project().toJson()) == null) { error("limit"); return; }
        work.style().layers.add(layer);
        work.project().legacyLayout = false;
        work.select(layer, false);
        work.showProperties(TitleInspector.CONTENT);
        work.studio.timeline();
    }

    void error(String id) {
        message = t(id);
        until = work.now + 5500;
    }

    String status() {
        if (work.now < until) return message;
        return null;
    }

    void importFailed() {
        refresh(null);
        error("asset_error");
    }

    private String categoryName() {
        switch (kind()) {
            case "local": return t("local_audio");
            case "sound": case "font": case "image": case "component": case "motion": case "preset": return t(kind());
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
        if (source != work.panel.sound()) index = null;
        source = work.panel.sound();
        if (source != null && index == null) index = new TitleAssetIndex(source.media().assetIndex());
        thumbnails.clear();
        starred = false;
        folder = "";
        categories.clear();
        if (!work.panel.editingComponent()) categories.addAll(Arrays.asList("note_block", "local"));
        Asset chosen = null;
        if (source != null) for (Asset asset : source.assets()) {
            if (work.panel.editingComponent() && !asset.category.equals("font") && !asset.category.equals("image")) continue;
            if (!categories.contains(asset.category)) categories.add(asset.category);
            if (asset.id.equals(selectId)) chosen = asset;
            if (asset.category.equals("font") && !work.panel.fonts.contains(asset.name)) work.panel.fonts.add(asset.name);
        }
        categories.add("component");
        categories.add("motion");
        if (!work.panel.editingComponent()) categories.add("preset");
        category = chosen == null ? 0 : categories.indexOf(chosen.category);
        filter("");
        if (chosen != null) selected = Math.max(0, filtered.indexOf(chosen));
    }

    private void filter(String text) {
        search = text;
        selected = 0;
        editFolder = null;
        filtered.clear();
        if (source == null) return;
        String query = text.toLowerCase(Locale.ROOT);
        for (Asset asset : source.assets()) {
            if (work.panel.editingComponent() && !asset.category.equals("font") && !asset.category.equals("image")) continue;
            if (starred && !index.starred(asset)) continue;
            if (!folder.isEmpty() && !folder.equals(index.folder(asset))) continue;
            if (!collection() && !kind().equals(asset.category)) continue;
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
        folder = "";
        starred = false;
        category = Math.floorMod(category + delta, categories.size());
        filter("");
    }

    private int count() {
        if (collection()) return filtered.size();
        if (kind().equals("preset")) return work.project().styles.size();
        if (kind().equals("component")) return work.project().components.size();
        if (kind().equals("motion")) return work.project().animations.size();
        return filtered.size();
    }

    private Asset asset() {
        return selected < filtered.size() ? filtered.get(selected) : null;
    }

    private boolean audioFile() {
        return asset() != null && !selectedKind().equals("font") && !selectedKind().equals("image");
    }

    void place(Track track, long ms) {
        if (!audioFile()) return;
        Clip clip = source.clip(asset());
        if (clip == null) error("asset_missing");
        else if (!audio.insert(clip, track, ms)) error(track != null && track.locked ? "lock" : "limit");
    }

    private void insert() {
        switch (selectedKind()) {
            case "preset":
                work.studio.selectStyle(selected);
                work.sync(false);
                break;
            case "component":
                work.insert(work.project().components.get(selected), true);
                work.studio.openProperties(TitleInspector.CONTENT);
                break;
            case "motion":
                if (work.clip() == null || work.layer().locked) return;
                work.clip().animation = work.project().animations.get(selected).copy();
                work.studio.openProperties(TitleInspector.CONTENT);
                break;
            case "font":
                if (work.layer() == null || work.layer().locked || work.layer().source == Source.IMAGE || work.layer().source == Source.COMPONENT) return;
                work.layer().format.font = asset().name;
                work.project().legacyFont = false;
                work.studio.openProperties(TitleInspector.TYPOGRAPHY);
                break;
            case "image": placeImage(false); break;
            default: place(audio.track(), work.transport.position());
        }
    }

    private void select(int position) {
        selected = position;
        editFolder = null;
        if ("image".equals(selectedKind())) {
            if (clicked == asset() && work.now - clickedAt < 320) {
                clicked = null;
                work.panel.paint(asset().id, false);
                return;
            }
            clicked = asset();
            clickedAt = work.now;
        }
        if (audioFile()) audio.beginDrag();
        else if (!work.studio.audio()) work.drag((x, y) -> {
            dragging = true;
            dropX = x;
            dropY = y;
        });
    }

    // 只有明确按下收藏或保存文件夹时才写入本机索引，分组不随分享包传递。
    private void tag(boolean toggle) {
        Asset current = asset();
        String group = toggle || editFolder == null ? index.folder(current) : editFolder.trim();
        try {
            index.update(current, group, toggle != index.starred(current));
            filter(search);
            selected = Math.max(0, filtered.indexOf(current));
        } catch (IOException | RuntimeException invalid) {
            error("project_write_error");
        }
    }

    private void nextCollection() {
        List<String> folders = index.names();
        if (!collection()) starred = true;
        else {
            int next = starred ? 0 : folders.indexOf(folder) + 1;
            folder = next < folders.size() ? folders.get(next) : "";
            starred = false;
        }
        filter("");
    }

    private void folderBar(Canvas c, int x, int y, int w, int h) {
        int star = Math.min(20, w / 6), slot = w / 3;
        String group = starred ? t("asset_favorites") : folder.isEmpty() ? t("asset_all") : folder;
        work.button(c, "asset_filter", group, x, y, slot - 1, h, collection(), this::nextCollection);
        if (asset() == null) return;
        String name = editFolder == null ? index.folder(asset()) : editFolder;
        work.field(c, "asset_folder", name.isEmpty() ? t("asset_folder") : name, name,
                x + slot, y, w - slot - 2 * star - 1, h, value -> editFolder = value);
        work.button(c, "assign_folder", "+", x + w - 2 * star, y, star - 1, h, false, () -> tag(false));
        work.button(c, "asset_star", index.starred(asset()) ? "★" : "☆", x + w - star, y, star, h,
                index.starred(asset()), () -> tag(true));
        if (work.mouseY >= y && work.mouseY < y + h && work.mouseX >= x + w - 2 * star && work.mouseX < x + w)
            work.hint(t(work.mouseX >= x + w - star ? "asset_star" : "asset_folder"));
    }

    // 小图只缓存十二像素边长的采样，滚动列表不会把整套原图常驻内存。
    private void thumbnail(Canvas c, String id, int x, int y, int size) {
        int[] pixels = thumbnails.get(id);
        if (pixels == null) {
            java.awt.image.BufferedImage image = source.media().image(id);
            pixels = new int[144];
            if (image != null) {
                int w = image.getWidth(), h = image.getHeight();
                double scale = Math.max(w, h) / 12.0;
                for (int i = 0; i < pixels.length; i++) {
                    int sx = (int) Math.floor(w / 2.0 + (i % 12 - 5.5) * scale);
                    int sy = (int) Math.floor(h / 2.0 + (i / 12 - 5.5) * scale);
                    if (sx >= 0 && sy >= 0 && sx < w && sy < h) pixels[i] = image.getRGB(sx, sy);
                }
            }
            if (thumbnails.size() >= 128) thumbnails.remove(thumbnails.keySet().iterator().next());
            thumbnails.put(id, pixels);
        }
        for (int j = 0; j < size; j++) for (int i = 0; i < size; i++) {
            int color = pixels[j * 12 / size * 12 + i * 12 / size];
            if (color >>> 24 != 0) c.box(x + i, y + j, x + i + 1, y + j + 1, color);
        }
    }

    private void row(Canvas c, int i, int position, int x, int y, int w, int h) {
        Asset item = position < filtered.size() ? filtered.get(position) : null;
        String label = item != null ? display(item) : kind().equals("preset")
                ? work.studio.styleName(position) : categoryName() + " " + (position + 1);
        int size = item != null && item.category.equals("image") ? Math.min(12, h - 2) : 0;
        if (size > 0) thumbnail(c, item.id, x, y + (h - size) / 2, size);
        work.button(c, "asset_" + i, label, x + size, y, w - size, h, position == selected, () -> select(position));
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
        boolean mini = h < 60;
        int lines = mini ? 2 : Math.max(5, Math.min(14, h / 14)), row = h / lines, bh = row - 1;
        int arrow = Math.min(20, w / 8);
        work.button(c, "audio_category_prev", "<", x, y, arrow, bh, false, () -> cycle(-1));
        String section = starred ? t("asset_favorites") : folder.isEmpty() ? categoryName() : folder;
        String label = t("library") + " · " + section;
        work.button(c, "audio_category", c.width(label) <= w - 2 * arrow - 6 ? label : section,
                x + arrow + 1, y, w - 2 * arrow - 2, bh, true, () -> cycle(1));
        work.button(c, "audio_category_next", ">", x + w - arrow, y, arrow, bh, false, () -> cycle(1));
        int count = count();
        selected = Math.max(0, Math.min(count - 1, selected));
        if (mini) {
            if (count > 0) row(c, 0, selected, x, y + row, w - arrow - 1, bh);
            work.button(c, "library_details", "+", x + w - arrow, y + row, arrow, bh, false, work::libraryDetails);
            return;
        }
        int searchWidth = w * 2 / 3;
        boolean projectAsset = !collection() && (kind().equals("component") || kind().equals("motion") || kind().equals("preset"));
        if (!projectAsset)
            work.field(c, "audio_search", search.isEmpty() ? t("search") : search, search, x, y + row,
                    searchWidth - 1, bh, this::filter);
        else if (work.panel.hasProjects()) work.button(c, "projects", t("project_list"), x, y + row,
                searchWidth - 1, bh, false, null);
        if (source != null) {
            work.button(c, "audio_import", t("import_audio"), x + searchWidth, y + row, w - searchWidth, bh, false, () -> {
                work.tracks.seek(work.transport.position());
                source.choose();
            });
            if (work.mouseX >= x + searchWidth && work.mouseX < x + w
                    && work.mouseY >= y + row && work.mouseY < y + 2 * row) work.hint(t("audio_format"));
        }
        boolean folders = index != null && lines >= 6;
        if (folders) folderBar(c, x, y + row * 2, w, bh);
        int slots = lines - (folders ? 5 : 4);
        if (count > 0) work.panel.wheel("assets", x, y + row, w, h - row, delta -> {
            selected = Math.max(0, Math.min(count - 1, selected - delta * slots));
            editFolder = null;
            clicked = null;
        });
        int first = selected / slots * slots;
        for (int i = 0; i < slots && first + i < count; i++) {
            row(c, i, first + i, x, y + (i + (folders ? 3 : 2)) * row, w, bh);
        }
        if (count == 0) {
            work.panel.label(c, kind().equals("local") ? t("audio_format") : "—", x + 3,
                    y + row * (folders ? 3 : 2) + 2, w - 6, MUTED);
            return;
        }
        int nav = y + (lines - 2) * row;
        int remaining = slots - Math.min(slots, count - first);
        if (remaining >= 2 && selectedKind().equals("local")) {
            work.panel.label(c, t("audio_format"), x + 3, nav - row, w - 6, MUTED);
            long length = source.duration(asset().id);
            String duration = length == 0 ? t("asset_missing") : t("duration") + "  " + length + " ms";
            work.panel.label(c, duration, x + 3, nav - row * 2, w - 6, ACCENT);
        }
        work.button(c, "asset_prev", "<", x, nav, arrow, bh, false,
                () -> { selected = first == 0 ? count - 1 : first - slots; editFolder = null; });
        work.button(c, "asset_next", ">", x + w - arrow, nav, arrow, bh, false,
                () -> { selected = first + slots >= count ? 0 : first + slots; editFolder = null; });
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
        } else if (selectedKind().equals("image")) {
            // PNG 只有经玩家选入的原稿才随工程保存，移除引用不删除素材库文件。
            List<String> images = work.panel.draft().images;
            String id = asset().id;
            boolean included = images.contains(id);
            int part = w / 3;
            work.button(c, "asset_paint", t("paint"), x, bottom, part - 1, bh, false, () -> work.panel.paint(id, false));
            work.button(c, "asset_place", t("insert"), x + part, bottom, part - 1, bh, false, this::insert);
            work.button(c, "asset_insert", t(included ? "detach_image" : "attach_image"), x + part * 2, bottom, w - part * 2, bh, included, () -> {
                if (included) images.remove(id);
                else if (images.size() < TitleDocument.MAX_IMAGES) images.add(id);
                else error("limit");
            });
        } else if (selectedKind().equals("component") || selectedKind().equals("preset") || work.layer() != null && !work.layer().locked
                && (selectedKind().equals("font") && work.layer().source != Source.IMAGE && work.layer().source != Source.COMPONENT || selectedKind().equals("motion") && work.clip() != null)) {
            work.button(c, "asset_insert", t(selectedKind().equals("preset") ? "select" : "insert") + " · " + t(selectedKind()), x, bottom, w, bh, false, this::insert);
        }
    }
}
