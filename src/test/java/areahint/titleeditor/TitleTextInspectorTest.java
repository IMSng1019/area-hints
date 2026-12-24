package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleProject.Layer;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 用绘制出来的标签操作抽屉和时间轴，检查动态内容始终与工程分离。 */
class TitleTextInspectorTest implements TitleEditorPanel.Canvas {
    private final Map<String, int[]> text = new HashMap<>();
    private int width = 840, height = 480;
    private long now;
    private final ConfigData config = new ConfigData();
    private TitleEditorPanel panel = open();

    private TitleEditorPanel open() {
        TitleEditorPanel p = new TitleEditorPanel(config, "Minecraft", false, key -> {
            String id = key.substring(key.lastIndexOf('.') + 1);
            switch (id) {
                case "sample_one": return "岚";
                case "sample_two": return "松桥";
                case "sample_three": return "星河湾";
                case "sample_seven": return "瑶光湖畔白石桥";
                default: return id;
            }
        });
        p.fonts(List.of("River.ttf", "Sky.ttf"));
        return p;
    }

    @Override public void box(int l, int t, int r, int b, int argb) {
        assertTrue(l >= 0 && t >= 0 && r <= width && b <= height && r > l && b > t);
    }

    @Override public void text(String s, int x, int y, int argb) {
        assertTrue(x >= 0 && y >= 0 && x + width(s) <= width && y + 8 <= height, s);
        // 时间轴与抽屉有同名曲线入口，优先点选右侧抽屉。
        if (!text.containsKey(s) || x > text.get(s)[0]) text.put(s, new int[]{x, y});
    }

    @Override public int width(String value) { return value.length() * 3; }

    @Override public void preview(int x, int y, int w, int h, String main, String sub, TitleTiming.Frame frame, long ms) {
        assertTrue(w > 0 && h > 0 && x >= 0 && y >= 0 && x + w <= width && y + h <= height);
        TitleLayout.draw(panel.frames(ms), width, height, 2, 1, 9, new TitleLayout.Painter() {
            @Override public float width(String s) { return 6 * s.length(); }
            @Override public List<String> wrap(String s, int width, float scale) { return List.of(s.split("\n")); }
            @Override public void line(List<TitleContext.Part> parts, float x, float y, float size, float alpha, long ms) {}
            @Override public void decoration(float left, float top, float width, float alpha) {}
        }, panel::bounds);
    }

    private void draw() {
        text.clear();
        panel.draw(this, width, height, 0, 0, ++now);
    }

    private TitleEditorPanel.Action click(String label) {
        draw();
        int[] point = text.get(label);
        assertNotNull(point, () -> label + " / " + text.keySet());
        TitleEditorPanel.Action action = panel.press(point[0], point[1], 0, now);
        panel.release();
        return action;
    }

    private void enter(String label, String value) {
        click(label);
        value.codePoints().forEach(cp -> assertTrue(panel.type(cp)));
        assertTrue(panel.key(257, now));
    }

    private Layer layer(int i) { return panel.draft().style().layers.get(i); }
    private TitleUnits units() { return layer(0).clips.get(0).animation.units; }

    @Test void oneUnitCurveTravelsWithTheClipAcrossAllSampleLengthsAndTheMotionLibrary() {
        click("simulate");
        click("seven");
        click("quick");
        click("units");
        click("off");
        assertEquals(TitleUnits.Target.CHARACTER, units().target);
        click("pace");
        click("fixed_total");
        enter("gap  1 ticks", "3");
        draw();
        assertTrue(text.containsKey("interval_impact"));
        assertTrue(text.containsKey("units 22 · enter 22 · clip 88 ticks"));
        assertEquals(4400, panel.draft().style().totalMs());
        click("range");
        click("forward");
        click("reverse");
        enter("origin %  50", "45");
        click("spaces");
        click("separators");
        click("transform");
        enter("Y  8", "-7");
        enter("opacity %  0", "20");
        click("curve");
        click("bezier");
        enter("X1 0.25", "0.4");
        assertEquals(.4f, units().curve.x1);
        click("undo");
        assertEquals(.25f, units().curve.x1);
        click("redo");
        click("component");
        click("+ save · motion");
        String before = panel.draft().project().toJson().toString();
        click("simulate");
        for (String id : List.of("one", "two", "three", "seven", "wide", "languages", "combining", "codes",
                "glyph", "no_sub", "multiline")) {
            click(id);
            draw();
            assertEquals(before, panel.draft().project().toJson().toString());
            assertEquals(1, layer(0).clips.size());
            if (id.equals("one")) assertEquals(200, layer(0).clips.get(0).unitDurationMs());
        }
        assertFalse(before.contains("瑶光湖畔白石桥"));
        assertFalse(before.contains("sample_"));
        panel.mergeInto(config);
        panel = open();
        assertEquals(TitleUnits.Order.OUTWARD, units().order);
        assertEquals(TitleAnimation.Curve.BEZIER, units().curve.curve);
        assertEquals(45, units().center);
        assertEquals(.4f, units().curve.x1);
        assertTrue(units().spaces && units().separators);
        assertEquals(-7, units().y);
        assertEquals(.2f, units().opacity);
        assertTrue(units().sameAs(panel.draft().project().animations.get(0).units));
        assertFalse(layer(1).clips.get(0).animation.units.enabled());
    }

    @Test void layerFontsAndRelativeAppearanceSurviveLegacyCommandsAndComponentInsertion() {
        click("font Minecraft");
        click("font · inherit");
        click("font · Minecraft");
        assertEquals("River.ttf", layer(0).format.font);
        assertFalse(panel.draft().project().hasCustomLayout());
        click("layer_fonts");
        assertTrue(panel.draft().project().legacyFont);
        click("font · River.ttf");
        assertFalse(panel.draft().project().legacyFont);
        assertEquals("Sky.ttf", layer(0).format.font);
        click("horizontal");
        click("fit_auto");
        click("shrink");
        enter("spacing  0", "3");
        enter("leading  2", "5");
        click("appearance");
        click("shadow");
        click("underline");
        enter("gradient off", "f0aa12");
        enter("outline  0", "2");
        enter("glow  0", "3");
        enter("background %  0", "45");
        enter("padding  6", "20");
        click("2 sub");
        click("typography");
        click("font · inherit");
        click("relative");
        click("relative · flow");
        click("relative · screen");
        enter("Y %  50", "100");
        enter("min_width  0", "24");
        enter("max_width  0", "128");
        assertSame(layer(0), layer(1).format.relative);
        click("component");
        panel.key(65, now, true, false);
        click("+ save · component");
        click("insert");
        assertSame(layer(2), layer(3).format.relative);
        assertEquals(128, layer(3).format.maxWidth);
        assertEquals(TitleEditorPanel.Action.APPLY, click("apply"));
        panel.mergeInto(config);
        assertTrue(config.isCustomTitleFont());
        config.setTitleSize("large");
        config.useLegacyTitleFont(true);
        assertFalse(config.isCustomTitleFont());
        config.useLegacyTitleFont(false);
        panel = open();
        assertEquals("large", panel.draft().titleSize());
        assertEquals("minecraft", layer(1).format.font);
        assertEquals("Sky.ttf", layer(0).format.font);
        assertEquals("#F0AA12", layer(0).format.gradient);
        assertEquals(TitleFormat.Fit.WRAP, layer(0).format.fit);
        assertTrue(layer(0).format.vertical);
        assertEquals(20, layer(0).format.padding);
        assertEquals(45, layer(0).format.background);
        assertSame(layer(2), layer(3).format.relative);
    }

    @Test void imageInspectorFitsToItsReferenceAndPreservesTheSettingOnApply() {
        Layer image = layer(0);
        image.source = TitleProject.Source.IMAGE;
        image.art = new TitleArtwork(96, 3);
        image.art.layers.add(new TitleArtwork.Plane());
        click("create");
        click("typography");
        click("fit_auto");
        click("shrink");
        click("wrap");
        click("manual");
        enter("padding  6", "20");
        assertEquals(TitleFormat.Fit.MATCH_WIDTH, image.format.fit);
        click("relative");
        click("relative · flow");
        click("relative · screen");
        assertSame(layer(1), image.format.relative);
        assertEquals(TitleEditorPanel.Action.APPLY, click("apply"));
        panel.mergeInto(config);
        config.setTitleSize("large");
        panel = open();
        assertEquals(20, layer(0).format.padding);
        assertEquals(TitleFormat.Fit.MATCH_WIDTH, layer(0).format.fit);
        assertSame(layer(1), layer(0).format.relative);
    }

    @Test void effectsUseRealKeyframesAndAllDrawersFitSmallWindows() {
        click("create");
        click("visual");
        click("◇ reveal  100 %");
        enter("= 100", "65");
        assertEquals(65, panel.workspace.clip().animation.value(Property.REVEAL, 500));
        click("◇ particles  0");
        enter("= 0", "8");
        assertEquals(8, panel.workspace.clip().animation.value(Property.PARTICLES, 500));
        click("◇ aperture  100 %");
        enter("= 100", "42");
        assertEquals(42, panel.workspace.clip().animation.value(Property.valueOf("APERTURE"), 500));
        click("units");
        click("off");
        click("curve");
        click("bezier");
        for (int[] size : new int[][]{{320, 180}, {427, 240}, {640, 360}, {1920, 1080}}) {
            width = size[0];
            height = size[1];
            draw();
            for (int page = TitleInspector.UNITS; page <= TitleInspector.VISUAL; page++) {
                panel.workspace.showProperties(page);
                draw();
            }
        }
        width = 320;
        height = 180;
        panel = open();
        panel.openFonts();
        click("font · inherit");
        assertEquals("minecraft", layer(0).format.font);
        assertNull(config.getTitleProject());
    }

    @Test void compactSimulatorKeepsTypedTextAndBuiltInSamplesOutOfProjects() {
        width = 320;
        height = 180;
        click("simulate");
        for (String id : List.of("one", "two", "three", "seven", "wide", "languages", "combining",
                "codes", "glyph", "no_sub", "multiline")) click(id);
        click("edit_sample");
        enter("main · sample_4", "Cafe\u0301 · 🏔");
        enter("sub · ", "入口/n出口");
        List<TitleSequence.Row> rows = panel.frames(500).get(0).rows;
        assertEquals("Cafe\u0301 · 🏔", rows.get(0).parts.get(0).text);
        assertEquals("入口\n出口", rows.get(1).parts.get(0).text);
        click("×");
        assertEquals(1, panel.frames(500).get(0).rows.size());
        enter("main · Cafe\u0301 · 🏔", "泉".repeat(280));
        assertEquals(256, panel.frames(500).get(0).rows.get(0).parts.get(0).text.length());
        click("< example");
        click("two");
        assertEquals("松桥", panel.frames(500).get(0).rows.get(0).parts.get(0).text);
        assertFalse(panel.canUndo());
        assertEquals(1, panel.draft().project().toJson().get("version").getAsInt());
        assertNull(config.getTitleProject());
    }
}
