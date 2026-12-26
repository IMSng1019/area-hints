package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Effect;
import areahint.titleeditor.TitleAnimation.Kind;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleTimeline.Clip;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 属性抽屉和宽屏工具栏共用页面。控件绑定当前草稿，不把预览文字写入组件。 */
final class TitleInspector {
    private static final String[] PAGES = {"transform", "content", "clip", "effects", "component", "arrange", "view",
            "units", "typography", "appearance", "relative", "visual"};
    private static final String[] ALIGN = {"left", "center", "right", "distribute_x", "top", "middle", "bottom", "distribute_y"};
    static final int CONTENT = 1, UNITS = 7, TYPOGRAPHY = 8, APPEARANCE = 9, RELATIVE = 10, VISUAL = 11;
    private final TitleWorkspace work;
    private final TitleTextInspector text;
    int page;
    private boolean menu;
    boolean closeMenu() {
        boolean open = menu;
        menu = false;
        return open;
    }
    private int effect, kind, component, motion;
    private int x, y, width, row;
    private Canvas c;

    TitleInspector(TitleWorkspace work) {
        this.work = work;
        text = new TitleTextInspector(work);
    }
    private String t(String key) { return work.t(key); }

    private boolean image() { return work.layer() != null && work.layer().source == TitleProject.Source.IMAGE; }
    private boolean instance() { return work.layer() != null && work.layer().source == TitleProject.Source.COMPONENT; }
    private boolean available(int id) {
        if (instance()) return id < UNITS || id == RELATIVE;
        return !image() || id != UNITS && id != APPEARANCE;
    }
    private String label(int id) {
        if (image() && id == CONTENT) return t("image");
        if (instance() && id == CONTENT) return t("component_instance");
        return t(PAGES[id]);
    }

    private void step(int delta) {
        menu = false;
        do { page = Math.floorMod(page + delta, PAGES.length); } while (!available(page));
    }

    void rail(Canvas canvas, int left, int top, int w, int h) {
        int step = Math.min(28, h / (PAGES.length - (instance() ? 4 : image() ? 2 : 0))), row = 0;
        for (int i = 0; i < PAGES.length; i++) {
            if (!available(i)) continue;
            final int next = i;
            work.button(canvas, "show_" + PAGES[i], label(i), left, top + row++ * step, w, step - (step < 14 ? 1 : 2),
                    page == i, () -> work.showProperties(next));
        }
    }

    void draw(Canvas canvas, int left, int top, int w, int h) {
        c = canvas;
        c.box(left, top, left + w, top + h, 0xff182638);
        x = left + 2;
        width = w - 4;
        int title = Math.min(20, h / 8);
        if (!available(page)) page = CONTENT;
        work.panel.wheel("inspector", x, top, width, title, delta -> step(-Integer.signum(delta)));
        work.button(c, "prop_prev", "<", x, top, 16, title, false,
                () -> step(-1));
        work.button(c, "prop_next", ">", x + width - 16, top, 16, title, false,
                () -> step(1));
        Layer layer = work.layer();
        String label = label(page) + (layer == null ? "" : " · " + (work.index() + 1));
        work.button(c, "prop_page", label, x + 17, top, width - 34, title, true, () -> menu = !menu);
        if (work.mouseX >= x + 17 && work.mouseX < x + width - 17 && work.mouseY >= top && work.mouseY < top + title)
            work.hint(label + " · " + t("properties") + " ▾");
        y = top + title + 2;
        int space = Math.min(182, h - title - 2);
        row = space / 7;
        if (menu) {
            int item = 0;
            for (int i = 0; i < PAGES.length; i++) {
                if (!available(i)) continue;
                int target = i, column = item % 2, leftEdge = x + column * width / 2;
                work.button(c, "jump_" + PAGES[i], label(i), leftEdge, y + item / 2 * row, width / 2 - 1,
                        row - 1, page == i, () -> work.showProperties(target));
                item++;
            }
        } else if (page == 6) view();
        else if (page == 4) library();
        else if (layer == null) work.panel.label(c, t("select") + " · " + t("layer"), x + 4, y + 4, width - 8, MUTED);
        else if (layer.locked) button(0, "unlock", t("lock") + " ×", true, () -> layer.locked = false);
        else switch (page) {
            case 0: transform(layer); break;
            case CONTENT:
                if (instance()) linkTools(layer);
                else if (image()) imageTools(layer);
                else work.studio.content(c, x, y, width, space, layer);
                break;
            case 2: work.tracks.clipProperties(c, x, y, width, space); break;
            case 3: effects(); break;
            case 5: arrange(); break;
            default: text.draw(page, layer, c, x, y, width, row);
        }
        c = null;
    }

    private void fork() {
        if (TitleComponents.fork(work.project(), work.layer())) component = work.layer().n - 1;
        else work.panel.componentFailure("limit");
    }

    private void linkTools(Layer layer) {
        labelLine(0, work.t("component_number").replace("%s", String.valueOf(layer.n)));
        button(1, "component_open", t("edit_component"), false, () -> work.panel.openComponent(layer.n - 1));
        button(2, "component_fork", t("fork_component"), false, this::fork);
        button(3, "component_library", t("component"), false, () -> {
            component = layer.n - 1;
            work.showProperties(4);
        });
        if (work.project().components.size() > 1)
            button(4, "component_replace", t("component_replace") + " · " + layer.n + " >", false, () -> {
                int previous = layer.n;
                // 跳过会形成循环的目标，仍可继续选择排在其后的合法源。
                for (int i = 1; i < work.project().components.size(); i++) {
                    layer.n = (previous - 1 + i) % work.project().components.size() + 1;
                    if (TitleComponents.valid(work.project())) { component = layer.n - 1; return; }
                }
                layer.n = previous;
                work.panel.componentFailure("component_cycle");
            });
        button(5, "floating", t(layer.floating ? "floating" : "flow"), false, () -> layer.floating = !layer.floating);
        button(6, "component_time", t("clip"), false, () -> work.showProperties(2));
    }

    private void labelLine(int line, String text) {
        work.panel.label(c, text, x + 2, y + row * line + (row - 8) / 2, width - 4, ACCENT);
    }

    private void imageTools(Layer layer) {
        if (layer.art == null || !work.panel.canPaint()) return;
        part(0, 0, 2, "image_paint", t("paint") + " · " + layer.art.width + "×" + layer.art.height,
                () -> work.panel.paint(null, true));
        part(0, 1, 2, "image_vector", t("paint_vector"), () -> work.panel.paintTool("vector"));
        String[] tools = {"crop", "mirror", "mask"};
        for (int i = 0; i < tools.length; i++) {
            String tool = tools[i];
            button(i + 1, "image_" + tool, t("paint_" + tool), false, () -> work.panel.paintTool(tool));
        }
        button(4, "image_fit", t("fit_auto"), false, () -> work.showProperties(TYPOGRAPHY));
        button(5, "image_anchor", t("relative"), false, () -> work.showProperties(RELATIVE));
        button(6, "image_swap", t("swap_asset"), false, () -> work.panel.paint(null, false));
    }

    private void button(int i, String id, String label, boolean active, Runnable action) {
        work.button(c, id, label, x, y + row * i, width, row - 1, active, action);
    }

    private void part(int i, int column, int count, String id, String label, Runnable action) {
        work.button(c, id, label, x + width * column / count, y + row * i, width / count - 1, row - 1, false, action);
    }

    private void transform(Layer layer) {
        property(0, "x", "X", layer.x, -4096, 4096, Property.X, v -> layer.x = Math.round(v));
        property(1, "y", "Y", layer.y, -4096, 4096, Property.Y, v -> layer.y = Math.round(v));
        property(2, "scale", t("scale"), layer.scale, .1f, 10, Property.SCALE, v -> layer.scale = v);
        property(3, "stretch", t("stretch"), layer.stretch, .1f, 10, null, v -> layer.stretch = v);
        property(4, "rotation", t("rotation") + " °", layer.rotation, -36000, 36000, Property.ROTATION, v -> layer.rotation = v);
        property(5, "opacity", t("opacity") + " %", layer.opacity * 100, 0, 100, Property.OPACITY, v -> layer.opacity = v / 100);
        button(6, "reset_transform", t("clear") + " · " + t("transform"), false, () -> {
            layer.x = layer.y = 0;
            layer.scale = layer.stretch = layer.opacity = 1;
            layer.rotation = 0;
        });
    }

    private void property(int i, String id, String name, float value, float min, float max,
                          Property channel, Consumer<Float> set) {
        int top = y + i * row, field = width;
        String raw = new BigDecimal(Float.toString(value)).stripTrailingZeros().toPlainString();
        if (channel != null && work.clip() != null) {
            field -= 19;
            boolean keyed = work.tracks.keyed(channel);
            work.button(c, "key_" + id, keyed ? "◆" : "◇", x + field + 1, top, 18, row - 1, keyed,
                    () -> work.keyframe(channel));
        }
        float step = channel == Property.SCALE || id.equals("stretch") ? .01f : 1;
        work.studio.number(c, "prop_" + id, name + "  " + raw, raw, x, top, field, row - 1, step, min, max, text -> {
            float number = new BigDecimal(text).floatValue();
            if (!(number >= min && number <= max)) throw new IllegalArgumentException();
            set.accept(number);
        });
    }

    private String kindName(Kind kind) { return t(kind.name().toLowerCase(Locale.ROOT)); }

    private void effects() {
        Clip clip = work.clip();
        if (clip == null) return;
        List<Effect> list = clip.animation.effects;
        Kind option = Kind.values()[kind];
        part(0, 0, 2, "kind", kindName(option), () -> kind = (kind + 1) % Kind.values().length);
        if (list.size() < TitleAnimation.MAX_EFFECTS) part(0, 1, 2, "add_effect", "+ " + t("effects"), () -> {
            effect = list.size();
            list.add(new Effect(option));
        });
        if (list.isEmpty()) return;
        effect = Math.min(effect, list.size() - 1);
        Effect active = list.get(effect);
        button(1, "effect", (effect + 1) + "/" + list.size() + "  " + kindName(active.kind), true,
                () -> effect = (effect + 1) % list.size());
        property(2, "amount", t("amount"), active.amount, -10, 10, null, n -> active.amount = n);
        button(3, "enable_effect", (active.enabled ? "+ " : "− ") + kindName(active.kind), active.enabled,
                () -> active.enabled = !active.enabled);
        if (effect > 0) part(4, 0, 3, "effect_up", "↑", () -> Collections.swap(list, effect, --effect));
        if (effect + 1 < list.size()) part(4, 1, 3, "effect_down", "↓", () -> Collections.swap(list, effect, ++effect));
        part(4, 2, 3, "delete_effect", t("remove"), () -> list.remove(active));
        for (int i = 0; i < 2 && i < list.size(); i++) {
            int index = (effect + i + 1) % list.size();
            if (index == effect) break;
            Effect item = list.get(index);
            button(5 + i, "effect_" + index, (index + 1) + "  " + kindName(item.kind), item.enabled, () -> effect = index);
        }
    }

    // 库中保存不可联动的深拷贝。应用动效替换当前片段的曲线和效果，不改变定时或内容。
    private void library() {
        TitleProject project = work.project();
        List<List<Layer>> components = project.components;
        List<TitleAnimation> motions = project.animations;
        component = Math.max(0, Math.min(component, components.size() - 1));
        motion = Math.max(0, Math.min(motion, motions.size() - 1));
        if (!work.selected.isEmpty() && components.size() < TitleProject.MAX_LIBRARY)
            button(0, "save_component", "+ " + t("save") + " · " + t("component"), false, () -> {
                component = components.size();
                components.add(work.copies());
            });
        if (!components.isEmpty()) {
            List<Layer> template = components.get(component);
            button(1, "component", t("component") + " " + (component + 1) + "/" + components.size()
                    + " · " + template.size(), true, () -> component = (component + 1) % components.size());
            if (template.size() + work.style().layers.size() <= TitleProject.MAX_LAYERS)
                part(2, 0, 3, "insert_component", t("insert"), () -> work.insert(template, true));
            if (!work.panel.editingComponent()) {
                if (!work.selected.isEmpty())
                    part(2, 1, 3, "update_component", t("update"), () -> components.set(component, work.copies()));
                part(2, 2, 3, "remove_component", t("remove"), () -> {
                    if (!TitleComponents.remove(project, component)) work.panel.componentFailure("component_in_use");
                    else work.shortcuts.clearLayerClipboard();
                });
            }
            if (work.style().layers.size() < TitleProject.MAX_LAYERS)
                part(3, 0, 3, "link_component", t("link_component"), () -> {
                    Layer instance = TitleComponents.instance(project, component);
                    work.style().layers.add(instance);
                    work.select(instance, false);
                });
            part(3, 1, 3, "edit_component", t("edit_component"), () -> work.panel.openComponent(component));
            if (instance() && !work.layer().locked)
                part(3, 2, 3, "fork_component", t("fork_component"), this::fork);
            if (work.panel.editingComponent() && instance() && !work.layer().locked)
                part(2, 1, 3, "component_replace", t("component_replace"), () -> work.layer().n = component + 1);
        } else c.box(x + 3, y + row * 3 + row / 2, x + width - 3, y + row * 3 + row / 2 + 1, 0xff486076);
        Clip clip = work.clip();
        if (clip != null && !clip.animation.empty() && motions.size() < TitleProject.MAX_LIBRARY)
            button(4, "save_motion", "+ " + t("save") + " · " + t("motion"), false, () -> {
                motion = motions.size();
                motions.add(clip.animation.copy());
            });
        if (!motions.isEmpty()) {
            button(5, "saved_motion", t("motion") + " " + (motion + 1) + "/" + motions.size(), true,
                    () -> motion = (motion + 1) % motions.size());
            if (clip != null && !work.layer().locked)
                part(6, 0, 2, "use_motion", t("apply"), () -> clip.animation = motions.get(motion).copy());
            part(6, 1, 2, "remove_motion", t("remove"), () -> motions.remove(motion));
        }
    }

    private void arrange() {
        for (int i = 0; i < ALIGN.length; i++) {
            final int action = i;
            part(i % 4, i / 4, 2, "align_" + ALIGN[i], t(ALIGN[i]), () -> work.canvas.align(action >= 4, action % 4));
        }
        button(5, "select_all", t("select_all") + "  Ctrl+A", false, () -> work.shortcut(65, false));
        button(6, "group_toggle", work.layer().group == 0 ? t("group") : t("ungroup"), false,
                () -> work.shortcut(71, work.layer().group != 0));
    }

    private void view() {
        TitleCanvas view = work.canvas;
        button(0, "guides", t("guides"), view.guides, () -> view.guides = !view.guides);
        button(1, "safe", t("safe"), view.safe, () -> view.safe = !view.safe);
        button(2, "background", t("background") + " · " + work.panel.scene.label(), false, work.panel.scene::open);
        part(3, 0, 3, "canvas_less", "−", () -> view.zoom(view.zoom / 2));
        part(3, 1, 3, "canvas_fit", new BigDecimal(Float.toString(view.zoom)).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros() + "×", () -> view.zoom(1));
        part(3, 2, 3, "canvas_more", "+", () -> view.zoom(view.zoom * 2));
        if (view.zoom > 1) button(4, "pan", work.panel.panLabel(), view.pan, () -> view.pan = !view.pan);
        work.studio.chooseSample(c, x, y + row * 5, width, row - 1);
        button(6, "restart", t("restart"), false, null);
    }
}
