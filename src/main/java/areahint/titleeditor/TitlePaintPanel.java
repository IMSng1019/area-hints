package areahint.titleeditor;

import areahint.titleeditor.TitleArtwork.Plane;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitlePaint.Tool;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

import static areahint.titleeditor.TitleEditorPanel.*;
import static areahint.titleeditor.TitlePaintComposite.*;

/** 图像工作区与主时间轴共享按钮和输入框，像素、帧、缩放、选区与撤销栈独立维护。 */
final class TitlePaintPanel {
    private static final String[] PAGES = { "layers", "transform", "effects", "paint_frame", "paint_vector" };
    private static final int VECTOR = 4;
    private static final String[] BLENDS = { "normal", "multiply", "screen", "overlay" };
    private static final int[] PALETTE = TitleColor.PALETTE;

    private final TitleWorkspace work;
    private final TitlePaint p;
    private final TitlePathEditor pathEditor;
    private final List<String> png = new ArrayList<>();
    private int page, zoom = 1, panX, panY;
    private boolean pathList;
    private boolean grid = true, pan, onion, original, playing, moving;
    private int viewportX, viewportY, viewportW, viewportH;
    private double baseScale;
    private int revision = -1, cachedFrame;
    private int[] pixels, samplePixels;
    private int sampledRevision = -1;
    private long started;
    private int x, y, w, h, left, top, right, bottom;
    private int sx, sy, sw, sh, row;
    private Canvas c;

    TitlePaintPanel(TitleWorkspace work, TitleArtwork art, TitleMedia media) {
        this.work = work;
        this.p = new TitlePaint(art, media);
        pathEditor = new TitlePathEditor(p);
        for (String name : media.files()) if (TitleMedia.validImage(name)) png.add(name);
    }

    static BufferedImage composite(TitleArtwork art, TitleMedia media, int frame) {
        TitlePaintComposite raster = new TitlePaintComposite(art, media::image);
        return raster.image(raster.composite(art, frame));
    }

    TitleArtwork save() throws IOException { return p.save(); }

    TitleArtwork vectors(int scope) {
        return TitleSvgWriter.visible(p.art, p.frame, scope == 0 ? -1 : p.selected, scope == 2 ? p.activePath : -1);
    }

    // 导入过程只读原稿。转换与容量检查全部完成后，再把所有新层作为一笔操作加入。
    void addSvg(Path file) throws IOException {
        TitleArtwork next = TitleSvg.read(file, p.art.width, p.art.height);
        if (p.art.layers.size() + next.layers.size() > TitleArtwork.MAX_LAYERS) throw TitleSvgReader.limit();
        p.change(() -> {
            int at = p.selected + 1;
            p.art.layers.addAll(at, next.layers);
            p.select(at + next.layers.size() - 1);
        });
        pathEditor.select(0);
        pathList = pan = original = playing = moving = false;
        page = VECTOR;
        revision = -1;
    }
    // 从创作页直接进入对应的工具，操作仍在独立原稿上进行，取消不会污染时间轴。
    void tool(String name) {
        if ("crop".equals(name)) p.tool = Tool.SELECT;
        else if ("mirror".equals(name)) page = 1;
        else if ("mask".equals(name)) p.mask = true;
        else if ("vector".equals(name)) page = VECTOR;
    }
    void release() { p.release(); }
    boolean dirty() { return p.dirty(); }
    void abort() { p.cancelGesture(); }
    void add(String id) {
        if (!png.contains(id)) png.add(id);
        p.add(id);
        original = playing = false;
    }

    private void swap() {
        int old = p.secondary;
        p.secondary = p.color;
        p.color = old;
    }

    private void choose(Tool tool) {
        pan = moving = original = playing = false;
        revision = -1;
        if (page == VECTOR) page = 0;
        if (tool == Tool.CLEAR) p.clearSelection();
        else p.tool = tool;
    }

    private void moveTool() {
        moving = !moving;
        if (moving) {
            if (page == VECTOR) page = 0;
            original = playing = pan = false;
            revision = -1;
        }
    }

    boolean key(int key, boolean ctrl, boolean shift) {
        if (ctrl) {
            switch (key) {
                case 90: case 89: p.restore(key == 89 || shift); break;
                case 65: p.selectAll(false); break;
                case 73: if (shift) p.selectAll(true); break;
                case 67: case 88: p.copySelection(key == 88); break;
                case 86: p.paste(); break;
                case 74:
                    if (page == VECTOR) pathEditor.duplicate();
                    else if (p.selection == null) duplicate();
                    else if (!p.selection.isEmpty()) { p.copySelection(false); p.paste(); }
                    break;
                case 68:
                    if (p.selection == null) duplicate();
                    else p.clearSelection();
                    break;
                case 48: resetZoom(); break;
                case 61: case 334: zoomAt(1, viewportX + viewportW / 2, viewportY + viewportH / 2); break;
                case 45: case 333: zoomAt(-1, viewportX + viewportW / 2, viewportY + viewportH / 2); break;
                default: return false;
            }
            return true;
        }
        if (key >= 262 && key <= 265 && (page == VECTOR || moving)) {
            int n = shift ? 10 : 1;
            int dx = key == 262 ? n : key == 263 ? -n : 0, dy = key == 264 ? n : key == 265 ? -n : 0;
            if (page == VECTOR) pathEditor.nudge(dx, dy);
            else p.translate(dx, dy, false);
            return true;
        }
        switch (key) {
            case 261:
                if (page == VECTOR && pathList) pathEditor.deletePath();
                else if (page == VECTOR) pathEditor.remove();
                else if (p.selection != null) p.eraseSelection();
                else remove();
                break;
            case 32: play(work.now); break;
            case 262: case 263: case 266: case 267: step(key == 262 || key == 267 ? 1 : -1); break;
            case 257: case 335:
                p.clearSelection();
                if (page == VECTOR) { pathEditor.moving = false; pathEditor.tool = TitlePathEditor.Tool.NODE; }
                break;
            case 66: choose(shift ? Tool.PENCIL : Tool.BRUSH); break;
            case 69: choose(Tool.ERASE); break;
            case 73: choose(Tool.PICK); break;
            case 71:
                if (page == VECTOR && pathEditor.path() != null && pathEditor.path().mode == TitlePath.Mode.DRAW) {
                    if (shift) p.change(() -> pathEditor.path().axis = null);
                    else axisTool();
                } else choose(shift ? Tool.GRADIENT : Tool.FILL);
                break;
            case 77: choose(Tool.SELECT); break;
            case 87: choose(Tool.WAND); break;
            case 76: choose(Tool.LASSO); break;
            case 74: choose(Tool.HEAL); break;
            case 85: choose(shift ? Tool.ELLIPSE : Tool.RECT); break;
            case 80:
                if (page == VECTOR) { pathEditor.moving = pathList = false; pathEditor.tool = TitlePathEditor.Tool.PEN; }
                else choose(Tool.PEN);
                break;
            case 86:
                if (page == VECTOR && pathEditor.path() != null) {
                    pathEditor.moving = !pathEditor.moving;
                    pathList = pan = false;
                } else moveTool();
                break;
            case 72: pan = !pan; moving = false; break;
            case 88: swap(); break;
            case 68: p.color = 0xff000000; p.secondary = 0xffffffff; break;
            case 91: case 93: p.size = Math.max(1, Math.min(12, p.size + (key == 91 ? -1 : 1))); break;
            default: return false;
        }
        return true;
    }

    private String t(String key) { return work.t(key); }
    private String name(String key) { return work.t("paint_" + key); }

    private void button(String id, String text, int x, int y, int w, int h, boolean active, Runnable action) {
        work.button(c, "paint_" + id, text, x, y, w, h, active, action);
        if (work.mouseX < x || work.mouseY < y || work.mouseX >= x + w || work.mouseY >= y + h) return;
        switch (id) {
            case "path_axis": work.hint(t("ramp_axis_hint")); break;
            case "mask": work.hint(name("mask_hint")); break;
            case "paths": work.hint(t("paths") + " · " + t("path_manage")); break;
            case "rasterize": work.hint(t("path_bake")); break;
            case "pen": work.hint(name("pen_hint")); break;
            case "group": if (p.plane().group == 0) work.hint(name("group_hint")); break;
            case "split": case "crop":
                if (p.selection == null || p.selection.isEmpty()) work.hint(name("select_hint"));
                break;
        }
    }

    void draw(Canvas c, int width, int height, int mx, int my, long nowMs) {
        this.c = c;
        c.box(0, 20, width, height, 0xff0c1420);
        int rail = Math.min(140, width / 4);
        sw = Math.min(200, Math.max(102, width * 29 / 100));
        sx = width - 3 - sw;
        sy = 40;
        sh = height - 76;
        row = sh / 8;
        ruler(width);
        if (page == VECTOR) pathTools(rail);
        else tools(rail);
        viewport(rail + 5, 41, sx - 2, height - 37, mx, my, nowMs);
        sidebar();
        palette(width, height);
        this.c = null;
    }

    private void ruler(int width) {
        String[] ids = { "undo", "redo", "mask", "symmetry_x", "symmetry_y", "grid", "pan", "move", "zoom_less", "zoom_more", "zoom_reset" };
        String[] labels = { t("undo"), t("redo"), name("mask"), name("symmetry") + " X", name("symmetry") + " Y",
                name("grid"), work.panel.panLabel(), t("paint_move"), "−", "+", zoom + "×" };
        TitlePath path = page == VECTOR ? pathEditor.path() : null;
        boolean[] on = { false, false, path == null ? p.mask : path.mode == TitlePath.Mode.MASK,
                path == null ? p.symmetryX : path.mirrorX, path == null ? p.symmetryY : path.mirrorY, grid, pan, moving, false, false, false };
        Runnable[] actions = { () -> p.restore(false), () -> p.restore(true),
                () -> {
                    if (path == null) p.mask = !p.mask || p.plane().adjustment;
                    else p.change(() -> path.mode = on[2] ? TitlePath.Mode.DRAW : TitlePath.Mode.MASK);
                }, () -> {
                    if (path == null) p.symmetryX = !p.symmetryX;
                    else p.change(() -> path.mirrorX = !path.mirrorX);
                }, () -> {
                    if (path == null) p.symmetryY = !p.symmetryY;
                    else p.change(() -> path.mirrorY = !path.mirrorY);
                }, () -> grid = !grid,
                () -> { pan = !pan; moving = false; }, this::moveTool,
                () -> zoomAt(-1, viewportX + viewportW / 2, viewportY + viewportH / 2),
                () -> zoomAt(1, viewportX + viewportW / 2, viewportY + viewportH / 2), this::resetZoom };
        for (int i = 0; i < ids.length; i++) {
            int x = 3 + (width - 6) * i / ids.length, next = 3 + (width - 6) * (i + 1) / ids.length;
            button(ids[i], labels[i], x, 21, next - x - 1, 16, on[i], actions[i]);
        }
    }

    private void axisTool() {
        pathList = pathEditor.moving = pan = moving = original = playing = false;
        pathEditor.tool = TitlePathEditor.Tool.AXIS;
        revision = -1;
    }

    private void pathTools(int rail) {
        for (TitlePathEditor.Tool tool : TitlePathEditor.Tool.values()) {
            if (tool == TitlePathEditor.Tool.AXIS) continue;
            String id = tool.name().toLowerCase(Locale.ROOT);
            String label = tool == TitlePathEditor.Tool.IN ? name("handle") + " 1"
                    : tool == TitlePathEditor.Tool.OUT ? name("handle") + " 2" : name(id);
            button("path_" + id, label, 3, sy + sh * tool.ordinal() / 8, rail - 1, row - 1,
                    !pan && !pathEditor.moving && pathEditor.tool == tool, () -> {
                        pathList = pathEditor.moving = false;
                        pan = moving = original = playing = false;
                        revision = -1;
                        pathEditor.tool = tool;
                    });
        }
        TitlePath path = pathEditor.path();
        if (path != null && !path.hidden && path.mode != TitlePath.Mode.MOTION) {
            int split = path.mode == TitlePath.Mode.DRAW ? rail / 2 : 0;
            if (split > 0) button("path_axis", t("ramp_axis"), 3, sy + sh * 7 / 8, split - 1, row - 1,
                    pathEditor.tool == TitlePathEditor.Tool.AXIS && !pathEditor.moving, this::axisTool);
            button("rasterize", name("rasterize"), 3 + split, sy + sh * 7 / 8, rail - split - 1, row - 1, false, p::rasterize);
        }
    }

    private void pathProperties(Plane plane) {
        TitlePath path = pathEditor.path();
        if (pathList) { paths(plane, path); return; }
        if (p.art.layers.size() < TitleArtwork.MAX_LAYERS) {
            cell(1, 0, 3, "path_add", "+ " + t("layer"), false, () -> {
                p.add("");
                pathEditor.newPath();
            });
        } else work.panel.label(c, t("limit") + " " + TitleArtwork.MAX_LAYERS, sx, sy + sh / 8 + 2, sw / 3, MUTED);
        String status = path == null ? "+" : (p.activePath + 1) + "/" + plane.count();
        cell(1, 1, 3, "paths", status + " " + t("paths"), pathEditor.moving, () -> {
            pathList = true;
            pathEditor.select(p.activePath);
        });
        if (path == null) {
            work.panel.label(c, name("pen_hint"), sx, sy + sh / 4, sw, MUTED);
            return;
        }
        cell(1, 2, 3, "path_delete", t("remove") + " · " + name("node"), false, pathEditor::remove);
        TitlePath.Node node = pathEditor.node();
        spinner("path_index", name("node") + " " + (pathEditor.index + 1) + "/" + path.nodes.size(),
                sx, sy + sh * 2 / 8, sw, row - 1, d -> pathEditor.index = Math.floorMod(pathEditor.index + d, path.nodes.size()));
        number(3, "path_x", "X", node.x, 0, p.art.width - 1, value -> node.x = value);
        number(4, "path_y", "Y", node.y, 0, p.art.height - 1, value -> node.y = value);
        cell(5, 0, 2, "path_closed", name("closed"), path.closed, () -> p.change(() -> path.closed = !path.closed));
        cell(5, 1, 2, "path_motion", name("motion_path"), path.mode == TitlePath.Mode.MOTION,
                () -> p.change(() -> path.mode = path.mode == TitlePath.Mode.MOTION ? TitlePath.Mode.DRAW : TitlePath.Mode.MOTION));
        if (path.mode == TitlePath.Mode.DRAW) {
            cell(6, 0, 2, "path_fill", name("fill"), path.fill && !path.gradient, () -> p.change(() -> {
                path.fill = !path.fill || path.gradient || path.color != p.color;
                path.gradient = false;
                path.color = p.color;
            }));
            cell(6, 1, 2, "path_gradient", name("gradient"), path.fill && path.gradient, () -> p.change(() -> {
                path.fill = path.gradient = !path.gradient || path.color != p.color || path.end != p.secondary;
                path.color = p.color;
                path.end = p.secondary;
            }));
        }
        if (path.mode == TitlePath.Mode.DRAW)
            cell(7, 1, 2, "path_ramp", t("ramp"), path.ramp.used(), () -> work.panel.editGradient(null, p, path));
        if (path.mode != TitlePath.Mode.MOTION)
            cell(7, 0, path.mode == TitlePath.Mode.DRAW ? 2 : 1, "path_stroke", name("stroke") + " "
                    + java.math.BigDecimal.valueOf(path.strokeWidth()).stripTrailingZeros().toPlainString(), path.size > 0, () -> p.change(() -> {
                path.strokeWidth(path.strokeWidth() == p.size && path.stroke == p.color ? 0 : p.size);
                path.stroke = p.color;
            }));
    }

    // 路径列表与节点编辑共用同一块属性栏，小窗口无需再开一列。
    private void paths(Plane plane, TitlePath path) {
        String status = path == null ? "—" : (p.activePath + 1) + "/" + plane.count();
        spinner("path_active", t("paths") + " " + status, sx, sy + sh / 8, sw, row - 1,
                d -> pathEditor.select(p.activePath + d));
        if (plane.count() < TitleArtwork.MAX_PATHS) {
            cell(2, 0, 2, "path_new", "+ " + t("paths"), false, () -> {
                pathEditor.newPath();
                pathList = pan = original = playing = false;
                revision = -1;
            });
            if (path != null) cell(2, 1, 2, "path_duplicate", t("duplicate"), false, pathEditor::duplicate);
        } else work.panel.label(c, t("limit") + " " + TitleArtwork.MAX_PATHS, sx, sy + 2 * sh / 8 + 2, sw, MUTED);
        if (path != null) {
            if (p.activePath + 1 < plane.count()) cell(3, 0, 3, "path_up", "↑", false, () -> pathEditor.reorder(1));
            if (p.activePath > 0) cell(3, 1, 3, "path_down", "↓", false, () -> pathEditor.reorder(-1));
            cell(3, 2, 3, "path_remove", t("remove"), false, pathEditor::deletePath);
            if (path.mode != TitlePath.Mode.MOTION) {
                String[] operations = {"path_union", "path_subtract", "path_intersect", "path_exclude"};
                cell(4, 0, 1, "path_operation", t(operations[path.operation.ordinal()]), path.operation != TitlePath.Operation.ADD,
                        () -> p.change(() -> path.operation = TitlePath.Operation.values()[(path.operation.ordinal() + 1)
                                % TitlePath.Operation.values().length]));
            }
            cell(5, 0, 2, "path_hide", t("hide"), path.hidden, () -> p.change(() -> path.hidden = !path.hidden));
            cell(5, 1, 2, "path_reverse", t("path_reverse"), false, () -> p.change(path::reverse));
            cell(6, 0, 2, "path_move", t("path_move"), pathEditor.moving, () -> {
                pathList = pan = original = playing = false;
                pathEditor.moving = true;
                revision = -1;
            });
            String[] modes = {"paint", "paint_mask", "paint_motion_path"};
            cell(6, 1, 2, "path_mode", t(modes[path.mode.ordinal()]), false,
                    () -> p.change(() -> path.mode = TitlePath.Mode.values()[(path.mode.ordinal() + 1) % TitlePath.Mode.values().length]));
        }
        cell(7, 0, 1, "path_back", t("project_back"), false, () -> pathList = false);
    }

    private void tools(int rail) {
        for (Tool tool : Tool.values()) {
            int i = tool.ordinal();
            String id = tool.name().toLowerCase(Locale.ROOT);
            String label = tool == Tool.SELECT ? t("select") : name(id);
            int x = 3 + (rail * (i % 2)) / 2, y = sy + sh * (i / 2) / 8;
            int extra = tool == Tool.GRADIENT ? Math.max(13, rail / 7) : 0;
            button(id, label, x, y, rail / 2 - 1 - extra, row - 1, !pan && !moving && p.tool == tool, () -> choose(tool));
            if (extra > 0) {
                button("ramp", "+", x + rail / 2 - extra, y, extra - 1, row - 1, p.ramp.used(), () -> {
                    choose(Tool.GRADIENT);
                    work.panel.editGradient(null, p, null);
                });
                if (work.mouseX >= x + rail / 2 - extra && work.mouseX < x + rail / 2 && work.mouseY >= y
                        && work.mouseY < y + row) work.hint(t("ramp"));
            }
        }
    }

    private void palette(int width, int height) {
        int section = (width - 6) / 4;
        int first = height - 34;
        int[] shades = { p.color, p.secondary };
        for (int i = 0; i < 2; i++) {
            String text = String.format(Locale.ROOT, "#%08X", shades[i]);
            int x = 3 + i * section;
            boolean second = i == 1;
            int original = shades[i], chip = Math.min(20, section / 5);
            IntConsumer set = value -> { if (second) p.secondary = value; else p.color = value; };
            work.panel.colors.swatch(c, "paint_color_" + i, t(second ? "picker_secondary" : "picker_primary"),
                    x, first, chip, 15, original, true, set, () -> set.accept(original));
            work.field(c, "paint_color_" + i, text, text, x + chip + 1, first, section - chip - 2, 15,
                    value -> set.accept(TitleColor.parse(value, true)));
        }
        button("swap", "↔", 3 + section * 2, first, 16, 15, false, this::swap);
        int x = 21 + section * 2;
        int slot = (width - x - 3) / 2;
        spinner("size", name("size") + " " + p.size, x, first, slot, 15,
                delta -> p.size = Math.max(1, Math.min(12, p.size + delta)));
        spinner("tolerance", name("tolerance") + " " + p.tolerance, x + slot, first, slot, 15,
                delta -> p.tolerance = Math.max(0, Math.min(255, p.tolerance + delta * 4)));
        for (int i = 0; i < PALETTE.length; i++) {
            int l = 3 + (width - 6) * i / PALETTE.length;
            int r = 3 + (width - 6) * (i + 1) / PALETTE.length - 1;
            int color = PALETTE[i];
            work.region("paint_palette_" + i, l, first + 17, r - l, 14, () -> {
                if (work.shift || work.alt) p.secondary = color;
                else p.color = color;
            });
            c.box(l, first + 17, r, first + 30, color);
            if (p.secondary == color) c.box(l, first + 17, r, first + 18, 0xffffc574);
            if (p.color == color) c.box(l, first + 31, r, first + 32, ACCENT);
        }
    }

    private void spinner(String id, String label, int x, int y, int width, int height, IntConsumer move) {
        int step = Math.min(20, width / 5);
        button(id + "-", "<", x, y, step, height, false, () -> move.accept(-1));
        button(id, label, x + step + 1, y, width - 2 * step - 3, height, false, () -> move.accept(1));
        button(id + "+", ">", x + width - step - 1, y, step, height, false, () -> move.accept(1));
    }

    private void cell(int r, int column, int total, String id, String text, boolean on, Runnable action) {
        button(id, text, sx + sw * column / total, sy + sh * r / 8, sw / total - 1, row - 1, on, action);
    }

    private void number(int r, String id, String label, int value, int min, int max, IntConsumer operation) {
        int step = Math.min(20, sw / 6);
        int y = sy + sh * r / 8;
        button(id + "-", "−", sx, y, step, row - 1, false,
                () -> p.change(() -> operation.accept(Math.max(min, value - 1))));
        button(id + "+", "+", sx + sw - step - 1, y, step, row - 1, false,
                () -> p.change(() -> operation.accept(Math.min(max, value + 1))));
        work.studio.number(c, "paint_" + id, label + " " + value, Integer.toString(value),
                sx + step + 1, y, sw - 2 * step - 3, row - 1, 1, min, max, text -> {
                    int n = Integer.parseInt(text);
                    if (n < min || n > max) throw new IllegalArgumentException();
                    p.editValue(() -> operation.accept(n));
                });
    }

    private void sidebar() {
        spinner("page", t(PAGES[page]), sx, sy, sw, row - 1, d -> { page = Math.floorMod(page + d, PAGES.length); moving = false; });
        Plane plane = p.plane();
        switch (page) {
            case 0: layers(plane); break;
            case 1:
                number(1, "x", "X", plane.x, -4096, 4096, n -> {
                    int delta = n - plane.x;
                    p.group(peer -> peer.x = TitleCanvas.limit(peer.x + delta));
                });
                number(2, "y", "Y", plane.y, -4096, 4096, n -> {
                    int delta = n - plane.y;
                    p.group(peer -> peer.y = TitleCanvas.limit(peer.y + delta));
                });
                number(3, "scale_x", t("scale") + " X %", plane.scaleX, 1, 1000, n -> plane.scaleX = n);
                number(4, "scale_y", t("scale") + " Y %", plane.scaleY, 1, 1000, n -> plane.scaleY = n);
                number(5, "rotation", t("rotation"), plane.rotation, -360, 360, n -> plane.rotation = n);
                number(6, "perspective", name("perspective"), plane.perspective, -90, 90, n -> plane.perspective = n);
                cell(7, 0, 2, "mirror_x", name("mirror") + " X", plane.flipX, () -> p.change(() -> plane.flipX = !plane.flipX));
                cell(7, 1, 2, "mirror_y", name("mirror") + " Y", plane.flipY, () -> p.change(() -> plane.flipY = !plane.flipY));
                break;
            case 2:
                number(1, "opacity", t("opacity"), plane.opacity, 0, 100, n -> plane.opacity = n);
                number(2, "brightness", name("brightness"), plane.brightness, -100, 100, n -> plane.brightness = n);
                number(3, "contrast", name("contrast"), plane.contrast, -100, 100, n -> plane.contrast = n);
                number(4, "blur", t("blur"), plane.blur, 0, 8, n -> plane.blur = n);
                if (!plane.adjustment) {
                    number(5, "outline", t("outline"), plane.outline, 0, 4, n -> plane.outline = n);
                    number(6, "shadow", t("shadow"), plane.shadow, 0, 8, n -> plane.shadow = n);
                }
                cell(7, 0, 1, "adjust", name("adjust"), plane.adjustment,
                        () -> p.change(() -> p.mask = plane.adjustment = !plane.adjustment));
                break;
            case 3: frames(plane); break;
            case VECTOR: pathProperties(plane); break;
        }
    }

    private void layers(Plane plane) {
        List<Plane> planes = p.art.layers;
        String label = t("layer") + " " + (p.selected + 1) + "/" + planes.size();
        if (plane.group != 0) label += " · " + plane.group;
        spinner("layer", label, sx, sy + sh / 8, sw, row - 1,
                d -> p.select(Math.floorMod(p.selected + d, planes.size())));
        cell(2, 0, 3, "add", "+ " + t("layer"), false, () -> p.add(""));
        cell(2, 1, 3, "duplicate", t("duplicate"), false, this::duplicate);
        cell(2, 2, 3, "remove", t("remove"), false, this::remove);
        cell(3, 0, 3, "hide", t("hide"), plane.hidden, () -> p.change(() -> {
            boolean hide = !plane.hidden;
            p.group(peer -> peer.hidden = hide);
        }));
        cell(3, 1, 3, "raise", "↑", false, () -> reorder(1));
        cell(3, 2, 3, "lower", "↓", false, () -> reorder(-1));
        cell(4, 0, 2, "group", t(plane.group == 0 ? "group" : "ungroup"), plane.group > 0, () -> p.change(() -> {
            if (plane.group != 0) { plane.group = 0; return; }
            if (p.selected == 0) return;
            Plane below = planes.get(p.selected - 1);
            if (below.group == 0) {
                boolean[] used = new boolean[TitleArtwork.MAX_LAYERS + 1];
                for (Plane peer : planes) used[peer.group] = true;
                int i = 1;
                while (used[i]) i++;
                below.group = i;
            }
            plane.group = below.group;
        }));
        cell(4, 1, 2, "clip", name("clip"), plane.clip, () -> p.change(() -> plane.clip = !plane.clip));
        cell(5, 0, 2, "split", t("split"), false, p::split);
        if (p.canMerge()) cell(5, 1, 2, "merge", name("merge"), false, p::merge);
        cell(6, 0, 2, "blend", name(BLENDS[plane.blend]), plane.blend != 0,
                () -> p.change(() -> plane.blend = (plane.blend + 1) % BLENDS.length));
        cell(6, 1, 2, "crop", name("crop"), false, p::crop);
        cell(7, 0, 2, "origin", name("origin"), original, () -> {
            original = !original;
            revision = -1;
        });
        cell(7, 1, 2, "source", t("swap_asset") + " " + plane.source, false, () -> {
            if (png.isEmpty()) return;
            int next = (png.indexOf(plane.source) + 1) % png.size();
            p.change(() -> plane.source = png.get(next));
        });
    }

    private void duplicate() {
        if (p.art.layers.size() >= TitleArtwork.MAX_LAYERS) return;
        p.change(() -> {
            Plane copy = p.plane().copy();
            p.art.layers.add(p.selected + 1, copy);
            p.select(p.selected + 1);
        });
    }

    private void remove() {
        if (p.art.layers.size() == 1) return;
        p.change(() -> {
            p.art.layers.remove(p.selected);
            p.select(Math.max(0, p.selected - 1));
        });
    }

    private void reorder(int delta) {
        int index = p.selected + delta;
        if (index < 0 || index >= p.art.layers.size()) return;
        p.change(() -> {
            Collections.swap(p.art.layers, index, p.selected);
            p.select(index);
        });
    }

    private void frames(Plane plane) {
        spinner("frame", (p.frame + 1) + " / " + p.art.frames, sx, sy + sh / 8, sw, row - 1, this::step);
        cell(2, 0, 2, "new_frame", "+ " + name("frame"), false, p::addFrame);
        cell(2, 1, 2, "onion", name("onion"), onion, () -> { onion = !onion; revision = -1; });
        number(3, "frame_ms", "ms", p.art.frameMs, 20, 10000, n -> p.art.frameMs = n);
        cell(4, 0, 1, "frame_layer", t("layer") + " · " + (plane.frame == -1 ? t("any") : name("frame") + " " + (plane.frame + 1)),
                plane.frame != -1, () -> p.change(() -> plane.frame = plane.frame == -1 ? p.frame : -1));
        cell(5, 0, 1, "play", t(playing ? "pause" : "play"), playing, () -> play(work.now));
        cell(6, 0, 1, "delete_frame", t("remove") + " · " + name("frame"), false, () -> {
            if (p.art.frames <= 1) return;
            p.change(() -> {
                p.art.layers.removeIf(item -> item.frame == p.frame);
                if (p.art.layers.isEmpty()) p.art.layers.add(new Plane());
                for (Plane item : p.art.layers) if (item.frame > p.frame) item.frame--;
                p.art.frames--;
                int current = Math.min(p.frame, p.art.frames - 1);
                p.select(p.art.layers.size() - 1);
                p.chooseFrame(current);
            });
        });
    }

    private void play(long now) {
        if (!playing) started = now - (long) p.frame * p.art.frameMs;
        else p.chooseFrame(cachedFrame % p.art.frames);
        playing = !playing;
        original = false;
        revision = -1;
    }

    private void step(int delta) {
        playing = false;
        p.chooseFrame(Math.floorMod(p.frame + delta, p.art.frames));
    }

    private int u(int mx) { return Math.max(0, Math.min(p.art.width - 1, (mx - x) * p.art.width / w)); }
    private int v(int my) { return Math.max(0, Math.min(p.art.height - 1, (my - y) * p.art.height / h)); }

    private void resetZoom() {
        zoom = 1;
        pan = false;
        panX = panY = 0;
    }

    private void zoomAt(int delta, int px, int py) {
        int next = Math.max(1, Math.min(128, (int) Math.round(zoom * Math.pow(2, delta))));
        if (next == zoom || w < 1 || h < 1) return;
        if (next == 1) { resetZoom(); return; }
        int newW = Math.max(1, (int) Math.round(p.art.width * baseScale * next));
        int newH = Math.max(1, (int) Math.round(p.art.height * baseScale * next));
        panX = px - viewportX - (viewportW - newW) / 2 - (int) Math.round((px - x) * (double) newW / w);
        panY = py - viewportY - (viewportH - newH) / 2 - (int) Math.round((py - y) * (double) newH / h);
        zoom = next;
    }

    private void panFrom(int px, int py) {
        int beforeX = panX, beforeY = panY;
        work.drag((mx, my) -> { panX = beforeX + mx - px; panY = beforeY + my - py; });
    }

    void colorPreview(Canvas c, int left, int top, int width, int height) {
        if (sampledRevision != p.revision) {
            samplePixels = p.raster.composite(p.art, p.frame);
            sampledRevision = p.revision;
        }
        work.panel.colors.artwork(c, left, top, width, height, p.art.width, p.art.height,
                (px, py) -> samplePixels[py * p.art.width + px]);
    }

    private void sample(boolean second) {
        int value = samplePixels[v(work.mouseY) * p.art.width + u(work.mouseX)];
        if (second) p.secondary = value;
        else p.color = value;
        work.panel.colors.remember(value);
    }

    void alternate(String id, int button) {
        if ("paint_canvas".equals(id)) {
            if (button == 2) panFrom(work.mouseX, work.mouseY);
            else sample(work.shift);
        } else if (button == 1 && id.startsWith("paint_palette_"))
            p.secondary = PALETTE[Integer.parseInt(id.substring("paint_palette_".length()))];
    }

    private void start() {
        int px = work.mouseX, py = work.mouseY;
        boolean vector = page == VECTOR;
        boolean selecting = !vector && (p.tool == Tool.SELECT || p.tool == Tool.WAND || p.tool == Tool.LASSO);
        if (pan) { panFrom(px, py); return; }
        if (!moving && (!vector && p.tool == Tool.PICK || work.alt && !selecting)) {
            sample(work.shift);
            return;
        }
        if (original) return;
        if (playing) play(work.now);
        if (moving) {
            work.drag((mx, my) -> {
                int dx = Math.round((mx - px) * (float) p.art.width / w), dy = Math.round((my - py) * (float) p.art.height / h);
                if (work.shift) {
                    if (Math.abs(dx) > Math.abs(dy)) dy = 0;
                    else dx = 0;
                }
                p.translate(dx, dy, true);
            });
            return;
        }
        int a = u(px), b = v(py);
        if (vector) {
            if (pathList) return;
            if (!pathEditor.begin(a, b)) return;
        } else p.begin(a, b, work.shift, work.alt);
        boolean shape = vector ? pathEditor.tool == TitlePathEditor.Tool.RECT || pathEditor.tool == TitlePathEditor.Tool.ELLIPSE
                : p.tool == Tool.RECT || p.tool == Tool.ELLIPSE;
        boolean line = vector ? pathEditor.tool == TitlePathEditor.Tool.LINE : p.tool == Tool.GRADIENT;
        work.drag((mx, my) -> {
            int tx = u(mx), ty = v(my);
            if (work.shift && (shape || line)) {
                int dx = tx - a, dy = ty - b;
                if (line && Math.abs(dx) * 2 < Math.abs(dy)) tx = a;
                else if (line && Math.abs(dy) * 2 < Math.abs(dx)) ty = b;
                else {
                    int edge = Math.max(Math.abs(dx), Math.abs(dy));
                    edge = Math.min(edge, Math.min(dx < 0 ? a : p.art.width - 1 - a, dy < 0 ? b : p.art.height - 1 - b));
                    tx = a + (dx < 0 ? -edge : edge);
                    ty = b + (dy < 0 ? -edge : edge);
                }
            }
            if (vector) pathEditor.move(tx, ty);
            else p.move(tx, ty);
        });
    }

    private void viewport(int l, int t, int r, int b, int mx, int my, long now) {
        c.box(l - 1, t - 1, r + 1, b + 1, 0xff35485f);
        c.box(l, t, r, b, 0xff101d2b);
        int width = p.art.width, height = p.art.height;
        double fit = Math.min((r - l) / (double) width, (b - t) / (double) height);
        baseScale = fit < 1 ? fit : Math.floor(fit);
        double scale = baseScale * zoom;
        viewportX = l;
        viewportY = t;
        viewportW = r - l;
        viewportH = b - t;
        w = Math.max(1, (int) Math.round(width * scale));
        h = Math.max(1, (int) Math.round(height * scale));
        int rangeX = Math.max(0, (w - r + l + 1) / 2);
        int rangeY = Math.max(0, (h - b + t + 1) / 2);
        panX = Math.max(-rangeX, Math.min(rangeX, panX));
        panY = Math.max(-rangeY, Math.min(rangeY, panY));
        x = l + (r - l - w) / 2 + panX;
        y = t + (b - t - h) / 2 + panY;
        left = Math.max(x, l);
        top = Math.max(y, t);
        right = Math.min(x + w, r);
        bottom = Math.min(y + h, b);
        int frame = playing ? (int) (Math.max(0, now - started) / p.art.frameMs % p.art.frames) : p.frame;
        if (revision != p.revision || cachedFrame != frame) {
            revision = p.revision;
            cachedFrame = frame;
            pixels = original ? p.raster.read(p.plane().source, 0) : p.raster.composite(p.art, frame);
            samplePixels = pixels;
            sampledRevision = p.revision;
            if (onion && p.art.frames > 1 && !playing && !original) {
                pixels = pixels.clone();
                int[] under = p.raster.composite(p.art, Math.floorMod(frame - 1, p.art.frames));
                for (int i = 0; i < pixels.length; i++)
                    pixels[i] = over(alpha(under[i], 78), pixels[i], 0);
            }
        }
        work.region("paint_canvas", left, top, right - left, bottom - top, this::start);
        work.panel.wheel("paint_canvas", left, top, right - left, bottom - top,
                delta -> zoomAt(delta, work.mouseX, work.mouseY));
        paint(mx, my, scale);
        if (page == VECTOR && !original && !playing) pathEditor.guides(c, x, y, w, h, left, top, right, bottom);
    }

    // 按行合并同色矩形。原稿缩小时只采样视口内的可见点，放大后再次逐像素显示。
    private void paint(int mx, int my, double scale) {
        int width = p.art.width, height = p.art.height;
        TitlePaintComposite.Mapping map = p.raster.new Mapping(p.plane());
        boolean hover = !pan && !moving && mx >= left && mx < right && my >= top && my < bottom;
        int cursor = u(mx), line = v(my);
        int jump = scale >= 1 ? 1 : Math.max(1, (int) Math.ceil(Math.max(right - left, bottom - top) / 220.0));
        for (int py = top; py < bottom;) {
            int iy = v(py);
            int nextY = Math.min(bottom, y + ((iy + jump) * h + height - 1) / height);
            int run = left, last = 0;
            for (int px = left; px < right;) {
                int ix = u(px);
                int nextX = Math.min(right, x + ((ix + jump) * w + width - 1) / width);
                int shade = ((ix / 2 + iy / 2) & 1) == 0 ? 0xff35465a : 0xff566780;
                int color = over(shade, pixels[iy * width + ix], 0);
                if (p.selection != null) {
                    int local = map.source(ix, iy);
                    if (local >= 0 && p.selection.get(local)) color = mix(color, ACCENT, 86);
                }
                if (hover && (ix == cursor || p.symmetryX && ix == width - 1 - cursor)
                        && (iy == line || p.symmetryY && iy == height - 1 - line))
                    color = mix(color, p.mask ? 0xffff7878 : WHITE, 124);
                if (color != last && run < px) { c.box(run, py, px, nextY, last); run = px; }
                last = color;
                px = nextX;
            }
            if (run < right) c.box(run, py, right, nextY, last);
            py = nextY;
        }
        if (grid && scale >= 6) {
            for (int i = 1; i < width; i++) {
                int px = x + (i * w + width - 1) / width;
                if (px > left && px < right) c.box(px, top, px + 1, bottom, 0x600c1420);
            }
            for (int i = 1; i < height; i++) {
                int py = y + (i * h + height - 1) / height;
                if (py > top && py < bottom) c.box(left, py, right, py + 1, 0x600c1420);
            }
        }
        if (p.symmetryX && x + w / 2 >= left && x + w / 2 < right)
            c.box(x + w / 2, top, x + w / 2 + 1, bottom, 0xa067e5c4);
        if (p.symmetryY && y + h / 2 >= top && y + h / 2 < bottom)
            c.box(left, y + h / 2, right, y + h / 2 + 1, 0xa067e5c4);
    }
}
