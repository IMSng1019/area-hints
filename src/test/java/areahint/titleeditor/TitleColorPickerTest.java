package areahint.titleeditor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 从实际入口调色，检查临时试色不会越过弹窗写入其他图层或污染工程历史。 */
class TitleColorPickerTest extends TitleControls {
    private int previewRight;
    private final java.util.List<String> labels = new java.util.ArrayList<>();
    @Override public void text(String text, int x, int y, int color) {
        super.text(text, x, y, color);
        labels.add(text);
    }
    @Override public void preview(int x, int y, int w, int h, String main, String sub, TitleTiming.Frame frame, long ms) {
        previewRight = x + w;
    }

    @Test void separatePreviewNeverSubmitsUnderlyingToolbarTextOrTitleUnderThePicker() {
        for (int[] size : new int[][]{{320,180},{427,240},{720,450},{1280,720}}) {
            width = size[0]; height = size[1];
            click("tab_layers", "swatch_color");
            labels.clear();
            previewRight = 0;
            point("picker_sv");
            var sv = ((List<?>) get(panel, "hits")).stream().filter(hit -> get(hit,"id").equals("picker_sv")).findFirst().orElseThrow();
            assertTrue(previewRight > 0 && previewRight < (int) get(sv, "x"));
            assertFalse(labels.contains("play"));
            assertFalse(labels.contains("apply"));
            click("picker_cancel");
        }
    }

    @Test void explicitFavoritesPreserveAlphaAcrossRestartsAndNeverEnterAnArchive(@TempDir Path folder) throws Exception {
        panel.projects(folder, () -> {});
        click("tab_paint", "art_new", "swatch_paint_color_0");
        enter("picker_hex", "#8000AD9F");
        click("picker_star", "picker_cancel", "art_cancel");
        assertFalse(panel.canUndo());
        assertTrue(TitleResources.files(new TitleDocument("渡",panel.draft())).isEmpty());
        open(new areahint.data.ConfigData(), s -> s.substring(s.lastIndexOf('.') + 1));
        panel.projects(folder, () -> {});
        click("tab_layers", "swatch_color", "picker_favorite_0", "picker_ok");
        assertEquals("#00AD9F", first().color);
        click("tab_paint", "art_new", "swatch_paint_color_1", "picker_favorite_0");
        String[] clipboard = {""};
        panel.clipboard(() -> clipboard[0], value -> clipboard[0] = value);
        panel.key(67, ++now, true, false);
        assertEquals("#8000AD9F", clipboard[0]);
        click("picker_star", "picker_cancel", "art_cancel");
        var path = folder.resolve("title-swatches.json");
        java.nio.file.Files.writeString(path, "unknown format");
        open(new areahint.data.ConfigData(), s -> s.substring(s.lastIndexOf('.') + 1));
        panel.projects(folder, () -> {});
        click("tab_layers", "swatch_color", "picker_star", "picker_cancel");
        assertEquals("unknown format", java.nio.file.Files.readString(path));
    }

    private TitleProject.Layer first() { return panel.draft().style().layers.get(0); }
    private void type(String text) { text.codePoints().forEach(cp -> assertTrue(panel.type(cp))); }

    @Test void largeColorPreviewReturnsToCurrentSwatchBeforeClosing() {
        click("tab_layers", "swatch_color");
        enter("picker_hex", "4080C0");
        click("picker_preview");
        point("picker_restore");
        assertTrue(previewRight > width * .9f);
        panel.key(256, ++now);
        point("picker_ok");
        assertEquals("#4080C0", first().color);
        panel.key(256, ++now);
        assertNull(first().color);
        assertFalse(panel.canUndo());
    }

    @Test void hueSurvivesWhiteAndBlackAndConfirmationIsOneUndoStep() {
        click("tab_layers", "swatch_color");
        enter("picker_h", "240");
        enter("picker_v", "0");
        enter("picker_s", "100");
        enter("picker_v", "100");
        assertEquals("#0000FF", first().color);
        enter("picker_r", "248");
        enter("picker_g", "16");
        assertEquals("#F810FF", first().color);
        click("picker_ok");
        assertEquals("#F810FF", first().color);
        assertTrue(panel.key(90, ++now, true, false));
        assertNull(first().color);
        assertFalse(panel.canUndo());
        panel.key(89, ++now, true, false);
        assertEquals("#F810FF", first().color);
        click("clear_color");
        assertNull(first().color);
    }

    @Test void cancelAndOriginalDoNotFreezeInheritedSubtitleColorOrDiscardRedo() {
        click("tab_layers", "layer+", "swatch_color");
        String[] clipboard = {""};
        panel.clipboard(() -> clipboard[0], text -> clipboard[0] = text);
        panel.key(67, ++now, true, false);
        assertEquals("#FFE0A3", clipboard[0]);
        clipboard[0] = "#016eAa";
        panel.key(86, ++now, true, false);
        var sub = panel.draft().style().layers.get(1);
        assertEquals("#016EAA", sub.color);
        click("picker_original");
        assertNull(sub.color);
        click("picker_preset_1");
        assertNotNull(sub.color);
        panel.key(256, ++now);
        assertNull(sub.color);
        assertFalse(panel.canUndo());
        assertNull(first().color);
        click("swatch_color", "picker_preset_2", "picker_ok");
        panel.key(90, ++now, true, false);
        click("swatch_color", "picker_preset_7", "picker_cancel");
        assertTrue(panel.canRedo());
    }

    @Test void badHexAndOutOfRangeComponentsBlockConfirmationAndDoNotLeakKeystrokes() {
        click("tab_create");
        panel.workspace.showProperties(TitleInspector.CONTENT);
        click("swatch_color", "picker_hex");
        type("#AA09");
        assertTrue(panel.key(257, ++now));
        click("picker_ok");
        assertNull(first().color);
        panel.key(65, ++now, true, false);
        type("112233");
        panel.key(257, ++now);
        assertEquals("#112233", first().color);
        click("picker_r");
        type("256");
        click("picker_ok");
        assertEquals("#112233", first().color);
        panel.key(256, ++now);
        assertNull(first().color);
        assertEquals(2, panel.draft().style().layers.size());
        assertFalse(panel.canUndo());
    }

    @Test void swatchesLinkContentGradientAndInkWithTypedHexAndRecentColors() {
        click("tab_create");
        panel.workspace.showProperties(TitleInspector.CONTENT);
        enter("color", "0123aB");
        panel.workspace.showProperties(TitleInspector.APPEARANCE);
        click("swatch_gradient", "picker_project_0", "picker_ok");
        assertEquals("#0123AB", first().format.gradient);
        click("swatch_ink", "picker_recent_0", "picker_ok");
        assertEquals("#0123AB", first().format.ink);
        click("clear_gradient");
        assertEquals("", first().format.gradient);
        assertNotNull(TitleProject.read(panel.draft().project().toJson()));
    }

    @Test void hueAndSquareDragsClampAtEdgesAndNeverReachUnderlyingControls() {
        for (int[] size : new int[][]{{320,180},{427,240},{720,450},{1280,720}}) {
            width = size[0]; height = size[1];
            click("tab_layers", "swatch_color");
            int[] hue = point("picker_hue");
            panel.press(hue[0], hue[1], 0, now);
            panel.drag(hue[0], -100);
            panel.release();
            int[] square = point("picker_sv");
            panel.press(square[0], square[1], 0, now);
            panel.drag(width + 20, -20);
            panel.release();
            assertEquals("#FF0000", first().color);
            click("picker_cancel");
            assertNull(first().color);
            assertFalse(panel.canUndo());
        }
    }

    @Test void artworkKeepsStraightAlphaAndSecondaryColorWhileSamplingWithoutDrawing(@TempDir Path path) throws Exception {
        panel.projects(path, () -> {});
        click("tab_paint", "art_new", "swatch_paint_color_1");
        enter("picker_hex", "#80345678");
        click("picker_ok", "swatch_paint_color_0");
        enter("picker_hex", "#0077aa");
        enter("picker_a", "90");
        click("picker_ok", "paint_canvas", "swatch_paint_color_1", "picker_sample", "picker_source");
        String[] clipboard = {""};
        panel.clipboard(() -> clipboard[0], text -> clipboard[0] = text);
        panel.key(67, ++now, true, false);
        assertEquals("#5A0077AA", clipboard[0]);
        click("picker_cancel", "paint_swap", "swatch_paint_color_0");
        panel.key(67, ++now, true, false);
        assertEquals("#80345678", clipboard[0]);
        click("picker_cancel", "art_insert");
        var art = panel.workspace.layer().art;
        assertEquals(1, art.history.size());
        assertEquals(0x5A0077AA, TitlePaintPanel.composite(art, new TitleMedia(path, null), 0).getRGB(16,16));
    }

    @Test void sampleLocalSceneAndChangeSolidWithoutSavingTheReferenceImage(@TempDir Path dir) throws Exception {
        BufferedImage image = new BufferedImage(20, 10, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 20; x++) for (int y = 0; y < 10; y++) image.setRGB(x, y, 0xff5f7899);
        Path file = dir.resolve("local.png");
        ImageIO.write(image, "png", file.toFile());
        click("expand", "scene_menu", "swatch_scene_solid");
        enter("picker_hex", "AB6543");
        click("picker_ok");
        assertFalse(panel.canUndo());
        click("scene_menu");
        panel.importFiles(List.of(file));
        click("collapse", "tab_layers", "swatch_color", "picker_sample", "picker_source", "picker_ok");
        assertEquals("#5F7899", first().color);
        assertTrue(TitleResources.files(new TitleDocument("scene", panel.draft())).isEmpty());
    }
}
