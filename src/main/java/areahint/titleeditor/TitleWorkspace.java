package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Clip;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 创作页只持有工具状态。画布、属性、时间轴通过同一组图层引用同步选择。 */
final class TitleWorkspace {
    final TitleEditorPanel panel;
    final TitleStudioPanel studio;
    final PreviewTransport transport;
    final TitleTracksPanel tracks;
    final TitleAudioPanel audio;
    final TitleCanvas canvas;
    final TitleInspector inspector;
    final TitleTrackFinder finder = new TitleTrackFinder(this);
    final TitleShortcuts shortcuts = new TitleShortcuts(this);
    final LinkedHashSet<Layer> selected = new LinkedHashSet<>();
    Property property = Property.X;
    int mouseX, mouseY;
    boolean multi, ctrl, shift, alt;
    long now;
    private boolean latch, collapsed, hideTracks;
    private boolean folded, library, libraryChosen, narrow;
    private double trackFraction = .34;
    private int inspectorWidth;
    private Layer primary;
    private Style owner;
    private Clip current;
    private BiConsumer<Integer, Integer> gesture;
    private Runnable onDrop;

    TitleWorkspace(TitleEditorPanel panel, TitleStudioPanel studio, PreviewTransport transport) {
        this.panel = panel;
        this.studio = studio;
        this.transport = transport;
        tracks = new TitleTracksPanel(this);
        audio = new TitleAudioPanel(this);
        canvas = new TitleCanvas(this);
        inspector = new TitleInspector(this);
    }

    String t(String key) { return panel.t(key); }
    String layerLabel(Layer layer) {
        return layer.label.isEmpty() ? t(TitleStudioPanel.SOURCES[layer.source.ordinal()])
                .replace("%s", Integer.toString(layer.n)) : layer.label;
    }
    TitleProject project() { return panel.draft().project(); }
    Style style() { return panel.draft().style(); }
    Layer layer() { return primary; }
    int index() { return style().layers.indexOf(primary); }
    Clip clip() {
        if (primary == null || primary.clips.isEmpty()) return null;
        if (!primary.clips.contains(current)) current = primary.clips.get(0);
        return current;
    }

    // 不把逐字效果或不可见的属性写入图片、组件片段，也不丢弃预设中不支持的部分。
    boolean applyMotion(TitleAnimation animation) {
        if (clip() == null || primary.locked) return false;
        if (!TitleKeyPanel.supports(primary.source, animation)) {
            panel.warn("motion_unsupported");
            return false;
        }
        current.animation = animation.copy();
        return true;
    }

    void sync(boolean fromLayers) {
        if (owner != style() || fromLayers && studio.layerIndex() != index()
                || primary != null && !style().layers.contains(primary)) {
            owner = style();
            studio.layerIndex(studio.layerIndex());
            select(owner.layers.isEmpty() ? null : owner.layers.get(studio.layerIndex()), false);
        }
        selected.retainAll(style().layers);
    }

    void select(Layer layer, boolean additive) {
        if (!additive) selected.clear();
        if (layer != null) {
            boolean remove = additive && selected.contains(layer);
            for (Layer peer : style().layers) {
                if (peer != layer && (layer.group == 0 || peer.group != layer.group)) continue;
                if (remove) selected.remove(peer);
                else selected.add(peer);
            }
        }
        focus(layer != null && selected.contains(layer) ? layer : selected.isEmpty() ? null : selected.iterator().next());
    }

    void focus(Layer layer) {
        primary = layer;
        current = null;
        if (layer == null) return;
        for (Clip item : layer.clips) {
            long head = transport.position();
            if (item.start(style()) <= head && head < item.end(style())) current = item;
        }
        studio.layerIndex(index());
    }

    void selectClip(Clip clip) {
        for (Layer layer : style().layers) {
            if (!layer.clips.contains(clip)) continue;
            if (!selected.contains(layer)) select(layer, false);
            else focus(layer);
            current = clip;
            return;
        }
    }

    // 草稿撤销会替换所有对象，历史仅记录快照内的索引，不能继续引用旧层。
    int[] selection() {
        if (owner != style()) return new int[0];
        int[] ids = new int[selected.size() + 2];
        ids[0] = index();
        ids[1] = primary == null ? -1 : primary.clips.indexOf(current);
        int i = 2;
        for (Layer layer : selected) ids[i++] = style().layers.indexOf(layer);
        return ids;
    }

    void restore(int[] ids) {
        owner = null;
        sync(false);
        if (ids.length < 2) return;
        selected.clear();
        for (int i = 2; i < ids.length; i++) if (ids[i] >= 0) selected.add(owner.layers.get(ids[i]));
        focus(ids[0] < 0 ? null : owner.layers.get(ids[0]));
        if (primary != null && ids[1] >= 0) current = primary.clips.get(ids[1]);
    }

    private int nextGroup() {
        // 优先复用最小的空闲组号，不对导入的任意大编号做递增。
        boolean[] used = new boolean[TitleProject.MAX_LAYERS + 1];
        for (Layer item : style().layers) if (item.group < used.length) used[item.group] = true;
        int id = 1;
        while (id < used.length && used[id]) id++;
        return id;
    }

    boolean editable() {
        if (selected.isEmpty() || studio.legacy()) return false;
        for (Layer item : selected) if (item.locked) return false;
        return true;
    }

    private void group(boolean separate) {
        if (!editable() || !separate && selected.size() < 2) return;
        int id = separate ? 0 : nextGroup();
        // 解组或合并多个组时，旧参照若不再是组首，就转成直接引用以保留原布局。
        List<Layer> rows = style().layers;
        Map<Layer, Layer> parents = new HashMap<>();
        for (Layer layer : rows) {
            if (layer.format.anchor == TitleFormat.Anchor.GROUP) parents.put(layer, TitleFormat.groupParent(rows, layer));
        }
        for (Layer layer : selected) layer.group = id;
        // 直接引用也可成为新的组首，先确定受影响的整组，再统一转换，避免依赖遍历次序。
        Set<Integer> changed = new HashSet<>();
        parents.forEach((layer, parent) -> {
            if (TitleFormat.groupParent(rows, layer) != parent) changed.add(layer.group);
        });
        parents.forEach((layer, parent) -> {
            if (parent != null && changed.contains(layer.group)) {
                layer.format.anchor = TitleFormat.Anchor.LAYER;
                layer.format.relative = parent;
            }
        });
        TitleFormat.detach(rows);
        if (separate) select(primary, false);
    }

    private void remove() {
        if (!editable()) return;
        int i = index();
        style().layers.removeAll(selected);
        TitleFormat.detach(style().layers);
        select(style().layers.isEmpty() ? null : style().layers.get(Math.min(i, style().layers.size() - 1)), false);
    }

    private void add() {
        if (style().layers.size() >= TitleProject.MAX_LAYERS) return;
        Layer layer = new Layer(Source.CURRENT);
        style().layers.add(layer);
        select(layer, false);
        showProperties(TitleInspector.CONTENT);
    }

    void showProperties(int page) {
        inspector.closeMenu();
        inspector.page = page;
        collapsed = false;
        if (compact) hideTracks = true;
        if (narrow) library = false;
    }

    void showLibrary() {
        library = libraryChosen = true;
    }

    private void toggleLibrary() {
        libraryChosen = true;
        library = !library;
    }

    void libraryDetails() {
        hideTracks = true;
        showLibrary();
    }

    void filterKeys() {
        hideTracks = false;
        tracks.filterKeys();
    }

    void clipTool(int tool) {
        hideTracks = false;
        tracks.tool(tool);
    }

    void jointKeys() {
        hideTracks = false;
        tracks.joint();
    }

    void keyframe(Property channel) {
        hideTracks = false;
        tracks.keys(channel);
    }

    List<Layer> copies() {
        List<Layer> result = new ArrayList<>();
        for (Layer item : style().layers) if (selected.contains(item)) result.add(item);
        List<Layer> copies = TitleFormat.copies(result);
        // 框选可能跳过锁定的组首。缺少原参照时按独立层复制，不能改挂另一成员。
        for (int i = 0; i < result.size(); i++) {
            Layer layer = result.get(i);
            if (layer.format.anchor == TitleFormat.Anchor.GROUP
                    && !selected.contains(TitleFormat.groupParent(style().layers, layer)))
                copies.get(i).format.anchor = TitleFormat.Anchor.FLOW;
        }
        return copies;
    }

    // 组件实例保留动态来源、相对排版和关键帧。副本分配新组号，避免与原组联动。
    void insert(List<Layer> source, boolean component) { insert(source, component, !component); }

    void insert(List<Layer> source, boolean component, boolean offset) {
        if (source.isEmpty() || style().layers.size() + source.size() > TitleProject.MAX_LAYERS) return;
        boolean grouped = false;
        for (Layer item : source) {
            if (item.group != 0) grouped = true;
            Layer parent = TitleFormat.parent(source, item);
            if (parent != null && source.contains(parent) && !TitleFormat.accepts(source, item, parent)) return;
        }
        // 原本没有分组的多层组件沿用整组插入；已有的每个组各自换号，独立层仍然独立。
        int wrapper = component && !grouped && source.size() > 1 ? nextGroup() : 0;
        selected.clear();
        Map<Integer, Integer> groups = new HashMap<>();
        List<Layer> copies = TitleFormat.copies(source);
        for (int i = 0; i < copies.size(); i++) {
            Layer item = copies.get(i);
            item.locked = false;
            item.group = item.group == 0 ? wrapper : groups.computeIfAbsent(item.group, k -> nextGroup());
            // 必须用原组号解析原引用；已换号的附属层会随根层移动，不能再加一次偏移。
            if (offset && item.floating && !TitleFormat.followsSelection(source, source.get(i), source)) {
                item.x = TitleCanvas.limit(item.x + 8);
                item.y = TitleCanvas.limit(item.y + 8);
            }
            style().layers.add(item);
            selected.add(item);
        }
        TitleFormat.detach(style().layers);
        focus(selected.iterator().next());
    }

    void shortcut(int key, boolean shift) {
        if (studio.audio() || studio.legacy()) return;
        switch (key) {
            case 65:
                selected.clear();
                for (Layer layer : style().layers) if (!layer.locked) selected.add(layer);
                focus(selected.isEmpty() ? null : selected.iterator().next());
                break;
            case 68: if (editable()) insert(copies(), false); break;
            case 71: group(shift); break;
            case 261: remove(); break;
        }
    }

    boolean keysVisible() { return !hideTracks && tracks.keysVisible(); }

    void abort() {
        audio.abort();
        onDrop = null;
        tracks.endDrag();
        gesture = null;
        tracks.keys.release();
        tracks.batch.release();
        audio.keys.release();
        canvas.release();
    }

    void modifiers(boolean ctrl, boolean shift, boolean alt) {
        this.ctrl = ctrl;
        this.shift = shift;
        this.alt = alt;
    }

    void pointer(int x, int y, boolean additive, long now) {
        mouseX = x;
        mouseY = y;
        this.now = now;
        multi = additive || latch;
    }

    void drag(BiConsumer<Integer, Integer> action) { drag(action, null); }

    // 区分松手提交和 Esc 取消；拖移开始后替换手势也会撤掉原来的单击动作。
    void drag(BiConsumer<Integer, Integer> action, Runnable finish) {
        gesture = action;
        onDrop = finish;
    }
    boolean dragging() { return gesture != null; }
    void move(int x, int y) {
        mouseX = x;
        mouseY = y;
        if (gesture != null) gesture.accept(x, y);
    }
    void release() {
        Runnable finish = onDrop;
        onDrop = null;
        if (finish != null) finish.run();
        audio.library.release();
        audio.release();
        tracks.endDrag();
        gesture = null;
        tracks.keys.release();
        tracks.batch.release();
        audio.keys.release();
        canvas.release();
    }
    void hint(String text) { panel.hint(text); }
    void region(String id, int x, int y, int w, int h, Runnable action) {
        panel.region(id, x, y, w, h, action);
    }
    void button(Canvas c, String id, String text, int x, int y, int w, int h, boolean active, Runnable action) {
        panel.option(c, id, text, x, y, w, h, active, action);
    }
    void field(Canvas c, String id, String label, String original, int x, int y, int w, int h, Consumer<String> update) {
        studio.field(c, id, label, original, x, y, w, h, update);
    }

    boolean compact;

    void draw(Canvas c, int width, int height, int mx, int my, long time, boolean hasLive, boolean failed) {
        sync(false);
        pointer(mx, my, false, time);
        compact = height < 236;
        int w = width - 6;
        boolean tight = panel.hasProjects() && width < 600 && !studio.legacy();
        int actions = tight ? Math.min(112, w / 3) : Math.min(224, w * 2 / 5);
        c.box(0, 0, width, height, 0xfa0d1521);
        int file = panel.hasProjects() && (!tight || studio.audio()) ? Math.min(w / 10, c.width(t("projects")) + 12) : 0;
        if (file > 0) panel.projectButton(c, 3, 2, file - 1, 16);
        if (panel.editingComponent()) {
            int room = w - actions - 3;
            int paint = panel.canPaint() ? Math.min(82, room / 4) : 0;
            panel.label(c, t("edit_component") + " #" + (panel.draft().component() + 1), 6, 6,
                    room - paint - 24, ACCENT);
            if (paint > 0) button(c, "tab_paint", t("paint"), 3 + room - paint - 18, 2, paint - 2, 16,
                    false, () -> panel.paint(null, false));
            panel.helpButton(c, 3 + room - 16, 2);
        } else studio.tabs(c, 3 + file, 2, w - actions - 3 - file);
        int left = width - actions - 3;
        String[] commands = panel.editingComponent() ? new String[]{"undo", "redo", "component_cancel", "component_done"}
                : new String[]{"undo", "redo", "cancel", "apply"};
        for (int i = 0; i < commands.length; i++) {
            String id = commands[i];
            int x = left + actions * i / 4, next = left + actions * (i + 1) / 4;
            boolean available = i == 0 ? panel.canUndo() : i != 1 || panel.canRedo();
            if (tight) {
                int size = (actions - 36) / 2;
                x = left + (i < 2 ? 18 * i : 36 + (i - 2) * size);
                next = x + (i < 2 ? 18 : size);
                if (i < 2) {
                    if (available) button(c, id, "", x, 2, 17, 16, false, null);
                    icon(c, id, x + 4, 5, available ? WHITE : 0xff71849b);
                    if (mx >= x && mx < next && my >= 2 && my < 18) hint(t(id) + (i == 0 ? "  Ctrl+Z" : "  Ctrl+Y"));
                    continue;
                }
            }
            if (available) button(c, id, t(id), x, 2, next - x - 1, 16, false, null);
            else panel.label(c, t(id), x + 2, 6, next - x - 5, 0xff71849b);
        }
        if (studio.audio()) {
            audio.draw(c, width, height, failed);
            return;
        }
        if (studio.legacy()) {
            panel.label(c, t("disabled"), 10, 36, w - 18, MUTED);
            studio.restore(c, 10, 54, w - 18, 19);
            return;
        }

        boolean tools = panel.hasProjects() || panel.sound() != null;
        narrow = width < 680;
        if (!libraryChosen) library = tools && !narrow && height >= 320;
        int top = tools ? folded ? 38 : 74 : 56;
        int h = hideTracks ? 0 : Math.max(compact ? 64 : 76, Math.min(height - top - (compact ? 40 : 116),
                (int) Math.round(height * trackFraction)));
        int divider = height - h - 3;
        boolean side = !collapsed && (!compact || hideTracks) && !(library && narrow);
        int preferred = inspectorWidth > 0 ? inspectorWidth : Math.min(242, w * 28 / 100);
        int sidebar = side ? Math.min(w / 2, Math.max(132, preferred)) : 0;
        int bottom = divider - 4;
        if (tools) projectBar(c, w, top - 18, failed, tight);
        if (!tools || !folded) {
            ribbon(c, width, hasLive, side);
            timing(c, w, failed);
        }
        int rail = width >= 540 && bottom - top >= 124 ? Math.min(108, width / 8) : 0;
        if (rail > 0) inspector.rail(c, 3, top, rail - 3, bottom - top);
        if (library) {
            studio.fieldGroup();
            int shelf = Math.min(208, Math.min(w / 2, Math.max(138, w / 5)));
            audio.library.draw(c, 3 + rail, top, shelf - 3, bottom - top);
            rail += shelf;
        }
        int monitor = w - sidebar - (side ? 3 : 0) - rail;
        canvas.draw(c, 3 + rail, top, monitor, bottom - top, width, height);
        if (side) {
            studio.fieldGroup();
            int split = width - sidebar - 3;
            c.box(split - 3, (top + bottom) / 2 - 10, split - 1, (top + bottom) / 2 + 10, MUTED);
            region("inspector_width", split - 3, top, 3, bottom - top,
                    () -> drag((a, b) -> inspectorWidth = Math.max(132, Math.min(w / 2, width - a - 3))));
            inspector.draw(c, split, top, sidebar, bottom - top);
        }
        if (!hideTracks) {
            c.box(3, divider - 3, width - 3, divider - 1, 0xff36485d);
            c.box(width / 2 - 14, divider - 4, width / 2 + 14, divider - 1, MUTED);
            region("divider", 3, divider - 4, w, 4, () -> drag((a, b) ->
                    trackFraction = Math.max(.2, Math.min(.7, (height - b - 3.0) / height))));
            tracks.draw(c, 3, divider, w, h);
        }
    }

    // 工程名、保存和素材抽屉始终留在创作页，收起功能区时给小窗画布让出两行。
    private void projectBar(Canvas c, int w, int y, boolean failed, boolean tight) {
        int part = Math.max(45, Math.min(86, w / 6)), fold = 25;
        int at = 3 + w - fold - part * 2;
        int name = Math.min(at - 5, Math.max(82, w / 4));
        if (panel.editingComponent()) panel.label(c, t("component") + " #" + (panel.draft().component() + 1),
                5, y + 4, name - 4, ACCENT);
        else if (tight) button(c, "projects", t("projects") + " · " + panel.projectHeading(), 3, y, name - 2, 16, false, null);
        else panel.label(c, panel.projectHeading(), 5, y + 4, name - 4, ACCENT);
        String label = layer() == null ? "" : (index() + 1) + " · " + layerLabel(layer());
        String message = library ? audio.library.status() : null;
        if (failed || studio.invalid()) message = t(failed ? "failed" : "invalid");
        panel.label(c, message == null ? label : message, 5 + name, y + 4, at - name - 7,
                message == null ? MUTED : 0xffffb676);
        if (panel.hasProjects()) button(c, "save_project", t(panel.savedFlash() ? "saved" : "save"),
                at, y, part - 1, 16, panel.savedFlash(),
                () -> panel.key(83, now, true, false));
        button(c, "show_library", t("library"), at + part, y, part - 1, 16, library, this::toggleLibrary);
        button(c, "fold_ribbon", folded ? "v" : "^", at + 2 * part, y, fold, 16, folded, () -> folded = !folded);
    }

    private void ribbon(Canvas c, int width, boolean hasLive, boolean side) {
        String group = primary != null && primary.group != 0 ? "ungroup" : "group";
        String[] ids = {"add_layer", "multi", group, "duplicate", "remove", "properties", "tracks",
                "back", transport.playing() ? "pause" : "play", "next", "loop", "speed", "expand", "source"};
        int count = ids.length - (hasLive ? 0 : 1);
        int space = width - 6;
        boolean compactTools = space < 735;
        int small = Math.min(24, space / count);
        int x = 3;
        for (int i = 0, n = 0; i < count; i++) {
            String id = ids[i], text = t(id);
            boolean on = false;
            Runnable action = null;
            boolean narrow = i == 7 || i == 9;
            int right = narrow ? x + small : 3 + (++n) * (space - small * 2) / (count - 2)
                    + (i > 9 ? 2 : i > 7 ? 1 : 0) * small;
            switch (i) {
                case 0: text = "+ " + text; action = this::add; break;
                case 1: on = latch; action = () -> latch = !latch; break;
                case 2: action = () -> group("ungroup".equals(group)); break;
                case 3: action = () -> { if (editable()) insert(copies(), false); }; break;
                case 4: action = this::remove; break;
                case 5: on = side; action = () -> { if (side) collapsed = true; else showProperties(inspector.page); }; break;
                case 6: on = !hideTracks; action = () -> hideTracks = !hideTracks; break;
                case 7: text = "<"; break;
                case 8: id = "play"; on = transport.playing(); break;
                case 9: text = ">"; break;
                case 10: on = transport.loop; action = () -> transport.loop = !transport.loop; break;
                case 11: text = (transport.speed == 1 ? "1" : transport.speed == .5f ? ".5" : ".25") + "×";
                    action = () -> transport.speed = transport.speed == 1 ? .25f : transport.speed * 2; break;
                case 13: text = t(panel.useLive() ? "live" : "example"); break;
            }
            int slot = right - x - 1;
            boolean icon = (compactTools || c.width(text) > slot - 4) && !narrow && i != 11;
            button(c, id, icon ? "" : text, x, 20, slot, 16, on, action);
            if (icon) {
                String tool = i == 8 && on ? "pause" : id;
                icon(c, tool, x + slot / 2 - 4, 23, on ? ACCENT : WHITE);
                if (mouseX >= x && mouseX < right && mouseY >= 20 && mouseY < 36) hint(text);
            }
            x = right;
        }
    }

    // 小窗按逻辑像素绘制九宫格工具图标，避免依赖特定字体的符号覆盖。
    static void icon(Canvas c, String tool, int x, int y, int color) {
        int[] rows;
        switch (tool) {
            case "undo": rows = new int[]{0,4,2,253,258,260,256,248,0}; break;
            case "redo": rows = new int[]{0,64,128,382,129,65,1,62,0}; break;
            case "add_layer": rows = new int[]{511,257,273,273,381,273,273,257,511}; break;
            case "multi": rows = new int[]{63,33,33,505,297,63,264,264,504}; break;
            case "group": rows = new int[]{455,325,455,16,124,16,455,325,455}; break;
            case "ungroup": rows = new int[]{455,325,455,0,124,0,455,325,455}; break;
            case "duplicate": rows = new int[]{127,65,509,261,261,261,263,260,508}; break;
            case "razor": rows = new int[]{130,68,40,16,40,198,297,297,198}; break;
            case "find_track": rows = new int[]{28,34,65,65,65,34,92,128,256}; break;
            case "remove": rows = new int[]{56,511,0,130,170,170,170,130,254}; break;
            case "properties": rows = new int[]{4,511,4,64,511,64,8,511,8}; break;
            case "tracks": rows = new int[]{16,16,511,16,255,16,496,16,16}; break;
            case "play": rows = new int[]{2,14,62,126,510,126,62,14,2}; break;
            case "pause": rows = new int[]{0,198,198,198,198,198,198,198,0}; break;
            case "loop": rows = new int[]{64,128,510,257,257,257,255,2,4}; break;
            case "expand": rows = new int[]{455,257,257,0,0,0,257,257,455}; break;
            default: rows = new int[]{511,257,273,297,325,297,273,257,511};
        }
        for (int i = 0; i < rows.length; i++) {
            for (int j = 0; j < 9; j++) if ((rows[i] & 1 << j) != 0)
                c.box(x + j, y + i, x + j + 1, y + i + 1, color);
        }
    }

    private void timing(Canvas c, int w, boolean failed) {
        TitleDraft draft = panel.draft();
        TitleTiming timing = draft.timing();
        if (panel.editingComponent()) {
            panel.label(c, t("component_clock") + " · " + tracks.format(timing.totalMs()) + " " + tracks.unit(),
                    6, 42, w - 6, MUTED);
            return;
        }
        int size = project().styles.size();
        button(c, "style", studio.styleName(draft.styleIndex()), 3, 38, w / 6 - 2, 16, false,
                () -> { if (size > 1) studio.selectStyle((draft.styleIndex() + 1) % size); });
        long[] values = {style().startMs, timing.enterMs(), timing.holdMs(), timing.exitMs()};
        String[] names = {"start", "enter", "hold", "exit"};
        for (int i = 0; i < 4; i++) {
            int x = 3 + w * (i + 1) / 6;
            final int part = i;
            String raw = tracks.format(values[i]);
            String label = t(names[i]) + " " + raw;
            if (c.width(label) > w / 6 - 6) label = raw;
            field(c, "style_" + names[i], label, raw, x, 38, w / 6 - 2, 16, text -> {
                long ms = tracks.parse(text);
                if (ms < 0 || ms > (part == 0 ? TitleTimeline.MAX_MS : TitleTiming.MAX_PHASE_MS))
                    throw new IllegalArgumentException();
                // 同一帧内连续按 Tab 也要使用上一个输入框刚确认的阶段时长。
                TitleTiming current = draft.timing();
                if (part == 0) style().startMs = ms;
                else draft.timing(new TitleTiming(part == 1 ? ms : current.enterMs(),
                        part == 2 ? ms : current.holdMs(), part == 3 ? ms : current.exitMs()));
            });
            if (mouseX >= x && mouseX < x + w / 6 && mouseY >= 38 && mouseY < 54)
                hint(t(names[i]) + " " + raw + " " + tracks.unit());
        }
        String total = tracks.format(style().totalMs()) + " " + tracks.unit();
        String caption = t("total") + " " + total;
        if (c.width(caption) <= w / 6 - 3) total = caption;
        boolean error = failed || studio.invalid();
        if (error) total = t(failed ? "failed" : "invalid");
        panel.label(c, total, 5 + w * 5 / 6, 42, w / 6 - 3, error ? 0xffff897e : ACCENT);
    }
}
