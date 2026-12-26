package areahint.titleeditor;

import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 图像工作区只在确认时替换草稿引用，主时间轴的选择、播放头和撤销栈留在原处。 */
final class TitleArtPanel {
    final TitleWorkspace work;
    final TitleMedia media;
    private final List<String> files = new ArrayList<>();
    private int index, width = 32, height = 32;
    private final Layer target;
    private TitlePaintPanel paint;
    private TitleScreenshotPanel screenshot;
    private boolean editing, waiting, confirm;
    private float speed;
    private String message;
    private long until;

    TitleArtPanel(TitleWorkspace work, TitleMedia media) {
        this.work = work;
        this.media = media;
        target = work.layer();
        speed = target != null && target.art != null ? target.textureSpeed : 8;
        for (String id : media.files()) if (TitleMedia.validImage(id)) files.add(id);
    }

    private String t(String id) { return work.t(id); }

    void error(String id) {
        message = t(id);
        until = work.now + 4000;
    }

    private boolean editable() { return target != null && !target.locked && target.source != Source.COMPONENT; }

    boolean editsProject(String id) {
        switch (id) {
            case "shot_apply": case "art_save": case "art_copy": case "art_swap":
            case "art_clip": case "art_detach": case "art_insert": return true;
            case "art_speed": return paint == null;
            default: return false;
        }
    }

    private void start(TitleArtwork art, boolean edit) {
        editing = edit;
        paint = new TitlePaintPanel(work, art, media);
        waiting = false;
    }

    void edit() {
        if (editable() && target.art != null) start(target.art, true);
    }

    void tool(String name) {
        if (paint != null) paint.tool(name);
    }

    private static TitleArtwork blank(int width, int height, String id) {
        TitleArtwork art = new TitleArtwork(width, height);
        TitleArtwork.Plane base = new TitleArtwork.Plane();
        base.source = id;
        art.layers.add(base);
        return art;
    }

    void open(String id) {
        BufferedImage image = media.image(id);
        if (image == null) { error("asset_missing"); return; }
        start(image(id, image), false);
    }

    // 从素材库拖入与进入绘画共用同一张独立原稿，保留文件引用和原图宽高比。
    static TitleArtwork image(String id, BufferedImage image) {
        double scale = Math.min(1, 512.0 / Math.max(image.getWidth(), image.getHeight()));
        return blank(Math.max(1, (int) Math.round(image.getWidth() * scale)),
                Math.max(1, (int) Math.round(image.getHeight() * scale)), id);
    }

    // 原创金箔由可循环的斜向亮带与固定种子的颗粒组成，作为普通可替换 PNG 保存。
    private void foil() {
        BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        Random particles = new Random(4917);
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 64; x++) {
                double angle = (x + 2 * y) * Math.PI / 32;
                double shade = .48 + .23 * Math.cos(angle * 3) + .09 * Math.sin(angle * 7)
                        + .35 * (particles.nextDouble() - .5);
                int r = 180 + (int) (75 * shade), g = 100 + (int) (139 * shade), b = 16 + (int) (100 * shade);
                image.setRGB(x, y, 0xff000000 | r << 16 | g << 8 | b);
            }
        }
        try { open(media.store(image)); }
        catch (IOException failure) { error("project_write_error"); }
    }

    void drop(List<Path> paths) {
        try {
            if (confirm || paths.size() != 1 || !TitleMedia.validImage(paths.get(0).getFileName().toString()))
                throw new IOException();
            if (waiting || screenshot != null) {
                screenshot = new TitleScreenshotPanel(this, TitleMedia.reference(paths.get(0)));
                waiting = false;
            } else {
                String id = media.add(paths.get(0), work.panel.reservedForImport());
                if (paint != null) paint.add(id);
                else open(id);
            }
        } catch (IOException | RuntimeException invalid) { error("asset_error"); }
    }

    void release() {
        if (paint != null) paint.release();
        if (screenshot != null) screenshot.release();
    }

    void colorPreview(Canvas c, int x, int y, int w, int h) {
        if (paint != null) paint.colorPreview(c, x, y, w, h);
        else if (screenshot != null) screenshot.colorPreview(c, x, y, w, h);
    }

    void alternate(String id, int button) {
        if (!confirm && paint != null) paint.alternate(id, button);
    }

    void abort() {
        if (paint != null) paint.abort();
        if (screenshot != null) screenshot.abort();
    }

    boolean key(int key, boolean ctrl, boolean shift) {
        if (key == 256) {
            if (paint == null && screenshot == null) work.panel.leavePaint(false);
            else confirm = !confirm;
            return true;
        }
        if (!confirm && paint != null) return paint.key(key, ctrl, shift);
        return false;
    }

    void finish() {
        work.project().legacyLayout = false;
        if (work.panel.sound() != null) work.panel.sound().refreshPreview();
        work.audio.library.refresh(null);
        work.panel.leavePaint(true);
    }

    // 按即将提交的快照验证引用上限，失败时仍可返回绘画并继续减小工程。
    boolean fits(java.util.function.Consumer<TitleDraft> edit) {
        TitleDraft probe = new TitleDraft(work.panel.draft());
        edit.accept(probe);
        TitleDocument doc = new TitleDocument("preview", probe);
        if (TitleResources.files(doc).size() > TitleDocument.MAX_IMAGES || TitleProject.read(doc.project.toJson()) == null) {
            error("limit");
            return false;
        }
        return true;
    }

    private enum Action { INSERT, CLIP, SAVE, COPY, SWAP, DETACH }

    private void commit(Action action) {
        if (action == Action.INSERT && work.style().layers.size() >= TitleProject.MAX_LAYERS) {
            error("limit");
            return;
        }
        try {
            TitleArtwork result = action == Action.DETACH ? null : paint.save();
            int selected = work.index();
            java.util.function.Consumer<TitleDraft> update = draft -> {
                if (action == Action.INSERT) {
                    Layer layer = new Layer(Source.IMAGE);
                    layer.floating = true;
                    layer.y = 32;
                    layer.art = result;
                    draft.style().layers.add(layer);
                } else if (action == Action.SAVE) {
                    TitleArtwork original = draft.style().layers.get(selected).art;
                    draft.project().eachLayer(layer -> {
                        if (layer.art == original) layer.art = result;
                    });
                } else {
                    Layer layer = draft.style().layers.get(selected);
                    layer.art = result;
                    if (action == Action.CLIP) layer.textureSpeed = speed;
                    if (action == Action.DETACH) layer.textureSpeed = 0;
                }
            };
            if (!fits(update)) return;
            update.accept(work.panel.draft());
            if (action == Action.INSERT) work.select(work.style().layers.get(work.style().layers.size() - 1), false);
            finish();
        } catch (IOException | RuntimeException failure) { error("project_write_error"); }
    }

    private void size(Canvas c, int x, int y, int w, boolean horizontal) {
        int size = horizontal ? width : height;
        work.field(c, horizontal ? "art_width" : "art_height", (horizontal ? "W " : "H ") + size,
                Integer.toString(size), x, y, w, 17, text -> {
                    int value = Integer.parseInt(text);
                    if (value < 1 || value > TitleArtwork.MAX_SIZE) throw new IllegalArgumentException();
                    if (horizontal) width = value;
                    else height = value;
                });
    }

    void draw(Canvas c, int w, int h) {
        c.box(0, 0, w, h, 0xff0c1520);
        if (confirm) {
            int x = w / 4;
            work.panel.label(c, t("project_dirty"), x, h / 2 - 18, w / 2, WHITE);
            work.button(c, "art_resume", t("project_back"), x, h / 2, x - 1, 18, true, () -> confirm = false);
            work.button(c, "art_cancel", t("project_discard"), 2 * x, h / 2, x, 18, false, () -> work.panel.leavePaint(false));
        } else if (screenshot != null) screenshot.draw(c, w, h);
        else if (paint == null) hub(c, w, h);
        else {
            paint.draw(c, w, h, work.mouseX, work.mouseY, work.now);
            int part = (w - 6) / 4;
            work.panel.helpButton(c, 3, 2);
            work.button(c, "art_cancel", t("cancel"), 20, 2, part - 18, 16, false, () -> {
                if (paint.dirty()) confirm = true;
                else work.panel.leavePaint(false);
            });
            if (editing) {
                work.button(c, "art_save", t("art_shared"), 3 + part, 2, part - 1, 16, true, () -> commit(Action.SAVE));
                work.button(c, "art_copy", t("art_copy"), 3 + 2 * part, 2, part - 1, 16, false, () -> commit(Action.COPY));
            } else if (editable()) {
                if (target.source == Source.IMAGE) {
                    work.button(c, "art_swap", t("swap_asset"), 3 + part, 2, part * 2 - 1, 16, true, () -> commit(Action.SWAP));
                } else {
                    work.button(c, "art_clip", t("art_clip"), 3 + part, 2, part - 1, 16, true, () -> commit(Action.CLIP));
                    speed(c, 3 + part * 2, 2, part - 1, 16);
                }
            }
            work.button(c, "art_insert", "+ " + t("image"), 3 + 3 * part, 2, part, 16, true, () -> commit(Action.INSERT));
        }
        if (message != null && work.now < until || work.studio.invalid())
            work.hint(work.studio.invalid() ? t("invalid") : message);
    }

    private void speed(Canvas c, int x, int y, int w, int h) {
        work.field(c, "art_speed", t("art_speed") + " " + speed, Float.toString(speed), x, y, w, h, value -> {
            float n = new java.math.BigDecimal(value).floatValue();
            if (!(n >= -4096 && n <= 4096)) throw new IllegalArgumentException();
            speed = n;
            if (paint == null && editable() && target.art != null) target.textureSpeed = n;
        });
    }

    private void hub(Canvas c, int w, int h) {
        int span = Math.min(520, w - 16), left = (w - span) / 2, part = span / 2, right = left + part + 1;
        int top = Math.max(4, (h - 175) / 2);
        c.box(left - 4, top - 3, left + span + 4, top + 171, 0xff1a293b);
        String focus = target == null ? "—" : (work.index() + 1) + " · "
                + t(TitleStudioPanel.SOURCES[target.source.ordinal()]).replace("%s", String.valueOf(target.n));
        work.panel.label(c, t("paint") + "   /   " + focus, left + 2, top + 4, span - 75, ACCENT);
        work.button(c, "art_back", t("project_back"), left + span - 70, top, 70, 17, false, () -> work.panel.leavePaint(false));
        if (waiting) {
            work.panel.label(c, t("shot_drop"), left + 5, top + 48, span - 10, WHITE);
            work.panel.label(c, t("shot_private"), left + 5, top + 70, span - 10, MUTED);
            if (work.panel.sound() != null) work.button(c, "shot_import", t("import_audio") + " PNG",
                    left, top + 98, span, 19, true, work.panel.sound()::choose);
            return;
        }
        int y = top + 24;
        work.button(c, "art_new", "+ " + t("paint_pixel"), left, y, part - 2, 17, false, () -> start(blank(width, height, ""), false));
        size(c, right, y, part / 2 - 2, true);
        size(c, right + part / 2, y, part / 2 - 2, false);
        work.button(c, "art_gold", t("art_gold"), left, y + 20, part - 2, 17, false, this::foil);
        work.button(c, "art_screenshot", t("art_screenshot"), right, y + 20, part - 2, 17, false, () -> waiting = true);
        work.button(c, "art_vector", "+ " + t("paint_vector"), right, y + 86, part - 2, 17, false, () -> {
            start(blank(width, height, ""), false);
            paint.tool("vector");
        });
        if (work.panel.sound() != null)
            work.button(c, "art_import", t("import_audio") + " PNG", left, y + 40, part - 2, 17, false, work.panel.sound()::choose);
        if (!files.isEmpty()) {
            work.button(c, "art_prev", "<", right, y + 40, 17, 17, false, () -> index = Math.floorMod(index - 1, files.size()));
            work.button(c, "art_open", files.get(index), right + 18, y + 40, part - 38, 17, false, () -> open(files.get(index)));
            work.button(c, "art_next", ">", right + part - 19, y + 40, 17, 17, false, () -> index = (index + 1) % files.size());
        }
        if (editable() && target.art != null) {
            work.button(c, "art_edit", t("art_edit") + "  " + target.art.width + "×" + target.art.height,
                    left, y + 65, part - 2, 18, true, this::edit);
            if (target.source != Source.IMAGE) {
                speed(c, right, y + 65, part - 2, 18);
                work.button(c, "art_detach", t("art_detach"), left, y + 86, part - 2, 17, false, () -> commit(Action.DETACH));
            }
        }
        work.panel.label(c, t("image_only"), left + 2, y + 113, span - 4, MUTED);
        work.panel.label(c, t("shot_private"), left + 2, y + 129, span - 4, MUTED);
    }
}
