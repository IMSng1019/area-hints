package areahint.titleeditor;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

import static areahint.titleeditor.TitlePaint.Tool.*;
import static org.junit.jupiter.api.Assertions.*;

class TitlePaintTest {
    @TempDir Path directory;
    private TitleMedia media;
    private TitlePaint p;

    @BeforeEach void open() {
        media = new TitleMedia(directory, null);
        TitleArtwork art = new TitleArtwork(9, 7);
        art.layers.add(new TitleArtwork.Plane());
        p = new TitlePaint(art, media);
    }

    private void stroke(TitlePaint.Tool tool, int x, int y, int u, int v) {
        p.tool = tool;
        p.begin(x, y);
        p.move(u, v);
        p.release();
    }

    private static int pixel(BufferedImage image, int x, int y) {
        return image.getRGB(x, y);
    }

    @Test void symmetricStrokesAndMasksPersistAsSeparateFilesAcrossHistoryAndReopen() throws Exception {
        p.symmetryX = p.symmetryY = true;
        stroke(PENCIL, 0, 1, 4, 1);
        p.mask = true;
        stroke(PENCIL, 1, 1, 2, 1);
        TitleArtwork saved = p.save();
        assertEquals(2, saved.history.size());
        assertNotEquals(saved.layers.get(0).ink, saved.layers.get(0).mask);
        media.clear();
        BufferedImage image = TitlePaintPanel.composite(saved, media, 0);
        for (int y : new int[] {1, 5}) {
            for (int x = 0; x < 9; x++) {
                int d = Math.min(x, 8 - x);
                assertEquals(d == 1 || d == 2 ? 0 : 0xffffce57, pixel(image, x, y));
            }
        }
        TitlePaint opened = new TitlePaint(saved, media);
        opened.restore(false);
        assertEquals(0xffffce57, pixel(opened.preview(0), 1, 1));
        opened.restore(true);
        assertEquals(0, pixel(opened.preview(0), 1, 1));
        opened.mask = true;
        opened.tool = ERASE;
        opened.begin(1, 1);
        opened.release();
        assertEquals(0xffffce57, pixel(opened.preview(0), 1, 1));
        assertEquals(0, pixel(TitlePaintPanel.composite(saved, media, 0), 1, 1));
    }

    @Test void paintStaysLocalUntilSaveAndOneDragIsOneUndoStep() throws Exception {
        p.begin(1, 2);
        p.move(2, 2);
        p.move(2, 6);
        p.release();
        assertEquals(0xffffce57, pixel(p.preview(0), 2, 4));
        assertTrue(media.files().isEmpty());
        p.restore(false);
        assertEquals(0, pixel(p.preview(0), 2, 4));
        p.restore(true);
        for (int i = 0; i < 9; i++) stroke(PENCIL, i, 1, i, 2);
        TitleArtwork art = p.save();
        assertEquals(5, art.history.size());
        for (TitleArtwork old : art.history) assertTrue(old.history.isEmpty());
        assertTrue(media.files().size() <= 6);
    }

    @Test void replacementKeepsSourceAndEditsIndependentWithTransformsAndClipping() throws IOException {
        BufferedImage red = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        red.setRGB(0, 0, 0xffff0000);
        String source = media.store(red);
        p.plane().source = source;
        p.plane().flipX = true;
        stroke(PENCIL, 1, 2, 1, 2);
        assertEquals(0xffffce57, pixel(p.preview(0), 1, 2));
        stroke(ERASE, 7, 2, 7, 2);
        assertEquals(0, pixel(p.preview(0), 7, 2));
        assertEquals(0xffff0000, pixel(media.image(source), 0, 0));
        red.setRGB(0, 0, 0xff0000ff);
        p.plane().source = media.store(red);
        p.add("");
        p.plane().clip = true;
        p.color = 0xff00ff00;
        stroke(PENCIL, 4, 2, 8, 2);
        BufferedImage image = TitlePaintPanel.composite(p.save(), media, 0);
        assertEquals(0xffffce57, pixel(image, 1, 2));
        assertEquals(0xff0000ff, pixel(image, 2, 2));
        assertEquals(0xff00ff00, pixel(image, 5, 2));
        assertEquals(0, pixel(image, 7, 2));
    }

    @Test void fillIsFourConnectedAndSelectionCanBeSplitAndRecombined() {
        stroke(RECT, 2, 1, 6, 5);
        p.color = 0xffff0000;
        stroke(FILL, 4, 2, 4, 2);
        assertEquals(0, pixel(p.preview(0), 0, 0));
        stroke(WAND, 4, 2, 4, 2);
        p.color = 0xff0000ff;
        stroke(PENCIL, 0, 3, 8, 3);
        assertEquals(0, pixel(p.preview(0), 0, 3));
        assertEquals(0xffffce57, pixel(p.preview(0), 6, 3));
        assertEquals(0xff0000ff, pixel(p.preview(0), 4, 3));
        p.split();
        assertEquals(2, p.art.layers.size());
        p.plane().hidden = true;
        assertEquals(0, pixel(p.preview(0), 4, 3));
        p.plane().hidden = false;
        p.merge();
        assertEquals(1, p.art.layers.size());
        assertEquals(0xff0000ff, pixel(p.preview(0), 4, 3));
        p.restore(false);
        assertEquals(2, p.art.layers.size());
    }

    @Test void gradientUsesActualEndpointsAndAdjustmentAndBlendCanBeRemoved() {
        stroke(GRADIENT, 0, 0, 8, 0);
        assertEquals(0xffffce57, pixel(p.preview(0), 0, 0));
        assertEquals(0xff8b4819, pixel(p.preview(0), 8, 0));
        p.add("");
        p.plane().adjustment = true;
        p.plane().brightness = 100;
        assertEquals(0xffffffff, pixel(p.preview(0), 8, 0));
        p.plane().adjustment = false;
        p.plane().brightness = 0;
        p.color = 0xff0000ff;
        p.plane().blend = 1;
        stroke(PENCIL, 0, 0, 8, 0);
        assertEquals(0xff000019, pixel(p.preview(0), 8, 0));
        p.plane().hidden = true;
        assertEquals(0xff8b4819, pixel(p.preview(0), 8, 0));
    }

    @Test void framePlaybackCombinesSharedAndFrameLocalLayers() throws IOException {
        stroke(PENCIL, 1, 1, 3, 1);
        p.addFrame();
        assertEquals(2, p.art.frames);
        stroke(PENCIL, 4, 4, 6, 4);
        TitleArtwork saved = p.save();
        assertEquals(0, pixel(TitlePaintPanel.composite(saved, media, 0), 5, 4));
        assertEquals(0xffffce57, pixel(TitlePaintPanel.composite(saved, media, 1), 5, 4));
        assertEquals(0xffffce57, pixel(TitlePaintPanel.composite(saved, media, 1), 1, 1));
    }

    @Test void oneSoftStrokeDoesNotFadeItsOwnCenterOrStackAtTheMirrorAxis() {
        p.color = 0x80ffce57;
        p.symmetryX = true;
        stroke(BRUSH, 1, 3, 6, 3);
        BufferedImage image = p.preview(0);
        assertEquals(128, pixel(image, 1, 3) >>> 24);
        assertEquals(128, pixel(image, 4, 3) >>> 24);
        assertEquals(128, pixel(image, 7, 3) >>> 24);
        assertTrue((pixel(image, 4, 4) >>> 24) < 128);
    }

    @Test void lassoCropIsAReversibleMaskAndIgnoredStrokesDoNotConsumeHistory() throws IOException {
        stroke(FILL, 0, 0, 0, 0);
        p.tool = LASSO;
        p.begin(1, 1);
        p.move(6, 1);
        p.move(1, 6);
        p.release();
        p.color = 0xff555555;
        stroke(PENCIL, 7, 5, 8, 5);
        assertEquals(1, p.save().history.size());
        p.crop();
        assertEquals(0xffffce57, pixel(p.preview(0), 2, 2));
        assertEquals(0, pixel(p.preview(0), 7, 5));
        p.restore(false);
        assertEquals(0xffffce57, pixel(p.preview(0), 7, 5));
    }

    @Test void penPathHealingAndCutoutCanBeEditedWithoutFlattening() throws IOException {
        stroke(PEN, 0, 5, 0, 5);
        stroke(PEN, 4, 1, 8, 5);
        assertEquals(0xffffce57, pixel(p.preview(0), 4, 3));
        p.add("");
        p.color = 0xff559955;
        stroke(FILL, 0, 0, 0, 0);
        p.color = 0xff555555;
        stroke(PENCIL, 4, 3, 4, 3);
        stroke(HEAL, 4, 3, 4, 3);
        assertEquals(0xff559955, pixel(p.preview(0), 4, 3));
        stroke(CUTOUT, 0, 0, 0, 0);
        assertFalse(p.save().layers.get(1).mask.isEmpty());
        assertEquals(0xffffce57, pixel(p.preview(0), 4, 3));
    }

    @Test void returningToTheFirstFrameMakesItsSharedLayerEditable() {
        p.addFrame();
        p.chooseFrame(0);
        stroke(PENCIL, 0, 0, 1, 0);
        assertEquals(0xffffce57, pixel(p.preview(0), 1, 0));
        assertEquals(0xffffce57, pixel(p.preview(1), 1, 0));
    }

    @Test void enteringThreeDigitsAndCancellingTheNextEditTakesOneUndoStep() throws IOException {
        p.editValue(() -> p.plane().scaleX = 2);
        p.editValue(() -> p.plane().scaleX = 25);
        p.editValue(() -> p.plane().scaleX = 250);
        p.release();
        p.editValue(() -> p.plane().scaleX = 5);
        p.editValue(() -> p.plane().scaleX = 250);
        p.release();
        assertEquals(1, p.save().history.size());
        p.restore(false);
        assertEquals(100, p.plane().scaleX);
        p.restore(true);
        assertEquals(250, p.plane().scaleX);
    }

    @Test void undoingAMaskStrokeDoesNotTurnTheNextBrushStrokeIntoInk() {
        stroke(FILL, 0, 0, 0, 0);
        p.mask = true;
        stroke(PENCIL, 0, 3, 8, 3);
        p.restore(false);
        stroke(PENCIL, 4, 0, 4, 6);
        assertEquals(0, pixel(p.preview(0), 4, 4));
        assertEquals(0xffffce57, pixel(p.preview(0), 3, 3));
    }

    @Test void missingMaskHidesItsOriginalInsteadOfPublishingUnmaskedPixels() throws IOException {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xffff0000);
        p.plane().source = media.store(image);
        p.plane().mask = "unknown.png";
        assertEquals(0, pixel(p.preview(0), 2, 4));
        p.mask = true;
        stroke(ERASE, 1, 1, 1, 1);
        assertEquals(0xffff0000, pixel(p.preview(0), 1, 1));
        assertEquals(0, pixel(p.preview(0), 2, 4));
    }

    @Test void undoAfterReopeningKeepsTheSelectedFrameEditable() throws IOException {
        p.addFrame();
        stroke(PENCIL, 0, 0, 3, 0);
        stroke(PENCIL, 0, 1, 3, 1);
        p = new TitlePaint(p.save(), media);
        p.restore(false);
        assertEquals(1, p.frame);
        stroke(PENCIL, 0, 2, 3, 2);
        assertEquals(0xffffce57, pixel(p.preview(1), 2, 2));
        assertEquals(0, pixel(p.preview(1), 2, 1));
        assertEquals(0, pixel(p.preview(0), 2, 2));
    }

    @Test void mergeCannotDetachClippedLayersFromTheirSharedBase() {
        p.color = 0xffffffff;
        stroke(FILL, 0, 0, 0, 0);
        for (int color : new int[] {0xffff0000, 0xff0000ff}) {
            p.add("");
            p.plane().clip = true;
            p.color = color;
            stroke(FILL, 0, 0, 0, 0);
        }
        p.merge();
        assertEquals(0xff0000ff, pixel(p.preview(0), 4, 3));
        assertEquals(3, p.art.layers.size());
        p.select(1);
        p.merge();
        assertEquals(3, p.art.layers.size());
        p.select(2);
        p.plane().clip = false;
        p.select(1);
        p.merge();
        assertEquals(2, p.art.layers.size());
        p.art.layers.get(1).hidden = true;
        assertEquals(0xffff0000, pixel(p.preview(0), 4, 3));
    }

    @Test void mergeCannotBakeAnAdjustmentOrBlendThatNeedsEarlierLayers() {
        p.color = 0xffffffff;
        stroke(FILL, 0, 0, 0, 0);
        p.add("");
        p.add("");
        p.plane().adjustment = true;
        p.plane().brightness = -100;
        p.merge();
        assertEquals(3, p.art.layers.size());
        assertEquals(0xff000000, pixel(p.preview(0), 0, 0));
        p.plane().adjustment = false;
        p.plane().blend = 1;
        p.merge();
        assertEquals(3, p.art.layers.size());
    }

    @Test void fullScaleCanvasDoesNotSkipOddPixelCoordinates() throws IOException {
        BufferedImage source = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(1, 1, 0xff107ac4);
        TitleArtwork art = new TitleArtwork(256, 256);
        TitleArtwork.Plane layer = new TitleArtwork.Plane();
        layer.source = media.store(source);
        art.layers.add(layer);
        TitleEditorPanel editor = new TitleEditorPanel(new areahint.data.ConfigData(), "Minecraft", false, key -> key);
        TitlePaintPanel panel = new TitlePaintPanel(editor.workspace, art, media);
        int[] covered = new int[1];
        panel.draw(new TitleEditorPanel.Canvas() {
            public void box(int x, int y, int r, int b, int argb) {
                if (argb == 0xff107ac4) covered[0] += (r - x) * (b - y);
            }
            public void text(String s, int x, int y, int argb) {}
            public int width(String s) { return 4 * s.length(); }
            public void preview(int x, int y, int w, int h, String main, String sub, TitleTiming.Frame frame, long ms) {}
        }, 600, 350, 0, 0, 0);
        assertEquals(1, covered[0]);
    }
}
