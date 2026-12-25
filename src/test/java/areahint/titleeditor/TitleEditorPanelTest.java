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

    @Test void applyingOnlyHoldKeepsPendingOuterSizesAndCancelDoesNotPublishThem() {
        ConfigData outer = active.copy();
        outer.setTitleSize("large");
        outer.setSubtitleSize("custom:1.15");
        outer.setTitleFontId("River.ttf");
        outer.setTitleStyle("full");
        outer.setSoundEvent("test:bell");
        outer.setSoundPitch(1.4f);
        outer.setSoundLevel(.25f);
        outer.setFrequency(17);
        click("60");
        "100".chars().forEach(panel::type);
        assertEquals(TitleEditorPanel.Action.CANCEL, click("cancel"));
        assertNull(outer.getTitleProject());
        assertEquals("large", outer.getTitleSize());
        assertNull(active.getTitleProject());
        assertEquals("medium", active.getTitleSize());

        // 三个客户端都先保存生效配置的副本，成功后才把相同的改动合回设置页。
        panel.load(new TitleDraft(active));
        click("60");
        "100".chars().forEach(panel::type);
        assertEquals(TitleEditorPanel.Action.APPLY, click("apply"));
        ConfigData applied = active.copy();
        panel.mergeInto(applied);
        panel.mergeInto(outer);
        assertEquals("medium", applied.getTitleSize());
        assertEquals("auto", applied.getSubtitleSize());
        assertEquals("", applied.getTitleFontId());
        assertEquals("mixed", applied.getTitleStyle());
        assertEquals("none", applied.getSoundEvent());
        assertEquals(1, applied.getSoundLevel());
        assertEquals(1, applied.getFrequency());
        assertEquals(5000, applied.getTitleProject().timing().holdMs());
        ConfigData done = outer.copy();
        assertEquals("large", done.getTitleSize());
        assertEquals("custom:1.15", done.getSubtitleSize());
        assertEquals("River.ttf", done.getTitleFontId());
        assertEquals("full", done.getTitleStyle());
        assertEquals("test:bell", done.getSoundEvent());
        assertEquals(1.4f, done.getSoundPitch());
        assertEquals(.25f, done.getSoundLevel());
        assertEquals(17, done.getFrequency());
        assertEquals(5000, done.getTitleProject().timing().holdMs());
    }

    @Test void editorOverridesOnlyChangedSizeAndPreservesAutomaticSubtitleAcrossUndo() {
        active.setSubtitleSize("small");
        ConfigData outer = active.copy();
        outer.setTitleSize("large");
        outer.setSubtitleSize("auto");
        panel.load(new TitleDraft(active));
        click("medium");
        "1.75".chars().forEach(panel::type);
        panel.key(257, 1000);
        assertTrue(panel.key(90, 1000, true, false));
        ConfigData undone = outer.copy();
        panel.mergeInto(undone);
        assertEquals("large", undone.getTitleSize());
        assertEquals("auto", undone.getSubtitleSize());
        assertTrue(panel.key(90, 1000, true, true));
        assertEquals(TitleEditorPanel.Action.APPLY, click("apply"));
        panel.mergeInto(active);
        panel.mergeInto(outer);
        assertEquals("custom:1.75", outer.getTitleSize());
        assertEquals("custom:1.75", active.getTitleSize());
        assertEquals("auto", outer.getSubtitleSize());
        assertEquals("small", active.getSubtitleSize());
    }

    @Test void pendingLegacyOverridesAreSeparateFromAppliedCustomTracksAndLayers() {
        TitleProject project = new TitleProject(TitleTiming.DEFAULT);
        project.styles.get(0).layers.get(0).source = TitleProject.Source.CURRENT;
        project.styles.get(0).layers.get(0).format.font = "layer.ttf";
        project.styles.get(0).audio.add(new TitleAudio.Track());
        active.setTitleProject(project);
        ConfigData outer = active.copy();
        outer.useLegacyTitleFont(true);
        outer.useLegacySound();
        outer.useLegacyTitleStyle(true);
        panel.load(new TitleDraft(active));
        click("60");
        "100".chars().forEach(panel::type);
        assertEquals(TitleEditorPanel.Action.APPLY, click("apply"));
        panel.mergeInto(active);
        panel.mergeInto(outer);
        assertTrue(active.isCustomTitleStyle() && active.isCustomTitleFont() && active.customTitleSound());
        assertTrue(outer.getTitleProject().legacyFont);
        assertTrue(outer.getTitleProject().legacyLayout);
        assertTrue(outer.getTitleProject().legacySound);
        assertEquals(5000, outer.getTitleProject().timing().holdMs());
        assertTrue(panel.draft().project().sameAs(active.getTitleProject()));
    }

    @Test void explicitCommonChangesWinOnBothCopiesWithoutChangingLayerOverrides() {
        ConfigData outer = active.copy();
        outer.setTitleStyle("simple");
        outer.setTitleFontId("pending.ttf");
        outer.setSoundLevel(.17f);
        TitleDraft draft = panel.draft();
        draft.style().layers.get(0).format.font = "local.ttf";
        draft.titleStyle("full");
        draft.fontId("common.ttf");
        draft.sound("test:bell", 1.25f);
        draft.volume(.4f);
        for (ConfigData target : new ConfigData[]{active, outer}) {
            panel.mergeInto(target);
            TitleDraft reopened = new TitleDraft(target);
            assertEquals("full", reopened.titleStyle());
            assertEquals("common.ttf", reopened.fontId());
            assertEquals("test:bell", reopened.soundEvent());
            assertEquals(1.25f, reopened.pitch());
            assertEquals(.4f, reopened.volume());
            assertEquals("local.ttf", reopened.style().layers.get(0).format.font);
        }
    }
}
