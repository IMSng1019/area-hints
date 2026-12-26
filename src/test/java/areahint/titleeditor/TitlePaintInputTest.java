package areahint.titleeditor;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

/** 真实绘画面板中的工具临时切换、选区、独立图层剪贴和原稿回滚。 */
class TitlePaintInputTest extends TitleControls {
    @TempDir Path dir;
    private TitlePaintPanel view;
    private TitlePaint p;

    @BeforeEach void create() {
        width = 720;
        height = 450;
        panel.projects(dir, () -> {});
        click("tab_paint", "art_new");
        view = (TitlePaintPanel) get(get(panel, "art"), "paint");
        p = (TitlePaint) get(view, "p");
    }

    private int coordinate(int n, boolean vertical) {
        int edge = (int) get(view, vertical ? "y" : "x");
        int span = (int) get(view, vertical ? "h" : "w");
        return edge + (2 * n + 1) * span / 64;
    }

    private void stroke(int x, int y, int endX, int endY, boolean shift, boolean alt) {
        point("paint_canvas");
        panel.press(coordinate(x,false), coordinate(y,true), 0, ++now, false, shift, alt);
        panel.drag(coordinate(endX,false), coordinate(endY,true), 0, false, shift, alt);
        panel.release(0);
    }

    private void key(int key) { assertTrue(panel.key(key, ++now), "key " + key); }
    private void ctrl(int key) { assertTrue(panel.key(key, ++now, true, false), "ctrl " + key); }

    @Test void deleteAndCutRespectSelectionAndClipboardPastesEditableMaskedCopy() throws Exception {
        click("paint_add", "paint_fill", "paint_canvas", "paint_select");
        stroke(4, 5, 9, 7, false, false);
        key(261);
        assertEquals(2, p.art.layers.size());
        assertEquals(0, p.preview(0).getRGB(5,6));
        assertEquals(0xffffce57, p.preview(0).getRGB(11,6));
        ctrl(90);
        assertEquals(0xffffce57, p.preview(0).getRGB(5,6));
        stroke(4, 5, 9, 7, false, false);
        ctrl(88);
        assertEquals(0, p.preview(0).getRGB(5,6));
        ctrl(86);
        assertEquals(3, p.art.layers.size());
        assertEquals(0xffffce57, p.preview(0).getRGB(5,6));
        key(86);
        stroke(5, 6, 9, 9, false, false);
        assertEquals(4, p.plane().x);
        assertEquals(3, p.plane().y);
        p.art.layers.get(1).hidden = true;
        BufferedImage after = TitlePaintPanel.composite(p.save(), new TitleMedia(dir, null), 0);
        assertEquals(0, after.getRGB(4,5));
        assertEquals(0xffffce57, after.getRGB(8,8));
        assertEquals(0, after.getRGB(14,8));
    }

    @Test void unionSubtractIntersectInvertAndDeselectAreNotLayerEdits() {
        click("paint_select");
        stroke(0,0,5,5,false,false);
        stroke(4,0,7,5,true,false);
        assertEquals(48, p.selection.cardinality());
        stroke(1,1,2,2,false,true);
        assertEquals(44, p.selection.cardinality());
        stroke(0,0,3,3,true,true);
        assertEquals(12, p.selection.cardinality());
        assertTrue(panel.key(73, ++now, true, true));
        assertEquals(1024 - 12, p.selection.cardinality());
        ctrl(65);
        assertEquals(1024, p.selection.cardinality());
        ctrl(68);
        assertNull(p.selection);
        assertEquals(1, p.art.layers.size());
        assertFalse(panel.canUndo());
    }

    @Test void temporaryEyedropperAndShortcutsNeverPaintOverTheSampleOrResetTheBrush() {
        key(66);
        key(93);
        key(93);
        key(91);
        assertEquals(2, p.size);
        click("paint_palette_2", "paint_canvas");
        int sample = p.color;
        click("paint_palette_7");
        int[] pt = point("paint_canvas");
        panel.press(pt[0], pt[1], 1, ++now);
        panel.release(1);
        assertEquals(sample, p.color);
        assertEquals(TitlePaint.Tool.BRUSH, p.tool);
        key(88);
        assertEquals(sample, p.secondary);
        int front = p.color;
        int[] palette = point("paint_palette_9");
        panel.press(palette[0], palette[1], 1, ++now);
        panel.release(1);
        assertEquals(0xffff8c91, p.secondary);
        assertEquals(front, p.color);
        panel.press(pt[0], pt[1], 0, ++now, false, false, true);
        panel.release(0);
        assertEquals(sample, p.color);
        assertEquals(TitlePaint.Tool.BRUSH, p.tool);
        ctrl(90);
        assertEquals(0, p.preview(0).getRGB(16,16));
    }

    @Test void compositePickWorksBeyondSelectedTransformedLayer() {
        click("paint_canvas", "paint_add", "paint_palette_1", "paint_pick");
        p.plane().x = 30;
        click("paint_canvas");
        assertEquals(0xffffce57, p.color);
    }

    @Test void scrollAndMiddlePanPreserveMousePixelAndBrushStateAcrossDraws() {
        int[] mid = point("paint_canvas");
        int x = coordinate(12, false), y = coordinate(18, true);
        panel.scroll(x, y, 1, false, false);
        point("paint_canvas");
        assertEquals(2, get(view,"zoom"));
        assertEquals(x, coordinate(12, false), 1);
        assertEquals(y, coordinate(18, true), 1);
        panel.press(mid[0], mid[1], 2, ++now);
        panel.drag(mid[0]+13, mid[1]-8, 2, false,false,false);
        panel.release(2);
        point("paint_canvas");
        assertEquals(x+13, coordinate(12, false), 1);
        assertEquals(y-8, coordinate(18, true), 1);
        assertTrue(p.plane().ink.isEmpty());
        ctrl(48);
        point("paint_canvas");
        assertEquals(1, get(view,"zoom"));
        assertEquals(x, coordinate(12, false), 1);
    }

    @Test void escapeCancelsStrokeThenGuardsChangedArtworkAndDoesNotDiscardIt() {
        click("paint_canvas");
        int x = coordinate(1, false), y = coordinate(1, true);
        panel.press(x, y, 0, ++now);
        panel.drag(x+45, y);
        key(256);
        panel.release();
        assertEquals(0, p.preview(0).getRGB(1,1));
        assertEquals(0xffffce57, p.preview(0).getRGB(16,16));
        click("art_cancel", "art_resume");
        assertEquals(0xffffce57, p.preview(0).getRGB(16,16));
        click("art_cancel", "art_cancel");
        assertFalse(panel.canUndo());
    }

    @Test void shiftConstrainsShapesAndVectorNodesCanBeNudgedAndUndone() {
        click("paint_rect");
        stroke(2, 2, 9, 5, true, false);
        assertEquals(0xffffce57, p.preview(0).getRGB(6,9));
        assertEquals(0, p.preview(0).getRGB(6,5));
        click("paint_page-", "paint_path_rect");
        stroke(1,2,5,8,true,false);
        var node = p.plane().path.nodes.get(0);
        int old = node.x;
        key(262);
        assertEquals(old + 1, node.x);
        ctrl(90);
        assertEquals(old, p.plane().path.nodes.get(0).x);
    }
}
