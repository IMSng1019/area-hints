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

import static areahint.titleeditor.TitleEditorPanel.*;

/** 识别结果先留在本地对照页。只有勾选的图块和确认的绑定进入时间轴，文字不会带走截图像素。 */
final class TitleScreenshotPanel {
    private static final String[] KINDS = {"text", "shot_icon", "line", "shot_pattern", "shot_backing", "background"};
    private final TitleArtPanel parent;
    private final TitleWorkspace work;
    private final TitleSeparation shot;
    private boolean original = true, append;
    private int selected, left, top, w, h, screenWidth, screenHeight;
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
        Part active = shot.parts.get(selected);
        outline(c, active.box, 0xffffc359);
        // 细小文字在整屏缩略图上可能只剩几行，额外给出原始像素的局部放大图。
        if (drag == null) magnify(c, active, room, height);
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

    void release() {
        if (drag == null) return;
        if (drag.width > 1 && drag.height > 1) {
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

    private void bind(Part part, Source source) {
        part.binding = part.binding == source ? null : source;
    }

    void draw(Canvas c, int width, int height) {
        screenWidth = width;
        screenHeight = height;
        int panel = Math.min(250, Math.max(142, width * 36 / 100));
        int x = width - panel - 3, half = panel / 2;
        preview(c, x - 3, height);
        int slot = (width - 6) / 4;
        work.button(c, "art_cancel", t("cancel"), 3, 2, slot - 1, 17, false, () -> work.panel.leavePaint(false));
        work.button(c, "shot_original", t("shot_original"), 3 + slot, 2, slot - 1, 17, original, () -> original = !original);
        work.button(c, "shot_mode", t(append ? "shot_add" : "shot_reselect"), 3 + 2 * slot, 2, slot - 1, 17, append, () -> append = !append);
        work.button(c, "shot_apply", t("tracks") + " >", 3 + 3 * slot, 2, slot - 1, 17, true, this::submit);
        work.panel.label(c, t("shot_review"), 4, height - 14, x - 10, 0xffffc359);

        int row = Math.min(21, (height - 25) / 11), bh = row - 1;
        int count = shot.parts.size(), visible = Math.max(2, (height - 25) / row - 9);
        int first = Math.max(0, Math.min(count - visible, selected - visible / 2));
        int y = 22;
        work.button(c, "shot_prev", "<", x, y, 18, bh, false, () -> selected = Math.floorMod(selected - 1, count));
        work.panel.label(c, t("layers") + "  " + (selected + 1) + " / " + count, x + 22, y + (bh - 8) / 2, panel - 44, WHITE);
        work.button(c, "shot_next", ">", x + panel - 18, y, 18, bh, false, () -> selected = (selected + 1) % count);
        y += row;
        for (int i = first; i < Math.min(first + visible, count); i++) {
            Part item = shot.parts.get(i);
            int index = i;
            String name = item.raw ? t("background") : t(KINDS[item.kind.ordinal()]) + " ?";
            if (item.binding != null) name = "> " + t(TitleStudioPanel.SOURCES[item.binding.ordinal()]);
            work.button(c, "shot_row_" + i, (i + 1) + " · " + name + "  " + item.box.width + "×" + item.box.height,
                    x, y + (i - first) * row, panel, bh, i == selected, () -> selected = index);
        }
        y += visible * row;
        Part p = shot.parts.get(selected);
        String detail = p.color() + " · " + (p.blocky ? "Minecraft" : "TTF") + " ?  " + p.box.height + " px";
        c.box(x, y + 2, x + 9, y + bh - 2, p.rgb);
        work.panel.label(c, detail, x + 12, y + (bh - 8) / 2, panel - 12, WHITE);
        y += row;
        work.panel.label(c, t("spacing") + " " + p.spacing + " px · " + t("outline") + (p.outline ? " +" : " –")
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
            p.binding = Source.TEXT;
            p.text = value;
        });
        y += row;
        work.button(c, "shot_image", t("image"), x, y, half - 1, bh, p.binding == Source.IMAGE, () -> bind(p, Source.IMAGE));
        work.button(c, "shot_raw", t(p.raw ? "background" : "paint_cutout"), x + half, y, half, bh, p.raw, () -> p.raw = !p.raw);
        y += row;
        work.button(c, "shot_style", t("shot_style"), x, y, panel, bh, p.style, () -> p.style = !p.style);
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
            layer.scale = bound(factor * part.box.height / (7 * base));
            layer.color = part.color();
            layer.format.outline = part.outline ? 1 : 0;
            layer.format.shadow = part.shadow;
            layer.format.spacing = Math.min(128, (int) Math.round(part.spacing * 7.0 / part.box.height));
            if (part.blocky) layer.format.font = "minecraft";
        }
        layer.floating = true;
        layer.x = TitleCanvas.limit((float) (factor * (part.box.getCenterX() - shot.width / 2.0)));
        layer.y = TitleCanvas.limit((float) ((part.box.y / (double) shot.height - .25) * screenHeight));
        return layer;
    }

    private static float bound(double value) { return (float) Math.max(.1, Math.min(10, value)); }

    // 首条同用途的动态绑定沿用原来的片段与关键帧；其余图块各自成为可移动的轨道。
    private void submit() {
        List<Layer> layers = new ArrayList<>();
        List<Boolean> styles = new ArrayList<>();
        try {
            for (Part p : shot.parts) if (p.binding != null) {
                if (p.binding == Source.TEXT && p.text.trim().isEmpty()) { parent.error("invalid"); return; }
                layers.add(make(p));
                styles.add(p.style);
            }
        } catch (IOException | RuntimeException failed) { parent.error("project_write_error"); return; }
        if (layers.isEmpty()) { parent.error("shot_review"); return; }
        int selected = work.index();
        java.util.function.Consumer<TitleDraft> apply = draft -> {
            List<Layer> rows = draft.style().layers;
            List<Layer> used = new ArrayList<>();
            for (int i = 0; i < layers.size(); i++) {
                Layer layer = layers.get(i);
                Layer match = null;
                if (layer.source == Source.CURRENT || layer.source == Source.SUBTITLE) {
                    for (Layer existing : rows) {
                        if (existing.locked || used.contains(existing) || existing.source == Source.IMAGE) continue;
                        if (existing.source == layer.source || layer.source == Source.CURRENT
                                && (existing.source == Source.TITLE || rows.indexOf(existing) == selected
                                && existing.source != Source.SUBTITLE)) {
                            match = existing;
                            if (rows.indexOf(existing) == selected) break;
                        }
                    }
                }
                if (match == null) {
                    rows.add(layer);
                    used.add(layer);
                } else {
                    match.source = layer.source;
                    match.text = "";
                    match.real = false;
                    if (styles.get(i)) {
                        match.scale = layer.scale;
                        match.color = layer.color;
                        match.x = layer.x;
                        match.y = layer.y;
                        match.floating = true;
                        match.format = layer.format;
                    }
                    used.add(match);
                }
            }
        };
        if (!parent.fits(apply)) return;
        apply.accept(work.panel.draft());
        if (selected < 0) work.select(work.style().layers.get(work.style().layers.size() - 1), false);
        parent.finish();
    }
}
