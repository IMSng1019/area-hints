package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleProject.*;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 跟随面板实际绘制的文字操作，覆盖从新建条件到应用、重开和预览的完整路径。 */
class TitleStudioPanelTest implements TitleEditorPanel.Canvas {
    private final Map<String, int[]> buttons = new HashMap<>();
    private final ConfigData config = new ConfigData();
    private TitleEditorPanel panel = open();
    private int width = 640, height = 360;
    private long now = 500;
    private List<TitleSequence.Frame> frames;

    private TitleEditorPanel open() {
        return new TitleEditorPanel(config, "Minecraft", false, key -> {
            String label = key.substring(key.lastIndexOf('.') + 1);
            return label.equals("sample_level") ? "L%s" : label;
        });
    }

    @Override public void box(int l, int t, int r, int b, int color) {
        assertTrue(l >= 0 && t >= 0 && r > l && b > t && r <= width && b <= height);
    }

    @Override public void text(String s, int x, int y, int color) {
        assertTrue(x >= 0 && y >= 0 && x + width(s) <= width && y + 8 <= height, s);
        buttons.put(s, new int[]{x, y});
    }

    @Override public int width(String text) { return text.length() * 3; }

    @Override public void preview(int x, int y, int w, int h, String titleSize, String subtitleSize,
                                  TitleTiming.Frame frame, long elapsedMs) {
        assertTrue(w > 0 && h > 0 && x >= 0 && y >= 0 && x + w <= width && y + h <= height);
        frames = panel.frames(elapsedMs);
    }

    private void draw() {
        buttons.clear();
        panel.draw(this, width, height, 0, 0, now);
    }

    private TitleEditorPanel.Action click(String text) {
        draw();
        int[] xy = buttons.get(text);
        assertNotNull(xy, () -> text + " / " + buttons.keySet());
        return panel.press(xy[0], xy[1], 0, now);
    }

    private void enter(String field, String value) {
        click(field);
        value.codePoints().forEach(cp -> assertTrue(panel.type(cp)));
        assertTrue(panel.key(257, now));
    }

    private List<String> rows() {
        draw();
        assertEquals(1, frames.size());
        return frames.get(0).rows.stream().map(row -> row.parts.get(0).text).toList();
    }

    @Test void arrangeFourLevelLayersChangeTheirSourceAndPreviewMissingSubtitles() {
        click("rules");
        click("+ add_rule");
        click("layers");
        click("legacy");
        click("+ add_layer");
        enter("N 1", "2");
        click("↑");
        click("↑");
        click("+ add_layer");
        click("up");
        assertEquals(List.of("sample_2", "sample_4", "sample_guest", "sample_1"), rows());
        click("layer 4/4");
        enter("N 2", "1");
        assertEquals(List.of("sample_3", "sample_4", "sample_guest", "sample_1"), rows());
        click("quick");
        enter("60", "100");
        assertEquals(5000, panel.draft().timing().holdMs());
        assertEquals(3000, panel.draft().project().timing().holdMs());
        click("style custom > legacy");
        assertTrue(panel.draft().project().legacyLayout);
        click("restore");
        click("simulate");
        click("no_sub");
        assertEquals(List.of("sample_3", "sample_bridge", "sample_1"), rows());
        click("missing");
        assertEquals(List.of("sample_4", "sample_guest"), rows());
        enter("level 4", "3");
        assertEquals(0, panel.draft().styleIndex());
        assertEquals(TitleEditorPanel.Action.APPLY, click("apply"));
        assertNull(config.getTitleProject());
        panel.mergeInto(config);
        assertFalse(config.titleProjectJson().contains("sample_"));
        panel = open();
        panel.openLayers();
        assertEquals(1, panel.draft().styleIndex());
        assertEquals(5000, panel.draft().timing().holdMs());
        assertEquals(List.of("sample_3", "sample_4", "sample_guest", "sample_1"), rows());
    }

    @Test void rulesCanShareStylesOrUseIndependentCopiesAndBeReorderedAndDeleted() {
        click("rules");
        click("+ add_rule");
        click("visit · any");
        click("sub · any");
        click("surface · any");
        click("simulate");
        assertEquals(0, panel.draft().styleIndex());
        click("surface");
        assertEquals(1, panel.draft().styleIndex());
        click("repeat");
        assertEquals(0, panel.draft().styleIndex());
        click("first");
        click("rules");
        click("+ add_rule");
        click("any");
        assertEquals(2, panel.draft().styleIndex());
        click("↓");
        click("simulate");
        assertEquals(1, panel.draft().styleIndex());
        click("repeat");
        assertEquals(2, panel.draft().styleIndex());
        click("rules");
        click("assign > preset 2");
        click("assign > default");
        assertEquals(1, panel.draft().styleIndex());
        click("layers");
        click("copy");
        assertEquals(3, panel.draft().styleIndex());
        click("delete_style");
        assertEquals(0, panel.draft().styleIndex());
        click("rules");
        click("remove");
        assertEquals(Visit.FIRST, panel.draft().project().rules.get(0).visit);
        click("remove");
        assertTrue(panel.draft().project().rules.isEmpty());
        assertEquals(0, panel.draft().styleIndex());
        assertEquals(TitleEditorPanel.Action.CANCEL, click("cancel"));
        assertNull(config.titleProjectJson());
    }

    @Test void deepSamplesAcceptFullRangeAndInvalidNumbersNeverApply() {
        click("simulate");
        enter("level 4", "2147483647");
        click("rules");
        click("+ add_rule");
        assertEquals(Integer.MAX_VALUE, panel.draft().project().rules.get(0).level);
        click("layers");
        click("legacy");
        click("current");
        enter("N 1", "2147483645");
        assertEquals("sample_2", rows().get(0));
        click("N 2147483645");
        "2147483648".chars().forEach(panel::type);
        assertEquals(TitleEditorPanel.Action.NONE, click("apply"));
        assertTrue(panel.key(256, now));
        assertEquals("sample_2", rows().get(0));
        enter("X 0", "-145");
        enter("scale 1.0", "1.25");
        enter("color inherit", "abcd12");
        click("inherit");
        click("underline");
        Layer item = panel.draft().style().layers.get(0);
        assertEquals(-145, item.x);
        assertEquals(1.25f, item.scale);
        assertEquals("#ABCD12", item.color);
        assertEquals(Motion.FADE, item.motion);
        assertTrue(item.decoration);
        click("up");
        click("absolute");
        click("root");
        click("path");
        click("dimension");
        click("sub");
        click("text");
        assertFalse(panel.key(32, now));
        "发现 新域名 ⛰".chars().forEach(cp -> assertTrue(panel.type(cp)));
        panel.key(257, now);
        assertEquals("发现 新域名 ⛰", rows().get(0));
    }

    @Test void eachTabAndContinuousTrialFitCompactWindowsAndLeaveNoHistoryInProject() {
        for (int[] viewport : new int[][]{{320, 180}, {427, 240}, {1920, 1080}}) {
            width = viewport[0];
            height = viewport[1];
            click("quick");
            click("rules");
            click("+ add_rule");
            click("layers");
            click("simulate");
            click("crossing");
            click("smooth");
            enter("overlap 300 ms", "450");
            click("queue");
            click("text_only");
            click("parallel");
            click("rows");
            click("trigger > preset 1");
            now += 100;
            click("example");
            click("trigger > preset 1");
            now += 100;
            click("expand");
            draw();
            assertEquals(2, frames.size());
            List<TitleContext.Part> first = frames.get(0).rows.get(0).parts;
            assertEquals("sample_4", first.get(first.size() - 1).text);
            assertTrue(frames.get(1).columns);
            assertEquals(450, panel.draft().project().overlapMs);
            click("collapse");
            click("stop");
            click("replace");
            assertEquals(Mode.REPLACE, panel.draft().project().mode);
            panel.mergeInto(config);
            assertFalse(config.titleProjectJson().contains("sample_"));
            config.setTitleProject(null);
            panel = open();
        }
    }

    @Test void livePreviewUsesTheApplicableStyleAndKeepsSampleChangesLocal() {
        click("rules");
        click("+ add_rule");
        click("dimension");
        click("layers");
        click("legacy");
        panel.mergeInto(config);
        String saved = config.titleProjectJson();
        panel = new TitleEditorPanel(config, "Minecraft", true, key -> key.substring(key.lastIndexOf('.') + 1));
        panel.liveContext(TitleContext.create("world", "现场维度", "#EECC99", "simple", null, name -> null));
        assertEquals(1, panel.draft().styleIndex());
        assertTrue(rows().isEmpty());
        panel.openLayers();
        click("current");
        click("up");
        click("absolute");
        click("root");
        click("path");
        assertEquals(List.of("现场维度"), rows());
        click("simulate");
        click("surface");
        assertFalse(panel.useLive());
        assertEquals(0, panel.draft().styleIndex());
        click("example >");
        assertTrue(panel.useLive());
        assertEquals(List.of("现场维度"), rows());
        assertEquals(saved, config.titleProjectJson());
    }
}
