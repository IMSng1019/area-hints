package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleLayout.Bounds;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleSequence.Frame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 记录真实布局交给各平台的绘制参数，命中框必须与同一帧的文字和饰线对齐。 */
class TitleLayoutTest implements TitleLayout.Painter {
    private final TitleProject project = new TitleProject(TitleTiming.DEFAULT);
    private final Style style = project.styles.get(0);
    private final Layer title = style.layers.get(0), sub = style.layers.get(1);
    private final TitleContext context = TitleContext.create("world", null, null, "simple",
            new TitleContext.Node("Town", 1, null, null, null, "AB/nC", null), name -> null);
    private record Draw(String text, float x, float y, float scale, float alpha, long ms) {}
    private final List<Draw> calls = new ArrayList<>();
    private final List<Bounds> boxes = new ArrayList<>();
    private int depth;

    @Override public List<String> wrap(String text, int width, float scale) { return List.of(text.split("\n")); }
    @Override public float width(String text) { return text.length() * 8; }
    @Override public void line(List<Part> parts, float x, float y, float scale, float alpha, long millis) {
        calls.add(new Draw(parts.get(0).text, x, y, scale, alpha, millis));
    }
    @Override public void decoration(float left, float top, float width, float alpha) {
        calls.add(new Draw("line", left, top, width, alpha, 0));
    }
    @Override public void begin(float x, float y, float rotation, float stretch) {
        assertEquals(0, depth++);
        calls.add(new Draw("start", x, y, rotation, stretch, 0));
    }
    @Override public void end() {
        assertEquals(1, depth--);
        calls.add(new Draw("end", 0, 0, 0, 0, 0));
    }

    private List<Draw> paint(List<Frame> frames, boolean preview) {
        boxes.clear();
        calls.clear();
        TitleLayout.draw(frames, 640, 360, 1, 1, 9, this, preview ? boxes::add : null);
        assertEquals(0, depth);
        return List.copyOf(calls);
    }

    private List<Draw> seek(long ms) {
        return paint(TitleSequence.preview(style, context, ms), true);
    }

    @Test void hitTestsUseTheRotatedGlyphRectangleAndKeepOriginalLayerIdentity() {
        title.rotation = 45;
        title.x = 13;
        title.y = 5;
        title.opacity = .5f;
        title.stretch = 2;
        sub.hidden = true;
        assertEquals(List.of(new Draw("start", 333, 104, 45, 2, 0),
                new Draw("Town", 333, 99.5f, 1, .5f, 700), new Draw("end", 0, 0, 0, 0, 0)), seek(700));
        assertEquals(1, boxes.size());
        Bounds box = boxes.get(0);
        assertSame(title, box.layer);
        assertEquals(333 - 25 / Math.sqrt(2), box.left, .001);
        assertEquals(104 + 25 / Math.sqrt(2), box.bottom, .001);
        assertTrue(box.contains(343, 114));
        assertFalse(box.contains(343, 94));
        assertFalse(box.contains(box.left + 1, box.top + 1));
    }

    @Test void multilineSubtitlesRotateAsOneObjectWithDecorationsAndDoNotDisplaceFloatingText() {
        sub.rotation = 90;
        sub.decoration = true;
        Layer floating = new Layer(Source.DIMENSION);
        floating.y = 6;
        floating.floating = true;
        style.layers.add(1, floating);
        List<Draw> draws = seek(1000);
        assertEquals(List.of("Town", "world", "start", "AB", "line", "C", "line", "end"),
                draws.stream().map(Draw::text).toList());
        assertEquals(96, draws.get(1).y);
        assertEquals(new Draw("start", 320, 113, 90, 1, 0), draws.get(2));
        assertEquals(4, boxes.size());
        assertSame(sub, boxes.get(2).layer);
        assertEquals(319, boxes.get(2).left, .001);
        assertEquals(330, boxes.get(2).right, .001);
        assertEquals(99, boxes.get(2).top, .001);
        assertEquals(319, boxes.get(3).right, .001);
    }

    @Test void invisibleOrInactiveClipsHaveNoHitTargetsAndDoNotMoveOtherRows() {
        title.decoration = true;
        title.clips.get(0).move(style, 800);
        assertEquals(103, seek(700).get(0).y);
        assertEquals(2, boxes.size());
        assertSame(sub, boxes.get(0).layer);
        title.clips.get(0).animation.put(Property.SCALE, new Key(0, 0));
        assertEquals(103, seek(1500).get(0).y);
        assertEquals(2, boxes.size());
        title.clips.get(0).animation.put(Property.SCALE, new Key(0, 1));
        title.locked = true;
        title.solo = true;
        assertEquals(2, seek(1500).size());
        assertEquals(1, boxes.size());
        title.opacity = 0;
        assertTrue(seek(1500).isEmpty());
        assertTrue(boxes.isEmpty());
    }

    @Test void parallelPackingDoesNotCancelTheInheritedUpwardExit() {
        project.mode = TitleProject.Mode.PARALLEL;
        TitleSequence sequence = new TitleSequence();
        sequence.trigger(project, context, TitleProject.Visit.FIRST, 0);
        sequence.trigger(project, context, TitleProject.Visit.FIRST, 900);
        List<Draw> before = paint(sequence.frames(3500), false);
        List<Draw> during = paint(sequence.frames(3650), false);
        assertEquals(before.get(0).y - 15f / 8, during.get(0).y);
        assertEquals(before.get(3).y, during.get(3).y);
    }

    @Test void previewAndHudAgreeAfterRetimingWithClipsCurvesAndRepeatedSeeking() {
        style.timing = new TitleTiming(500, 5000, 300);
        TitleTimeline.Clip clip = title.clips.get(0);
        Key start = new Key(0, -90);
        start.curve = TitleAnimation.Curve.BEZIER;
        clip.animation.put(Property.ROTATION, start);
        clip.animation.put(Property.ROTATION, new Key(5800, 90));
        clip.animation.effects.add(new TitleAnimation.Effect(TitleAnimation.Kind.PULSE));
        sub.decoration = true;
        assertNotNull(TitleTimeline.split(style, title, clip, 3521));
        TitleSequence sequence = new TitleSequence();
        sequence.trigger(project, context, TitleProject.Visit.FIRST, 12345);
        int[] times = { 1, 243, 500, 3500, 3520, 3521, 4138, 5500, 5650, 5800 };
        List<List<Draw>> hud = new ArrayList<>();
        for (int ms : times) hud.add(paint(sequence.frames(12345 + ms), false));
        for (int i = times.length - 1; i >= 0; i--) {
            assertEquals(hud.get(i), seek(times[i]));
            assertEquals(hud.get(3), seek(3500));
        }
        assertTrue(seek(5800).isEmpty());
        assertTrue(boxes.isEmpty());
    }
}
