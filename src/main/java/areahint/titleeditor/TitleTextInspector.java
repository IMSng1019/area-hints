package areahint.titleeditor;

import areahint.font.TitleFontStore;
import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleFormat.Anchor;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleTimeline.Clip;
import areahint.titleeditor.TitleUnits.Target;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 创作属性共用七行抽屉。单元动画跟随当前片段，字体、外观与相对定位跟随当前图层。 */
final class TitleTextInspector {
    private static final String[] SUBPAGES = {"range", "pace", "transform", "curve"};
    private static final String[] FIT = {"fit_auto", "shrink", "wrap", "manual", "match_width"};
    private static final String[] ALIGN = {"left", "center", "right"};
    private static final String[] ANCHORS = {"flow", "screen", "group", "layer"};
    private static final String[] ORDER = {"forward", "reverse", "outward", "inward", "random"};
    private static final String[] PACE = {"fixed_total", "fixed_interval", "adaptive"};
    private static final String[] TARGETS = {"off", "all_text", "character", "word", "line", "level"};
    private final TitleWorkspace work;
    private int section;
    private int imagePage, targetIndex;
    private Layer imageOwner;
    private Canvas canvas;
    private int x, top, width, row;

    TitleTextInspector(TitleWorkspace work) { this.work = work; }

    void draw(int page, Layer layer, Canvas c, int left, int y, int w, int step) {
        canvas = c;
        x = left;
        top = y;
        width = w;
        row = step;
        switch (page) {
            case TitleInspector.UNITS: units(work.clip()); break;
            case TitleInspector.TYPOGRAPHY: typography(layer, layer.format); break;
            case TitleInspector.APPEARANCE: appearance(layer, layer.format); break;
            case TitleInspector.RELATIVE: relative(layer, layer.format); break;
            case TitleInspector.VISUAL: visual(work.clip()); break;
        }
        canvas = null;
    }

    private String t(String key) { return work.t(key); }
    private int y(int i) { return top + i * row; }

    private void button(int i, String id, String text, boolean selected, Runnable action) {
        work.button(canvas, id, text, x, y(i), width, row - 1, selected, action);
    }

    private void part(int i, int column, int count, String id, String text, boolean active, Runnable action) {
        int l = x + column * width / count, r = x + (column + 1) * width / count;
        work.button(canvas, id, text, l, y(i), r - l - 1, row - 1, active, action);
    }

    private void label(int i, String text, int color) {
        work.panel.label(canvas, text, x + 2, y(i) + (row - 8) / 2, width - 4, color);
    }

    private void choose(int i, String id, String text, IntConsumer next) {
        int step = Math.min(19, width / 6);
        work.button(canvas, id + "-", "<", x, y(i), step, row - 1, false, () -> next.accept(-1));
        work.button(canvas, id, text, x + step + 1, y(i), width - step * 2 - 2, row - 1, false, () -> next.accept(1));
        work.button(canvas, id + "+", ">", x + width - step, y(i), step, row - 1, false, () -> next.accept(1));
    }

    private void integer(int i, String id, String name, int value, int min, int max, IntConsumer update) {
        integer(i, id, name, value, min, max, update, null);
    }

    private void integer(int i, String id, String name, int value, int min, int max, IntConsumer update, Property channel) {
        int field = width;
        if (channel != null && work.clip() != null) {
            field -= 19;
            boolean keyed = work.tracks.keyed(channel);
            work.button(canvas, "key_" + id, keyed ? "◆" : "◇", x + field + 1, y(i), 18, row - 1, keyed,
                    () -> work.keyframe(channel));
        }
        work.studio.number(canvas, id, name + "  " + value, Integer.toString(value), x, y(i), field, row - 1,
                1, min, max, text -> {
            int n = Integer.parseInt(text);
            if (n < min || n > max) throw new IllegalArgumentException();
            update.accept(n);
        });
    }

    private void number(int i, String id, String name, float value, float min, float max, Consumer<Float> update) {
        String raw = new BigDecimal(Float.toString(value)).stripTrailingZeros().toPlainString();
        work.studio.number(canvas, id, name + "  " + raw, raw, x, y(i), width, row - 1,
                max <= 10 ? .01f : 1, min, max, text -> {
            float n = new BigDecimal(text).floatValue();
            if (!(n >= min && n <= max)) throw new IllegalArgumentException();
            update.accept(n);
        });
    }

    private void time(int i, String id, String name, int ms, IntConsumer update) {
        String raw = work.tracks.format(ms);
        work.field(canvas, id, name + "  " + raw + " " + work.tracks.unit(), raw, x, y(i), width, row - 1, text -> {
            long n = work.tracks.parse(text);
            if (n > TitleTiming.MAX_PHASE_MS) throw new IllegalArgumentException();
            update.accept((int) n);
        });
    }

    private void units(Clip clip) {
        if (clip == null) {
            label(0, t("select") + " · " + t("clip"), MUTED);
            return;
        }
        TitleUnits u = clip.animation.units;
        choose(0, "unit_target", t(TARGETS[u.target.ordinal()]), delta -> {
            // 关闭保留参数。向前一步即可按字试播，反向一步切到整段。
            if (u.target == Target.OFF) u.target = delta > 0 ? Target.CHARACTER : Target.ALL;
            else if (u.target == Target.ALL) u.target = delta > 0 ? Target.OFF : Target.LEVEL;
            else if (u.target == Target.LEVEL && delta > 0) u.target = Target.ALL;
            else if (u.target == Target.CHARACTER && delta < 0) u.target = Target.OFF;
            else u.target = Target.values()[u.target.ordinal() + delta];
        });
        if (!u.enabled()) {
            button(2, "enable_units", "+ " + t("character"), false, () -> u.target = Target.CHARACTER);
            if (!u.empty()) button(6, "reset_units", t("clear"), false, () -> clip.animation.units = new TitleUnits());
            return;
        }
        for (int i = 0; i < SUBPAGES.length; i++) {
            final int next = i;
            part(1, i, SUBPAGES.length, "unit_" + SUBPAGES[i], t(SUBPAGES[i]), section == i, () -> section = next);
        }
        switch (section) {
            case 0: range(u); break;
            case 1: pace(clip, u); break;
            case 2:
                number(2, "unit_x", "X", u.x, -4096, 4096, n -> u.x = n);
                number(3, "unit_y", "Y", u.y, -4096, 4096, n -> u.y = n);
                number(4, "unit_scale", t("scale"), u.scale, 0, 10, n -> u.scale = n);
                number(5, "unit_rotation", t("rotation") + " °", u.rotation, -3600, 3600, n -> u.rotation = n);
                number(6, "unit_opacity", t("opacity") + " %", u.opacity * 100, 0, 100, n -> u.opacity = n / 100);
                break;
            case 3:
                Key key = u.curve;
                choose(2, "unit_ease", t(TitleKeyPanel.CURVES[key.curve.ordinal()]), delta ->
                        key.curve = Curve.values()[Math.floorMod(key.curve.ordinal() + delta, Curve.values().length)]);
                TitleKeyPanel.graph(work, canvas, x, y(3), width, 4 * row, key, true, "unit_");
                break;
        }
    }

    private void range(TitleUnits u) {
        choose(2, "unit_order", t(ORDER[u.order.ordinal()]), delta ->
                u.order = TitleUnits.Order.values()[Math.floorMod(u.order.ordinal() + delta, ORDER.length)]);
        integer(3, "unit_from", t("start") + " %", u.from, 0, u.to, n -> u.from = n);
        integer(4, "unit_to", t("end") + " %", u.to, u.from, 100, n -> u.to = n);
        if (u.order == TitleUnits.Order.RANDOM)
            integer(5, "unit_seed", t("seed"), u.seed, 0, Integer.MAX_VALUE, n -> u.seed = n);
        else if (u.order == TitleUnits.Order.OUTWARD || u.order == TitleUnits.Order.INWARD)
            integer(5, "unit_center", t("origin") + " %", u.center, 0, 100, n -> u.center = n);
        else work.studio.chooseSample(canvas, x, y(5), width, row - 1);
        part(6, 0, 2, "unit_spaces", t("spaces"), u.spaces, () -> u.spaces = !u.spaces);
        part(6, 1, 2, "unit_separators", t("separators"), u.separators, () -> u.separators = !u.separators);
    }

    private void pace(Clip clip, TitleUnits u) {
        choose(2, "cycle_pace", t(PACE[u.pace.ordinal()]), delta ->
                u.pace = TitleUnits.Pace.values()[Math.floorMod(u.pace.ordinal() + delta, PACE.length)]);
        time(3, "unit_duration", t("unit_duration"), u.durationMs, n -> u.durationMs = n);
        if (u.pace != TitleUnits.Pace.TOTAL) time(4, "unit_interval", t("gap"), u.intervalMs, n -> u.intervalMs = n);
        else work.studio.chooseSample(canvas, x, y(4), width, row - 1);
        TitleProject.Style style = work.style();
        String units = work.tracks.format(clip.unitDurationMs());
        String enter = work.tracks.format(clip.playTiming(style).enterMs());
        String duration = work.tracks.format(clip.length(style)) + " " + work.tracks.unit();
        String detail = t("units") + " " + units + " · " + t("enter") + " " + enter + " · " + t("clip") + " " + duration;
        label(5, canvas.width(detail) > width - 4 ? units + " / " + enter + " / " + duration : detail, ACCENT);
        if (work.mouseX >= x && work.mouseX < x + width && work.mouseY >= y(5) && work.mouseY < y(6)) work.hint(detail);
        if (u.pace == TitleUnits.Pace.INTERVAL)
            label(6, t(clip.durationMs > 0 ? "manual_length" : "interval_impact"), MUTED);
        else button(6, "restart", t("restart"), false, null);
    }

    private void typography(Layer layer, TitleFormat f) {
        if (layer.source == TitleProject.Source.IMAGE) {
            if (imageOwner != layer) {
                imagePage = targetIndex = 0;
                imageOwner = layer;
            }
            if (imagePage != 0) {
                backdrop(layer, f.backdrop);
                return;
            }
            // 图片横向跟随参照宽度，垂直尺寸仍由原稿、倍率与拉伸控制。
            if (f.backdrop.union) {
                integer(0, "union_min_width", t("min_width"), f.minWidth, 0, f.maxWidth == 0 ? 4096 : f.maxWidth, n -> f.minWidth = n);
                integer(1, "union_max_width", t("max_width"), f.maxWidth, 0, 4096, n -> {
                    if (n > 0 && n < f.minWidth) throw new IllegalArgumentException();
                    f.maxWidth = n;
                });
            } else {
                choose(0, "fit", t(FIT[f.fit.ordinal()]), delta ->
                        f.fit = TitleFormat.Fit.values()[Math.floorMod(f.fit.ordinal() + delta, FIT.length)]);
                integer(1, "padding", t("padding"), f.padding, 0, 256, n -> f.padding = n);
            }
            button(2, "image_relative", t("relative"), false, () -> work.showProperties(TitleInspector.RELATIVE));
            button(3, "nine_slice", t("nine_slice"), f.backdrop.nineSlice, () -> imagePage = 1);
            button(4, "frame_union", t("frame_union") + " · " + f.backdrop.targets.size(), f.backdrop.union, () -> imagePage = 2);
            button(5, "frame_padding", t("frame_padding"), false, () -> imagePage = 3);
            button(6, "frame_reset", t("clear") + " · " + t("frame_union"), false, () -> f.backdrop = new TitleBackdrop());
            return;
        }
        // 本机文件排在逻辑字族之前，原有继承、Minecraft 和导入字体的顺序不变。
        List<String> names = new java.util.ArrayList<>(work.panel.fonts);
        names.addAll(TitleFontStore.SYSTEM_FACES);
        int index = f.font.isEmpty() ? 0 : "minecraft".equals(f.font) ? 1 : names.indexOf(f.font) + 2;
        String name = f.font.isEmpty() ? t("inherit") : "minecraft".equals(f.font) ? "Minecraft"
                : TitleFontStore.SYSTEM_FACES.contains(f.font) ? t("face_" + f.font.substring(7))
                : names.contains(f.font) ? f.font : t("missing_font") + " " + f.font;
        choose(0, "layer_font", t("font") + " · " + name, delta -> {
            int next = Math.floorMod(index + delta, names.size() + 2);
            f.font = next == 0 ? "" : next == 1 ? "minecraft" : names.get(next - 2);
            work.project().legacyFont = false;
        });
        boolean common = work.project().legacyFont;
        if (work.project().hasCustomFonts() || common)
            button(1, "legacy_font", t(common ? "common_font" : "layer_fonts"), !common, () -> work.project().legacyFont = !common);
        else label(1, t("common_font"), MUTED);
        part(2, 0, 2, "vertical", t(f.vertical ? "vertical" : "horizontal"), f.vertical, () -> f.vertical = !f.vertical);
        int count = TitleFormat.Fit.MATCH_WIDTH.ordinal();
        part(2, 1, 2, "fit", t(FIT[f.fit.ordinal()]), false, () -> f.fit = TitleFormat.Fit.values()[(f.fit.ordinal() + 1) % count]);
        choose(3, "text_align", t(ALIGN[f.align.ordinal()]), delta ->
                f.align = TitleFormat.Align.values()[Math.floorMod(f.align.ordinal() + delta, ALIGN.length)]);
        integer(4, "spacing", t("spacing"), f.spacing, -8, 128, n -> f.spacing = n, Property.SPACING);
        integer(5, "leading", t("leading"), f.leading, -8, 128, n -> f.leading = n);
        work.studio.chooseSample(canvas, x, y(6), width, row - 1);
    }

    private void backdrop(Layer layer, TitleBackdrop box) {
        String[] sides = {"left", "top", "right", "bottom"};
        button(6, "frame_back", t("project_back"), false, () -> imagePage = 0);
        if (imagePage == 1) {
            button(0, "slice_toggle", t("nine_slice"), box.nineSlice, () -> {
                box.nineSlice = !box.nineSlice;
                if (box.nineSlice && box.slice[0] + box.slice[1] + box.slice[2] + box.slice[3] == 0) {
                    box.slice[0] = box.slice[2] = layer.art.width / 4;
                    box.slice[1] = box.slice[3] = layer.art.height / 4;
                }
            });
            for (int i = 0; i < 4; i++) {
                int edge = i;
                int size = (i & 1) == 0 ? layer.art.width : layer.art.height;
                integer(i + 1, "slice_" + sides[i], t(sides[i]), box.slice[i], 0, 512, value -> {
                    if (value > 0 && value + box.slice[edge ^ 2] >= size) throw new IllegalArgumentException();
                    box.slice[edge] = value;
                });
            }
            label(5, layer.art.width + " × " + layer.art.height + " px", MUTED);
        } else if (imagePage == 2) {
            button(0, "union_toggle", t("frame_union") + " · " + box.targets.size(), box.union, () -> box.union = !box.union);
            List<Layer> layers = work.style().layers;
            List<Layer> options = new java.util.ArrayList<>();
            for (Layer item : layers) if (TitleFormat.accepts(layers, layer, item)) options.add(item);
            if (options.isEmpty()) {
                label(1, t("missing"), MUTED);
                return;
            }
            targetIndex = Math.floorMod(targetIndex, options.size());
            Layer item = options.get(targetIndex);
            String name = (layers.indexOf(item) + 1) + " · " + t(TitleStudioPanel.SOURCES[item.source.ordinal()])
                    .replace("%s", Integer.toString(item.n));
            choose(1, "union_target", name, delta -> targetIndex = Math.floorMod(targetIndex + delta, options.size()));
            boolean chosen = box.targets.contains(item);
            button(2, "union_select", t(chosen ? "remove" : "insert") + " · " + name, chosen, () -> {
                if (chosen) box.targets.remove(item);
                else {
                    box.targets.add(item);
                    box.union = true;
                }
            });
            if (item.group != 0) button(3, "union_group", t("frame_add_group") + " #" + item.group, false, () -> {
                for (Layer peer : options) if (item.group == peer.group && !box.targets.contains(peer)) box.targets.add(peer);
                box.union = true;
            });
            StringBuilder list = new StringBuilder(t("frame_targets"));
            for (Layer target : box.targets) list.append(' ').append(layers.indexOf(target) + 1);
            label(4, list.toString(), ACCENT);
            button(5, "union_clear", t("clear"), false, box.targets::clear);
        } else {
            for (int i = 0; i < 4; i++) {
                int edge = i;
                integer(i, "pad_" + sides[i], t(sides[i]), box.padding[i], 0, 1024, value -> box.padding[edge] = value);
            }
            integer(4, "min_height", t("min_height"), box.minHeight, 0, box.maxHeight == 0 ? 4096 : box.maxHeight,
                    n -> box.minHeight = n);
            integer(5, "max_height", t("max_height"), box.maxHeight, 0, 4096, n -> {
                if (n > 0 && n < box.minHeight) throw new IllegalArgumentException();
                box.maxHeight = n;
            });
        }
    }

    private void color(int i, String id, String value, boolean optional, Consumer<String> update) {
        String label = t(id) + " " + (value.isEmpty() ? t("off") : value);
        Layer layer = work.layer();
        int clear = optional && (!value.isEmpty() || layer.format.ramp.used()) ? 18 : 0;
        int space = width;
        if (work.clip() != null) {
            Property channel = optional ? Property.GRADIENT : Property.INK;
            boolean keyed = work.tracks.keyed(channel);
            space -= 19;
            work.button(canvas, "key_" + id, keyed ? "◆" : "◇", x + space + 1, y(i), 18, row - 1, keyed,
                    () -> work.keyframe(channel));
        }
        if (optional) {
            int span = Math.max(20, Math.min(space / 4, 46));
            space -= span + 2;
            int start = work.studio.displayColor(layer);
            int end = value.isEmpty() ? start : TitleColor.display(value);
            int left = x + space + 2;
            for (int dx = 0; dx < span; dx++) {
                int rgb = layer.format.ramp.sample(start, end, dx / (double) (span - 1));
                canvas.box(left + dx, y(i), left + dx + 1, y(i) + row - 1, rgb);
            }
            int mid = left + span / 2;
            canvas.box(mid - 3, y(i) + row / 2 - 1, mid + 4, y(i) + row / 2 + 2, 0xff172336);
            canvas.box(mid - 1, y(i) + row / 2 - 3, mid + 2, y(i) + row / 2 + 4, 0xff172336);
            canvas.box(mid - 2, y(i) + row / 2, mid + 3, y(i) + row / 2 + 1, WHITE);
            canvas.box(mid, y(i) + row / 2 - 2, mid + 1, y(i) + row / 2 + 3, WHITE);
            work.region("gradient_editor", left, y(i), span, row - 1,
                    () -> work.panel.editGradient(layer, null, null));
            if (work.mouseX >= left && work.mouseX < left + span && work.mouseY >= y(i) && work.mouseY < y(i) + row)
                work.hint(t("ramp"));
        }
        int chip = Math.min(row, 20);
        if (work.tracks.keys.swatch(canvas, optional ? Property.GRADIENT : Property.INK, id, x, y(i), chip, row - 1))
            label = t("default") + " · " + label;
        else work.panel.colors.swatch(canvas, id, t(id), x, y(i), chip, row - 1, TitleColor.display(value),
                false, rgb -> update.accept(TitleColor.hex(rgb, false)), () -> update.accept(value));
        work.field(canvas, id, label, value, x + chip + 2, y(i), space - clear - chip - 2, row - 1, raw -> {
            if (optional && raw.isEmpty()) update.accept("");
            else update.accept(TitleColor.hex(TitleColor.parse(raw, false), false));
        });
        if (clear > 0) work.button(canvas, "clear_" + id, "×", x + space - clear + 1, y(i), clear - 1,
                row - 1, false, () -> {
                    update.accept("");
                    layer.format.ramp = new TitleGradient();
                });
    }

    private void appearance(Layer layer, TitleFormat f) {
        part(0, 0, 3, "shadow", t("shadow"), f.shadow, () -> f.shadow = !f.shadow);
        part(0, 1, 3, "decoration", t("underline"), layer.decoration, () -> layer.decoration = !layer.decoration);
        part(0, 2, 3, "cpu_background", t("cpu_background"), f.cpuBackground, () -> f.cpuBackground = !f.cpuBackground);
        integer(1, "outline", t("outline"), f.outline, 0, 8, n -> f.outline = n, Property.OUTLINE);
        integer(2, "glow", t("glow"), f.glow, 0, 8, n -> f.glow = n, Property.GLOW);
        color(3, "gradient", f.gradient, true, n -> f.gradient = n);
        color(4, "ink", f.ink, false, n -> f.ink = n);
        integer(5, "background_opacity", t("background") + " %", f.background, 0, 100, n -> f.background = n, Property.BACKGROUND);
        integer(6, "padding", t("padding"), f.padding, 0, 256, n -> f.padding = n);
    }

    // 视觉通道没有独立的图层静态值，直接在当前源时刻插入关键帧并沿用时间轴编辑。
    private void visual(Clip clip) {
        if (clip == null) {
            label(0, t("select") + " · " + t("clip"), MUTED);
            return;
        }
        TitleProject.Style style = work.style();
        long head = Math.max(clip.start(style), Math.min(work.transport.position(), clip.end(style)));
        long ms = clip.source(style, head);
        String clock = t("keys") + " · " + work.tracks.format(head) + " " + work.tracks.unit();
        if (work.layer().source == TitleProject.Source.IMAGE) label(0, clock, MUTED);
        else {
            TitleBackdrop box = work.layer().format.backdrop;
            work.panel.label(canvas, clock, x + 2, y(0) + (row - 8) / 2, width / 2 - 4, MUTED);
            part(0, 1, 2, "glyph_crop", t("glyph_crop"), box.glyphCrop, () -> box.glyphCrop = !box.glyphCrop);
        }
        Property[] effects = work.layer().source == TitleProject.Source.IMAGE
                ? new Property[]{Property.REVEAL, Property.APERTURE}
                : new Property[]{Property.REVEAL, Property.WAVE, Property.BLUR, Property.PARTICLES, Property.APERTURE};
        for (int i = 0; i < effects.length; i++) {
            Property channel = effects[i];
            String id = channel.name().toLowerCase(Locale.ROOT);
            String value = Integer.toString(Math.round(clip.animation.value(channel, ms, clip.playTiming(style))));
            boolean keyed = work.tracks.keyed(channel);
            String label = (keyed ? "◆ " : "◇ ") + t(id) + "  " + value
                    + (channel == Property.REVEAL || channel == Property.APERTURE ? " %" : "");
            button(1 + i, "key_" + id, label, keyed, () -> work.keyframe(channel));
        }
        work.studio.chooseSample(canvas, x, y(6), width / 2, row - 1);
        part(6, 1, 2, "restart", t("restart"), false, null);
    }

    private void relative(Layer layer, TitleFormat f) {
        List<Layer> layers = work.style().layers;
        choose(0, "anchor", t("relative") + " · " + t(ANCHORS[f.anchor.ordinal()]), delta -> {
            Anchor next = f.anchor;
            for (int i = 0; i < ANCHORS.length; i++) {
                next = Anchor.values()[Math.floorMod(next.ordinal() + delta, ANCHORS.length)];
                if (next == Anchor.GROUP && !TitleFormat.accepts(layers, layer, TitleFormat.groupParent(layers, layer))) continue;
                Layer parent = next == Anchor.LAYER ? candidate(layers, layer, delta) : null;
                if (next == Anchor.LAYER && parent == null) continue;
                f.anchor = next;
                f.relative = parent;
                TitleFormat.detach(layers);
                return;
            }
        });
        Layer parent = TitleFormat.parent(layers, layer);
        if (parent != null) {
            String label = (layers.indexOf(parent) + 1) + " · " + t(TitleStudioPanel.SOURCES[parent.source.ordinal()])
                    .replace("%s", Integer.toString(parent.n));
            if (f.anchor == Anchor.LAYER) choose(1, "relative_layer", label, delta -> f.relative = candidate(layers, layer, delta));
            else label(1, label, MUTED);
        } else if (f.anchor == Anchor.FLOW)
            button(1, "floating", t(layer.floating ? "floating" : "flow"), false, () -> layer.floating = !layer.floating);
        else if (f.anchor == Anchor.GROUP) label(1, t("missing"), MUTED);
        integer(2, "pivot_x", "X %", f.pivotX, 0, 100, n -> f.pivotX = n);
        integer(3, "pivot_y", "Y %", f.pivotY, 0, 100, n -> f.pivotY = n);
        integer(4, "min_width", t("min_width"), f.minWidth, 0, f.maxWidth > 0 ? f.maxWidth : 4096, n -> f.minWidth = n);
        integer(5, "max_width", t("max_width"), f.maxWidth, 0, 4096, n -> {
            if (n > 0 && n < f.minWidth) throw new IllegalArgumentException();
            f.maxWidth = n;
        });
        button(6, "reset_relative", t("clear") + " · " + t("relative"), false, () -> {
            f.relative = null;
            f.anchor = Anchor.FLOW;
            f.pivotX = f.pivotY = 50;
            f.minWidth = f.maxWidth = 0;
        });
    }

    // 参照按图层对象绑定，轨道换序后只更新显示编号，跳过自身及可能造成循环的候选。
    private static Layer candidate(List<Layer> layers, Layer owner, int delta) {
        int index = layers.indexOf(owner.format.relative);
        if (index < 0) index = delta > 0 ? -1 : 0;
        for (int i = 0; i < layers.size(); i++) {
            index = Math.floorMod(index + delta, layers.size());
            Layer item = layers.get(index);
            if (TitleFormat.accepts(layers, owner, item)) return item;
        }
        return null;
    }
}
