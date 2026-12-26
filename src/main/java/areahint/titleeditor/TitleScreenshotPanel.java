package areahint.titleeditor;

import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleSeparation.Part;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 识别结果先留在本地对照页。只有勾选的图块和确认的绑定进入时间轴，文字不会带走截图像素。 */
final class TitleScreenshotPanel {
    private static final String[] KINDS = {"main", "shot_icon", "line", "shot_pattern", "shot_backing", "background"};
    private final TitleArtPanel parent;
    private final TitleWorkspace work;
    private final TitleSeparation shot;
    private boolean original = true, append, correcting;
    private int selected, left, top, w, h, screenWidth, screenHeight, targetPage = -1;
    private Rectangle drag;

    TitleScreenshotPanel(TitleArtPanel parent, BufferedImage image) {
        this.parent = parent;
        work = parent.work;
        shot = new TitleSeparation(image);
    }

    private String t(String key) { return work.t(key); }

    private Rectangle box(Rectangle r) {
        return new Rectangle(left + r.x * w / shot.width, top + r.y * h / shot.height,
                Math.max(1, r.width * w / shot.width), Math.max(1, r.height * h / shot.height));
    }

    private void outline(Canvas c, Rectangle area, int color) {
        Rectangle r = box(area);
        int x = r.x, y = r.y, right = x + r.width, bottom = y + r.height;
        c.box(x, y, right, y + 1, color);
        c.box(x, bottom - 1, right, bottom, color);
        c.box(x, y, x + 1, bottom, color);
        c.box(right - 1, y, right, bottom, color);
    }

    // 只对预览降采样，实际提取和颜色估算仍取自对应的原始坐标。
    private void preview(Canvas c, int room, int height) {
        double ratio = Math.min((room - 8.0) / shot.width, (height - 48.0) / shot.height);
        w = Math.max(1, (int) (shot.width * ratio));
        h = Math.max(1, (int) (shot.height * ratio));
        left = (room - w) / 2;
        top = (height - h) / 2;
        int step = Math.max(1, (int) Math.ceil(Math.sqrt(w * h / 14000.0)));
        for (int y = 0; y < h; y += step) {
            int py = y * shot.height / h;
            for (int x = 0; x < w; x += step) {
                int px = x * shot.width / w;
                int color = shot.image.getRGB(px, py);
                if (!original) {
                    boolean foreground = false;
                    for (Part part : shot.parts) {
                        if (part.box.contains(px, py) && (part.raw || part.matches(px, py))) {
                            foreground = true;
                            break;
                        }
                    }
                    if (!foreground) color = ((x / 6 + y / 6) & 1) == 0 ? 0xff293849 : 0xff1c2937;
                }
                c.box(left + x, top + y, left + Math.min(w, x + step), top + Math.min(h, y + step), color);
            }
        }
        for (Part part : shot.parts) outline(c, part.box, part.binding == null ? 0xff90a5bd : ACCENT);
        if (!shot.parts.isEmpty()) {
            Part active = shot.parts.get(selected);
            outline(c, active.box, 0xffffc359);
            if (correcting) {
                int x = left + active.x * w / shot.width, y = top + active.y * h / shot.height;
                c.box(x - 3, y, x + 4, y + 1, ACCENT);
                c.box(x, y - 3, x + 1, y + 4, ACCENT);
            }
            // 细小文字在整屏缩略图上可能只剩几行，额外给出原始像素的局部放大图。
            if (drag == null) magnify(c, active, room, height);
        }
        if (drag != null) outline(c, drag, WHITE);
        work.region("shot_canvas", left, top, w, h, () -> {
            int sx = u(work.mouseX), sy = v(work.mouseY);
            work.drag((x, y) -> drag = new Rectangle(Math.min(sx, u(x)), Math.min(sy, v(y)),
                    Math.abs(sx - u(x)) + 1, Math.abs(sy - v(y)) + 1));
            for (int i = 0; i < shot.parts.size(); i++) {
                if (shot.parts.get(i).box.contains(sx, sy)) selected = i;
            }
        });
    }

    void colorPreview(Canvas c, int x, int y, int w, int h) {
        work.panel.colors.artwork(c, x, y, w, h, shot.width, shot.height, shot.image::getRGB);
    }

    private void magnify(Canvas c, Part part, int room, int height) {
        Rectangle box = part.box;
        int maxWidth = Math.min(360, room - 16), maxHeight = Math.min(72, (height - 52) / 3);
        double scale = Math.min(maxWidth / (double) box.width, maxHeight / (double) box.height);
        if (scale <= 1.2 * w / shot.width) return;
        int rw = Math.max(1, (int) Math.round(box.width * scale));
        int rh = Math.max(1, (int) Math.round(box.height * scale));
        int x = (room - rw) / 2, y = box.getCenterY() < shot.height / 2.0 ? height - 25 - rh : 25;
        c.box(x - 2, y - 2, x + rw + 2, y + rh + 2, 0xffeab766);
        c.box(x - 1, y - 1, x + rw + 1, y + rh + 1, 0xff111c29);
        // 连续同色区段一次绘制，按原图坐标回查，不再对缩略图二次放大。
        for (int j = 0; j < rh; j++) {
            int py = box.y + j * box.height / rh, start = 0, color = 0;
            for (int i = 0; i <= rw; i++) {
                int next = 0;
                if (i < rw) {
                    int px = box.x + i * box.width / rw;
                    if (part.raw || part.matches(px, py)) next = shot.image.getRGB(px, py);
                }
                if (next == color) continue;
                if (color != 0) c.box(x + start, y + j, x + i, y + j + 1, color);
                start = i;
                color = next;
            }
        }
    }

    private int u(int x) { return Math.max(0, Math.min(shot.width - 1, (x - left) * shot.width / w)); }
    private int v(int y) { return Math.max(0, Math.min(shot.height - 1, (y - top) * shot.height / h)); }

    void abort() { drag = null; }

    void release() {
        if (drag == null) return;
        if (drag.width > 1 && drag.height > 1) {
            correcting = false;
            if (append) {
                shot.crop(drag);
                selected = shot.parts.size() - 1;
            } else {
                shot.analyze(drag);
                selected = 0;
            }
        }
        drag = null;
    }

    private String font(Part p) {
        if (p.font != null) return p.font;
        if (p.blocky) return "minecraft";
        String current = work.panel.draft().fontId();
        if (work.panel.fonts.contains(current)) return current;
        return work.panel.fonts.isEmpty() ? "" : work.panel.fonts.get(0);
    }

    private String fontName(Part p) {
        String id = font(p);
        return "minecraft".equals(id) ? "Minecraft" : id.isEmpty() ? t("inherit") : id;
    }

    private void number(Canvas c, Part part, String id, String label, int value, int min, int max,
                        int x, int y, int width, int height, IntConsumer set) {
        work.field(c, "shot_" + id, label + "  " + value, Integer.toString(value), x, y, width, height, raw -> {
            int n = Integer.parseInt(raw);
            if (n < min || n > max) throw new IllegalArgumentException();
            set.accept(n);
            part.style = part.corrected = true;
        });
    }

    // 手工校正只更改排版建议，不改变抠图颜色、截图坐标或最终导出的图片范围。
    private void appearance(Canvas c, Part p, int x, int y, int panel, int row) {
        int bh = row - 1;
        work.button(c, "shot_back", "< " + t("project_back"), x, y, panel, bh, false, () -> correcting = false);
        y += row;
        number(c, p, "x", "X · px", p.x, 0, shot.width, x, y, panel, bh, n -> p.x = n);
        y += row;
        number(c, p, "y", "Y · px", p.y, 0, shot.height, x, y, panel, bh, n -> p.y = n);
        y += row;
        number(c, p, "size", t("font") + " · px", p.size, 1, 4096, x, y, panel, bh, n -> p.size = n);
        y += row;
        String ink = p.ink;
        boolean style = p.style, corrected = p.corrected;
        work.panel.colors.swatch(c, "shot_color", t("color"), x, y, 14, bh, TitleColor.display(ink),
                false, rgb -> {
                    p.ink = TitleColor.hex(rgb, false);
                    p.style = p.corrected = true;
                }, () -> {
                    p.ink = ink;
                    p.style = style;
                    p.corrected = corrected;
                });
        work.field(c, "shot_color", t("color") + " " + ink, ink, x + 16, y, panel - 16, bh, value -> {
            p.ink = TitleColor.hex(TitleColor.parse(value, false), false);
            p.style = !p.ink.equals(ink) || style;
            p.corrected = !p.ink.equals(ink) || corrected;
        });
        y += row;
        number(c, p, "spacing", t("spacing") + " · px", p.spacing, -4096, 4096, x, y, panel, bh, n -> p.spacing = n);
        y += row;
        number(c, p, "outline", t("outline"), p.outline, 0, 8, x, y, panel, bh, n -> p.outline = n);
        y += row;
        work.button(c, "shot_shadow", t("shadow"), x, y, panel, bh, p.shadow, () -> {
            p.shadow = !p.shadow;
            p.style = p.corrected = true;
        });
        y += row;
        work.button(c, "shot_vertical", t(p.vertical ? "vertical" : "horizontal"), x, y, panel, bh, p.vertical, () -> {
            p.vertical = !p.vertical;
            p.style = p.corrected = true;
        });
        y += row;
        work.button(c, "shot_font", t("font") + " · " + fontName(p) + (p.font == null ? " ?" : ""),
                x, y, panel, bh, p.font != null, () -> {
                    List<String> names = work.panel.fonts;
                    String id = font(p);
                    int index = id.isEmpty() ? 0 : "minecraft".equals(id) ? 1 : names.indexOf(id) + 2;
                    int next = (index + 1) % (names.size() + 2);
                    p.font = next == 0 ? "" : next == 1 ? "minecraft" : names.get(next - 2);
                    p.style = p.corrected = true;
                });
    }

    private void bind(Part part, Source source) {
        part.binding = part.binding == source ? null : source;
        part.target = -1;
        if (part.binding != Source.CURRENT && part.binding != Source.SUBTITLE) return;
        // 优先精确匹配。原主字幕只是当前域名的后备，画布上的选择不表示允许覆盖。
        List<Layer> rows = work.style().layers;
        for (int i = 0; i < rows.size(); i++) {
            Layer row = rows.get(i);
            if (!available(part, i)) continue;
            if (row.source == part.binding) {
                part.target = i;
                return;
            }
            if (part.target < 0 && part.binding == Source.CURRENT && row.source == Source.TITLE) part.target = i;
        }
    }

    private boolean available(Part part, int index) {
        Layer row = work.style().layers.get(index);
        if (row.locked || row.source == Source.IMAGE || row.source == Source.COMPONENT) return false;
        for (Part other : shot.parts) if (other != part && other.target == index) return false;
        return true;
    }

    private String targetName(int index) {
        if (index < 0) return "+ " + t("layer");
        Layer row = work.style().layers.get(index);
        String source = t(TitleStudioPanel.SOURCES[row.source.ordinal()]).replace("%s", String.valueOf(row.n));
        if (row.source == Source.TEXT) source += " · " + row.text.replace('\n', ' ');
        return t("update") + " " + (index + 1) + " · " + source;
    }

    // 单独列出可替换的文字层，避免在循环切换绑定时误选上级域名或固定文字。
    private void targets(Canvas c, int width, int height) {
        Part p = shot.parts.get(selected);
        List<Integer> choices = new ArrayList<>();
        for (int i = 0; i < work.style().layers.size(); i++) if (available(p, i)) choices.add(i);
        int span = Math.min(420, width - 12), x = (width - span) / 2;
        int visible = Math.max(1, (height - 52) / 20), pages = Math.max(1, (choices.size() + visible - 1) / visible);
        targetPage = Math.min(targetPage, pages - 1);
        work.button(c, "shot_target_back", t("project_back"), x, 4, span / 4, 18, false, () -> targetPage = -1);
        work.panel.label(c, t("binding") + " · " + t(TitleStudioPanel.SOURCES[p.binding.ordinal()]),
                x + span / 4 + 5, 9, span / 2 - 10, WHITE);
        work.button(c, "shot_new", targetName(-1), x + 3 * span / 4, 4, span / 4, 18,
                p.target < 0, () -> { p.target = -1; targetPage = -1; });
        for (int i = 0, start = visible * targetPage; i < visible && start + i < choices.size(); i++) {
            int index = choices.get(start + i);
            work.button(c, "shot_layer_" + index, targetName(index), x, 26 + 20 * i, span, 18,
                    index == p.target, () -> { p.target = index; targetPage = -1; });
        }
        if (pages > 1) {
            int y = height - 22;
            work.button(c, "shot_target_prev", "<", x, y, 24, 18, false, () -> targetPage = Math.floorMod(targetPage - 1, pages));
            work.panel.label(c, (targetPage + 1) + " / " + pages, x + 30, y + 5, span - 60, WHITE);
            work.button(c, "shot_target_next", ">", x + span - 24, y, 24, 18, false, () -> targetPage = (targetPage + 1) % pages);
        }
    }

    void draw(Canvas c, int width, int height) {
        screenWidth = width;
        screenHeight = height;
        if (targetPage >= 0) {
            targets(c, width, height);
            return;
        }
        int panel = Math.min(250, Math.max(142, width * 36 / 100));
        int x = width - panel - 3, half = panel / 2;
        preview(c, x - 3, height);
        int slot = (width - 6) / 4;
        work.button(c, "art_cancel", t("cancel"), 3, 2, slot - 1, 17, false, () -> work.panel.leavePaint(false));
        work.button(c, "shot_original", t("shot_original"), 3 + slot, 2, slot - 1, 17, original, () -> original = !original);
        work.button(c, "shot_mode", t(append ? "shot_add" : "shot_reselect"), 3 + 2 * slot, 2, slot - 1, 17, append, () -> append = !append);
        work.button(c, "shot_apply", t("tracks") + " >", 3 + 3 * slot, 2, slot - 1, 17, true, this::submit);
        int undo = shot.canUndo() ? Math.min(70, x / 3) : 0;
        work.panel.label(c, t("shot_review"), 4, height - 14, x - 10 - undo, 0xffffc359);
        if (undo > 0) work.button(c, "shot_undo", t("undo"), x - undo - 3, height - 19, undo, 16, false, () -> {
            shot.undo();
            selected = Math.max(0, Math.min(selected, shot.parts.size() - 1));
            correcting = false;
        });

        int row = Math.min(21, (height - 25) / 12), bh = row - 1;
        int count = shot.parts.size(), visible = Math.max(2, (height - 25) / row - 10);
        int first = Math.max(0, Math.min(count - visible, selected - visible / 2));
        int y = 22;
        if (count == 0) {
            work.panel.label(c, t("layers") + " 0 · " + t("shot_reselect"), x, y + 4, panel, WHITE);
            work.panel.label(c, t("shot_private"), x, y + row + 4, panel, MUTED);
            return;
        }
        if (correcting) {
            appearance(c, shot.parts.get(selected), x, y, panel, Math.min(22, (height - 25) / 10));
            return;
        }
        work.button(c, "shot_prev", "<", x, y, 18, bh, false, () -> selected = Math.floorMod(selected - 1, count));
        work.panel.label(c, t("layers") + "  " + (selected + 1) + " / " + count, x + 22, y + (bh - 8) / 2, panel - 44, WHITE);
        work.button(c, "shot_next", ">", x + panel - 18, y, 18, bh, false, () -> selected = (selected + 1) % count);
        y += row;
        for (int i = first; i < Math.min(first + visible, count); i++) {
            Part item = shot.parts.get(i);
            int index = i;
            String name = item.raw ? t("background") : t(item.subtitle ? "sub" : KINDS[item.kind.ordinal()]) + " ?";
            if (item.binding != null) name = "> " + t(TitleStudioPanel.SOURCES[item.binding.ordinal()]);
            if (item.binding != null) name += item.target < 0 ? " +" : " → " + (item.target + 1);
            work.button(c, "shot_row_" + i, (i + 1) + " · " + name + "  " + item.box.width + "×" + item.box.height,
                    x, y + (i - first) * row, panel, bh, i == selected, () -> selected = index);
        }
        y += visible * row;
        Part p = shot.parts.get(selected);
        String detail = t("appearance") + " > " + p.ink + " · " + fontName(p) + " ?  " + p.size + " px";
        c.box(x, y + 2, x + 9, y + bh - 2, 0xff000000 | Integer.parseInt(p.ink.substring(1), 16));
        work.button(c, "shot_correct", detail, x + 12, y, panel - 12, bh, p.corrected, () -> correcting = true);
        y += row;
        work.panel.label(c, t("spacing") + " " + p.spacing + " px · " + t("outline") + " " + p.outline
                + " · " + t("shadow") + (p.shadow ? " +" : " –"), x, y + (bh - 8) / 2, panel, MUTED);
        y += row;
        if (selected + 1 < count) work.button(c, "shot_merge", t("paint_merge"), x, y, half - 1, bh, false, () -> shot.merge(selected));
        work.button(c, "shot_split_x", t("split") + " X", x + half, y, half / 2 - 1, bh, false, () -> shot.split(selected, false));
        work.button(c, "shot_split_y", t("split") + " Y", x + half + half / 2, y, panel - half - half / 2, bh, false, () -> shot.split(selected, true));
        y += row;
        work.button(c, "shot_current", t("current"), x, y, half - 1, bh, p.binding == Source.CURRENT, () -> bind(p, Source.CURRENT));
        work.button(c, "shot_subtitle", t("sub"), x + half, y, half, bh, p.binding == Source.SUBTITLE, () -> bind(p, Source.SUBTITLE));
        y += row;
        work.button(c, "shot_text", t("text"), x, y, half - 1, bh, p.binding == Source.TEXT, () -> bind(p, Source.TEXT));
        work.field(c, "shot_fixed", p.text.isEmpty() ? t("content") : p.text, p.text, x + half, y, half, bh, value -> {
            if (p.binding != Source.TEXT) bind(p, Source.TEXT);
            p.text = value;
        });
        y += row;
        work.button(c, "shot_image", t("image"), x, y, half - 1, bh, p.binding == Source.IMAGE, () -> bind(p, Source.IMAGE));
        work.button(c, "shot_raw", t(p.raw ? "background" : "paint_cutout"), x + half, y, half, bh, p.raw, () -> p.raw = !p.raw);
        y += row;
        if (p.binding != null && p.binding != Source.IMAGE) {
            work.button(c, "shot_target", targetName(p.target), x, y, panel, bh, false, () -> targetPage = 0);
        }
        y += row;
        if (p.binding != Source.IMAGE)
            work.button(c, "shot_style", (p.style ? "[+] " : "[ ] ") + t("shot_style"), x, y, panel, bh, p.style, () -> p.style = !p.style);
        work.panel.label(c, t("shot_private"), x, y + row + (bh - 8) / 2, panel, MUTED);
    }

    private Layer make(Part part) throws IOException {
        Layer layer = new Layer(part.binding);
        if (part.binding == Source.TEXT) layer.text = part.text;
        double factor = screenWidth / (double) shot.width;
        if (part.binding == Source.IMAGE) {
            BufferedImage pixels = part.pixels();
            layer.art = new TitleArtwork(pixels.getWidth(), pixels.getHeight());
            TitleArtwork.Plane plane = new TitleArtwork.Plane();
            plane.source = parent.media.store(pixels);
            layer.art.layers.add(plane);
            layer.scale = bound(factor * part.box.width / pixels.getWidth());
        } else if (part.style) {
            float base = work.panel.textScale(part.binding == Source.SUBTITLE);
            layer.scale = bound(factor * part.size / (7 * base));
            layer.color = part.ink;
            layer.format.outline = part.outline;
            layer.format.shadow = part.shadow;
            layer.format.spacing = Math.max(-8, Math.min(128, (int) Math.round(part.spacing * 7.0 / part.size)));
            layer.format.vertical = part.vertical;
            layer.format.font = font(part);
        }
        layer.floating = true;
        boolean corrected = part.binding != Source.IMAGE && part.style && part.corrected;
        double x = corrected ? part.x : part.box.getCenterX(), y = corrected ? part.y : part.box.y;
        layer.x = TitleCanvas.limit((float) (factor * (x - shot.width / 2.0)));
        layer.y = TitleCanvas.limit((float) ((y / shot.height - .25) * screenHeight));
        return layer;
    }

    private static float bound(double value) { return (float) Math.max(.1, Math.min(10, value)); }

    // 预检副本和实际草稿按对照页显示的同一组目标下标提交，不在提交时重新推测用途。
    private void submit() {
        List<Layer> layers = new ArrayList<>();
        List<Part> parts = new ArrayList<>();
        try {
            for (Part p : shot.parts) if (p.binding != null) {
                if (p.binding == Source.TEXT && p.text.trim().isEmpty()) { parent.error("invalid"); return; }
                if (p.target >= 0 && !available(p, p.target)) { parent.error("shot_review"); return; }
                layers.add(make(p));
                parts.add(p);
            }
        } catch (IOException | RuntimeException failed) { parent.error("project_write_error"); return; }
        if (layers.isEmpty()) { parent.error("shot_review"); return; }
        java.util.function.Consumer<TitleDraft> apply = draft -> {
            List<Layer> rows = draft.style().layers;
            for (int i = 0; i < layers.size(); i++) {
                Layer layer = layers.get(i);
                Part part = parts.get(i);
                if (part.target < 0) {
                    rows.add(layer);
                } else {
                    Layer match = rows.get(part.target);
                    match.source = layer.source;
                    if (layer.source == Source.TEXT) match.text = layer.text;
                    if (part.style) {
                        match.scale = layer.scale;
                        match.color = layer.color;
                        match.x = layer.x;
                        match.y = layer.y;
                        match.floating = true;
                        match.format = layer.format;
                    }
                }
            }
        };
        if (!parent.fits(apply)) return;
        apply.accept(work.panel.draft());
        if (work.index() < 0) work.select(work.style().layers.get(work.style().layers.size() - 1), false);
        parent.finish();
    }
}
