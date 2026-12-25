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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.*;

/** 用真实的按钮、文件拖入和撤销栈验证图像工作区与主工程的交界。 */
class TitleArtPanelTest implements TitleEditorPanel.Canvas {
    @TempDir Path dir;
    private TitleEditorPanel panel;
    private TitleSound sound;
    private int width = 427, height = 240;
    private long now;

    @BeforeEach void open() {
        sound = new TitleSound(dir, null, null);
        panel = new TitleEditorPanel(new ConfigData(), "Minecraft", false, s -> s.substring(s.lastIndexOf('.') + 1));
        sound.attach(panel);
        panel.projects(dir, () -> {});
        click("tab_create");
    }

    @Override public void box(int x, int y, int r, int b, int color) {
        assertTrue(x >= 0 && y >= 0 && r <= width && b <= height && r > x && b > y);
    }
    @Override public void text(String text, int x, int y, int color) {
        assertTrue(x >= 0 && y >= 0 && x + width(text) <= width && y + 8 <= height, text);
    }
    @Override public int width(String text) { return text.length() * 4; }
    @Override public void preview(int x, int y, int w, int h, String a, String b, TitleTiming.Frame f, long ms) {}

    private Object get(Object target, String name) {
        try {
            Field f = target.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(target);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private void click(String... commands) {
        for (String id : commands) {
            panel.draw(this, width, height, 0, 0, ++now);
            Object button = ((List<?>) get(panel, "hits")).stream().filter(i -> id.equals(get(i, "id"))).findFirst()
                    .orElseThrow(() -> new AssertionError(id));
            panel.press((int) get(button, "x") + 2, (int) get(button, "y") + 2, 0, now);
            panel.release();
        }
    }

    @Test void oneEditPreservesSelectionAndPlayheadAndTravelsToACleanLibrary() throws Exception {
        panel.workspace.transport.seek(1765, panel.draft().style());
        click("tab_paint", "art_gold", "art_clip");
        assertEquals(1765, panel.workspace.transport.position());
        assertSame(panel.draft().style().layers.get(0), panel.workspace.layer());
        JsonObject data = panel.draft().project().toJson();
        assertEquals(6, data.get("version").getAsInt());
        assertEquals(1, data.getAsJsonArray("artworks").size());
        click("undo");
        assertEquals(1, panel.draft().project().toJson().get("version").getAsInt());
        click("redo");
        assertEquals(data, panel.draft().project().toJson());
        Path file = dir.resolve("foil.areahints");
        TitleDocument doc = new TitleDocument("金箔", panel.draft());
        TitleArchive.write(file, doc, sound.media(), Collections.emptySet());
        TitleMedia clean = new TitleMedia(dir.resolve("receiver"), null);
        assertEquals(doc.json(), TitleArchive.read(file, clean).json());
        assertEquals(1, clean.files().size());
    }

    private Path screenshot(int lines) throws Exception {
        BufferedImage screenshot = new BufferedImage(240, 120, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < lines; i++) for (int x = 80; x < 150; x++)
            for (int y = 30; y < 45; y++) if (x % 10 < 6) screenshot.setRGB(x, y + 18 * i, 0xff11ffff);
        Path reference = dir.resolve("private.png");
        ImageIO.write(screenshot, "png", reference.toFile());
        click("tab_paint", "art_screenshot");
        panel.importFiles(List.of(reference));
        return reference;
    }

    @Test void screenshotRebindingDoesNotLeakTheReferenceOrOverwriteTheSubtitle() throws Exception {
        Path reference = screenshot(1);
        click("shot_current", "shot_apply");
        assertEquals(TitleProject.Source.CURRENT, panel.draft().style().layers.get(0).source);
        assertEquals(TitleProject.Source.SUBTITLE, panel.draft().style().layers.get(1).source);
        assertTrue(TitleResources.files(new TitleDocument("绑定", panel.draft())).isEmpty());
        assertTrue(sound.media().files().isEmpty());
        assertTrue(Files.exists(reference));
        click("undo");
        assertEquals(TitleProject.Source.TITLE, panel.draft().style().layers.get(0).source);
    }

    @Test void selectedFixedCaptionIsNotImplicitPermissionToReplaceIt() throws Exception {
        click("add_layer", "layer_source-", "layer_source-", "fixed");
        "发现新区域".codePoints().forEach(panel::type);
        panel.key(257, ++now);
        Layer selected = panel.workspace.layer();
        assertEquals(Source.TEXT, selected.source);
        assertEquals("发现新区域", selected.text);
        List<Layer> rows = panel.draft().style().layers;
        Layer main = rows.get(0);
        main.x = 17;
        main.format.spacing = 3;
        main.clips.get(0).offsetMs = 140;
        main.clips.get(0).animation.keys(TitleAnimation.Property.X).add(new TitleAnimation.Key(450, 32));
        Layer before = main.copy();
        screenshot(1);
        click("shot_current", "shot_apply");
        assertEquals("发现新区域", selected.text);
        assertEquals(Source.TEXT, selected.source);
        assertEquals(Source.SUBTITLE, rows.get(1).source);
        assertEquals(3, rows.size());
        before.source = Source.CURRENT;
        assertTrue(main.sameAs(before));
        assertSame(selected, panel.workspace.layer());
    }

    @Test void exactMatchWinsAndOnlyOnePartCanUseEachUnlockedTarget() throws Exception {
        width = 320;
        height = 180;
        List<Layer> rows = panel.draft().style().layers;
        rows.get(1).locked = true;
        Layer current = new Layer(Source.CURRENT);
        current.clips.get(0).animation.keys(TitleAnimation.Property.Y).add(new TitleAnimation.Key(325, -15));
        rows.add(current);
        Layer up = new Layer(Source.UP);
        rows.add(up);
        panel.workspace.select(up, false);
        JsonObject before = panel.draft().project().toJson();
        screenshot(2);
        click("shot_current", "shot_style", "shot_next", "shot_subtitle", "art_cancel");
        assertEquals(before, panel.draft().project().toJson());
        assertFalse(panel.canUndo());
        screenshot(2);
        click("shot_current", "shot_style", "shot_next", "shot_subtitle", "shot_apply");
        assertEquals(Source.TITLE, rows.get(0).source);
        assertEquals(Source.UP, up.source);
        assertTrue(rows.get(1).locked);
        assertEquals(5, rows.size());
        assertEquals(Source.SUBTITLE, rows.get(4).source);
        assertEquals("#11FFFF", current.color);
        assertTrue(current.floating);
        assertEquals(-15, current.clips.get(0).animation.keys(TitleAnimation.Property.Y).get(0).value);
        JsonObject after = panel.draft().project().toJson();
        click("undo");
        assertEquals(before, panel.draft().project().toJson());
        assertFalse(panel.canUndo());
        click("redo");
        assertEquals(after, panel.draft().project().toJson());
        TitleLibrary library = new TitleLibrary(dir, sound.media());
        TitleLibrary.Saved saved = library.save(new TitleDocument("截图绑定", panel.draft()), null);
        assertEquals(after, library.open(saved.id).doc.project.toJson());
    }

    @Test void explicitTargetCanReplaceAnotherBindingAndNewLayerIsAlwaysAvailable() throws Exception {
        List<Layer> rows = panel.draft().style().layers;
        rows.get(0).source = Source.CURRENT;
        rows.add(new Layer(Source.CURRENT));
        rows.add(new Layer(Source.UP));
        screenshot(2);
        click("shot_current", "shot_target", "shot_layer_2", "shot_style", "shot_next", "shot_current");
        click("shot_target", "shot_layer_3", "shot_apply");
        assertNull(rows.get(0).color);
        assertEquals("#11FFFF", rows.get(2).color);
        assertEquals(Source.CURRENT, rows.get(3).source);
        assertEquals(4, rows.size());
        screenshot(2);
        click("shot_current", "shot_target", "shot_new", "shot_next", "shot_current", "shot_apply");
        assertEquals(5, rows.size());
        assertEquals(Source.CURRENT, rows.get(4).source);
    }

    @Test void aSecondMainLineCannotOverwriteTheFirstOrALockedLayer() throws Exception {
        width = 320;
        height = 180;
        List<Layer> rows = panel.draft().style().layers;
        rows.get(0).locked = true;
        rows.add(new Layer(Source.CURRENT));
        screenshot(2);
        click("shot_current", "shot_next", "shot_current", "shot_target");
        panel.draw(this, width, height, 0, 0, ++now);
        List<?> hits = (List<?>) get(panel, "hits");
        assertFalse(hits.stream().anyMatch(hit -> "shot_layer_0".equals(get(hit, "id"))));
        assertFalse(hits.stream().anyMatch(hit -> "shot_layer_2".equals(get(hit, "id"))));
        click("shot_target_back", "shot_style", "shot_apply");
        assertEquals(Source.TITLE, rows.get(0).source);
        assertNull(rows.get(2).color);
        assertEquals(4, rows.size());
        assertEquals("#11FFFF", rows.get(3).color);
    }

    private void enter(String id, String value) {
        click(id);
        value.codePoints().forEach(cp -> assertTrue(panel.type(cp)));
        assertTrue(panel.key(257, ++now));
    }

    private static TitleContext domain(String name) {
        return TitleContext.create("A", "主世界", null, "simple",
                new TitleContext.Node(name, 1, null, null, null, null, null), n -> null);
    }

    @Test void cornerAndLowerCaptionsCanBeCorrectedReboundAndReopenedWithoutSharingTheScreenshot() throws Exception {
        width = 320;
        height = 180;
        for (int start : new int[]{248, 134}) {
            panel = new TitleEditorPanel(new ConfigData(), "Minecraft", true, s -> s.substring(s.lastIndexOf('.') + 1));
            sound.attach(panel);
            panel.projects(dir, () -> {});
            panel.liveContext(domain("南渡"));
            panel.fonts(List.of("harbor.ttf"));
            BufferedImage scene = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            for (int y = 132; y < 146; y++) for (int dx = 0; dx < 53; dx++)
                if (dx % 8 < 5) scene.setRGB(start + dx, y, 0xffe6b852);
            Path png = dir.resolve("private-" + start + ".png");
            ImageIO.write(scene, "png", png.toFile());
            click("tab_create", "tab_paint", "art_screenshot");
            panel.importFiles(List.of(png));
            click("shot_current", "shot_split_x", "shot_undo", "shot_correct");
            enter("shot_x", Integer.toString(start + 24));
            enter("shot_y", "128");
            enter("shot_size", "14");
            enter("shot_color", "#fFc456");
            enter("shot_spacing", "4");
            enter("shot_outline", "2");
            click("shot_shadow", "shot_font", "shot_back", "shot_apply", "play");
            assertTrue(panel.workspace.transport.playing());
            Layer main = panel.draft().style().layers.get(0);
            assertEquals(Source.CURRENT, main.source);
            assertEquals("南渡", panel.frames(850).get(0).rows.get(0).parts.get(0).text);
            assertEquals(start + 24 - width / 2, main.x);
            assertEquals(83, main.y);
            assertEquals(14 / (7 * panel.textScale(false)), main.scale, .001);
            assertEquals("#FFC456", main.color);
            assertEquals(2, main.format.spacing);
            assertEquals(2, main.format.outline);
            assertTrue(main.format.shadow);
            assertEquals("harbor.ttf", main.format.font);
            click("play");
            // 字体候选名独立测试。分享时改回继承，不要求本机真的安装测试字体。
            main.format.font = "";
            TitleLibrary library = new TitleLibrary(dir, sound.media());
            TitleLibrary.Saved saved = library.save(new TitleDocument("位置" + start, panel.draft()), null);
            TitleDocument reopened = library.open(saved.id).doc;
            panel.load(new TitleDraft(reopened, saved.id));
            panel.liveContext(domain("石桥"));
            assertEquals("石桥", panel.frames(850).get(0).rows.get(0).parts.get(0).text);
            assertEquals(83, panel.draft().style().layers.get(0).y);
            Path archive = dir.resolve("handoff-" + start + ".areahints");
            TitleArchive.write(archive, reopened, sound.media(), Collections.emptySet());
            TitleMedia clean = new TitleMedia(dir.resolve("receiver"), null);
            TitleDocument imported = TitleArchive.read(archive, clean);
            assertTrue(TitleResources.files(imported).isEmpty());
            assertTrue(clean.files().isEmpty());
            assertFalse(imported.json().toString().contains("private-"));
            assertFalse(imported.project.toJson().has("artworks"));
        }
    }

    @Test void cancelReturnsToTheExactDraftInCompactMode() {
        width = 320;
        height = 180;
        JsonObject before = panel.draft().project().toJson();
        click("tab_paint", "art_new", "art_cancel");
        assertEquals(before, panel.draft().project().toJson());
        assertFalse(panel.canUndo());
    }

    @Test void detachingAnIdenticalCopyIsUndoableAndOnlySharedReferencesUpdateTogether() {
        click("tab_paint", "art_gold", "art_clip", "duplicate");
        TitleProject.Style style = panel.draft().style();
        TitleProject.Layer original = style.layers.get(0);
        assertSame(original.art, panel.workspace.layer().art);
        TitleProject saved = panel.draft().project().copy();
        click("tab_paint", "art_edit", "art_copy");
        assertNotSame(original.art, panel.workspace.layer().art);
        assertFalse(saved.sameAs(panel.draft().project()));
        click("undo");
        assertEquals(3, panel.draft().style().layers.size());
        assertSame(panel.draft().style().layers.get(0).art, panel.workspace.layer().art);
        click("tab_paint", "art_edit", "paint_page+", "paint_mirror_x", "art_save");
        assertTrue(panel.draft().style().layers.get(0).art.layers.get(0).flipX);
        assertFalse(saved.styles.get(0).layers.get(0).art.layers.get(0).flipX);
    }

    @Test void screenshotCanSupplyOnlyAnExplicitCropWhileTheFullReferenceStaysLocal() throws Exception {
        BufferedImage screenshot = new BufferedImage(200, 120, BufferedImage.TYPE_INT_RGB);
        for (int x = 70; x < 130; x++) for (int y = 30; y < 40; y++) screenshot.setRGB(x, y, 0xffeeee00);
        screenshot.setRGB(150, 100, 0xff00ffff);
        Path path = dir.resolve("private.png");
        ImageIO.write(screenshot, "png", path.toFile());
        click("tab_paint", "art_screenshot");
        panel.importFiles(List.of(path));
        click("shot_image", "shot_apply");
        TitleArtwork crop = panel.draft().style().layers.get(2).art;
        assertEquals(60, crop.width);
        assertEquals(10, crop.height);
        assertEquals(0xffeeee00, crop.frame(0, sound.media()).getRGB(20, 1));
        assertEquals(1, sound.media().files().size());
        assertFalse(sound.media().files().contains("private.png"));
    }

    @Test void openingFromLayersUsesThatPageSelectionEvenWithAnOlderCanvasSelection() {
        click("tab_paint", "art_new", "art_insert", "tab_paint", "art_gold", "art_insert");
        assertEquals(3, panel.workspace.index());
        click("tab_layers", "select_layer_2", "image_edit", "paint_page+", "paint_mirror_x", "art_save");
        assertTrue(panel.draft().style().layers.get(2).art.layers.get(0).flipX);
        assertFalse(panel.draft().style().layers.get(3).art.layers.get(0).flipX);
        assertEquals(2, panel.workspace.index());
    }

    @Test void cancellingADropDoesNotRepairAnotherProjectsMissingPicture() throws Exception {
        TitleDocument saved = new TitleDocument("原稿缺失", panel.draft());
        saved.images.add("Lost.png");
        new TitleLibrary(dir, sound.media()).save(saved, null);
        Path source = dir.resolve("lost.png");
        ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "png", source.toFile());
        click("tab_paint");
        panel.importFiles(List.of(source));
        click("art_cancel");
        assertFalse(sound.media().available("lost.png"));
        assertTrue(sound.media().available("lost-2.png"));
        assertFalse(panel.canUndo());
    }
}
