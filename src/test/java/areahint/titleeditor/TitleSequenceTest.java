package areahint.titleeditor;

import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleProject.*;
import areahint.titleeditor.TitleSequence.Frame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static areahint.titleeditor.TitleProject.Source.*;
import static org.junit.jupiter.api.Assertions.*;

class TitleSequenceTest implements TitleLayout.Painter {
    private final TitleProject project = new TitleProject(new TitleTiming(100, 800, 100));
    private final TitleSequence sequence = new TitleSequence();
    private record Draw(String text, String color, float x, float y, float scale, float alpha, long time) {}
    private final List<Draw> draws = new ArrayList<>();
    private int decorations;

    @Override public List<String> wrap(String text, int width, float scale) { return List.of(text.split("\n")); }
    @Override public float width(String text) { return text.length() * 8; }
    @Override public void line(List<Part> parts, float x, float y, float scale, float alpha, long millis) {
        draws.add(new Draw(parts.get(0).text, parts.get(0).color, x, y, scale, alpha, millis));
    }
    @Override public void decoration(float left, float top, float width, float alpha) {
        decorations++;
        assertTrue(width >= 20);
    }

    private List<String> paint(List<Frame> frames) {
        draws.clear();
        decorations = 0;
        TitleLayout.draw(frames, 640, 360, 1.5f, 1, 9, this);
        return draws.stream().map(Draw::text).toList();
    }

    private TitleContext enter(long now, String name, String surface, String sub) {
        TitleContext context = TitleContext.create("A", "主世界", "#ABCDEF", "simple",
                new TitleContext.Node(name, 1, null, surface, "#00FF00", sub, "#FF00FF"), n -> null);
        sequence.trigger(project, context, Visit.FIRST, now);
        return context;
    }

    @Test void sameSurfaceRebindsTextColorDecorationsAndLayoutWithoutConsumingPreview() {
        Style style = project.styles.get(0);
        style.layers.get(1).decoration = true;
        style.layers.add(new Layer(DIMENSION));
        TitleContext first = enter(0, "甲", "石桥", "流水/n客渡");
        assertEquals(List.of("石桥", "流水", "客渡", "主世界"), paint(sequence.frames(500)));
        assertEquals(2, decorations);
        assertEquals("#FF00FF", draws.get(1).color);
        List<Draw> hud = List.copyOf(draws);
        paint(TitleSequence.preview(style, first, 500));
        assertEquals(hud, draws);
        enter(600, "乙", "石桥", "　");
        assertEquals(List.of("石桥", "主世界"), paint(sequence.frames(750)));
        assertEquals(150, draws.get(0).time);
        assertEquals(0, decorations);
        assertEquals(hud.get(1).y, draws.get(1).y);
        assertTrue(sequence.frames(1600).isEmpty());
    }

    @Test void crossfadeUsesTwoClocksAndCutoffEvenDuringRapidChanges() {
        project.mode = Mode.CROSSFADE;
        project.overlapMs = 200;
        enter(0, "甲", null, null);
        enter(400, "乙", null, null);
        assertEquals(List.of("甲", "乙"), paint(sequence.frames(500)));
        assertEquals(.5f, draws.get(0).alpha);
        assertEquals(1f, draws.get(1).alpha);
        assertEquals(500, draws.get(0).time);
        assertEquals(100, draws.get(1).time);
        enter(525, "丙", null, null);
        assertEquals(List.of("乙", "丙"), paint(sequence.frames(625)));
        assertEquals(List.of("丙"), paint(sequence.frames(725)));
        project.overlapMs = 0;
        enter(800, "丁", null, null);
        assertEquals(1, sequence.frames(800).size());
    }

    @Test void queueCapturesContentsAndDurationsAndDropsOldestWaitingItem() {
        project.mode = Mode.QUEUE;
        project.limit = 2;
        enter(0, "甲", null, null);
        enter(10, "乙", null, null);
        enter(20, "丙", null, "快照");
        Style style = project.styles.get(0);
        style.timing = new TitleTiming(0, 200, 0);
        style.layers.get(0).color = "#FEDCBA";
        enter(30, "丁", null, null);
        style.layers.clear();
        assertEquals(List.of("甲"), paint(sequence.frames(500)));
        assertEquals(List.of("丙", "快照"), paint(sequence.frames(1100)));
        assertEquals("#00FF00", draws.get(0).color);
        assertEquals(List.of("丁"), paint(sequence.frames(2000)));
        assertEquals("#FEDCBA", draws.get(0).color);
        sequence.advance(2200);
        assertFalse(sequence.active());
    }

    @Test void compatibleTextReplacementPreservesClockButAStyleChangeRestarts() {
        project.mode = Mode.TEXT;
        enter(0, "甲", null, "旧");
        enter(400, "乙", null, "新/n副字幕");
        assertEquals(List.of("乙", "新", "副字幕"), paint(sequence.frames(450)));
        assertEquals(450, draws.get(0).time);
        project.styles.add(project.styles.get(0).copy());
        Rule rule = new Rule();
        rule.style = 1;
        project.rules.add(rule);
        enter(600, "丙", null, null);
        assertEquals(List.of("丙"), paint(sequence.frames(650)));
        assertEquals(50, draws.get(0).time);
        assertEquals(.875f, draws.get(0).alpha);
        project.styles.get(1).layers.get(0).scale = 2;
        enter(700, "丁", null, null);
        paint(sequence.frames(775));
        assertEquals(75, draws.get(0).time);
        assertEquals(3, draws.get(0).scale);
    }

    @Test void parallelRowsAndColumnsAreBoundedAndIndependentlyTimed() {
        project.mode = Mode.PARALLEL;
        project.limit = 2;
        project.gap = 20;
        for (boolean columns : new boolean[]{false, true}) {
            sequence.clear();
            project.columns = columns;
            enter(0, "甲", null, null);
            enter(200, "乙", null, null);
            enter(400, "丙", null, null);
            assertEquals(List.of("乙", "丙"), paint(sequence.frames(600)));
            Draw a = draws.get(0), b = draws.get(1);
            assertTrue(columns ? b.x - a.x > 20 : b.y - a.y > 20);
            assertEquals(400, a.time);
            assertEquals(200, b.time);
            assertEquals(List.of("丙"), paint(sequence.frames(1250)));
            assertTrue(sequence.frames(1400).isEmpty());
        }
    }

    @Test void missingOnlyLayerAndZeroTimingDoNotDelayTheQueue() {
        project.mode = Mode.QUEUE;
        Style style = project.styles.get(0);
        style.layers.remove(0);
        enter(0, "甲", null, null);
        assertFalse(sequence.active());
        style.timing = new TitleTiming(0, 0, 0);
        enter(5, "乙", null, "副字幕");
        assertFalse(sequence.active());
        style.timing = TitleTiming.DEFAULT;
        enter(10, "丙", null, "副字幕");
        assertEquals(List.of("副字幕"), paint(sequence.frames(110)));
    }
}
