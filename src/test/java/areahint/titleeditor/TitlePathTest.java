package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 通过绘画和创作页真实按钮检查路径、控制柄、共享原稿、历史、时间轴与移交。 */
class TitlePathTest implements TitleEditorPanel.Canvas {
    @TempDir Path directory;
    private TitleEditorPanel panel;
    private TitleMedia media;
    private int width = 427, height = 240;
    private long now;

    @BeforeEach void open() {
        panel = new TitleEditorPanel(new ConfigData(), "Minecraft", false, key -> key.substring(key.lastIndexOf('.') + 1));
        TitleSound sound = new TitleSound(directory, null, null);
        sound.attach(panel);
        media = sound.media();
        panel.projects(directory, () -> {});
        click("tab_create");
    }

    @Override public void box(int x, int y, int r, int b, int color) {
        assertTrue(x >= 0 && y >= 0 && x < r && y < b && r <= width && b <= height);
    }
    @Override public void text(String text, int x, int y, int color) {
        assertTrue(x >= 0 && y >= 0 && x + width(text) <= width && y + 8 <= height, text);
    }
    @Override public int width(String text) { return text.length() * 4; }
    @Override public void preview(int x, int y, int w, int h, String main, String sub, TitleTiming.Frame frame, long ms) {}

    private Object field(Object object, String name) {
        try {
            Field field = object.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(object);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private int[] button(String id) {
        panel.draw(this, width, height, 0, 0, ++now);
        List<?> hits = (List<?>) field(panel, "hits");
        Object hit = hits.stream().filter(h -> id.equals(field(h, "id"))).findFirst().orElseThrow(() ->
                new AssertionError(id + " / " + hits.stream().map(h -> field(h, "id")).toList()));
        return new int[]{(int) field(hit, "x"), (int) field(hit, "y"), (int) field(hit, "w"), (int) field(hit, "h")};
    }

    private void click(String... ids) {
        for (String id : ids) {
            int[] b = button(id);
            panel.press(b[0] + 2, b[1] + 2, 0, now);
            panel.release();
        }
    }

    private void drag(int x, int y, int u, int v) {
        int[] b = button("paint_canvas");
        panel.press(b[0] + b[2] * (2 * x + 1) / 64, b[1] + b[3] * (2 * y + 1) / 64, 0, now);
        panel.drag(b[0] + b[2] * (2 * u + 1) / 64, b[1] + b[3] * (2 * v + 1) / 64);
        panel.release();
    }

    private void x(int value) {
        click("paint_path_x");
        Integer.toString(value).codePoints().forEach(cp -> assertTrue(panel.type(cp)));
        assertTrue(panel.key(257, ++now));
    }

    private Layer layer(int index) { return panel.draft().style().layers.get(index); }
    private TitlePath path(int index) { return layer(index).art.layers.get(0).path; }

    @Test void symmetryHandlesSharedEditsAndDetachedCopiesSurviveARealExport() throws Exception {
        width = 320;
        height = 180;
        click("tab_paint", "art_vector", "paint_symmetry_x", "paint_symmetry_y", "paint_path_ellipse");
        drag(3, 4, 13, 12);
        click("paint_path_gradient", "paint_path_node");
        drag(8, 4, 9, 2);
        click("paint_path_out");
        drag(9, 2, 12, 6);
        click("art_insert");
        TitlePath path = path(2);
        assertTrue(path.mirrorX && path.mirrorY && path.closed && path.gradient && path.fill);
        assertEquals(4, path.nodes.size());
        TitlePath.Node top = path.nodes.get(0);
        assertEquals(9, top.x);
        assertEquals(2, top.y);
        assertEquals(3, top.outX);
        assertEquals(4, top.outY);
        BufferedImage ornament = layer(2).art.frame(0, media);
        for (int x : new int[]{8, 23}) for (int y : new int[]{8, 23}) assertEquals(255, ornament.getRGB(x, y) >>> 24);
        assertEquals(0, ornament.getRGB(16, 16));
        assertTrue(media.files().isEmpty());
        assertEquals(10, panel.draft().project().toJson().get("version").getAsInt());

        click("duplicate", "tab_paint", "art_edit", "paint_page-");
        x(10);
        click("art_save");
        assertSame(layer(2).art, layer(3).art);
        assertEquals(10, path(2).nodes.get(0).x);
        click("tab_paint", "art_edit", "paint_page-");
        x(11);
        click("art_copy");
        assertNotSame(layer(2).art, layer(3).art);
        assertEquals(10, path(2).nodes.get(0).x);
        assertEquals(11, path(3).nodes.get(0).x);
        click("undo");
        assertSame(layer(2).art, layer(3).art);
        click("redo");
        TitleDocument doc = new TitleDocument("花饰", panel.draft());
        Path file = directory.resolve("ornament.areahints");
        TitleArchive.write(file, doc, media, Collections.emptySet());
        TitleMedia clean = new TitleMedia(directory.resolve("other"), null);
        TitleDocument imported = TitleArchive.read(file, clean);
        assertEquals(doc.json(), imported.json());
        assertTrue(clean.files().isEmpty());
        TitlePaint reopened = new TitlePaint(imported.project.styles.get(0).layers.get(3).art, clean);
        reopened.restore(false);
        assertEquals(10, reopened.plane().path.nodes.get(0).x);
        reopened.restore(true);
        reopened.change(() -> reopened.plane().path.nodes.get(0).x = 12);
        imported.project.styles.get(0).layers.get(3).art = reopened.save();
        Path again = directory.resolve("revised.areahints");
        TitleArchive.write(again, imported, clean, Collections.emptySet());
        TitleDocument revised = TitleArchive.read(again, media);
        assertEquals(12, revised.project.styles.get(0).layers.get(3).art.layers.get(0).path.nodes.get(0).x);
        assertEquals(10, revised.project.styles.get(0).layers.get(2).art.layers.get(0).path.nodes.get(0).x);
    }

    @Test void maskClipsMovingTextureAndCanBeRevisedAfterChangingTheSource() throws Exception {
        BufferedImage replacement = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        replacement.setRGB(0, 0, 0xff3366ee);
        String other = media.store(replacement);
        click("tab_paint", "art_gold", "paint_page-", "paint_path_rect");
        drag(4, 6, 27, 28);
        click("paint_mask", "art_clip");
        assertEquals(Source.TITLE, layer(0).source);
        assertEquals(8, layer(0).textureSpeed);
        assertEquals(TitlePath.Mode.MASK, path(0).mode);
        BufferedImage foil = layer(0).art.frame(0, media);
        assertEquals(0, foil.getRGB(0, 0));
        assertEquals(255, foil.getRGB(32, 16) >>> 24);
        TitleDocument doc = new TitleDocument("纹理", panel.draft());
        Path file = directory.resolve("mask.areahints");
        TitleArchive.write(file, doc, media, Collections.emptySet());
        TitleMedia clean = new TitleMedia(directory.resolve("receiver"), null);
        TitleDocument imported = TitleArchive.read(file, clean);
        Layer receiver = imported.project.styles.get(0).layers.get(0);
        TitlePaint p = new TitlePaint(receiver.art, clean);
        String original = p.plane().source;
        String local = clean.store(media.image(other));
        p.change(() -> p.plane().source = local);
        p.change(() -> p.plane().path.nodes.get(0).x = 14);
        assertEquals(0xff3366ee, p.preview(0).getRGB(32, 16));
        p.restore(false);
        p.restore(false);
        assertEquals(original, p.plane().source);
        p.restore(true);
        p.restore(true);
        assertEquals(14, p.plane().path.nodes.get(0).x);
        receiver.art = p.save();
        Path edited = directory.resolve("mask-edited.areahints");
        TitleArchive.write(edited, imported, clean, Collections.emptySet());
        TitleDocument received = TitleArchive.read(edited, media);
        TitleArtwork art = received.project.styles.get(0).layers.get(0).art;
        assertEquals(0xff3366ee, art.frame(0, media).getRGB(32, 16));
        assertEquals(14, art.layers.get(0).path.nodes.get(0).x);
    }

    @Test void straightAndCurvedMotionUsesTheAbsoluteSourceClockAndThePlaneTransform() {
        click("tab_paint", "art_vector", "paint_path_line");
        drag(4, 4, 24, 12);
        click("paint_path_motion", "art_clip");
        Layer layer = layer(0);
        TitleAnimation a = layer.clips.get(0).animation;
        TitleTiming timing = panel.draft().timing();
        long mid = timing.totalMs() / 2;
        assertEquals(10, a.pose(layer, timing, mid, 1).x, .01);
        assertEquals(4, a.pose(layer, timing, mid, 1).y, .01);
        assertEquals(0, a.pose(layer, timing, 0, 1).x, .01);
        assertEquals(10, a.pose(layer, timing, mid, 1).x, .01);
        layer.art.layers.get(0).rotation = 90;
        assertEquals(-4, a.pose(layer, timing, mid, 1).x, .01);
        assertEquals(10, a.pose(layer, timing, mid, 1).y, .01);
        assertTrue(layer.art.missing(mid, media));
        click("tab_paint", "art_vector", "paint_path_pen");
        drag(2, 2, 10, 2);
        drag(20, 20, 20, 26);
        click("art_insert");
        assertEquals(14, path(2).point(.5, false), .001);
        assertEquals(8.75, path(2).point(.5, true), .001);
    }

    @Test void rasterizationIsExplicitAndHistoryAndMalformedPathVersionsAreChecked() {
        click("tab_paint", "art_vector", "paint_path_rect");
        drag(3, 4, 19, 25);
        click("paint_path_fill", "paint_rasterize", "art_insert");
        assertNull(path(2));
        assertFalse(layer(2).art.layers.get(0).ink.isEmpty());
        assertEquals(255, layer(2).art.frame(0, media).getRGB(10, 10) >>> 24);
        JsonObject data = panel.draft().project().toJson();
        assertEquals(10, data.get("version").getAsInt());
        assertNotNull(TitleProject.read(data));
        data.addProperty("version", 6);
        assertNull(TitleProject.read(data));
        data.addProperty("version", 10);
        var history = data.getAsJsonArray("artworks").get(0).getAsJsonObject().getAsJsonArray("history");
        JsonObject path = history.get(history.size() - 1).getAsJsonObject().getAsJsonArray("layers").get(0)
                .getAsJsonObject().getAsJsonObject("path");
        path.getAsJsonArray("nodes").get(0).getAsJsonObject().addProperty("x", 99);
        assertNull(TitleProject.read(data));
        layer(2).art.history.clear();
        assertEquals(6, panel.draft().project().toJson().get("version").getAsInt());
    }

    @Test void canvasEntryEditsVectorAndKeepsReplaceableTexturePerspectiveHealingAndCutout() throws Exception {
        width = 720;
        height = 450;
        BufferedImage source = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) source.setRGB(x, y, 0xff446688);
        source.setRGB(16, 16, 0xff331122);
        String id = media.store(source);
        click("tab_paint", "art_vector", "paint_path_rect");
        drag(4, 4, 27, 27);
        click("art_insert", "show_content", "image_vector");
        x(6);
        click("paint_page+", "paint_source", "paint_heal");
        drag(16, 16, 16, 16);
        click("paint_cutout");
        drag(0, 0, 0, 0);
        click("paint_page+", "paint_perspective");
        "40".codePoints().forEach(cp -> assertTrue(panel.type(cp)));
        assertTrue(panel.key(257, ++now));
        click("art_save");
        TitleArtwork art = layer(2).art;
        TitleArtwork.Plane plane = art.layers.get(0);
        assertEquals(id, plane.source);
        assertEquals(6, plane.path.nodes.get(0).x);
        assertEquals(40, plane.perspective);
        assertFalse(plane.ink.isEmpty());
        assertFalse(plane.mask.isEmpty());
        assertEquals(0, art.frame(0, media).getRGB(0, 0));
        assertEquals(0xff446688, art.frame(0, media).getRGB(16, 16));
        assertEquals(0xff331122, media.image(id).getRGB(16, 16));
        assertTrue(TitlePaintComposite.target(plane, 32, 32, 27, 27, false)
                > TitlePaintComposite.target(plane, 32, 32, 27, 4, false));
    }

    @Test void vectorAndPixelMasksIntersectBeforeTheAdjustmentAndRemainReversible() throws Exception {
        TitleArtwork art = new TitleArtwork(33, 33);
        art.layers.add(new TitleArtwork.Plane());
        TitlePaint p = new TitlePaint(art, media);
        TitlePath path = p.plane().path = new TitlePath();
        path.shape(2, 2, 16, 16, false, false);
        path.mirrorX = path.mirrorY = path.fill = true;
        path.size = 0;
        path.color = 0x80607080;
        assertEquals(128, p.preview(0).getRGB(8, 8) >>> 24);
        assertEquals(p.preview(0).getRGB(8, 8), p.preview(0).getRGB(24, 24));
        p.tool = TitlePaint.Tool.ERASE;
        p.begin(8, 8);
        p.release();
        assertEquals(0, p.preview(0).getRGB(8, 8));
        assertNotNull(p.plane().path);
        p.add("");
        p.plane().adjustment = true;
        p.plane().brightness = 100;
        TitlePath mask = p.plane().path = new TitlePath();
        mask.shape(6, 6, 14, 14, false, false);
        mask.mode = TitlePath.Mode.MASK;
        p.mask = true;
        p.tool = TitlePaint.Tool.PENCIL;
        p.begin(10, 10);
        p.release();
        assertEquals(0x80607080, p.preview(0).getRGB(10, 10));
        assertEquals(0x80ffffff, p.preview(0).getRGB(11, 10));
        assertEquals(0x80607080, p.preview(0).getRGB(22, 22));
        assertFalse(p.canMerge());
        p.rasterize();
        assertNull(p.plane().path);
        assertEquals(0x80607080, p.preview(0).getRGB(10, 10));
        assertEquals(0x80ffffff, p.preview(0).getRGB(11, 10));
        TitlePaint receiver = new TitlePaint(p.save(), media);
        receiver.restore(false);
        assertEquals(TitlePath.Mode.MASK, receiver.plane().path.mode);
    }
}
