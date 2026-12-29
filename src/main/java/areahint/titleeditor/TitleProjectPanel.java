package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleEditorPanel.Action;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleLibrary.Entry;
import areahint.titleeditor.TitleLibrary.Saved;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 文件页和确认框复用宿主的命中区域。所有磁盘操作均由显式操作触发。 */
final class TitleProjectPanel {
    private enum Page { CLOSED, LIST, PRESETS, NAME, GUARD, EXPORT }
    private enum Operation { NEW, SAVE, SAVE_AS, RENAME, COPY }
    private interface Next { Action run() throws IOException; }

    private final TitleEditorPanel panel;
    private final TitleLibrary library;
    private final TitleMedia media;
    private final Runnable refresh;
    private final String activeId;
    private boolean activeMatches;
    private final Set<String> activeFiles = new HashSet<>();
    private final Set<String> missing = new HashSet<>(), excluded = new HashSet<>();
    private final TitleDraft applied;
    private TitleDraft baseline;
    private Saved current, target;
    private String name, activeName, message;
    private TitleInput input;
    private TitleInput search;
    private boolean searching;
    private int pageRows = 1;
    private final List<Entry> matches = new ArrayList<>();
    private boolean dirty, unsaved, failed;
    private int selected, resource;
    private Page page = Page.CLOSED;
    private TitlePresetPanel presets;
    private boolean fromList;
    private Operation operation;
    private Next afterSave;
    private TitleDocument review;
    private List<String> files, events;

    TitleProjectPanel(TitleEditorPanel panel, Path config, TitleMedia media, Runnable refresh) {
        this.panel = panel;
        this.media = media;
        this.library = new TitleLibrary(config, media);
        resetSearch();
        this.refresh = refresh;
        applied = baseline = new TitleDraft(panel.draft());
        activeId = baseline.projectId();
        activeName = name = TitleDocument.validName(baseline.projectName()) ? baseline.projectName() : t("untitled");
        if (!baseline.canEditTiming()) return;
        activeFiles.addAll(TitleResources.files(new TitleDocument(name, baseline)));
        if (!activeId.isEmpty()) {
            try {
                Saved saved = library.open(activeId);
                activeName = name = saved.doc.name;
                panel.draft().identify(activeId, activeName);
                // 上次保存后可能没有应用，旧指令也可能只改了生效快照。不得用它覆盖磁盘上的另一版。
                activeMatches = new TitleDraft(saved.doc, activeId).sameContent(baseline);
                if (activeMatches) current = saved;
            } catch (IOException | RuntimeException unavailable) {
                // 外部移走工程文件不会导致 HUD 或当前编辑器无法使用。
            }
        }
    }

    private String t(String key) { return panel.t(key); }
    boolean visible() { return page != Page.CLOSED; }
    TitlePresetPanel presets() { return page == Page.PRESETS ? presets : null; }

    void openPresets(boolean fromList) {
        this.fromList = fromList;
        presets = new TitlePresetPanel(panel, panel.liveContext());
        page = Page.PRESETS;
    }
    String heading() { return (dirty ? "* " : "") + name; }

    void changed() { dirty = unsaved || !panel.draft().sameContent(baseline); }
    boolean dirty() { return dirty; }

    // 首次保存之前的撤销快照仍可能指向旧公共字体，恢复时沿用已经归档的原件。
    void restoreFont(TitleDraft draft) {
        if (current != null) draft.snapshotFont(current.doc.font);
    }

    void error(String key) {
        if (!visible()) page = Page.LIST;
        failed = true;
        message = t(key);
    }

    private void status(String text) {
        failed = false;
        message = text;
    }

    private void select(String id) {
        selected = 0;
        for (int i = 0; i < matches.size(); i++)
            if (matches.get(i).id.equals(id)) selected = i;
    }

    private void resetSearch() {
        searching = false;
        search = new TitleInput("project_search", "", 80, this::filter);
        matches.clear();
        matches.addAll(library.entries);
    }

    // 筛选只查内存中的工程名称。保留同一工程的选择，重名检查与素材保护仍以整个工程库为准。
    private void filter(String text) {
        String id = selected < matches.size() ? matches.get(selected).id : null;
        String query = text.trim().toLowerCase(Locale.ROOT);
        matches.clear();
        for (Entry entry : library.entries)
            if (entry.name.toLowerCase(Locale.ROOT).contains(query)) matches.add(entry);
        select(id);
        status(null);
    }

    private void clearSearch() {
        String id = selected < matches.size() ? matches.get(selected).id : null;
        resetSearch();
        select(id);
        status(null);
    }

    void show() {
        page = Page.LIST;
        status(null);
        changed();
        try {
            library.refresh();
            if (library.unreadable > 0) error("project_unreadable");
        } catch (IOException | RuntimeException unavailable) {
            error("project_unreadable");
        }
        resetSearch();
        select(current == null ? activeId : current.id);
    }

    // 快速保存仍走原有的文件锁和版本冲突检查。只有首次命名、另存或写入失败才打开文件页。
    boolean quickSave() {
        if (current == null) return false;
        try {
            if (panel.draft().fontId().isEmpty()) library.refresh();
            save(current.doc.name, current);
            close();
            return true;
        } catch (IOException | RuntimeException unavailable) {
            show();
            error("project_write_error");
            return false;
        }
    }

    void shortcut(boolean as) {
        show();
        press(as ? "project_save_as" : "project_save");
    }

    private void close() {
        page = Page.CLOSED;
        presets = null;
        review = null;
        target = null;
        afterSave = null;
        status(null);
    }

    private Action guard(Next next) throws IOException {
        changed();
        if (!dirty) return next.run();
        afterSave = next;
        page = Page.GUARD;
        return Action.NONE;
    }

    Action cancel() {
        changed();
        if (!dirty) return Action.CANCEL;
        show();
        afterSave = () -> Action.CANCEL;
        page = Page.GUARD;
        return Action.NONE;
    }

    private Action proceed() throws IOException {
        Next next = afterSave;
        afterSave = null;
        return next.run();
    }

    // 缺件同样占用引用名。重新链接和归档旧字体时不能悄悄修补其他工程，撤销后也应恢复缺件。
    private Set<String> reserved(TitleDocument doc) {
        Set<String> ids = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        ids.addAll(activeFiles);
        ids.addAll(library.referenced);
        ids.addAll(TitleResources.files(doc));
        return ids;
    }

    // 一批文件只扫描一次工程目录，拖入和选择器都不能自动补齐其他工程的缺件。
    Set<String> reservedForImport() throws IOException {
        library.refresh();
        return reserved(new TitleDocument(name, panel.draft()));
    }

    private TitleDocument snapshot(String title) throws IOException {
        TitleDocument doc = new TitleDocument(title, panel.draft());
        if (panel.draft().fontId().isEmpty()) doc.font = media.snapshotFont(reserved(doc));
        return doc;
    }

    private void reloadAssets() {
        if (panel.sound() != null) panel.sound().refreshPreview();
        refresh.run();
    }

    private Action switchTo(TitleDocument doc, Saved saved) {
        reloadAssets();
        current = saved;
        name = doc.name;
        panel.load(new TitleDraft(doc, saved == null ? "" : saved.id));
        baseline = new TitleDraft(panel.draft());
        dirty = unsaved = saved == null;
        close();
        // 有缺件时明确引导至资源页，留在编辑器内试播，不自动改动生效配置。
        List<String> ids = TitleResources.files(doc);
        for (String id : ids) {
            if (media.available(id)) continue;
            review(doc.copy());
            error("project_missing");
            break;
        }
        return Action.NONE;
    }

    void importProject(Path path) {
        if (page != Page.CLOSED && page != Page.LIST) {
            error("package_error");
            return;
        }
        show();
        try {
            guard(() -> {
                TitleDocument doc = TitleArchive.read(path, media, reserved(new TitleDocument(name, panel.draft())));
                doc.name = library.unique(doc.name);
                return switchTo(doc, null);
            });
        } catch (IOException | RuntimeException invalid) {
            page = Page.LIST;
            error("package_error");
        }
    }

    // 在核对页选择本机同类型文件，所有引用（含组件和静音轨）一起替换。
    void replace(List<Path> paths) {
        if (page != Page.EXPORT || resource >= files.size() || paths.size() != 1) {
            error("asset_error");
            return;
        }
        try {
            String from = files.get(resource);
            Path path = paths.get(0);
            String file = path.getFileName().toString();
            if (!TitleMedia.validId(file) || !TitleResources.extension(file).equals(TitleResources.extension(from)))
                throw new IOException("素材类型不匹配");
            String to = media.add(path, reserved(review));
            TitleResources.relink(review, from, to);
            reloadAssets();
            panel.relink(review);
            changed();
            boolean omit = excluded.remove(from);
            if (omit) excluded.add(to);
            files = TitleResources.files(review);
            resource = files.indexOf(to);
            missing.remove(from);
            missing.remove(to);
            status(t("relinked") + " · " + to);
        } catch (IOException | RuntimeException invalid) {
            error("asset_error");
        }
    }

    private void review(TitleDocument doc) {
        review = doc;
        files = TitleResources.files(doc);
        events = TitleResources.events(doc);
        missing.clear();
        excluded.clear();
        resource = 0;
        for (int i = 0; i < files.size(); i++) {
            String file = files.get(i);
            if (!media.available(file)) {
                if (missing.isEmpty()) resource = i;
                missing.add(file);
            }
        }
        page = Page.EXPORT;
    }

    private void ask(Operation op, String suggested) {
        operation = op;
        input = new TitleInput("project_name", suggested, 80, text -> status(null));
        page = Page.NAME;
        status(null);
    }

    private Action save(String title, Saved previous) throws IOException {
        Saved saved = library.save(snapshot(title), previous);
        if (saved.id.equals(activeId)) activeMatches = panel.draft().sameContent(applied);
        current = saved;
        name = saved.doc.name;
        panel.draft().identify(saved.id, name);
        restoreFont(panel.draft());
        panel.updateInfo();
        baseline = new TitleDraft(panel.draft());
        dirty = unsaved = false;
        return saved(saved);
    }

    private Action saved(Saved saved) throws IOException {
        resetSearch();
        select(saved.id);
        if (activeId.equals(saved.id)) activeName = saved.doc.name;
        page = Page.LIST;
        status(t("saved") + " · " + saved.doc.name);
        if (afterSave != null) return proceed();
        return Action.NONE;
    }

    private Action confirm() throws IOException {
        String title = input.value().trim();
        if (!TitleDocument.validName(title)) {
            error("bad_name");
            return Action.NONE;
        }
        boolean rename = operation == Operation.RENAME;
        if (library.taken(title, rename ? target.id : null)) {
            error("name_taken");
            return Action.NONE;
        }
        if (operation == Operation.NEW) {
            TitleDocument doc = new TitleDocument(title, new TitleDraft(new ConfigData()));
            return switchTo(doc, null);
        }
        if (rename || operation == Operation.COPY) {
            TitleDocument doc = target.doc.copy();
            doc.name = title;
            Saved saved = library.save(doc, rename ? target : null);
            if (current != null && current.id.equals(saved.id)) {
                current = saved;
                name = title;
                panel.draft().identify(saved.id, name);
            }
            return saved(saved);
        }
        return save(title, null);
    }

    Action press(String id) {
        try {
            if ("project_back".equals(id)) {
                back();
                return Action.NONE;
            }
            status(null);
            if (page == Page.EXPORT) {
                if ("project_confirm".equals(id)) {
                    excluded.addAll(missing);
                    Path file = library.export(review, excluded);
                    page = Page.LIST;
                    review = null;
                    status(t("exported") + " · " + file.getParent().getFileName() + "/" + file.getFileName());
                } else if ("project_relink".equals(id)) {
                    if (panel.sound() != null) panel.sound().choose();
                } else if ("project_toggle".equals(id)) {
                    String file = files.get(resource);
                    if (!excluded.remove(file)) excluded.add(file);
                }
                return Action.NONE;
            }
            switch (id) {
                case "project_search":
                    searching = true;
                    search.selectAll();
                    break;
                case "project_search_clear":
                    clearSearch();
                    break;
                case "project_presets":
                    openPresets(true);
                    break;
                case "preset_use":
                    TitleDocument preset = presets.copy(panel.draft());
                    if (preset == null) return Action.NONE;
                    return guard(() -> {
                        // 先保存旧稿后再避让重名。内置原件随时可重开，首次修改才需要提示保存。
                        preset.name = library.unique(preset.name);
                        switchTo(preset, null);
                        dirty = unsaved = false;
                        return Action.NONE;
                    });
                case "project_save":
                    if (current != null) return save(current.doc.name, current);
                    ask(Operation.SAVE, library.unique(name));
                    break;
                case "project_save_as":
                    ask(Operation.SAVE_AS, library.unique(name));
                    break;
                case "project_confirm": return confirm();
                case "project_discard": return proceed();
                case "project_new":
                    return guard(() -> {
                        ask(Operation.NEW, library.unique(t("untitled")));
                        return Action.NONE;
                    });
                case "project_defaults":
                    return guard(() -> {
                        TitleDocument doc = new TitleDocument(library.unique(t("default")), new TitleDraft(new ConfigData()));
                        doc.legacy = true;
                        return switchTo(doc, null);
                    });
                case "project_open":
                    if (matches.isEmpty()) break;
                    // 保存当前草稿会重排和重新筛选列表，确认前固定玩家实际选择的工程。
                    String key = matches.get(selected).id;
                    return guard(() -> {
                        Saved saved = library.open(key);
                        return switchTo(saved.doc, saved);
                    });
                case "project_copy":
                case "project_rename":
                    if (matches.isEmpty()) break;
                    target = library.open(matches.get(selected).id);
                    if ("project_copy".equals(id)) ask(Operation.COPY, library.unique(target.doc.name));
                    else ask(Operation.RENAME, target.doc.name);
                    break;
                case "project_import":
                    if (panel.sound() != null) panel.sound().choose();
                    break;
                case "project_export":
                    review(snapshot(name));
                    break;
                case "project_name": input.selectAll(); break;
            }
        } catch (IOException | RuntimeException invalid) {
            // 失败后仍持有当前草稿，允许另存。不可让失败的切换继续挂在下次保存上。
            if (page == Page.GUARD && afterSave == null) page = Page.LIST;
            error("project_open".equals(id) || "project_discard".equals(id) ? "package_error" : "project_write_error");
        }
        return Action.NONE;
    }

    private void back() {
        if (page == Page.PRESETS) {
            if (presets.collapse()) return;
            presets = null;
            if (fromList) page = Page.LIST;
            else close();
            return;
        }
        if (page == Page.NAME) page = afterSave != null ? Page.GUARD : Page.LIST;
        else if (page == Page.EXPORT) {
            review = null;
            page = Page.LIST;
        } else close();
        status(null);
    }

    void key(int key, boolean ctrl, boolean shift) {
        if (key == 256 && page == Page.LIST && !search.value().isEmpty()) clearSearch();
        else if (key == 256) back();
        else if (page == Page.LIST) {
            if (ctrl && (key == 70 || key == 79)) press("project_search");
            else if (ctrl && key == 78) press("project_new");
            else if (key == 257 || key == 335) press("project_open");
            else if (key >= 264 && key <= 267) {
                int step = key == 264 ? 1 : key == 265 ? -1 : key == 266 ? -pageRows : pageRows;
                if (!matches.isEmpty()) selectRow(false, Math.max(0, Math.min(matches.size() - 1, selected + step)));
            } else if (searching) search.key(panel, key, ctrl, shift);
        }
        else if (page == Page.PRESETS) presets.key(key);
        else if (page == Page.NAME) {
            if ((key == 257 || key == 335) && afterSave == null) press("project_confirm");
            else input.key(panel, key, ctrl, shift);
        }
    }

    boolean type(int cp) {
        if (page == Page.NAME) input.type(cp);
        else if (page == Page.LIST && !Character.isISOControl(cp)) {
            searching = true;
            search.type(cp);
        }
        return true;
    }

    private void button(Canvas c, String id, String key, int x, int y, int w) {
        panel.option(c, "project_" + id, t(key), x, y, w, 18, false, null);
    }

    private void row(Canvas c, int x, int y, int w, String... actions) {
        int n = actions.length / 2;
        for (int i = 0; i < n; i++) {
            int left = w * i / n;
            button(c, actions[2 * i], actions[2 * i + 1], x + left, y, w * (i + 1) / n - left - 2);
        }
    }

    void draw(Canvas c, int width, int height, long nowMs) {
        if (page == Page.PRESETS) {
            presets.draw(c, width, height, nowMs);
            return;
        }
        int w = Math.min(width - 20, 560), h = Math.min(height - 18, 348);
        if (page == Page.NAME || page == Page.GUARD) h = Math.min(h, 114);
        else if (page == Page.LIST) h = Math.min(h, 138 + 18 * Math.max(2, library.entries.size()));
        else h = Math.min(h, 112 + 18 * Math.max(2, files.size() + events.size()));
        int x = (width - w) / 2, y = (height - h) / 2, bottom = y + h;
        c.box(0, 0, width, height, 0xf00b1019);
        c.box(x - 5, y - 4, x + w + 5, bottom + 4, 0xff141e2c);
        c.box(x - 5, y - 4, x - 2, y + 15, ACCENT);
        String title = t("project_editing") + "  " + heading();
        panel.label(c, title, x + 3, y + 4, w / 2 - 5, WHITE);
        panel.label(c, t("project_active") + "  " + activeName, x + w / 2, y + 4, w / 2, MUTED);
        String hint = message;
        if (page == Page.NAME) {
            String action = operation == Operation.RENAME ? "project_rename" : operation == Operation.COPY ? "duplicate"
                    : operation == Operation.NEW ? "project_new" : operation == Operation.SAVE ? "save" : "project_save_as";
            panel.label(c, t(action) + " · " + t("project_name"), x + 4, y + 27, w - 8, MUTED);
            panel.editBox(c, input, x, y + 43, w - 2, 20);
            row(c, x, bottom - 19, w, "back", "project_back", "confirm", "project_confirm");
        } else if (page == Page.GUARD) {
            panel.label(c, t("project_dirty"), x + 5, y + 38, w - 10, 0xffffbc7a);
            row(c, x, bottom - 19, w, "back", "project_back", "discard", "project_discard", "save", "save");
        } else if (page == Page.EXPORT) {
            panel.label(c, t("project_review"), x + 3, y + 22, w - 6, ACCENT);
            panel.label(c, t("project_deps"), x + 3, y + 36, w - 6, MUTED);
            list(c, x, y + 50, w, bottom - 38, true);
            if (resource < files.size()) {
                String file = files.get(resource);
                if (!missing.contains(file)) {
                    row(c, x, bottom - 19, w, "back", "project_back", "relink", "project_relink",
                            "toggle", excluded.contains(file) ? "project_include" : "project_omit", "confirm", "project_export");
                } else {
                    row(c, x, bottom - 19, w, "back", "project_back", "relink", "project_relink", "confirm", "project_export");
                    if (hint == null) hint = t("project_missing");
                }
            } else row(c, x, bottom - 19, w, "back", "project_back", "confirm", "project_export");
            if (hint == null) hint = "title-exports/" + review.name + ".areahints";
        } else {
            row(c, x, y + 19, w, "new", "project_new", "presets", "game_presets", "save", "save",
                    "save_as", "project_save_as", "defaults", "project_defaults");
            int field = x + w / 3;
            String count = search.value().isEmpty() ? "" : " " + matches.size() + "/" + library.entries.size();
            panel.label(c, t("project_list") + count, x + 3, y + 42, w / 3 - 6, MUTED);
            int room = x + w - field - (search.value().isEmpty() ? 2 : 22);
            if (searching) panel.editBox(c, search, field, y + 38, room, 16);
            else panel.option(c, "project_search", t("search") + "  Ctrl+F", field, y + 38, room, 16, false, null);
            if (!search.value().isEmpty())
                panel.option(c, "project_search_clear", "×", x + w - 20, y + 38, 18, 16, false, null);
            list(c, x, y + 56, w, bottom - 58, false);
            if (!matches.isEmpty())
                row(c, x, bottom - 57, w, "open", "project_open", "copy", "duplicate", "rename", "project_rename");
            row(c, x, bottom - 19, w, "back", "project_back", "import", "import_audio", "export", "project_export");
            if (hint == null) hint = t("project_hint");
        }
        if (hint != null) panel.label(c, hint, x + 3, bottom - 33, w - 6, failed ? 0xffff9285 : ACCENT);
    }

    private void list(Canvas c, int x, int top, int w, int bottom, boolean assets) {
        int count = assets ? files.size() + events.size() : matches.size();
        c.box(x, top, x + w - 2, bottom, 0xff0b111b);
        if (count == 0) {
            panel.label(c, assets ? "—" : t(library.entries.isEmpty() ? "project_empty" : "project_no_match"),
                    x + 4, top + 6, w - 10, MUTED);
            return;
        }
        int index = Math.min(count - 1, assets ? resource : selected);
        panel.wheel("projects", x, top, w, bottom - top, delta ->
                selectRow(assets, Math.max(0, Math.min(count - 1, (assets ? resource : selected) - delta))));
        int rows = Math.max(1, (bottom - top - 19) / 18);
        if (!assets) pageRows = rows;
        int first = index / rows * rows;
        for (int i = 0; i < rows && first + i < count; i++) {
            int k = first + i;
            String text;
            if (assets && k < files.size()) {
                String id = files.get(k);
                text = (missing.contains(id) ? "! " : excluded.contains(id) ? "[ ] " : "[x] ") + id;
            } else if (assets) text = t("sound") + " · " + events.get(k - files.size());
            else {
                Entry item = matches.get(k);
                text = item.name + (activeMatches && item.id.equals(activeId) ? "  ·  " + t("project_active") : "");
                String stats = "     " + t("preset") + " " + item.styles + "   " + t("rule") + " " + item.rules
                        + (item.tracks > 0 ? "   " + t("audio_track") + " " + item.tracks : "");
                if (c.width(text + stats) < w - 8) text += stats;
            }
            panel.option(c, (assets ? "project_file_" : "project_row_") + i, text,
                    x, top + i * 18, w - 2, 17, index == k, () -> selectRow(assets, k));
        }
        if (count > rows) {
            panel.option(c, "project_prev", "<", x, bottom - 19, 32, 17, false,
                    () -> selectRow(assets, first == 0 ? count - 1 : first - rows));
            panel.option(c, "project_next", ">", x + w - 34, bottom - 19, 32, 17, false,
                    () -> selectRow(assets, first + rows >= count ? 0 : first + rows));
        }
        String pageNumber = (first + 1) + "–" + Math.min(first + rows, count) + " / " + count;
        panel.label(c, pageNumber, x + (w - c.width(pageNumber)) / 2, bottom - 14, w - 70, MUTED);
    }

    private void selectRow(boolean assets, int index) {
        if (assets) resource = index;
        else selected = Math.max(0, Math.min(matches.size() - 1, index));
        status(null);
    }
}
