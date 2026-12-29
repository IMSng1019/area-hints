package areahint.titleeditor;

import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.*;
import areahint.titleeditor.TitleSamples.Kind;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 各页只保存选择和模拟信息；工程始终来自快捷面板的同一份草稿。 */
final class TitleStudioPanel {
    private static final String[] TABS = {"quick", "rules", "layers", "simulate", "crossing", "create", "audio", "paint"};
    private static final int QUICK = 0, RULES = 1, LAYERS = 2, SIMULATE = 3, CROSSING = 4, CREATE = 5, AUDIO = 6;
    static final String[] SOURCES = {"legacy", "current", "up", "absolute", "root", "path", "dimension", "sub", "text", "image", "component_number"};
    static final String[] MOTIONS = {"inherit", "fade", "rise", "static"};
    private static final String[] VISITS = {"any", "first", "repeat"};
    private static final String[] FILTERS = {"any", "yes", "no"};
    private static final String[] SAMPLES = {"example", "short_name", "long_name", "surface", "missing", "no_sub",
            "multiline", "wide", "one", "two", "three", "seven", "languages", "combining", "codes", "glyph"};
    private static final String[] MODES = {"replace", "smooth", "queue", "text_only", "parallel"};

    private final TitleEditorPanel panel;
    private final Function<String, String> translate;
    private String titleStyle;
    private int tab, rule, layer;
    private boolean inspectMatch;
    private int inspected;
    private int sampleLevel = 4;
    private Kind kind = Kind.NORMAL;
    private boolean manualSample;
    private String previewName, previewSubtitle = "";
    private Visit visit = Visit.FIRST;
    private TitleContext live, sample;
    private TitleSequence sequence;
    private long now;
    private TitleInput input;
    private final List<Field> fields = new ArrayList<>();
    private final Map<String, String> confirmed = new HashMap<>();
    private int fieldGroup;

    // 只登记当帧实际显示的输入框。Tab 不会经过隐藏属性、锁定控件或相邻的素材抽屉。
    private static final class Field {
        final String id;
        final int group;
        final Supplier<TitleInput> open;

        Field(String id, int group, Supplier<TitleInput> open) {
            this.id = id;
            this.group = group;
            this.open = open;
        }
    }

    void beginFields() {
        fields.clear();
        confirmed.clear();
        fieldGroup = 0;
    }
    void fieldGroup() { fieldGroup++; }

    Runnable nextInput(boolean back) {
        for (int i = 0; i < fields.size(); i++) {
            Field from = fields.get(i);
            if (!focused(from.id)) continue;
            // 两次重绘之间可能收到多个 Tab。回到标量框时从刚确认的值继续，时间区间则实时读取。
            confirmed.put(from.id, input.value());
            for (int step = 1; step < fields.size(); step++) {
                Field to = fields.get(Math.floorMod(i + (back ? -step : step), fields.size()));
                if (to.group == from.group) return () -> input = to.open.get();
            }
            break;
        }
        return null;
    }

    TitleStudioPanel(TitleEditorPanel panel, Function<String, String> translate, String titleStyle) {
        this.panel = panel;
        this.translate = translate;
        this.titleStyle = titleStyle;
        if (!panel.useLive() && !project().rules.isEmpty()) selectMatch();
    }

    private TitleDraft draft() { return panel.draft(); }
    private TitleProject project() { return draft().project(); }
    private String t(String name) { return panel.t(name); }
    String styleLabel(String id) { return translate.apply("screen.areahint.config.value.style." + id); }
    // 改公共格式和撤销只更新文字来源，保留当前编辑样式、播放头及分配规则。
    void formatChanged(String style) {
        if (style.equals(titleStyle)) return;
        titleStyle = style;
        if (live != null) live = live.withStyle(style);
        sample = null;
    }
    boolean quick() { return tab == QUICK; }
    boolean creating() { return tab == CREATE || audio(); }
    boolean audio() { return tab == AUDIO; }
    void timeline() { tab = CREATE; }
    TitleSequence simulation() { return sequence; }
    int layerIndex() { return layer; }
    void layerIndex(int index) { layer = Math.max(0, Math.min(index, draft().style().layers.size() - 1)); }
    void restored(int index) {
        sequence = null;
        layerIndex(index);
        rule = Math.max(0, Math.min(rule, project().rules.size() - 1));
    }
    boolean legacy() { return !panel.editingComponent() && project().legacyLayout; }
    boolean simulating() { return sequence != null; }
    private boolean followsRule() { return tab == SIMULATE || tab == CROSSING; }
    void now(long value) {
        now = value;
        if (sequence != null && !sequence.active()) sequence = null;
    }

    void liveContext(TitleContext context) {
        live = context;
        if (context != null && panel.useLive()) selectMatch();
    }

    TitleContext context() {
        if (panel.useLive() && live != null) return live;
        if (sample == null) sample = TitleSamples.create(translate, sampleLevel, kind, titleStyle,
                manualSample ? previewName : null, previewSubtitle);
        return sample;
    }

    // 连续试播只由“模拟进入”追加；预览重绘、改样本和拖动播放头均不产生触发。
    List<TitleSequence.Frame> frames(long elapsedMs) {
        if (sequence != null) return sequence.frames(now);
        Style source = panel.editingComponent() ? draft().style() : project().effectiveStyle(draft().styleIndex());
        return TitleSequence.preview(source, context(), elapsedMs, project().legacyFont);
    }

    private void trigger() {
        if (sequence == null) sequence = new TitleSequence();
        TitleSound sound = panel.sound();
        sequence.trigger(project(), context(), visit, now, sound == null ? null
                : sound.prompt(project(), context(), visit, draft().soundEvent(), draft().pitch()));
        panel.still();
    }

    void stop() {
        sequence = null;
        panel.still();
    }

    private int match() { return project().match(context(), visit); }
    private int assigned(int index) { return index < 0 ? 0 : project().rules.get(index).style; }
    String styleName(int index) { return index == 0 ? t("default") : t("preset") + " " + index; }
    private String matchLabel() {
        int index = match();
        return t("matched") + " " + (index < 0 ? "" : t("rule") + " " + (index + 1) + " > ") + styleName(assigned(index));
    }
    String suffix() { return project().styles.size() == 1 ? "" : "  /  " + styleName(draft().styleIndex()); }

    private void selectMatch() {
        int index = match();
        rule = Math.max(0, index);
        selectStyle(assigned(index));
    }

    void selectStyle(int index) {
        if (index != draft().styleIndex()) panel.clearPreviewRange();
        draft().selectStyle(index);
        layer = 0;
        panel.still();
    }

    void openLayers() {
        selectMatch();
        tab = LAYERS;
    }

    void openAudio() {
        if (simulating()) stop();
        panel.workspace.sync(tab == LAYERS);
        tab = AUDIO;
    }

    void openProperties(int page) {
        if (simulating()) stop();
        tab = CREATE;
        panel.workspace.sync(true);
        if (panel.workspace.layer() == null && !draft().style().layers.isEmpty())
            panel.workspace.select(draft().style().layers.get(layer), false);
        panel.workspace.showProperties(page);
    }

    // 独立编辑同一套样式时保留暂停位置，方便比较不同内容在同一刻的效果。
    void sourceChanged() { if (followsRule()) selectMatch(); }

    private void sample(int level, Kind value) {
        manualSample = false;
        refreshSample(level, value);
    }

    private void refreshSample(int level, Kind value) {
        panel.sampleSource();
        sample = null;
        sampleLevel = level;
        if (level == 0) manualSample = false;
        kind = value;
        sourceChanged();
    }

    void tabs(Canvas c, int x, int y, int w) {
        panel.helpButton(c, x + w - 16, y);
        int count = panel.canPaint() ? TABS.length : TABS.length - 1;
        int space = w - 17, desired = 0, left = x;
        int[] sizes = new int[count];
        for (int i = 0; i < count; i++) {
            sizes[i] = c.width(t(TABS[i])) + 6;
            desired += sizes[i];
        }
        // 先给短标签让出完整文字，剩余空间由较长的标签共享，避免每个标签都变成省略号。
        int cap = space / count;
        if (space < desired) {
            int available = space, large = count;
            for (int i = 0; i < count; i++) if (sizes[i] < cap) { available -= sizes[i]; large--; }
            cap = available / Math.max(1, large);
        }
        for (int i = 0; i < count; i++) {
            final int page = i;
            int slot = space >= desired ? sizes[i] + (space - desired) * (i + 1) / count
                    - (space - desired) * i / count : Math.min(cap, sizes[i]);
            if (i == count - 1) slot = x + space - left;
            Cell cell = new Cell(c, left, y, slot - 1, 16);
            left += slot;
            cell.button("tab_" + TABS[i], t(TABS[i]), tab == i, () -> {
                if ("paint".equals(TABS[page])) {
                    panel.workspace.sync(tab == LAYERS);
                    panel.paint(null, false);
                    return;
                }
                if (creating()) layerIndex(panel.workspace.index());
                boolean fromLayers = tab == LAYERS;
                tab = page;
                inspectMatch = false;
                if (creating()) panel.workspace.sync(fromLayers);
                if (followsRule()) selectMatch();
                else if (simulating()) stop();
                if (tab == RULES && !project().rules.isEmpty()) selectRule(rule);
            });
        }
    }

    void restore(Canvas c, int x, int y, int w, int h) {
        panel.option(c, "restore", t("restore"), x, y, w, h, true, () -> {
            project().legacyLayout = false;
            panel.still();
        });
    }

    int detailsHeight(int h) {
        if (tab != LAYERS || legacy()) return 36;
        int count = Math.min(draft().style().layers.size(), Math.max(1, (h - 64) / 22));
        return 22 + count * 13;
    }

    // 只绘制当前选择附近的图层，超出的小窗口仍可逐层检查来源、取值和动效。
    void details(Canvas c, int x, int y, int w, int h) {
        if (tab == SIMULATE && !simulating()) {
            panel.option(c, "match_details", matchLabel() + " · " + t("match_details"), x, y, w, 16,
                    inspectMatch, () -> { inspectMatch = !inspectMatch; inspected = 0; });
        } else panel.label(c, matchLabel(), x + 4, y + 4, w - 8, ACCENT);
        if (legacy() && !simulating()) {
            restore(c, x, y + 17, w, 17);
        } else if (tab == LAYERS) {
            List<Layer> layers = draft().style().layers;
            int visible = (h - 22) / 13;
            int first = Math.max(0, Math.min(layer - visible / 2, layers.size() - visible));
            for (int i = first; i < Math.min(layers.size(), first + visible); i++) {
                Layer item = layers.get(i);
                String source = t(SOURCES[item.source.ordinal()]).replace("%s", Integer.toString(item.n));
                if (!item.label.isEmpty()) source = item.label + " · " + source;
                String value = context().value(item);
                if (item.source == Source.IMAGE) value = dimensions(item);
                else if (item.source == Source.COMPONENT) value = source;
                else if (value == null || value.isEmpty()) {
                    value = item.source == Source.SUBTITLE ? t("no_sub") : item.source == Source.TEXT ? "—" : t("missing");
                }
                String line = (i + 1) + "  " + source + " · " + t(MOTIONS[item.motion.ordinal()]) + " > " + value.replace('\n', ' ');
                final int selected = i;
                panel.option(c, "select_layer_" + i, line, x, y + 18 + (i - first) * 13, w, 12,
                        layer == i, () -> layer = selected);
            }
        } else {
            String label = level(context().level()) + "  /  " + t(VISITS[visit.ordinal()]);
            if (simulating()) label += "  /  " + t(MODES[project().mode.ordinal()]);
            panel.label(c, label, x + 4, y + 19, w - 8, MUTED);
        }
    }

    void properties(Canvas c, int x, int y, int w, int h) {
        c.box(x, y, x + w, y + h, 0xff1b2839);
        int row = Math.min(31, (h - 4) / 7);
        Cell body = new Cell(c, x + 3, y + (h - row * 7) / 2, w - 6, row * 7);
        switch (tab) {
            case RULES: rules(body); break;
            case LAYERS: layers(body); break;
            case SIMULATE: simulate(body); break;
            case CROSSING: crossing(body); break;
        }
    }

    private String level(int level) {
        if (level < 0) return t("any");
        return level == 0 ? t("dimension") + " 0.5" : t("level") + " " + level;
    }

    private void selectRule(int index) {
        rule = index;
        selectStyle(assigned(index));
    }

    // 新规则置顶并复制当前样式，随后改动图层或时长不会连带修改原方案。
    private void addRule() {
        Rule next = new Rule();
        next.level = context().level();
        next.style = draft().styleIndex();
        if (project().styles.size() < TitleProject.MAX_STYLES) {
            next.style = project().styles.size();
            project().styles.add(draft().style().copy());
        }
        project().rules.add(0, next);
        selectRule(0);
    }

    private void rules(Cell body) {
        List<Rule> rules = project().rules;
        if (rules.size() < TitleProject.MAX_RULES) {
            body.row(0).left().button("add_rule", "+ " + t("add_rule"), this::addRule);
        }
        if (rules.isEmpty()) {
            body.row(1).label(t("default") + " · " + t("any"));
            return;
        }
        body.row(0).right().button("delete_rule", t("remove"), () -> {
            rules.remove(rule);
            if (rules.isEmpty()) selectMatch();
            else selectRule(Math.min(rule, rules.size() - 1));
        });
        Rule target = rules.get(rule);
        body.row(1).choose("rule", t("rule") + " " + (rule + 1) + " / " + rules.size(),
                delta -> selectRule(wrap(rule + delta, rules.size())));
        body.row(2).left().label(t("priority") + " " + (rule + 1));
        move(body.row(2).right(), "rule", rules, rule, index -> rule = index);
        body.row(3).left().number("rule_level", level(target.level), target.level, -1, Integer.MAX_VALUE, n -> target.level = n);
        body.row(3).part(2, 3, 4).button("any_level", t("any"), target.level == -1, () -> target.level = -1);
        body.row(3).part(3, 4, 4).button("dimension_level", t("dimension"), target.level == 0, () -> target.level = 0);
        body.row(4).button("visit", t("visit") + " · " + t(VISITS[target.visit.ordinal()]),
                () -> target.visit = Visit.values()[(target.visit.ordinal() + 1) % VISITS.length]);
        body.row(5).left().button("subtitle_filter", t("sub") + " · " + t(FILTERS[target.subtitle.ordinal()]),
                () -> target.subtitle = next(target.subtitle));
        body.row(5).right().button("surface_filter", t("surface") + " · " + t(FILTERS[target.surface.ordinal()]),
                () -> target.surface = next(target.surface));
        body.row(6).choose("assign", t("assign") + " > " + styleName(target.style), delta -> {
            target.style = wrap(target.style + delta, project().styles.size());
            selectStyle(target.style);
        });
    }

    private static Filter next(Filter value) { return Filter.values()[(value.ordinal() + 1) % FILTERS.length]; }
    private static int wrap(int value, int count) { return Math.floorMod(value, count); }

    private void move(Cell cell, String id, List<?> items, int index, IntConsumer select) {
        if (index > 0) cell.left().button(id + "_up", "↑", () -> {
            Collections.swap(items, index, index - 1);
            select.accept(index - 1);
        });
        if (index + 1 < items.size()) cell.right().button(id + "_down", "↓", () -> {
            Collections.swap(items, index, index + 1);
            select.accept(index + 1);
        });
    }

    private static boolean usesN(Layer item) { return item.source == Source.UP || item.source == Source.LEVEL; }

    private void layers(Cell body) {
        List<Style> styles = project().styles;
        int selected = draft().styleIndex();
        body.row(0).left().choose("style", styleName(selected), delta -> selectStyle(wrap(selected + delta, styles.size())));
        if (styles.size() < TitleProject.MAX_STYLES) {
            body.row(0).part(2, 3, 4).button("copy_style", t("copy"), () -> {
                styles.add(draft().style().copy());
                selectStyle(styles.size() - 1);
            });
        }
        if (selected > 0) body.row(0).part(3, 4, 4).button("delete_style", t("delete_style"), () -> {
            panel.clearPreviewRange();
            project().removeStyle(selected);
            selectStyle(0);
        });
        if (legacy()) {
            body.row(3).label(t("disabled"));
            return;
        }
        List<Layer> layers = draft().style().layers;
        if (layers.size() < TitleProject.MAX_LAYERS) {
            body.row(1).part(2, 3, 4).button("add_layer", "+ " + t("add_layer"), () -> {
                layers.add(new Layer(Source.UP));
                layer = layers.size() - 1;
            });
        }
        if (layers.isEmpty()) return;
        Layer target = layers.get(layer);
        if (target.locked) {
            body.row(2).button("unlock", t("lock") + " ×", () -> target.locked = false);
            return;
        }
        body.row(1).left().choose("layer", t("layer") + " " + (layer + 1) + "/" + layers.size(),
                delta -> layer = wrap(layer + delta, layers.size()));
        body.row(1).part(3, 4, 4).button("delete_layer", t("remove"), () -> {
            layers.remove(layer);
            TitleFormat.detach(layers);
            layer = Math.max(0, Math.min(layer, layers.size() - 1));
        });
        binding(target, body.row(2).part(0, 3, 4), body.row(3));
        move(body.row(2).part(3, 4, 4), "layer", layers, layer, index -> {
            layer = index;
            TitleFormat.detach(layers);
        });
        transform(body, target);
    }

    void field(Canvas c, String id, String label, String original, int x, int y, int w, int h, Consumer<String> update) {
        new Cell(c, x, y, w, h).field(id, label, original, update);
    }

    // 点击或 Tab 获得焦点时才保存时钟。同帧连续修改两端时，后一个输入框能看到前一次确认的结果。
    void clipField(Canvas c, String id, String label, int x, int y, int w, int h, TitleTimeline.Clip clip,
                   Supplier<String> value, Consumer<String> update) {
        new Cell(c, x, y, w, h).field(id, label, () -> {
            TitleTimeline.Clip before = new TitleTimeline.Clip();
            before.restore(clip);
            String original = value.get();
            return createInput(id, original, raw -> {
                clip.restore(before);
                if (!raw.equals(original)) update.accept(raw);
            });
        });
    }

    void number(Canvas c, String id, String label, String original, int x, int y, int w, int h,
                float step, float min, float max, Consumer<String> update) {
        Supplier<TitleInput> open = () -> {
            TitleInput field = createInput(id, confirmed.getOrDefault(id, original), update);
            field.numeric(step, min, max);
            return field;
        };
        fields.add(new Field(id, fieldGroup, open));
        if (focused(id)) panel.editBox(c, input, x, y, w, h);
        else panel.option(c, id, label, x, y, w, h, false, () -> {
            TitleInput active = input = open.get();
            int origin = panel.workspace.mouseX;
            panel.workspace.drag((px, py) -> {
                if (input == active) active.drag(px - origin, panel.workspace.shift);
            });
        });
        TitleWorkspace work = panel.workspace;
        if (work.mouseX >= x && work.mouseX < x + w && work.mouseY >= y && work.mouseY < y + h)
            work.hint(label + "   ↔  ↑↓  ·  Shift ×10");
    }

    void endDrag() {
        if (editing() && input.dragged()) endEdit();
    }

    void content(Canvas c, int x, int y, int w, int h, Layer target) {
        Cell body = new Cell(c, x, y, w, h);
        binding(target, body.row(0), body.row(1));
        String value = context().value(target);
        if (target.art != null) body.row(2).button("edit_art", t("paint") + " · " + dimensions(target),
                () -> panel.paint(null, true));
        else body.row(2).label(value == null ? t(target.source == Source.SUBTITLE ? "no_sub" : "missing") : value.replace('\n', ' '));
        color(target, body.row(3));
        body.row(4).button("decoration", t("underline"), target.decoration, () -> target.decoration = !target.decoration);
        body.row(5).named(t("motion")).choose("motion", t(MOTIONS[target.motion.ordinal()]),
                delta -> target.motion = Motion.values()[wrap(target.motion.ordinal() + delta, MOTIONS.length)]);
        body.row(6).button("floating", t(target.floating ? "floating" : "flow"), () -> target.floating = !target.floating);
    }

    private String dimensions(Layer layer) {
        return layer.art == null ? "—" : layer.art.width + " × " + layer.art.height;
    }

    private void binding(Layer target, Cell source, Cell valueRow) {
        if (target.source == Source.COMPONENT) {
            source.label(t("component_number").replace("%s", String.valueOf(target.n)));
            valueRow.button("component_open", t("edit_component"), () -> {
                panel.workspace.sync(tab == LAYERS);
                panel.openComponent(target.n - 1);
            });
            return;
        }
        int count = target.art == null ? Source.IMAGE.ordinal() : Source.COMPONENT.ordinal();
        source.named(t("binding")).choose("layer_source", t(SOURCES[target.source.ordinal()]).replace("%s", "N"),
                delta -> {
                    target.source = Source.values()[wrap(target.source.ordinal() + delta, count)];
                    if (target.source == Source.IMAGE) target.format.backdrop.glyphCrop = false;
                    else target.format.backdrop.union = target.format.backdrop.nineSlice = false;
                    if (target.source != Source.IMAGE && target.format.fit == TitleFormat.Fit.MATCH_WIDTH)
                        target.format.fit = TitleFormat.Fit.AUTO;
                });
        if (target.source == Source.IMAGE) {
            valueRow.button("image_edit", t("paint") + " · " + dimensions(target), () -> {
                // 图层页的选择可独立于画布改变，进入原稿前对齐主图层。
                panel.workspace.sync(tab == LAYERS);
                panel.paint(null, true);
            });
        } else if (target.source == Source.TEXT) {
            valueRow.field("fixed", target.text.isEmpty() ? t("text") : target.text, target.text, value -> fixed(target, value));
        } else if (target.source != Source.SUBTITLE && target.source != Source.DIMENSION) {
            if (usesN(target)) valueRow.left().number("layer_n", "N " + target.n, target.n, 1, Integer.MAX_VALUE, n -> target.n = n);
            valueRow.right().button("real", t(target.real ? "real" : "display"), () -> target.real = !target.real);
        }
    }

    private void transform(Cell body, Layer target) {
        body.row(4).left().number("x", "X " + target.x, target.x, -4096, 4096, n -> target.x = n);
        body.row(4).right().number("y", "Y " + target.y, target.y, -4096, 4096, n -> target.y = n);
        Cell scale = body.row(5).left();
        String factor = Float.toString(target.scale);
        scale.arrows("scale", "-", "+", delta -> target.scale = Math.max(1, Math.min(100, Math.round(target.scale * 10) + delta)) / 10f)
                .field("scale", t("scale") + " " + factor, factor, value -> {
                    float n = new BigDecimal(value).floatValue();
                    if (n < 0.1f || n > 10f) throw new IllegalArgumentException();
                    target.scale = n;
                });
        if (target.source != Source.COMPONENT) color(target, body.row(5).right());
        body.row(6).part(0, 2, 3).named(t("motion")).choose("motion", t(MOTIONS[target.motion.ordinal()]),
                delta -> target.motion = Motion.values()[wrap(target.motion.ordinal() + delta, MOTIONS.length)]);
        if (target.source != Source.COMPONENT) body.row(6).part(2, 3, 3).button("decoration", t("underline"), target.decoration, () -> target.decoration = !target.decoration);
    }

    int displayColor(Layer target) {
        if (target.color != null) return TitleColor.display(target.color);
        List<TitleContext.Part> parts = context().parts(target);
        return parts.isEmpty() ? -1 : TitleColor.display(parts.get(0).color);
    }

    private void color(Layer target, Cell colorField) {
        String color = target.color == null ? "" : target.color;
        if (!color.isEmpty()) {
            colorField.part(4, 5, 5).button("clear_color", "×", () -> target.color = null);
            colorField = colorField.part(0, 4, 5);
        }
        if (creating() && panel.workspace.clip() != null) {
            boolean keyed = panel.workspace.tracks.keyed(TitleAnimation.Property.COLOR);
            colorField.part(colorField.w - 18, colorField.w, colorField.w).button("key_color", keyed ? "◆" : "◇",
                    keyed, () -> panel.workspace.keyframe(TitleAnimation.Property.COLOR));
            colorField = colorField.part(0, colorField.w - 18, colorField.w);
        }
        int rgb = displayColor(target);
        int chip = Math.max(10, Math.min(20, colorField.w / 6));
        boolean animated = creating() && panel.workspace.tracks.keys.swatch(colorField.canvas, TitleAnimation.Property.COLOR,
                "color", colorField.x, colorField.y, chip, colorField.h);
        if (!animated) panel.colors.swatch(colorField.canvas, "color", t("color"), colorField.x, colorField.y, chip,
                colorField.h, rgb, false, value -> target.color = TitleColor.hex(value, false),
                () -> target.color = color.isEmpty() ? null : color);
        colorField.part(chip + 2, colorField.w, colorField.w).field("color",
                t(animated ? "default" : "color") + " " + (color.isEmpty() ? t("inherit") : color), color, value ->
                        target.color = value.isEmpty() ? null : TitleColor.hex(TitleColor.parse(value, false), false));
    }

    private void simulate(Cell body) {
        if (inspectMatch) {
            matchDetails(body);
            return;
        }
        String sampleLabel = (panel.useLive() ? t("example") + " · " : "") + level(sampleLevel);
        body.row(0).left().number("sample_level", sampleLabel, sampleLevel, 0, Integer.MAX_VALUE, n -> refreshSample(n, kind));
        body.row(0).part(2, 3, 4).button("edit_sample", t("edit_sample"), manualSample, () -> {
            if (simulating()) stop();
            if (previewName == null) previewName = t("sample_4");
            manualSample = !manualSample;
            refreshSample(sampleLevel == 0 ? 4 : sampleLevel, kind);
        });
        body.row(0).part(3, 4, 4).button("sample_dimension", t("dimension"), !panel.useLive() && sampleLevel == 0, () -> sample(0, kind));
        body.row(1).left().button("first", t("first"), visit == Visit.FIRST, () -> { visit = Visit.FIRST; selectMatch(); });
        body.row(1).right().button("repeat", t("repeat"), visit == Visit.RETURN, () -> { visit = Visit.RETURN; selectMatch(); });
        if (manualSample) customSample(body);
        else for (Kind option : Kind.values()) {
            int i = option.ordinal();
            body.row(2 + i / 4).part(i % 4, i % 4 + 1, 4).button("sample_" + SAMPLES[i], t(SAMPLES[i]),
                    !panel.useLive() && sampleLevel > 0 && kind == option,
                    () -> sample(sampleLevel == 0 ? 4 : sampleLevel, option));
        }
        body.row(6).button("trigger", t("trigger") + " > " + styleName(assigned(match())), this::trigger);
    }

    // 显示实际命中条件和本机取值；浏览其他层不改变正在编辑的层或触发分配。
    private void matchDetails(Cell body) {
        int index = match();
        Rule hit = index < 0 ? new Rule() : project().rules.get(index);
        Style style = project().effectiveStyle(assigned(index));
        body.row(0).label(matchLabel());
        body.row(1).label(level(hit.level) + " · " + t("visit") + " " + t(VISITS[hit.visit.ordinal()])
                + " → " + level(context().level()) + " · " + t(VISITS[visit.ordinal()]));
        body.row(2).left().label(t("sub") + " " + t(FILTERS[hit.subtitle.ordinal()]) + " → "
                + t(context().hasSubtitle() ? "yes" : "no"));
        body.row(2).right().label(t("surface") + " " + t(FILTERS[hit.surface.ordinal()]) + " → "
                + t(context().hasSurface() ? "yes" : "no"));
        int count = style.layers.size();
        if (count > 0) {
            inspected = Math.min(inspected, count - 1);
            Layer item = style.layers.get(inspected);
            String binding = t(SOURCES[item.source.ordinal()]).replace("%s", Integer.toString(item.n));
            body.row(3).choose("inspect_layer", (inspected + 1) + "/" + count + " · " + binding,
                    delta -> inspected = wrap(inspected + delta, count));
            String value = item.source == Source.IMAGE ? dimensions(item)
                    : item.source == Source.COMPONENT ? binding : context().value(item);
            String reason = "";
            for (Layer node = item; node != null; node = TitleFormat.parent(style.layers, node)) {
                if (node.hidden) reason = t("hide");
                else if (!style.visible(node)) reason = t("solo");
                else if (node.clips.isEmpty()) reason = t("no_clip");
                else if (node.source == Source.IMAGE && node.art == null) reason = t("asset_missing");
                else if (node.source == Source.COMPONENT && node.absent) reason = t("missing");
                else if (node.source != Source.IMAGE && node.source != Source.COMPONENT && context().parts(node).isEmpty())
                    reason = node.source == Source.SUBTITLE ? t("no_sub") : node.source == Source.TEXT ? "—" : t("missing");
                if (!reason.isEmpty()) {
                    if (node != item) reason = t("relative") + " " + (style.layers.indexOf(node) + 1) + " · " + reason;
                    break;
                }
            }
            body.row(4).label(value == null || value.isEmpty() ? "—" : value.replace('\n', ' '));
            body.row(5).label((reason.isEmpty() ? "" : reason + " · ") + t("motion") + " " + t(MOTIONS[item.motion.ordinal()]));
        } else body.row(3).label(t("layer") + " 0");
        body.row(6).button("match_back", t("project_back"), () -> inspectMatch = false);
    }

    // 自填内容只归模拟器持有，切换图层来源或保存组件时无法将它带入固定文字。
    private void customSample(Cell body) {
        body.row(2).label(t("preview_only"));
        body.row(3).field("preview_name", t("main") + " · " + previewName, previewName, value -> {
            validateText(value);
            previewName = value;
            refreshSample(sampleLevel, kind);
        });
        body.row(4).part(0, 4, 5).field("preview_subtitle", t("sub") + " · " + previewSubtitle, previewSubtitle, value -> {
            validateText(value);
            previewSubtitle = value;
            refreshSample(sampleLevel, kind);
        });
        body.row(4).part(4, 5, 5).button("empty_preview_subtitle", "×", () -> {
            previewSubtitle = "";
            refreshSample(sampleLevel, kind);
        });
        body.row(5).button("preset_samples", "< " + t("example"), () -> sample(sampleLevel, kind));
    }

    private String sampleName() { return t(manualSample ? "edit_sample" : SAMPLES[kind.ordinal()]); }

    // 创作页在同一播放头位置切换示例，保持正在编辑的样式与图层选择。
    void chooseSample(Canvas c, int x, int y, int w, int h) {
        new Cell(c, x, y, w, h).choose("sample_cycle", panel.useLive() ? t("live") : sampleName(),
                delta -> sample(sampleLevel == 0 ? 4 : sampleLevel, Kind.values()[wrap(kind.ordinal() + delta, SAMPLES.length)]));
    }

    private void crossing(Cell body) {
        TitleProject p = project();
        for (Mode mode : Mode.values()) {
            int i = mode.ordinal();
            body.row(i / 2).part(i % 2, i % 2 + 1, 2).button("mode_" + MODES[i], t(MODES[i]), p.mode == mode,
                    () -> { p.mode = mode; stop(); });
        }
        if (p.mode == Mode.TEXT) body.row(3).label(t("text_fallback"));
        if (p.mode == Mode.CROSSFADE) {
            body.row(3).number("overlap", t("overlap") + " " + p.overlapMs + " ms", p.overlapMs, 0, 10000, n -> p.overlapMs = n);
        }
        if (p.mode == Mode.QUEUE || p.mode == Mode.PARALLEL) {
            body.row(3).number("limit", t("limit") + " " + p.limit, p.limit, 1, 12, n -> p.limit = n);
        }
        if (p.mode == Mode.PARALLEL) {
            body.row(2).right().button("columns", t(p.columns ? "columns" : "rows"), () -> p.columns = !p.columns);
            body.row(4).number("gap", t("gap") + " " + p.gap, p.gap, 0, 100, n -> p.gap = n);
        }
        body.row(5).choose("example", sampleName(), delta -> sample(sampleLevel,
                Kind.values()[wrap(kind.ordinal() + delta, SAMPLES.length)]));
        body.row(6).button("trigger", t("trigger") + " > " + styleName(assigned(match())), this::trigger);
    }

    // 在同一个矩形内按比例划分按钮，低分辨率下仍使用同一套命中区域。
    private final class Cell {
        final Canvas canvas;
        final int x, y, w, h;
        Cell(Canvas canvas, int x, int y, int w, int h) {
            this.canvas = canvas;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }
        Cell row(int i) { return new Cell(canvas, x, y + i * h / 7, w, h / 7 - 2); }
        Cell left() { return part(0, 1, 2); }
        Cell right() { return part(1, 2, 2); }
        Cell part(int from, int to, int total) {
            int l = x + w * from / total, r = x + w * to / total;
            return new Cell(canvas, l, y, r - l - (to == total ? 0 : 2), h);
        }
        void label(String text) { panel.label(canvas, text, x + 3, y + (h - 8) / 2, w - 6, MUTED); }
        Cell named(String text) {
            int used = canvas.width(text) + 8;
            if (w - used < 86) return this;
            new Cell(canvas, x, y, used, h).label(text);
            return new Cell(canvas, x + used, y, w - used, h);
        }
        void button(String id, String text, Runnable action) { button(id, text, false, action); }
        void button(String id, String text, boolean selected, Runnable action) {
            panel.option(canvas, id, text, x, y, w, h, selected, action);
        }
        Cell arrows(String id, String prev, String next, IntConsumer action) {
            int step = Math.min(20, w / 5);
            new Cell(canvas, x, y, step, h).button(id + "-", prev, () -> action.accept(-1));
            new Cell(canvas, x + w - step, y, step, h).button(id + "+", next, () -> action.accept(1));
            return new Cell(canvas, x + step + 1, y, w - step * 2 - 2, h);
        }
        void choose(String id, String value, IntConsumer action) {
            arrows(id, "<", ">", action).button(id, value, () -> action.accept(1));
        }
        void number(String id, String label, int value, int min, int max, IntConsumer action) {
            arrows(id, "-", "+", delta -> action.accept((int) Math.max(min, Math.min(max, (long) value + delta))))
                    .field(id, label, Integer.toString(value), raw -> {
                        int parsed = id.endsWith("_level") && "0.5".equals(raw) ? 0 : Integer.parseInt(raw);
                        if (parsed < min || parsed > max) throw new IllegalArgumentException();
                        action.accept(parsed);
                    });
        }
        void field(String id, String label, String original, Consumer<String> update) {
            field(id, label, () -> createInput(id, confirmed.getOrDefault(id, original), update));
        }
        void field(String id, String label, Supplier<TitleInput> open) {
            fields.add(new Field(id, fieldGroup, open));
            if (focused(id)) panel.editBox(canvas, input, x, y, w, h);
            else button(id, label, () -> input = open.get());
        }
    }

    private TitleInput createInput(String id, String original, Consumer<String> update) {
        int limit = id.startsWith("preview_") || id.equals("audio_search") ? 256
                : id.endsWith("fixed") ? 128 : id.equals("svg_name") ? 80 : 16;
        return new TitleInput(id, original, limit, update);
    }

    boolean editing() { return input != null; }
    void editFixed(Layer target) { input = createInput("fixed", target.text, value -> fixed(target, value)); }

    private static void fixed(Layer target, String value) {
        validateText(value);
        target.text = value;
    }

    private static void validateText(String value) {
        // 旧版逐个 char 交付输入，不把尚未到齐的代理对保存为乱码。
        for (int i = 0; i < value.length();) {
            int cp = value.codePointAt(i);
            if (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE) throw new IllegalArgumentException();
            i += Character.charCount(cp);
        }
    }
    boolean focused(String id) { return input != null && input.id.equals(id); }
    boolean invalid() { return editing() && input.invalid; }
    void endEdit() { input = null; }
    boolean key(int key, boolean ctrl, boolean shift) {
        if (input.key(panel, key, ctrl, shift)) return true;
        if (key == 256) {
            input.cancel();
            endEdit();
        } else if (key == 257 || key == 335) {
            if (!invalid()) endEdit();
        } else return false;
        return true;
    }

    boolean type(int cp) { return input.type(cp); }
}
