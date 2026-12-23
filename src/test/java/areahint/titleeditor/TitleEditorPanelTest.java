package areahint.titleeditor;

import areahint.data.ConfigData;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TitleEditorPanelTest implements TitleEditorPanel.Canvas {
    private final Map<String, int[]> text = new HashMap<>();
    private final ConfigData active = new ConfigData();
    private final TitleEditorPanel panel = new TitleEditorPanel(active, "Minecraft", true,
            key -> key.substring(key.lastIndexOf('.') + 1));
    private int width = 427, height = 240, previewWidth;
    private long position;

    @Override public void box(int l, int t, int r, int b, int argb) {
        assertTrue(l >= 0 && t >= 0 && r <= width && b <= height && r > l && b > t);
    }

    @Override public void text(String s, int x, int y, int argb) {
        assertTrue(x >= 0 && y >= 0 && x + width(s) <= width && y + 8 <= height);
        text.put(s, new int[]{x, y});
    }

    @Override public int width(String value) { return value.length() * 6; }

    @Override public void preview(int x, int y, int w, int h, String titleSize, String subtitleSize,
                                  TitleTiming.Frame frame, long elapsedMs) {
        previewWidth = w;
        position = elapsedMs;
        assertTrue(Math.abs(w - (double) h * width / height) < 2);
    }

    private void draw() {
        text.clear();
        panel.draw(this, width, height, 0, 0, 1000);
    }

    private TitleEditorPanel.Action click(String label) {
        draw();
        int[] point = text.get(label);
        assertNotNull(point, label);
        return panel.press(point[0], point[1], 0, 1000);
    }

    @Test void compactCanvasAndFullScreenShareTheSameDraftAndPlayhead() {
        for (int[] viewport : new int[][]{{320, 180}, {320, 240}, {480, 270}, {427, 320}, {1920, 1080}}) {
            width = viewport[0];
            height = viewport[1];
            draw();
            assertTrue(previewWidth < width);
        }
        click("60");
        "100".chars().forEach(panel::type);
        panel.key(257, 1000);
        click("live >");
        assertFalse(panel.useLive());
        panel.key(269, 1000);
        click("expand");
        draw();
        assertEquals(width, previewWidth);
        assertEquals(5800, position);
        assertTrue(panel.key(256, 1000));
        panel.key(263, 1000);
        draw();
        assertTrue(previewWidth < width);
        assertEquals(5750, position);
        assertEquals(TitleEditorPanel.Action.CANCEL, click("cancel"));
        assertNull(active.getTitleProject());
    }

    @Test void standardPreviewPreservesTheLegacyFormattedLineUntilAnAdvancedEdit() {
        assertTrue(panel.standardPreview());
        panel.draft().timing(new TitleTiming(100, 500, 300));
        assertTrue(panel.standardPreview());
        panel.draft().style().layers.get(0).real = true;
        assertFalse(panel.standardPreview());
        panel.draft().style().layers.get(0).real = false;
        click("live >");
        assertFalse(panel.standardPreview());
    }

    @Test void invalidInputCannotSaveAPartialNumber() {
        click("60");
        "10000".chars().forEach(panel::type);
        assertEquals(TitleEditorPanel.Action.NONE, click("apply"));
        click("medium");
        assertEquals(3000, panel.draft().timing().holdMs());
        "1.75".chars().forEach(panel::type);
        click("10");
        "0.02".chars().forEach(panel::type);
        assertEquals(TitleEditorPanel.Action.APPLY, click("apply"));
        ConfigData outer = active.copy();
        outer.setFrequency(17);
        panel.mergeInto(outer);
        assertEquals(17, outer.getFrequency());
        assertEquals("custom:1.75", outer.getTitleSize());
        assertEquals("auto", outer.getSubtitleSize());
        assertEquals(1, outer.getTitleProject().timing().enterMs());
        assertEquals("medium", active.getTitleSize());
    }
}
