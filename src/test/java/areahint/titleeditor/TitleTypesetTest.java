package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleLayout.Bounds;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleProject.Visit;
import areahint.titleeditor.TitleSequence.Frame;
import areahint.titleeditor.TitleTimeline.Clip;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 记录平台最终收到的字素、颜色和坐标，覆盖排版、动画、时钟与工程之间的接口。 */
class TitleTypesetTest implements TitleLayout.Painter {
    private final TitleProject project = new TitleProject(TitleTiming.DEFAULT);
    private final Style style = project.styles.get(0);
    private final Layer main = style.layers.get(0), sub = style.layers.get(1);
    private final Clip clip = main.clips.get(0);
    private final TitleUnits units = clip.animation.units;
    private final List<Draw> calls = new ArrayList<>();
    private final List<Bounds> boxes = new ArrayList<>();
    private int depth, measures;
    private String font;
    private record Draw(String text, String color, String font, float x, float y, float size, float alpha) {}

    TitleTypesetTest() {
        units.target = TitleUnits.Target.CHARACTER;
        main.motion = TitleProject.Motion.STATIC;
    }

    @Override public void font(String id) { font = id; }
    @Override public Object metricsKey() { return font; }
    @Override public List<String> wrap(String text, int width, float scale) { throw new AssertionError(); }
    @Override public float width(String text) {
        measures++;
        return "wide.ttf".equals(font) ? 12 : 8;
    }
    @Override public void glyph(Part part, int i, float x, float y, float scale, float alpha, long ms, boolean shadow) {
        calls.add(new Draw(part.text, part.color, font, x, y, scale, alpha));
    }
    @Override public void line(List<Part> parts, float x, float y, float scale, float alpha, long ms) {
        throw new AssertionError("逐字排版不得退回整行绘制");
    }
    @Override public void begin(float x, float y, float angle, float stretch) { depth++; }
    @Override public void end() { assertTrue(depth-- > 0); }
    @Override public void decoration(float left, float top, float width, float alpha) {
        calls.add(new Draw("line", "", font, left, top, width, alpha));
    }
    @Override public void box(float x, float y, float width, float height, int argb) {
        calls.add(new Draw("box", Integer.toHexString(argb), font, x, y, width, height));
    }

    private TitleContext area(String name, String subtitle) {
        return TitleContext.create("world", null, null, "simple",
                new TitleContext.Node(name, 1, null, null, "#40C0FF", subtitle, "FLASH_RAINBOW_CHAR"), k -> null);
    }

    private List<Draw> paint(List<Frame> frames, int w) {
        boxes.clear();
        calls.clear();
        TitleLayout.draw(frames, w, w * 9 / 16, 1, 1, 9, this, boxes::add);
        assertEquals(0, depth);
        return List.copyOf(calls);
    }

    private List<Draw> preview(String name, String subtitle, long ms, int w) {
        return paint(TitleSequence.preview(style, area(name, subtitle), ms, project.legacyFont), w);
    }

    @Test void animatedColorsAffectActualGlyphsEdgesAndBackgroundWithoutMeasuringAgain() {
        main.format.outline = 1;
        main.format.background = 100;
        var color = Property.valueOf("COLOR");
        var gradient = Property.valueOf("GRADIENT");
        var ink = Property.valueOf("INK");
        clip.animation.put(color, new Key(0, 0xff0000));
        clip.animation.put(color, new Key(1000, 0x0000ff));
        clip.animation.put(gradient, new Key(0, 0x00ff00));
        clip.animation.put(ink, new Key(0, 0x102030));
        clip.animation.put(ink, new Key(1000, 0x304050));
        List<Draw> mid = preview("渡口", null, 500, 320);
        int measured = measures;
        assertEquals("ff203040", mid.get(0).color);
        assertEquals(16, mid.stream().filter(d -> "#203040".equalsIgnoreCase(d.color)).count());
        assertTrue(mid.stream().anyMatch(d -> d.text.equals("渡") && "#800080".equalsIgnoreCase(d.color)));
        assertEquals("#00FF00", mid.get(mid.size() - 1).color.toUpperCase(java.util.Locale.ROOT));
        preview("渡口", null, 950, 320);
        assertEquals(mid, preview("渡口", null, 500, 320));
        assertEquals(measured, measures);
        var hud = new TitleSequence();
        hud.trigger(project, area("渡口", null), Visit.FIRST, 10000);
        assertEquals(mid, paint(hud.frames(10500), 320));
        assertNull(main.color);
    }

    @Test void centreWipeUsesMeasuredGlyphPositionsOnEveryLine() {
        main.format.background = 70;
        main.format.padding = 0;
        main.decoration = true;
        clip.animation.put(Property.valueOf("APERTURE"), new Key(0, 50));
        List<Draw> frame = preview("東西南北\nABCD", null, 500, 320);
        assertEquals(List.of("box", "line", "西", "南", "B", "C"), frame.stream().map(Draw::text).toList());
        assertEquals(152, frame.get(0).x);
        assertEquals(16, frame.get(1).size);
        assertEquals(7, project.toJson().get("version").getAsInt());
        assertTrue(project.sameAs(TitleProject.read(project.toJson())));
    }

    @Test void oneTemplateReflowsForEachInputWithoutChangingItsBytesOrMovingTheFirstGlyph() {
        String raw = project.toJson().toString();
        for (int width : new int[]{320, 427, 720, 1280}) {
            for (String name : List.of("海", "东港", "中央站", "清水湾码头北站", "雨巷".repeat(140),
                    "Zürich・港・서울", "§6e\u0301§r👨‍👩‍👧", "§a𠀀§b\u0378")) {
                List<Draw> early = preview(name, "  ", 100, width);
                Bounds first = boxes.get(0);
                assertEquals(1, boxes.size());
                int previous = measures;
                List<Draw> full = preview(name, null, 500, width);
                assertEquals(previous, measures, "拖动播放头不应触发重新测量");
                assertEquals(full.get(0).x, early.get(0).x);
                assertEquals(first.left, boxes.get(0).left);
                assertEquals(first.right, boxes.get(0).right);
                for (Draw d : full) {
                    assertTrue(d.x >= 0 && d.x + 8 * d.size <= width);
                    assertTrue(d.y >= 0 && d.y + 9 * d.size <= width * 9 / 16);
                }
                if (name.length() > 100) assertTrue(full.get(0).size >= .75f && full.get(0).y < full.get(279).y);
                assertEquals(raw, project.toJson().toString());
                assertEquals(1, main.clips.size());
            }
        }
        List<Draw> colors = preview("§6e\u0301§r👨‍👩‍👧", "§c  §r", 500, 320);
        assertEquals(List.of("e\u0301", "👨‍👩‍👧"), colors.stream().map(Draw::text).toList());
        assertEquals("#FFAA00", colors.get(0).color);
        assertEquals("#40C0FF", colors.get(1).color);
    }

    @Test void singleTemplateKeepsMeasuredRhythmAcrossQueueCutAndRestoredProject() {
        units.pace = TitleUnits.Pace.INTERVAL;
        units.intervalMs = 100;
        project.mode = TitleProject.Mode.QUEUE;
        TitleSequence hud = new TitleSequence();
        TitleContext name = area("ABCDEFG", null);
        hud.trigger(project, name, Visit.FIRST, 0);
        hud.trigger(project, area("K", null), Visit.FIRST, 300);
        assertEquals(6, paint(hud.frames(600), 640).size());
        assertEquals(7, paint(hud.frames(3800), 640).size());
        assertEquals("K", paint(hud.frames(4200), 640).get(0).text);
        List<Draw> expected = preview("ABCDEFG", null, 651, 640);
        assertEquals(800, clip.playTiming(style).enterMs());
        assertEquals(4100, style.totalMs());
        assertEquals(3800, style.timing.totalMs());
        assertNotNull(TitleTimeline.split(style, main, clip, 549));
        assertEquals(expected, preview("ABCDEFG", null, 651, 640));
        TitleProject copy = TitleProject.read(project.toJson());
        assertNotNull(copy);
        assertEquals(expected, paint(TitleSequence.preview(copy.styles.get(0), name, 651), 640));
        assertEquals(4100, copy.styles.get(0).totalMs());
    }

    @Test void lineGroupingUsesSoftWrapAndColumnsAndReleasesExcessTimeAfterResize() {
        units.target = TitleUnits.Target.LINE;
        units.pace = TitleUnits.Pace.INTERVAL;
        units.intervalMs = 400;
        main.format.maxWidth = 16;
        main.format.fit = TitleFormat.Fit.WRAP;
        assertEquals(6, preview("ABCDEF", null, 4200, 320).size());
        assertEquals(2, preview("ABCDEF", null, 300, 320).size());
        assertEquals(4300, style.totalMs());
        assertEquals(4, preview("ABCDEF", null, 600, 320).size());
        assertEquals(6, preview("ABCDEF", null, 4200, 320).size());
        main.format.maxWidth = 64;
        assertEquals(6, preview("ABCDEF", null, 300, 320).size());
        assertEquals(3800, style.totalMs());
        main.format.vertical = true;
        List<Draw> column = preview("AB\nCD", null, 700, 320);
        assertEquals(column.get(0).x, column.get(1).x);
        assertTrue(column.get(1).y > column.get(0).y);
        assertTrue(column.get(2).x < column.get(0).x);
        assertEquals(column.get(2).y, column.get(0).y);
    }

    @Test void linkedComponentsSampleTheMeasuredExitOnFirstSeekAndAfterResizing() {
        units.target = TitleUnits.Target.LINE;
        units.pace = TitleUnits.Pace.INTERVAL;
        units.intervalMs = 400;
        main.format.maxWidth = 16;
        main.format.fit = TitleFormat.Fit.WRAP;
        var badge = new Layer(TitleProject.Source.TEXT);
        badge.motion = TitleProject.Motion.STATIC;
        badge.text = "星";
        badge.format.spacing = 1;
        project.components.add(List.of(badge));
        var link = TitleComponents.instance(project, 0);
        // 把参照放在被参照的标题前面，确保首次测量不依赖图层顺序。
        style.layers.add(0, link);
        var cue = link.clips.get(0);
        cue.timing(new TitleTiming(0, 250, 0));
        cue.follow(style, main);
        cue.anchor = TitleTimeline.Anchor.EXIT;
        List<Draw> narrow = preview("ABCDEF", null, 4100, 320);
        assertEquals(4000, cue.start(style));
        assertEquals(1, narrow.stream().filter(g -> g.text.equals("星")).count());
        assertEquals(narrow, preview("ABCDEF", null, 4100, 320));
        main.format.maxWidth = 64;
        List<Draw> wide = preview("ABCDEF", null, 3600, 640);
        assertEquals(3500, cue.start(style));
        assertEquals(1, wide.stream().filter(g -> g.text.equals("星")).count());
        assertEquals(wide, preview("ABCDEF", null, 3600, 640));
        main.format.maxWidth = 16;
        link.clips.add(cue.copy());
        assertEquals(2, preview("ABCDEF", null, 4100, 320).stream().filter(g -> g.text.equals("星")).count());
        var sequence = new TitleSequence();
        sequence.trigger(project, area("ABCDEF", null), Visit.FIRST, 0);
        assertEquals(2, paint(sequence.frames(4100), 320).stream().filter(g -> g.text.equals("星")).count());
        sequence.advance(4300);
        assertFalse(sequence.active());
        sequence.trigger(project, area("ABCDEF", null), Visit.FIRST, 5000);
        sequence.advance(9500);
        assertFalse(sequence.active(), "隐藏 HUD 时仍按原时钟回收已过期的项目");
    }

    @Test void wordWrapProtectsWordsWhileVeryLongTokensUseClusterBoundaries() {
        main.format.maxWidth = 48;
        main.format.fit = TitleFormat.Fit.WRAP;
        List<Draw> words = preview("ABC DEF", null, 600, 640);
        assertEquals(words.get(4).y, words.get(6).y);
        assertTrue(words.get(4).y > words.get(2).y);
        words = preview("ABCDEFG", null, 600, 640);
        assertEquals(words.get(0).y, words.get(5).y);
        assertTrue(words.get(6).y > words.get(5).y);
    }

    @Test void relativeEdgesTrackAnimatedScaleAndRotationAndGroupCyclesAreRejected() {
        main.group = sub.group = 3;
        sub.format.anchor = TitleFormat.Anchor.GROUP;
        sub.format.pivotX = 100;
        sub.x = 8;
        clip.animation.put(Property.SCALE, new Key(500, 2));
        clip.animation.put(Property.ROTATION, new Key(500, 90));
        preview("Title", "x", 500, 640);
        assertEquals(8, boxes.get(1).left - boxes.get(0).right, .001);
        assertFalse(TitleFormat.accepts(style.layers, main, sub));
        main.format.anchor = TitleFormat.Anchor.LAYER;
        main.format.relative = sub;
        assertNull(TitleProject.read(project.toJson()));
        assertTrue(preview("Title", "x", 500, 640).isEmpty());
        TitleFormat.detach(style.layers);
        assertEquals(TitleFormat.Anchor.FLOW, sub.format.anchor);
    }

    @Test void fontSelectionChangesAdvancesAndRelativeEdgesFollowParentsAcrossLayerReorders() {
        main.format.font = "wide.ttf";
        main.format.spacing = 2;
        main.format.padding = 20;
        main.decoration = true;
        sub.format.font = "minecraft";
        sub.format.anchor = TitleFormat.Anchor.LAYER;
        sub.format.relative = main;
        sub.format.pivotX = 100;
        sub.x = 8;
        sub.format.leading = 6;
        sub.format.align = TitleFormat.Align.LEFT;
        Collections.swap(style.layers, 0, 1);
        List<Draw> a = preview("ABC", "Q/nRS", 500, 640);
        assertEquals(8, boxes.get(0).left - (320 + 20));
        assertEquals("line", a.get(3).text);
        assertEquals(80, a.get(3).size);
        assertEquals(15, a.get(1).y - a.get(0).y);
        assertEquals(a.get(0).x, a.get(1).x);
        assertEquals("FLASH_RAINBOW_CHAR", a.get(1).color);
        assertEquals("minecraft", a.get(0).font);
        assertEquals("wide.ttf", a.get(3).font);
        assertEquals(2, preview("A", null, 500, 640).size());
        assertEquals(1, boxes.size());
        project.legacyFont = true;
        List<Draw> b = preview("ABC", "Q/nRS", 500, 640);
        assertEquals(68, b.get(3).size);
        assertEquals("", b.get(3).font);
        assertEquals("wide.ttf", main.format.font);
        assertEquals("wide.ttf", TitleProject.read(project.toJson()).styles.get(0).layers.get(1).format.font);
    }

    @Test void relativeGroupHidesWithMissingParentAndInheritsExitDisplacementOnce() {
        main.group = sub.group = 2;
        main.motion = TitleProject.Motion.INHERIT;
        main.format.anchor = TitleFormat.Anchor.GROUP;
        main.format.pivotY = 0;
        assertTrue(preview("AB", null, 500, 640).isEmpty());
        List<Draw> before = preview("AB", "C", 3500, 640);
        List<Draw> after = preview("AB", "C", 3650, 640);
        assertEquals(before.get(0).y - 15f / 8, after.get(0).y);
        assertEquals(before.get(2).y - 15f / 8, after.get(2).y);
        assertEquals(9, after.get(2).y - after.get(0).y);
        sub.format.anchor = TitleFormat.Anchor.SCREEN;
        sub.format.pivotX = 0;
        sub.format.pivotY = 100;
        preview("ABC", "Q", 500, 320);
        assertEquals(6, boxes.get(1).left);
        assertEquals(174, boxes.get(1).bottom);
    }

    @Test void keyedAppearanceAndCurvesReplayExactlyWithoutChangingTheStoredSelector() {
        main.rotation = 9;
        units.curve.curve = TitleAnimation.Curve.BEZIER;
        units.rotation = 30;
        main.format.gradient = "#FFFFFF";
        for (Property p : List.of(Property.REVEAL, Property.SPACING, Property.OUTLINE, Property.GLOW,
                Property.BACKGROUND, Property.BLUR, Property.WAVE, Property.PARTICLES)) {
            clip.animation.put(p, new Key(0, 0));
            clip.animation.put(p, new Key(500, Math.min(p.max, p.max >= 100 ? 100 : 2)));
        }
        JsonObject raw = project.toJson();
        assertEquals(4, raw.get("version").getAsInt());
        assertTrue(preview("XY", null, 0, 640).isEmpty());
        List<Draw> half = preview("XY", null, 250, 640);
        List<Draw> end = preview("XY", null, 500, 640);
        assertTrue(end.size() > half.size());
        assertTrue(end.stream().anyMatch(d -> "Y".equals(d.text) && "#FFFFFF".equalsIgnoreCase(d.color)));
        assertEquals(half, preview("XY", null, 250, 640));
        TitleProject restored = TitleProject.read(raw);
        assertNotNull(restored);
        TitleSequence sequence = new TitleSequence();
        sequence.trigger(restored, area("XY", null), Visit.RETURN, 500);
        assertEquals(half, paint(sequence.frames(750), 640));
        assertEquals(end, paint(sequence.frames(1000), 640));
        assertEquals(raw, restored.toJson());
        assertTrue(restored.sameAs(project));
    }

    @Test void invalidColorsFontPathsSelectorRangesAndDanglingReferencesRejectTheWholeDraft() {
        main.format.anchor = TitleFormat.Anchor.LAYER;
        main.format.relative = sub;
        JsonObject raw = project.toJson();
        JsonObject layer = raw.getAsJsonArray("styles").get(0).getAsJsonObject().getAsJsonArray("layers").get(0).getAsJsonObject();
        JsonObject format = layer.getAsJsonObject("format");
        assertNotNull(TitleProject.read(raw));
        for (String id : List.of("../bad.ttf", "C:\\bad.ttf", "x.ttf:bad", ".hidden.ttf")) {
            format.addProperty("font", id);
            assertNull(TitleProject.read(raw));
        }
        format.addProperty("font", "missing.ttf");
        format.addProperty("relative", 0);
        assertNull(TitleProject.read(raw));
        format.addProperty("relative", 1);
        format.addProperty("ink", "FFFFFF");
        assertNull(TitleProject.read(raw));
        format.addProperty("ink", "#000000");
        assertNotNull(TitleProject.read(raw));
        JsonObject selector = layer.getAsJsonArray("clips").get(0).getAsJsonObject()
                .getAsJsonObject("animation").getAsJsonObject("units");
        selector.addProperty("to", 101);
        assertNull(TitleProject.read(raw));
    }

    @Test void versionSevenCoversSavedMotionsWithoutArtworkAndRejectsInvalidMasks() {
        TitleAnimation effect = new TitleAnimation();
        effect.put(Property.APERTURE, new Key(0, 42));
        project.animations.add(effect);
        JsonObject data = project.toJson();
        assertEquals(7, data.get("version").getAsInt());
        assertTrue(project.sameAs(TitleProject.read(data)));
        data.addProperty("version", 4);
        assertNull(TitleProject.read(data));
        data.addProperty("version", 7);
        data.getAsJsonArray("animations").get(0).getAsJsonObject()
                .getAsJsonArray("APERTURE").get(0).getAsJsonObject().addProperty("value", 101);
        assertNull(TitleProject.read(data));
        project.animations.clear();
        assertEquals(4, project.toJson().get("version").getAsInt());
        main.format.fit = TitleFormat.Fit.MATCH_WIDTH;
        assertNull(TitleProject.read(project.toJson()));
    }

    @Test void removingTheLastFontWhileUsingTheCommonFontLeavesAReadableProject() {
        clip.animation.units = new TitleUnits();
        main.format.font = "demo.ttf";
        project.legacyFont = true;
        style.layers.remove(main);
        TitleProject restored = TitleProject.read(project.toJson());
        assertNotNull(restored);
        assertTrue(project.sameAs(restored));
    }
}
