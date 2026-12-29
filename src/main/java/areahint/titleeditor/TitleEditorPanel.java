package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.vizedit.geometry.DraftHistory;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.IntConsumer;

/** 各版本共用快捷编辑界面。宿主只负责原生文字、矩形、HUD 预览和输入事件转换。 */
public final class TitleEditorPanel {
    public interface Canvas {
        void box(int l, int t, int r, int b, int argb);
        void text(String s, int x, int y, int argb);
        int width(String s);
        void preview(int x, int y, int w, int h, String titleSize, String subtitleSize,
                     TitleTiming.Frame frame, long elapsedMs);
    }

    public enum Action { NONE, APPLY, CANCEL }

    static final int WHITE = 0xfff3f7fc, MUTED = 0xffb6c6da, ACCENT = 0xff67e5c4;
    private static final int[] PHASE_COLORS = { 0xff74baff, ACCENT, 0xffffb676 };
    private static final String[] FIELDS = { "main", "sub", "enter", "hold", "exit" };
    private static final String[] SIZES = { "auto", "extra_small", "small", "medium_small", "medium",
            "medium_large", "large", "extra_large" };

    private TitleDraft draft, beforeInput;
    private PreviewTransport transport;
    private TitleStudioPanel studio;
    private TitleQuickPanel quickOptions;
    private final TitleHelp help = new TitleHelp(this);
    TitleGradientPanel gradient;
    TitleGradientLibrary gradients = new TitleGradientLibrary(null);
    final TitleColorPicker colors = new TitleColorPicker(this);
    final TitleScene scene = new TitleScene(this);
    TitleWorkspace workspace;
    private TitleProjectPanel projects;
    private TitleArtPanel art;
    private TitleMedia projectMedia;
    private TitleContext localContext;
    // 快照在开始手势时已深拷贝，栈中只转移所有权，避免再次复制整个工程。
    private DraftHistory<State> history = new DraftHistory<>(48, state -> state);
    private State pending;
    private ComponentEdit component;
    private boolean discardComponent;
    private String workspaceError;
    private long warningUntil;
    private long savedUntil;
    private boolean savedFlash;
    private final Function<String, String> translate;
    private final boolean hasLive;
    private final String initialFont, initialStyle;
    private String fontInfo, titleStyle, sound, pitch;
    private TitleSound audio;
    final List<String> fonts = new ArrayList<>();
    private final List<Hit> hits = new ArrayList<>();
    private Hit dragging;
    private final List<Hit> wheelTargets = new ArrayList<>();
    private String lastWheel;
    private double wheelRemainder;
    private int pressedButton = -1;
    private boolean live, expanded, failed, openFonts;
    private int mouseX, mouseY;
    private int editing = -1;
    private TitleInput input;
    private Supplier<String> readClipboard;
    private Consumer<String> writeClipboard;
    private boolean invalid;
    private String tooltip;

    public TitleEditorPanel(ConfigData active, String fontName, boolean live, Function<String, String> translate) {
        this.translate = translate;
        this.live = hasLive = live;
        initialStyle = active.getTitleStyle();
        initialFont = fontName;
        load(new TitleDraft(active));
    }

    // 仅在显式复制、剪切或粘贴时调用宿主，剪贴板暂不可用时保留原文和选区。
    public void clipboard(Supplier<String> read, Consumer<String> write) {
        readClipboard = read;
        writeClipboard = write;
    }

    boolean copy(String value) {
        if (writeClipboard == null) return false;
        try { writeClipboard.accept(value); return true; }
        catch (RuntimeException unavailable) { return false; }
    }

    String paste() {
        if (readClipboard == null) return null;
        try { return readClipboard.get(); }
        catch (RuntimeException unavailable) { return null; }
    }

    // 各平台给出相同的客户端目录，字体纹理和平台资源仍由宿主释放。
    public void projects(Path config, Runnable refresh) {
        projectMedia = audio == null ? new TitleMedia(config, null) : audio.media();
        projects = new TitleProjectPanel(this, config, projectMedia, refresh);
        colors.favorites = new TitleSwatches(config);
        gradients = new TitleGradientLibrary(config);
    }

    void load(TitleDraft next) {
        scene.clear();
        savedUntil = 0;
        savedFlash = false;
        component = null;
        workspaceError = null;
        discardComponent = false;
        art = null;
        gradient = null;
        editing = -1;
        invalid = false;
        input = null;
        beforeInput = null;
        pending = null;
        dragging = null;
        expanded = failed = openFonts = false;
        hits.clear();
        history.clear();
        draft = next;
        transport = new PreviewTransport(draft.timing());
        studio = new TitleStudioPanel(this, translate, draft.titleStyle());
        workspace = new TitleWorkspace(this, studio, transport);
        quickOptions = new TitleQuickPanel(workspace);
        liveContext(localContext);
        still();
        updateInfo();
    }

    void updateInfo() {
        studio.formatChanged(draft.titleStyle());
        String id = draft.fontId();
        fontInfo = t("font") + " " + (id.isEmpty() ? initialFont : "minecraft".equals(id) ? "Minecraft" : id);
        titleStyle = translate.apply("screen.areahint.config.value.style." + draft.titleStyle());
        sound = t("sound") + " " + (ConfigData.SOUND_EVENT_NONE.equals(draft.soundEvent())
                ? translate.apply("screen.areahint.config.value.off") : draft.soundEvent());
        pitch = t("pitch") + " " + draft.pitch();
    }

    // 重新链接属于一次普通编辑，保留当前样式、播放头和撤销历史。
    void relink(TitleDocument document) {
        State previous = new State();
        history.push(previous);
        int selected = draft.styleIndex();
        draft = new TitleDraft(document, draft.projectId(), draft);
        draft.selectStyle(selected);
        updateInfo();
        workspace.restore(previous.selection);
        workspace.audio.restore(previous.audioSelection);
        workspace.audio.library.refresh(null);
        transport.seek(previous.position, draft.style());
    }

    void helpButton(Canvas c, int x, int y) {
        option(c, "shortcuts", "?", x, y, 16, 16, false, this::showHelp);
        if (mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16) hint(t("shortcuts") + "  F1");
    }

    private void showHelp() {
        pauseProject();
        wheelTargets.clear();
        help.open(art != null, colors.active() || gradient != null, studio);
    }

    void projectButton(Canvas c, int x, int y, int w, int h) {
        boolean notice = savedFlash && (!studio.creating() || studio.audio());
        option(c, "projects", t(notice ? "saved" : "projects"), x, y, w, h, notice, null);
    }

    boolean savedFlash() { return savedFlash; }
    boolean hasProjects() { return component == null && projects != null && draft.canEditTiming(); }
    boolean editingComponent() { return component != null; }
    String workspaceError() { return workspaceError; }

    private final class ComponentEdit {
        final ComponentEdit parent = component;
        final State before = pending == null ? new State() : pending;
        final TitleStudioPanel tabs = studio;
        final TitleWorkspace work = workspace;
        final TitleQuickPanel quick = quickOptions;
        final PreviewTransport clock = transport;
        final DraftHistory<State> undo = history;
        final boolean wasLive = live;
    }

    // 模板编辑使用隔离草稿和独立历史，返回父工作区时合并为一个可撤销步骤。
    void openComponent(int index) {
        if (index < 0 || index >= draft.project().components.size()) return;
        for (ComponentEdit old = component; old != null; old = old.parent) {
            if (old.before.data.component() == index) { warn("component_cycle"); return; }
        }
        if (draft.component() == index) { warn("component_cycle"); return; }
        pauseProject();
        // 从实例进入时反算裁切与拉伸前的源时间，直接从组件库进入则沿用当前样式的时钟。
        TitleTiming timing = draft.timing();
        long local = transport.position();
        if (workspace.layer() != null && workspace.layer().source == TitleProject.Source.COMPONENT
                && workspace.layer().n == index + 1 && workspace.clip() != null) {
            TitleTimeline.Clip clip = workspace.clip();
            TitleProject.Style style = draft.style();
            local = clip.source(style, Math.max(clip.start(style), Math.min(local, clip.end(style))));
            timing = clip.timing(style);
        }
        component = new ComponentEdit();
        pending = null;
        draft = new TitleDraft(draft);
        draft.editComponent(index);
        draft.style().timing = timing;
        history = new DraftHistory<>(48, state -> state);
        transport = new PreviewTransport(draft.style());
        studio = new TitleStudioPanel(this, translate, draft.titleStyle());
        workspace = new TitleWorkspace(this, studio, transport);
        quickOptions = new TitleQuickPanel(workspace);
        liveContext(localContext);
        studio.timeline();
        workspace.sync(false);
        transport.seek(local, draft.style());
        workspaceError = null;
        hits.clear();
    }

    void warn(String reason) {
        workspaceError = t(reason);
        warningUntil = workspace.now + 3500;
    }

    private void leaveComponent(boolean save) {
        if (save && draft.style().layers.isEmpty()) {
            warn("component_empty");
            return;
        }
        if (!save && !discardComponent && !draft.sameContent(component.before.data)) {
            discardComponent = true;
            hits.clear();
            return;
        }
        pauseProject();
        ComponentEdit old = component;
        component = old.parent;
        State before = old.before;
        if (save) {
            draft.editComponent(before.data.component());
            if (editingComponent()) draft.style().timing = before.data.timing();
            TitleComponents.wire(draft.project());
        } else draft = before.data;
        studio = old.tabs;
        workspace = old.work;
        quickOptions = old.quick;
        transport = old.clock;
        history = old.undo;
        live = old.wasLive;
        discardComponent = false;
        workspaceError = null;
        updateInfo();
        studio.restored(before.layer);
        workspace.restore(before.selection);
        workspace.audio.restore(before.audioSelection);
        workspace.tracks.clips.restore(before.clips);
        workspace.tracks.keys.restore(before.visualKeys);
        workspace.audio.keys.restore(before.audioKeys);
        workspace.tracks.batch.restore(before.jointKeys);
        workspace.audio.library.refresh(null);
        transport.seek(before.position, draft.style());
        pending = save ? before : null;
        finishStep();
        hits.clear();
    }

    private void confirmComponent(Canvas c, int width, int height) {
        int w = Math.min(width - 30, 360), x = (width - w) / 2, y = height / 2;
        c.box(0, 0, width, height, 0xf50c1420);
        label(c, t("project_dirty"), x, y - 21, w, WHITE);
        option(c, "component_resume", t("project_back"), x, y, w / 2 - 1, 18, false,
                () -> discardComponent = false);
        option(c, "component_discard", t("project_discard"), x + w / 2, y, w / 2, 18, false,
                () -> leaveComponent(false));
    }
    String projectHeading() { return hasProjects() ? projects.heading() : t("untitled"); }

    String t(String name) { return translate.apply("areahint.title_editor." + name); }
    String panLabel() { return translate.apply("vizedit.tool.pan"); }
    // 视口变换仅用于创作画布，切到全屏时按 HUD 原始坐标绘制。
    private boolean browsingPresets() { return projects != null && projects.presets() != null; }
    public float zoom() { return studio.creating() && !expanded && !colors.active() && gradient == null && !browsingPresets() ? workspace.canvas.zoom : 1; }
    public float viewX() { return zoom() == 1 ? 0 : workspace.canvas.viewX; }
    public float viewY() { return zoom() == 1 ? 0 : workspace.canvas.viewY; }
    public TitleDraft draft() { return draft; }

    // 估算截图字号时使用草稿自己的主副字号，自动档与各平台预览一致。
    float textScale(boolean subtitle) {
        if (!subtitle) return ConfigData.getSizeScale(draft.titleSize());
        if (!"auto".equals(draft.subtitleSize())) return ConfigData.getSizeScale(draft.subtitleSize());
        Float custom = ConfigData.getCustomSizeScale(draft.titleSize());
        if (custom != null) return Math.max(ConfigData.CUSTOM_SIZE_MIN, custom * .8f);
        for (int i = 0; i < SIZES.length; i++) {
            if (SIZES[i].equals(draft.titleSize())) return ConfigData.getSizeScale(SIZES[Math.max(0, i - 1)]);
        }
        return ConfigData.getSizeScale("medium_small");
    }
    public boolean useLive() { return live; }
    public boolean standardPreview() { return live && !browsingPresets() && initialStyle.equals(draft.titleStyle()) && !studio.creating() && !studio.simulating() && !draft.project().advanced(); }
    public void bounds(TitleLayout.Bounds box) { if (studio.creating() && !expanded && !colors.active() && gradient == null && !browsingPresets()) workspace.canvas.bounds(box); }
    TitleContext liveContext() { return localContext; }
    TitleContext presetSample(TitleSamples.Kind kind, String style) {
        return TitleSamples.create(translate, 4, kind, style);
    }
    public void liveContext(TitleContext context) {
        localContext = context;
        studio.liveContext(context == null ? null : context.withStyle(draft.titleStyle()));
    }
    public void openLayers() { if (draft.canEditTiming()) studio.openLayers(); }
    public void openFonts() {
        if (!draft.canEditTiming()) return;
        if (studio.legacy()) quickOptions.open(TitleQuickPanel.FONT);
        else openFonts = true;
    }
    public void openAudio() { if (draft.canEditTiming()) studio.openAudio(); }
    public void sound(TitleSound sound) { audio = sound; }
    TitleSound sound() { return audio; }
    boolean canPaint() { return audio != null || projectMedia != null; }
    java.util.Set<String> reservedForImport() throws java.io.IOException {
        if (hasProjects()) return projects.reservedForImport();
        java.util.Set<String> ids = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (draft.canEditTiming()) ids.addAll(TitleResources.files(new TitleDocument("", draft)));
        return ids;
    }

    void paint(String id, boolean edit) {
        if (!canPaint() || !draft.canEditTiming()) return;
        pauseProject();
        art = new TitleArtPanel(workspace, audio == null ? projectMedia : audio.media());
        if (edit) art.edit();
        else if (id != null) art.open(id);
    }

    void paintTool(String tool) {
        paint(null, true);
        if (art != null) art.tool(tool);
    }

    void leavePaint(boolean changed) {
        art = null;
        hits.clear();
        if (changed) studio.timeline();
    }
    String category(String id) { return translate.apply("soundevent.category." + id); }
    public void closeAudio() {
        scene.clear();
        if (audio != null) audio.closePreview();
    }

    public void sceneSource(boolean world, java.util.function.Supplier<java.awt.image.BufferedImage> capture) {
        scene.source(world, capture);
    }
    void expandScene() { expanded = true; }
    // 实时全屏直接透出游戏，避免宿主菜单在原画面上再叠一层暗色背景。
    public boolean showsGameScene() { return expanded && scene.live() && !scene.visible; }
    public void importFailed() {
        if (art != null) { art.error("asset_error"); return; }
        if (hasProjects() && projects.visible()) projects.error("asset_error");
        else workspace.audio.library.importFailed();
    }
    public void importFiles(List<Path> paths) {
        if (help.visible || workspace.finder.visible() || colors.active() || gradient != null || discardComponent
                || !draft.canEditTiming() || paths.isEmpty()) return;
        if (workspace.tracks.menu.visible()) menuAction(null);
        release();
        endEdit();
        if (scene.visible) {
            scene.drop(paths);
            hits.clear();
            return;
        }
        if (art != null) {
            art.drop(paths);
            hits.clear();
            return;
        }
        if (paths.stream().anyMatch(TitleSvg::accepts)) {
            if (hasProjects() && projects.visible()) { projects.error("asset_error"); return; }
            if (!canPaint()) return;
            if (quickOptions.visible()) quickOptions.close();
            expanded = false;
            paint(null, false);
            art.drop(paths);
            hits.clear();
            return;
        }
        if (editingComponent()) {
            for (Path path : paths) {
                String name = path.getFileName().toString();
                if (!TitleMedia.validImage(name) && !name.toLowerCase(Locale.ROOT).endsWith(".ttf")) {
                    warn("asset_error");
                    return;
                }
            }
        }
        if (hasProjects()) {
            for (Path path : paths) {
                if (path.toString().toLowerCase(Locale.ROOT).endsWith(".areahints")) {
                    pauseProject();
                    if (paths.size() == 1) projects.importProject(path);
                    else projects.error("package_error");
                    return;
                }
            }
            if (projects.visible()) {
                projects.replace(paths);
                return;
            }
        }
        if (audio == null) return;
        if (quickOptions.fonts()) {
            quickOptions.importFonts(paths);
            hits.clear();
            return;
        }
        if (quickOptions.visible()) quickOptions.close();
        if (studio.creating() && !studio.audio()) workspace.showLibrary();
        else openAudio();
        expanded = false;
        workspace.audio.library.importFiles(paths);
    }

    void pauseProject() {
        if (studio.simulating()) studio.stop();
        if (audio != null) audio.stop();
        if (transport.playing()) transport.seek(transport.position(), draft.style());
        hits.clear();
    }

    // 字体目录由宿主在打开界面时提供，逐帧绘制只查内存快照。
    public void fonts(List<String> names) {
        fonts.clear();
        fonts.addAll(names);
    }
    public List<TitleSequence.Frame> frames(long elapsedMs) {
        return browsingPresets() ? projects.presets().frames(elapsedMs) : studio.frames(elapsedMs);
    }
    void sampleSource() { live = false; }
    void still() { transport.showStill(draft.style()); }
    void clearPreviewRange() { transport.clearRange(); }
    void hint(String value) { tooltip = value; }
    boolean canUndo() { return history.canUndo() || pending != null; }
    boolean canRedo() { return history.canRedo(); }
    public void failed() { failed = true; }
    public void mergeInto(ConfigData target) { draft.mergeInto(target); }

    public void draw(Canvas c, int width, int height, int mouseX, int mouseY, long nowMs) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        savedFlash = nowMs < savedUntil && hasProjects() && !projects.dirty();
        tooltip = null;
        hits.clear();
        wheelTargets.clear();
        studio.beginFields();
        if (discardComponent) {
            confirmComponent(c, width, height);
            drawTooltip(c, width);
            return;
        }
        if (help.visible) {
            help.draw(c, width, height);
            drawTooltip(c, width);
            return;
        }
        if (workspace.finder.visible()) {
            workspace.pointer(mouseX, mouseY, false, nowMs);
            workspace.finder.draw(c, width, height);
            drawTooltip(c, width);
            return;
        }
        colors.pointer(mouseX, mouseY);
        if (colors.active()) {
            // 部分宿主将文字延后提交，不能靠覆盖矩形遮住底层工具栏。
            colors.draw(c, width, height);
            drawTooltip(c, width);
        } else if (gradient != null) {
            workspace.pointer(mouseX, mouseY, false, nowMs);
            gradient.draw(c, width, height);
            drawTooltip(c, width);
        } else drawPage(c, width, height, mouseX, mouseY, nowMs);
    }

    void editGradient(TitleProject.Layer layer, TitlePaint paint, TitlePath path) {
        pauseProject();
        gradient = new TitleGradientPanel(this, layer, paint, path);
    }

    void colorPreview(Canvas c, int x, int y, int w, int h, int viewportW, int viewportH) {
        if (art != null) {
            art.colorPreview(c, x, y, w, h);
            return;
        }
        float scale = Math.min(w / (float) viewportW, h / (float) viewportH);
        int pw = Math.max(1, Math.round(viewportW * scale)), ph = Math.max(1, Math.round(viewportH * scale));
        int l = x + (w - pw) / 2, top = y + (h - ph) / 2;
        if (scene.visible) scene.solid(c, l, top, pw, ph);
        else scene.draw(c, l, top, pw, ph, false);
        if (!colors.sampling()) {
            long ms = transport.position();
            c.preview(l, top, pw, ph, draft.titleSize(), draft.subtitleSize(), draft.timing().at(ms), ms);
        }
    }

    void endPicker() {
        hits.clear();
        wheelTargets.clear();
        workspace.release();
        if (gradient != null) gradient.finish();
        finishStep();
    }

    private void drawPage(Canvas c, int width, int height, int mouseX, int mouseY, long nowMs) {
        if (art != null) {
            workspace.pointer(mouseX, mouseY, false, nowMs);
            art.draw(c, width, height);
            showTooltip(c, width);
            return;
        }
        if (hasProjects() && projects.visible()) {
            projects.draw(c, width, height, nowMs);
            showTooltip(c, width);
            return;
        }
        workspace.compact = height < 236;
        // 从旧字体入口直接打开时，到第一帧才知道是否需收起时间轴以展开属性抽屉。
        if (openFonts) {
            studio.openProperties(TitleInspector.TYPOGRAPHY);
            openFonts = false;
        }
        studio.now(nowMs);
        transport.advance(nowMs, draft.style());
        if (audio != null && !editingComponent()) audio.preview(draft, transport, studio.simulation(), nowMs);
        if (scene.visible) {
            scene.menu(c, width, height);
            showTooltip(c, width);
            return;
        }
        if (quickOptions.visible()) {
            quickOptions.draw(c, width, height);
            showTooltip(c, width);
            return;
        }
        if (studio.creating() && !expanded) {
            workspace.draw(c, width, height, mouseX, mouseY, nowMs, hasLive, failed);
            if (workspace.tracks.menu.visible()) {
                hits.clear();
                wheelTargets.clear();
                tooltip = null;
                workspace.tracks.menu.draw(c);
            } else if (workspaceError != null && nowMs < warningUntil) hint(workspaceError);
            showTooltip(c, width);
            return;
        }
        int w = Math.min(width - 12, 780), h = Math.min(height - 10, 480);
        int x = (width - w) / 2, y = (height - h) / 2, right = x + w, bottom = y + h;
        boolean quick = studio.quick();
        int sidebar = quick ? Math.min(216, Math.max(134, w / 3)) : Math.min(308, Math.max(182, w / 2));
        int split = right - sidebar;
        int top = y + (draft.canEditTiming() ? 42 : 25), baseline = bottom - (quick ? 69 : 25);
        long ms = transport.position();
        if (expanded) {
            // 原尺寸下直接复用游戏的逻辑像素，控制栏不参与画布的排版、分行或定位。
            scene.draw(c, 0, 0, width, height, true);
            c.preview(0, 0, width, height, draft.titleSize(), draft.subtitleSize(), draft.timing().at(ms), ms);
            if (scene.clean) {
                region("scene_restore", 0, 0, width, height, () -> scene.clean = false);
                return;
            }
            c.box(x - 3, height - 49, right + 3, height, 0xe6141e2c);
            if (studio.simulating()) {
                // 队列和并行试播可能有多个时钟，避免把单样式播放头当成连续进度。
                studio.details(c, x, height - 42, w - 96, 36);
                option(c, "stop", t("stop"), right - 90, height - 34, 90, 20, true, studio::stop);
            } else controls(c, x, height - 45, w);
            int back = Math.min((width - 16) / 3, c.width(t("collapse")) + 20);
            button(c, "collapse", t("collapse"), width - back - 6, 5, back, 20);
            option(c, "scene_menu", t("background"), 6, 5, back, 20, false, scene::open);
            option(c, "scene_clean", t("scene_clean"), back + 9, 5, back, 20, false, () -> scene.clean = true);
            showTooltip(c, width);
            return;
        }
        c.box(0, 0, width, height, 0xe00b1019);
        c.box(x, y, right, bottom, 0xff141e2c);
        c.box(x, y, x + 3, y + 20, ACCENT);
        int badge = Math.min(w / 4, Math.max(76, c.width(t(live ? "live" : "example")) + 18));
        int expand = Math.min(w / 4, c.width(t("expand")) + 16);
        String heading = draft.canEditTiming() ? (hasProjects() ? projects.heading() : t("title")) + studio.suffix() : t("unreadable");
        if (failed) heading = t("failed");
        if (invalid) heading = t(editing < 2 ? "size_hint" : "time_hint");
        if (studio.invalid()) heading = t("invalid");
        int fileWidth = hasProjects() ? Math.min(w / 5, c.width(t("projects")) + 16) : 0;
        if (hasProjects()) projectButton(c, x + 5, y + 1, fileWidth, 18);
        if (hasProjects() && quick) {
            int presets = Math.min(w / 5, c.width(t("game_presets")) + 14);
            option(c, "project_presets", t("game_presets"), x + 7 + fileWidth, y + 1, presets, 18, false, null);
            fileWidth += presets + 2;
        }
        int headingWidth = w - badge - expand - fileWidth - 16;
        if (quick && draft.canEditTiming() && !invalid && !failed) {
            String caption = t("quick_settings") + " · " + studio.styleName(draft.styleIndex());
            if (hasProjects()) caption += " / " + projects.heading();
            option(c, "quick_settings", caption, x + 7 + fileWidth, y + 1, headingWidth, 18,
                    false, () -> quickOptions.open(TitleQuickPanel.STYLE));
        } else label(c, heading, x + 9 + fileWidth, y + 6, headingWidth - 4,
                invalid || studio.invalid() || failed || !draft.canEditTiming() ? 0xffff897e : WHITE);
        button(c, "expand", t("expand"), right - badge - expand - 4, y, expand, 20);
        if (hasLive) {
            button(c, "source", t(live ? "live" : "example") + " >", right - badge, y, badge, 20);
        } else {
            label(c, t("example"), right - badge + 6, y + 6, badge - 8, MUTED);
        }

        if (draft.canEditTiming()) studio.tabs(c, x, y + 22, w);
        // 左侧使用与实际窗口相同的宽高比，先按游戏宽度换行，再整体缩放。
        int details = quick ? (baseline - top >= 90 ? 39 : 17) : studio.detailsHeight(baseline - top);
        int room = split - x - 6, available = baseline - top - details;
        float scale = Math.min((room - 2f) / width, (available - 2f) / height);
        int pw = Math.max(1, Math.round(width * scale)), ph = Math.max(1, Math.round(height * scale));
        int px = x + (room - pw) / 2, py = top + (available - ph) / 2;
        c.box(x, top, split - 6, top + available, 0xff0b111b);
        c.box(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xff486076);
        scene.draw(c, px, py, pw, ph, false);
        c.preview(px, py, pw, ph, draft.titleSize(), draft.subtitleSize(), draft.timing().at(ms), ms);
        int actionW = Math.min(94, (w - 16) / (quick && draft.canEditTiming() ? (details == 39 ? 4 : 5) : 3));
        if (quick) {
            int infoY = baseline - details;
            boolean customLayout = studio.legacy() || draft.project().hasCustomLayout();
            String custom = translate.apply("screen.areahint.config.value.custom");
            boolean mixed = draft.project().hasCustomSound() && !draft.project().legacySound;
            if (details == 39) {
                int volume = Math.min(room / 2, c.width(t("master") + " 100%") + 10);
                String name = mixed ? t("sound") + " " + custom : sound;
                if (draft.canEditTiming()) {
                    option(c, "quick_audio", name, x, baseline - 22, room - volume - 2, 19, mixed,
                            () -> { if (mixed) openAudio(); else quickOptions.open(TitleQuickPanel.SOUND); });
                    workspace.audio.master(c, x + room - volume, baseline - 22, volume, 19);
                    if (mouseX >= x && mouseX < x + room - volume && mouseY >= baseline - 22 && mouseY < baseline - 3)
                        hint(mixed ? name : name + " · " + pitch);
                } else label(c, sound + " · " + pitch, x + 5, baseline - 16, room - 9, MUTED);
            }
            boolean customFonts = draft.project().usesCustomFonts();
            String font = customFonts ? t("font") + " " + custom : fontInfo;
            int fontWidth = Math.min(room / (customLayout ? 3 : 2), c.width(font) + 12);
            if (draft.canEditTiming()) {
                option(c, "quick_font", font, x, infoY + 1, fontWidth - 2, 14, customFonts, this::openFonts);
                if (mouseX >= x && mouseX < x + fontWidth && mouseY >= infoY && mouseY < infoY + 16)
                    hint(t("layer_fonts") + " · " + font + " / " + t("quick_settings") + " > " + t("public_font"));
            } else label(c, font, x + 5, infoY + 4, fontWidth - 8, MUTED);
            if (customLayout) {
                if (studio.legacy()) studio.restore(c, x + fontWidth, infoY + 1, room - fontWidth, 14);
                else {
                    option(c, "legacy", t("style") + " " + custom + " > " + t("legacy"),
                            x + fontWidth, infoY + 1, room - fontWidth, 14, false, () -> {
                                draft.project().legacyLayout = true;
                                still();
                            });
                }
            } else if (draft.canEditTiming()) {
                option(c, "quick_format", t("style") + " " + titleStyle, x + fontWidth, infoY + 1,
                        room - fontWidth, 14, false, () -> quickOptions.open(TitleQuickPanel.FORMAT));
            } else label(c, t("style") + " " + titleStyle, x + fontWidth + 4, infoY + 4, room - fontWidth - 7, MUTED);
            properties(c, split, top, sidebar, baseline - top);
            controls(c, x, baseline + 1, w);
            if (draft.canEditTiming()) {
                button(c, "reset", t("reset"), x, bottom - 20, actionW, 20);
                option(c, "quick_units", t("units"), x + actionW + 5, bottom - 20, actionW, 20, false,
                        () -> studio.openProperties(TitleInspector.UNITS));
                if (details != 39) workspace.audio.master(c, x + 2 * (actionW + 5), bottom - 20, actionW, 20);
            }
            else label(c, t("unreadable"), x + 4, bottom - 14, w - 2 * actionW - 15, MUTED);
        } else {
            studio.details(c, x, baseline - details, room, details);
            studio.properties(c, split, top, sidebar, baseline - top);
            if (studio.simulating()) option(c, "stop", t("stop"), x, bottom - 20, actionW, 20, true, studio::stop);
            else button(c, "play", t(transport.playing() ? "pause" : "play"), x, bottom - 20, actionW, 20);
        }
        button(c, "cancel", t("cancel"), right - 2 * actionW - 5, bottom - 20, actionW, 20);
        button(c, "apply", t("apply"), right - actionW, bottom - 20, actionW, 20);
        showTooltip(c, width);
    }

    private void showTooltip(Canvas c, int width) {
        if (!colors.active()) drawTooltip(c, width);
    }

    private void drawTooltip(Canvas c, int width) {
        if (tooltip != null) {
            String full = fit(c, tooltip, width - 10);
            int tx = Math.max(4, Math.min(mouseX, width - c.width(full) - 5));
            int ty = mouseY < 22 ? mouseY + 12 : mouseY - 17;
            c.box(tx - 3, ty - 3, tx + c.width(full) + 3, ty + 12, 0xff060b14);
            c.text(full, tx, ty, WHITE);
        }
    }

    private void properties(Canvas c, int x, int y, int w, int h) {
        c.box(x, y, x + w, y + h, 0xff1b2839);
        int row = Math.min(36, (h - 3) / 5);
        int fh = Math.min(22, row - 1);
        int control = Math.min(118, w * 3 / 5);
        int left = x + w - control - 4;
        int step = Math.min(20, control / 5);
        int first = y + (h - row * 5 - 3) / 2;
        for (int i = 0; i < FIELDS.length; i++) {
            String id = FIELDS[i];
            int top = first + i * row + (row - fh) / 2 + (i < 2 ? 0 : 3);
            if (i == 2) c.box(x + 5, top - 3, x + w - 5, top - 2, 0xff39495b);
            if (i >= 2) c.box(x, top + 3, x + 2, top + fh - 3, PHASE_COLORS[i - 2]);
            label(c, t(id), x + 5, top + (fh - 8) / 2, left - x - 7, MUTED);
            if (i >= 2 && !draft.canEditTiming()) {
                label(c, number(i), left + step, top + (fh - 8) / 2, control - step, MUTED);
                continue;
            }
            button(c, id + "-", "-", left, top, step, fh);
            if (mouseX >= left + step && mouseX < left + control - step && mouseY >= top && mouseY < top + fh) {
                tooltip = t(i < 2 ? "size_hint" : "time_hint");
            }
            if (editing == i) editBox(c, input, left + step + 1, top, control - 2 * step - 2, fh);
            else button(c, id, display(i), left + step + 1, top, control - 2 * step - 2, fh);
            button(c, id + "+", "+", left + control - step, top, step, fh);
        }
    }

    private void controls(Canvas c, int x, int y, int w) {
        TitleTiming timing = draft.timing();
        int bw = Math.min(70, (w - 140) / 2);
        button(c, "play", t(transport.playing() ? "pause" : "play"), x, y, bw, 18);
        button(c, "restart", t("restart"), x + bw + 3, y, bw, 18);
        button(c, "back", "<", x + bw * 2 + 7, y, 17, 18);
        button(c, "next", ">", x + bw * 2 + 25, y, 17, 18);
        long total = draft.style().totalMs(), startMs = draft.style().startMs;
        String clock = ticks(transport.position()) + " / " + ticks(total) + " " + t("ticks");
        int start = Math.max(x + bw * 2 + 45, x + w - c.width(clock) - 5);
        if (transport.ranged()) {
            int left = Math.max(x + bw * 2 + 45, start - 16);
            workspace.tracks.rangeButton(c, left, y, x + w - left, 18, clock);
        } else label(c, clock, start, y + 5, x + w - start, WHITE);

        Hit track = hit("track", x + 3, y + 21, w - 6, 19);
        if (track.contains(mouseX, mouseY) && dragging == null) tooltip = t("timeline_hint");
        int end = track.x + track.w - 1;
        int first = track.pixel(startMs, total), last = track.pixel(startMs + timing.totalMs(), total);
        int a = track.pixel(startMs + timing.enterMs(), total), b = track.pixel(startMs + timing.exitStartMs(), total);
        int line = y + 27;
        c.box(track.x, line, end + 1, line + 7, 0xff374658);
        if (a > first) c.box(first, line, a, line + 7, PHASE_COLORS[0]);
        if (b > a) c.box(a, line, b, line + 7, PHASE_COLORS[1]);
        if (last > b) c.box(b, line, last + 1, line + 7, PHASE_COLORS[2]);
        long count = total / TitleTiming.TICK_MS;
        for (long tick = 0, stride = count / Math.max(1, w / 10) + 1; tick <= count; tick += stride) {
            int mark = track.pixel(tick * TitleTiming.TICK_MS, total);
            c.box(mark, line - 3, mark + 1, line, 0xff63768e);
        }
        if (transport.ranged()) TitleTracksPanel.rangeBar(c, track.x, end, line - 6,
                track.pixel(transport.start(), total), track.pixel(transport.end(total), total));
        int head = track.pixel(transport.position(), total);
        c.box(head - 2, line - 5, head + 3, line - 2, WHITE);
        c.box(head, line - 2, head + 1, line + 11, WHITE);
    }

    private void button(Canvas c, String id, String text, int x, int y, int w, int h) {
        option(c, id, text, x, y, w, h, editing >= 0 && id.equals(FIELDS[editing]), null);
    }

    void editBox(Canvas c, TitleInput field, int x, int y, int w, int h) {
        hit(field.id, x, y, w, h).input = field;
        c.box(x, y, x + w, y + h, 0xff0b1624);
        c.box(x, y + h - 1, x + w, y + h, field.invalid || invalid ? 0xffff736b : ACCENT);
        field.draw(c, x, y, w, h);
    }

    void option(Canvas c, String id, String text, int x, int y, int w, int h, boolean selected, Runnable action) {
        option(c, id, text, x, y, w, h, selected, action, null);
    }

    void option(Canvas c, String id, String text, int x, int y, int w, int h, boolean selected, Runnable action, Runnable menu) {
        Hit target = hit(id, x, y, w, h);
        target.action = action;
        target.menu = menu;
        boolean hovered = target.contains(mouseX, mouseY);
        boolean primary = id.equals("apply") || id.equals("project_confirm") || id.equals("project_save")
                || id.equals("preset_use") || id.equals("picker_ok");
        int bg = primary ? (hovered ? 0xff358675 : 0xff216858) : hovered ? 0xff405776 : 0xff2a3b52;
        c.box(x, y, x + w, y + h, selected ? 0xff0b1624 : bg);
        if (selected || hovered) {
            boolean bad = selected && (invalid || studio.invalid() && studio.focused(id));
            c.box(x, y + h - 1, x + w, y + h, bad ? 0xffff736b : ACCENT);
        }
        String shown = fit(c, text, w - 4);
        if (hovered && !shown.equals(text)) tooltip = text;
        c.text(shown, x + (w - c.width(shown)) / 2, y + (h - 8) / 2, WHITE);
    }

    void label(Canvas c, String text, int x, int y, int w, int color) {
        String shown = fit(c, text, w);
        if (!shown.equals(text) && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 10) tooltip = text;
        c.text(shown, x, y, color);
    }

    private static String fit(Canvas c, String text, int width) {
        if (c.width(text) <= width) return text;
        int end = 0;
        while (end < text.length()) {
            int next = end + Character.charCount(text.codePointAt(end));
            if (c.width(text.substring(0, next) + "..") > width) break;
            end = next;
        }
        return text.substring(0, end) + "..";
    }

    void region(String id, int x, int y, int w, int h, Runnable action) {
        hit(id, x, y, w, h).action = action;
    }

    void timelineRegion(String id, int x, int y, int w, int h, Runnable action, Runnable menu) {
        Hit target = hit(id, x, y, w, h);
        target.action = action;
        target.menu = menu;
    }

    private Hit hit(String id, int x, int y, int w, int h) {
        Hit hit = new Hit(id, x, y, w, h);
        hits.add(hit);
        return hit;
    }

    // 绘制与点击共用一套区域，缩放窗口后下一帧刷新。
    private static final class Hit {
        final String id;
        final int x, y, w, h;
        Runnable action, menu;
        TitleInput input;
        IntConsumer wheel;
        Hit(String id, int x, int y, int w, int h) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
        int pixel(long ms, long total) {
            return x + (int) Math.round(ms * (w - 1.0) / Math.max(1, total));
        }
    }

    void wheel(String id, int x, int y, int w, int h, IntConsumer action) {
        Hit hit = new Hit(id, x, y, w, h);
        hit.wheel = action;
        wheelTargets.add(hit);
    }

    // 高精度滚轮在同一控件内累计，跨面板移动时不把余量带入下一个控件。
    public boolean scroll(int x, int y, double amount, boolean ctrl, boolean shift) {
        if (workspace.tracks.menu.visible()) return true;
        if (!Double.isFinite(amount) || amount == 0 || workspace.dragging() || dragging != null) return true;
        if (!help.visible && (editing >= 0 || studio.editing())) return true;
        for (Hit target : colors.active() && !help.visible ? hits : wheelTargets) {
            if (!target.contains(x, y)) continue;
            String id = target.id + (ctrl ? "+" : shift ? "-" : "");
            if (!id.equals(lastWheel) || amount * wheelRemainder < 0) wheelRemainder = 0;
            lastWheel = id;
            wheelRemainder = Math.max(-8, Math.min(8, wheelRemainder + amount));
            int delta = (int) wheelRemainder;
            if (delta == 0) return true;
            wheelRemainder -= delta;
            workspace.mouseX = x;
            workspace.mouseY = y;
            workspace.modifiers(ctrl, shift, false);
            if (colors.active() && !help.visible) return colors.wheel(target.id, delta * (shift ? 10 : 1));
            target.wheel.accept(delta);
            return true;
        }
        lastWheel = null;
        return true;
    }

    public Action press(int x, int y, int button, long nowMs) {
        return press(x, y, button, nowMs, false);
    }

    public Action press(int x, int y, int button, long nowMs, boolean additive) {
        return press(x, y, button, nowMs, additive, false, false);
    }

    public Action press(int x, int y, int button, long nowMs, boolean ctrl, boolean shift, boolean alt) {
        if (pressedButton >= 0 && pressedButton != button && (workspace.dragging() || dragging != null)) return Action.NONE;
        release();
        if (button < 0 || button > 2) return Action.NONE;
        pressedButton = button;
        workspace.modifiers(ctrl, shift, alt);
        workspace.pointer(x, y, ctrl || shift, nowMs);
        if (workspace.tracks.menu.visible()) {
            Runnable command = null;
            if (button == 0) for (Hit hit : hits) if (hit.contains(x, y)) { command = hit.action; break; }
            menuAction(command);
            return Action.NONE;
        }
        if (workspace.finder.visible()) {
            if (button == 0) for (Hit hit : hits) {
                if (!hit.contains(x, y)) continue;
                if (hit.input != null) {
                    hit.input.point(x, shift);
                    workspace.drag((mx, my) -> hit.input.point(mx, true));
                } else if (hit.action != null) hit.action.run();
                hits.clear();
                wheelTargets.clear();
                break;
            }
            return Action.NONE;
        }
        if (help.visible || discardComponent) {
            if (button == 0) for (Hit hit : hits) {
                if (!hit.contains(x, y)) continue;
                hit.action.run();
                hits.clear();
                wheelTargets.clear();
                break;
            }
            return Action.NONE;
        }
        if (button != 0) {
            if (gradient != null || colors.active() || hasProjects() && projects.visible() || scene.visible || expanded) return Action.NONE;
            if (art != null) {
                for (Hit hit : hits) if (hit.contains(x, y)) {
                    endEdit();
                    art.alternate(hit.id, button);
                    break;
                }
            } else if (studio.creating() && (!studio.legacy() || studio.audio())) {
                for (Hit hit : hits) {
                    if (!hit.contains(x, y)) continue;
                    if (button == 1 && hit.menu != null) {
                        if (studio.invalid()) return Action.NONE;
                        endEdit();
                        workspace.audio.stopAudition();
                        hit.menu.run();
                        if (workspace.tracks.menu.visible() || workspace.finder.visible()) {
                            hits.clear();
                            wheelTargets.clear();
                        }
                    } else if ("canvas".equals(hit.id)) {
                        endEdit();
                        if (button == 1) {
                            workspace.shortcuts.pressed(hit.id);
                            workspace.canvas.inspect(x, y);
                        } else workspace.canvas.panFrom(x, y);
                    } else if (button == 2 && ("ruler".equals(hit.id) || hit.id.startsWith("lane_")
                            || hit.id.startsWith("key_lane_") || hit.id.startsWith("audio_lane_")
                            || hit.id.startsWith("batch_lane_"))) {
                        workspace.tracks.panFrom(x);
                    }
                    break;
                }
            }
            return Action.NONE;
        }
        for (Hit hit : hits) {
            if (!hit.contains(x, y)) continue;
            String id = hit.id;
            if (hit.input != null) {
                if (id.equals("project_name") && x < hit.x + 3) hit.input.selectAll();
                else hit.input.point(x, shift);
                workspace.drag((mx, my) -> hit.input.point(mx, true));
                return Action.NONE;
            }
            if (colors.active()) {
                if (colors.press(id) && hit.action != null) hit.action.run();
                return Action.NONE;
            }
            if (gradient != null) {
                if (gradient.press(id) && hit.action != null) hit.action.run();
                hits.clear();
                wheelTargets.clear();
                return Action.NONE;
            }
            if (hasProjects() && projects.visible()) {
                hits.clear();
                if (hit.action != null) {
                    hit.action.run();
                    return Action.NONE;
                }
                return projects.press(id);
            }
            workspace.audio.stopAudition();
            workspaceError = null;
            if (editingComponent() && (id.equals("component_done") || id.equals("component_cancel"))) {
                if (id.equals("component_done") && studio.invalid()) return Action.NONE;
                endEdit();
                leaveComponent(id.equals("component_done"));
                return Action.NONE;
            }
            if ("cancel".equals(id)) {
                endEdit();
                if (hasProjects()) {
                    pauseProject();
                    return projects.cancel();
                }
                return Action.CANCEL;
            }
            if ("projects".equals(id) || "project_presets".equals(id)) {
                endEdit();
                pauseProject();
                projects.show();
                if ("project_presets".equals(id)) projects.openPresets(false);
                return Action.NONE;
            }
            if (("apply".equals(id) || "save_project".equals(id)) && (invalid || studio.invalid())) return Action.NONE;
            endEdit();
            studio.now(nowMs);
            if (studio.creating() && art == null && !expanded) workspace.shortcuts.pressed(id);
            if ("undo".equals(id) || "redo".equals(id)) {
                restore("redo".equals(id));
                return Action.NONE;
            }
            // 画笔自有逐笔历史，只有提交原稿、绑定或修改纹理速度时才需要整份时间轴快照。
            if (art == null || art.editsProject(id)) pending = new State();
            if (hit.action != null) {
                hit.action.run();
                if (colors.active()) hits.clear();
                if (!studio.creating() && transport.position() > draft.style().totalMs()) still();
                finishStep();
                return Action.NONE;
            }
            if (studio.simulating() && !"expand".equals(id) && !"collapse".equals(id) && !"source".equals(id)) studio.stop();
            switch (id) {
                case "apply": return Action.APPLY;
                case "expand": expanded = true; break;
                case "collapse": expanded = false; break;
                case "source": live = !live; studio.sourceChanged(); break;
                case "reset": draft.resetTiming(); still(); break;
                case "track": dragging = hit; drag(x); break;
                case "play": transport.toggle(nowMs, draft.style()); break;
                case "restart":
                    transport.seek(transport.start(), draft.style());
                    transport.toggle(nowMs, draft.style());
                    break;
                case "back": step(-1); break;
                case "next": step(1); break;
                default:
                    for (int i = 0; i < FIELDS.length; i++) {
                        if (id.equals(FIELDS[i])) editNumber(i);
                        if (id.equals(FIELDS[i] + "-")) adjust(i, -1);
                        if (id.equals(FIELDS[i] + "+")) adjust(i, 1);
                    }
            }
            finishStep();
            return Action.NONE;
        }
        if (!colors.active() && gradient == null) endEdit();
        return Action.NONE;
    }

    public void drag(int x) {
        if (dragging == null) return;
        long total = draft.style().totalMs();
        double fraction = (x - dragging.x) / (dragging.w - 1.0);
        long ms = Math.round(fraction * total / TitleTiming.TICK_MS) * TitleTiming.TICK_MS;
        transport.seek(fraction >= 1 ? total : ms, draft.style());
    }

    public void drag(int x, int y, int button, boolean ctrl, boolean shift, boolean alt) {
        if (button != pressedButton) return;
        workspace.modifiers(ctrl, shift, alt);
        drag(x, y);
    }

    public void drag(int x, int y) {
        if (workspace.dragging()) workspace.move(x, y);
        else drag(x);
    }

    public void release(int button) {
        if (button == pressedButton) release();
    }

    public void release() {
        pressedButton = -1;
        dragging = null;
        if (art != null) art.release();
        studio.endDrag();
        workspace.release();
        if (gradient != null && !colors.active()) gradient.finish();
        finishStep();
    }

    private void step(int direction) {
        transport.seek(transport.position() + direction * TitleTiming.TICK_MS, draft.style());
    }

    // 共用历史 GLFW 键码，SDL 和早期 LWJGL 的转换由宿主负责。
    public boolean key(int key, long nowMs) {
        return key(key, nowMs, false, false);
    }

    public boolean key(int key, long nowMs, boolean ctrl, boolean shift) {
        return key(key, nowMs, ctrl, shift, false);
    }

    public boolean key(int key, long nowMs, boolean ctrl, boolean shift, boolean alt) {
        if (workspace.finder.visible()) {
            hits.clear();
            wheelTargets.clear();
            workspace.finder.key(key, ctrl, shift);
            return true;
        }
        TitleTimelineMenu menu = workspace.tracks.menu;
        if (menu.visible()) {
            Runnable command = menu.key(key);
            if (command != null || !menu.visible()) menuAction(command);
            return true;
        }
        if (discardComponent) {
            if (key == 256) { discardComponent = false; hits.clear(); }
            return true;
        }
        if (help.visible) {
            help.key(key);
            hits.clear();
            wheelTargets.clear();
            return true;
        }
        if (key == 290 && !workspace.dragging() && dragging == null) {
            showHelp();
            return true;
        }
        if (colors.active()) return colors.key(key, ctrl, shift);
        if (gradient != null) {
            hits.clear();
            wheelTargets.clear();
            return gradient.key(key, ctrl, shift);
        }
        if (scene.visible) {
            if (key == 256) scene.visible = false;
            return true;
        }
        if (expanded && key == 256 && scene.clean) {
            scene.clean = false;
            return true;
        }
        if (art != null) {
            if (studio.editing()) {
                boolean handled = studio.key(key, ctrl, shift);
                if (!studio.editing()) release();
                return handled;
            }
            if (workspace.dragging()) {
                if (key == 256) {
                    art.abort();
                    workspace.abort();
                    hits.clear();
                }
                return true;
            }
            release();
            return art.key(key, ctrl, shift);
        }
        if (hasProjects() && projects.visible()) {
            hits.clear();
            projects.key(key, ctrl, shift);
            return true;
        }
        // 拖动期间按 Esc 丢弃本次手势；素材投放必须在普通松手时才提交。
        if (key == 256 && !studio.editing() && editing < 0 && (workspace.dragging() || dragging != null)) {
            workspace.abort();
            dragging = null;
            State saved = pending;
            pending = null;
            if (saved != null) restoreState(saved, false);
            return true;
        }
        if (editingComponent() && !expanded && ctrl && key == 83) {
            release();
            if (!studio.invalid()) { endEdit(); leaveComponent(true); }
            return true;
        }
        if (hasProjects() && ctrl && key == 83) {
            release();
            if (invalid || studio.invalid()) return true;
            endEdit();
            savedUntil = 0;
            if (!shift && projects.quickSave()) {
                savedUntil = nowMs + 1800;
                return true;
            }
            pauseProject();
            if (!projects.visible()) projects.shortcut(shift);
            return true;
        }
        if (hasProjects() && ctrl && !shift && (key == 79 || key == 78) && !quickOptions.visible()
                && !studio.editing() && editing < 0 && !workspace.dragging() && dragging == null) {
            pauseProject();
            projects.show();
            if (key == 78) projects.press("project_new");
            return true;
        }
        if (key == 258 && !ctrl && (studio.editing() || editing >= 0)) {
            if (!invalid && !studio.invalid() && !workspace.dragging()) tabInput(shift);
            return true;
        }
        if (studio.editing()) {
            boolean handled = studio.key(key, ctrl, shift);
            finishStep();
            return handled;
        }
        if (editing >= 0) {
            if (key == 256) {
                invalid = true;
                endEdit();
            } else if (key == 257 || key == 335) {
                if (!invalid) endEdit();
            } else return input.key(this, key, ctrl, shift);
            return true;
        }
        if (ctrl || key == 32 || key == 263 || key == 262 || key == 268 || key == 269 || key == 256)
            workspace.audio.stopAudition();
        if (ctrl && (key == 90 || key == 89)) {
            release();
            endEdit();
            restore(key == 89 || shift);
            return true;
        }
        if (quickOptions.visible()) {
            if (key == 256) quickOptions.close();
            return true;
        }
        if (!ctrl && !workspace.dragging() && dragging == null && !studio.simulating()) {
            if (alt && key == 88 && transport.ranged()) {
                transport.clearRange();
                return true;
            }
            if (!alt && (key == 73 || key == 79) && (studio.creating() || studio.quick() || expanded)) {
                workspace.audio.stopAudition();
                workspace.tracks.markRange(key == 73, transport.position());
                return true;
            }
            if (!alt && shift && key == 32 && studio.creating()) {
                workspace.now = nowMs;
                workspace.audio.stopAudition();
                workspace.tracks.loopSelection();
                return true;
            }
        }
        if (studio.creating() && !expanded) {
            if (key == 256 && workspace.inspector.closeMenu()) return true;
            if (workspace.dragging()) return true;
            if (workspace.shortcuts.navigate(key, ctrl, shift)) {
                workspace.audio.stopAudition();
                return true;
            }
            Runnable edit = workspace.shortcuts.edit(key, ctrl, shift, alt);
            if (edit != null) {
                workspaceError = null;
                workspace.audio.stopAudition();
                pending = new State();
                edit.run();
                finishStep();
                return true;
            }
        }
        if (studio.simulating() && (key == 32 || key == 263 || key == 262 || key == 268 || key == 269 || key == 266 || key == 267)) studio.stop();
        switch (key) {
            case 256:
                if (!expanded) {
                    if (editingComponent()) { release(); endEdit(); leaveComponent(false); return true; }
                    if (!hasProjects()) return false;
                    release();
                    endEdit();
                    pauseProject();
                    return projects.cancel() != Action.CANCEL;
                }
                expanded = false;
                break;
            case 32: transport.toggle(nowMs, draft.style()); break;
            case 266: step(shift ? -10 : -1); break;
            case 267: step(shift ? 10 : 1); break;
            case 263: step(-1); break;
            case 262: step(1); break;
            case 268: transport.seek(0, draft.style()); break;
            case 269: transport.seek(draft.style().totalMs(), draft.style()); break;
            default: return false;
        }
        return true;
    }

    public boolean type(int cp) {
        if (help.visible || discardComponent || workspace.tracks.menu.visible()) return true;
        if (workspace.finder.visible()) {
            hits.clear();
            wheelTargets.clear();
            workspace.finder.type(cp);
            return true;
        }
        if (colors.active()) return colors.type(cp);
        if (gradient != null) return gradient.type(cp);
        if (hasProjects() && projects.visible()) return projects.type(cp);
        if (studio.editing()) return studio.type(cp);
        return editing >= 0 && input.type(cp);
    }

    // 一次菜单命令共享普通点击的撤销和校验；关闭菜单不生成快照，也不把点击传到其下的控件。
    void menuAction(Runnable command) {
        workspace.tracks.menu.close();
        hits.clear();
        wheelTargets.clear();
        if (command == null) return;
        workspaceError = null;
        pending = new State();
        command.run();
        finishStep();
    }

    private void endEdit() {
        studio.endEdit();
        if (invalid) {
            restoreNumber();
            transport.seek(pending.position, draft.style());
        }
        beforeInput = null;
        editing = -1;
        input = null;
        invalid = false;
        finishStep();
    }

    private void editNumber(int index) {
        editing = index;
        beforeInput = pending.data;
        input = new TitleInput(FIELDS[index], number(index), 7, this::updateNumber);
    }

    // 和点击下一个输入框一样，每次离开合法输入只记一步，Esc 只回退尚未提交的当前框。
    private void tabInput(boolean back) {
        int field = editing;
        Runnable next = field < 0 ? studio.nextInput(back) : null;
        endEdit();
        if (field < 0 && next == null) return;
        pending = new State();
        if (field >= 0) editNumber(Math.floorMod(field + (back ? -1 : 1), draft.canEditTiming() ? FIELDS.length : 2));
        else next.run();
    }

    // 仅在松开鼠标或结束输入时比较一次，避免逐帧序列化或让播放头移动产生历史。
    private void finishStep() {
        if (pending == null || colors.active() || gradient != null || editing >= 0 || studio.editing() || workspace.dragging()) return;
        if (!pending.data.sameContent(draft)) {
            if (TitleComponents.used(draft.project()) && !TitleComponents.valid(draft.project())) {
                State previous = pending;
                pending = null;
                restoreState(previous, false);
                warn("component_cycle");
                return;
            }
            if (TitleComponents.used(draft.project())) TitleComponents.wire(draft.project());
            history.push(pending);
            if (hasProjects()) projects.changed();
        }
        pending = null;
    }

    private final class State {
        final TitleDraft data = new TitleDraft(draft);
        final int layer = studio.layerIndex();
        final int[] selection = workspace.selection();
        final int[] audioSelection = workspace.audio.selection();
        final int[] clips = workspace.tracks.clips.snapshot();
        final int[] visualKeys = workspace.tracks.keys.snapshot();
        final int[] audioKeys = workspace.audio.keys.snapshot();
        final int[] jointKeys = workspace.tracks.batch.snapshot();
        final long position = transport.position();
    }

    private void restore(boolean redo) {
        if (redo ? !history.canRedo() : !history.canUndo()) return;
        State saved = redo ? history.redo(new State()) : history.undo(new State());
        restoreState(saved, true);
    }

    private void restoreState(State saved, boolean changed) {
        TitleProject.Style previous = draft.styleIndex() == saved.data.styleIndex() ? draft.style() : null;
        saved.data.identify(draft.projectId(), draft.projectName());
        if (hasProjects()) projects.restoreFont(saved.data);
        draft = saved.data;
        updateInfo();
        if (changed && hasProjects()) projects.changed();
        studio.restored(saved.layer);
        workspace.restore(saved.selection);
        if (previous != null) workspace.tracks.restored(previous);
        else transport.clearRange();
        workspace.audio.restore(saved.audioSelection);
        workspace.tracks.clips.restore(saved.clips);
        workspace.tracks.keys.restore(saved.visualKeys);
        workspace.audio.keys.restore(saved.audioKeys);
        workspace.tracks.batch.restore(saved.jointKeys);
        transport.seek(saved.position, draft.style());
        hits.clear();
    }

    private static String ticks(long ms) {
        return BigDecimal.valueOf(ms).divide(BigDecimal.valueOf(TitleTiming.TICK_MS)).toPlainString();
    }

    private long phase(int index) {
        TitleTiming t = draft.timing();
        return index == 2 ? t.enterMs() : index == 3 ? t.holdMs() : t.exitMs();
    }

    private String number(int index) {
        if (index >= 2) return ticks(phase(index));
        String size = index == 0 ? draft.titleSize() : draft.subtitleSize();
        if (ConfigData.isCustomSize(size)) return size.substring("custom:".length());
        return "auto".equals(size) ? "" : ConfigData.formatCustomSize(ConfigData.getSizeScale(size)).substring("custom:".length());
    }

    private String display(int index) {
        if (index >= 2) return number(index);
        String size = index == 0 ? draft.titleSize() : draft.subtitleSize();
        if ("auto".equals(size)) return translate.apply("screen.areahint.config.value.subtitle_size.auto");
        if (ConfigData.isCustomSize(size)) return number(index) + "x";
        return translate.apply("screen.areahint.config.value.size." + size);
    }

    private void adjust(int index, int delta) {
        if (index >= 2) {
            long ms = phase(index) + delta * TitleTiming.TICK_MS;
            changePhase(index, Math.max(0, Math.min(TitleTiming.MAX_PHASE_MS, ms)));
            return;
        }
        int first = index == 0 ? 1 : 0;
        String current = index == 0 ? draft.titleSize() : draft.subtitleSize();
        // 自定义倍率从相邻档位继续加减，副字幕额外保留自动跟随档位。
        int option = delta > 0 ? first : SIZES.length - 1;
        if (!"auto".equals(current)) {
            float scale = ConfigData.getSizeScale(current);
            for (int i = delta > 0 ? 1 : SIZES.length - 1; i >= 1 && i < SIZES.length; i += delta) {
                if ((ConfigData.getSizeScale(SIZES[i]) - scale) * delta > 0) {
                    option = i;
                    break;
                }
                if (delta < 0 && index == 1) option = 0;
            }
        } else if (delta > 0) option = 1;
        draft.size(index == 1, SIZES[option]);
        still();
    }

    // 输入过程只预览合法值，倍率沿用旧配置的两位小数，时长精确到一毫秒。
    private void restoreNumber() {
        if (editing < 2) draft.size(editing == 1, editing == 0 ? beforeInput.titleSize() : beforeInput.subtitleSize());
        else if (beforeInput.legacy()) draft.resetTiming();
        else draft.timing(beforeInput.timing());
    }

    private void updateNumber(String raw) {
        if (raw.equals(input.original)) {
            invalid = false;
            restoreNumber();
            return;
        }
        invalid = true;
        if (!raw.matches("[0-9]*[.]?[0-9]*") || raw.isEmpty() || raw.equals(".")) return;
        BigDecimal value = new BigDecimal(raw);
        if (value.scale() > 2) return;
        if (editing < 2) {
            if (value.floatValue() < ConfigData.CUSTOM_SIZE_MIN || value.floatValue() > ConfigData.CUSTOM_SIZE_MAX) return;
            draft.size(editing == 1, ConfigData.formatCustomSize(value.floatValue()));
            still();
        } else {
            long ms = Math.round(value.doubleValue() * TitleTiming.TICK_MS);
            if (ms > TitleTiming.MAX_PHASE_MS) return;
            changePhase(editing, ms);
        }
        invalid = false;
    }

    private void changePhase(int index, long ms) {
        TitleTiming timing = draft.timing();
        draft.timing(new TitleTiming(index == 2 ? ms : timing.enterMs(),
                index == 3 ? ms : timing.holdMs(), index == 4 ? ms : timing.exitMs()));
        still();
    }
}
