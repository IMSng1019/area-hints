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

    private TitleAudio.Clip tail() {
        TitleAudio.Track track = new TitleAudio.Track();
        TitleAudio.Clip clip = new TitleAudio.Clip("test:tail", 3000);
        track.clips.add(clip);
        project.styles.get(0).audio.add(track);
        return clip;
    }

    @Test void textReplacementAfterVisualEndDoesNotInheritAnAudioOnlyTail() {
        project.mode = Mode.TEXT;
        tail();
        enter(0, "旧", null, null);
        enter(400, "中", null, null);
        assertEquals(400, sequence.frames(400).get(0).elapsed);
        enter(1000, "新", null, null);
        assertEquals(List.of("新"), paint(sequence.frames(1100)));
        assertEquals(100, draws.get(0).time);
    }

    @Test void aLongerDecorationCannotSwallowTheNextTitle() {
        project.mode = Mode.TEXT;
        Style style = project.styles.get(0);
        style.layers.get(0).clips.get(0).timing(new TitleTiming(0, 300, 0));
        Layer label = new Layer(TEXT);
        label.text = "·";
        style.layers.add(label);
        enter(0, "西", null, "上一班");
        enter(350, "东", null, "下一班");
        assertEquals(List.of("东", "下一班", "·"), paint(sequence.frames(500)));
    }

    @Test void reverseOrderReferencesAtLayerLimitHideBrokenBranchesAndKeepPreviousPreviewSamples() {
        TitleContext context = enter(0, "码头", null, null);
        Style style = new Style();
        style.layers.clear();
        Layer parent = new Layer(CURRENT);
        style.layers.add(parent);
        for (int i = 1; i < TitleProject.MAX_LAYERS; i++) {
            Layer layer = new Layer(CURRENT);
            layer.format.anchor = TitleFormat.Anchor.LAYER;
            layer.format.relative = style.layers.get(0);
            style.layers.add(0, layer);
        }
        Frame first = TitleSequence.preview(style, context, 500).get(0);
        assertEquals(128, first.rows.size());
        assertEquals(600, TitleSequence.preview(style, context, 600).get(0).rows.get(0).poses.get(0).ms);
        assertEquals(500, first.rows.get(0).poses.get(0).ms);
        style.layers.get(7).hidden = true;
        assertEquals(120, TitleSequence.preview(style, context, 700).get(0).rows.size());
        parent.format.anchor = TitleFormat.Anchor.LAYER;
        parent.format.relative = style.layers.get(8);
        assertTrue(TitleSequence.preview(style, context, 800).get(0).rows.isEmpty());
    }

    @Test void anAudioOnlyTailKeepsPlayingWithoutReservingParallelLayoutSpace() {
        project.mode = Mode.PARALLEL;
        tail();
        enter(0, "旧", null, null);
        TitleContext next = enter(800, "新", null, null);
        assertEquals(List.of("新"), paint(sequence.frames(1100)));
        Draw actual = draws.get(0);
        paint(TitleSequence.preview(project.styles.get(0), next, 300));
        assertEquals(draws.get(0), actual);
        List<Long> clocks = new ArrayList<>();
        sequence.audio(1100, (style, ms, gain) -> clocks.add(ms));
        assertEquals(List.of(300L, 1100L), clocks.stream().sorted().toList());
        sequence.advance(3800);
        assertFalse(sequence.active());
    }

    @Test void zeroGainTracksAndClipsCannotHoldUpTheQueue() {
        project.mode = Mode.QUEUE;
        tail().volume = 0;
        tail();
        Style style = project.styles.get(0);
        style.audio.get(1).volume = 0;
        assertEquals(3000, style.totalMs());
        enter(0, "西", null, null);
        enter(200, "东", null, null);
        assertEquals(List.of("东"), paint(sequence.frames(1100)));
        sequence.advance(2000);
        assertFalse(sequence.active());
    }

    @Test void rapidArrivalsBoundAllFiveModesAndDrainAfterASkippedInterval() {
        project.limit = 12;
        for (Mode mode : Mode.values()) {
            project.mode = mode;
            for (int i = 0; i < 500; i++) enter(i, "站" + i, null, null);
            List<Frame> frames = sequence.frames(600);
            assertEquals(mode == Mode.PARALLEL ? 12 : mode == Mode.CROSSFADE ? 2 : 1, frames.size());
            assertEquals(mode == Mode.QUEUE ? "站0" : "站499",
                    frames.get(frames.size() - 1).rows.get(0).parts.get(0).text);
            if (mode == Mode.QUEUE) {
                for (int i = 1; i <= 12; i++)
                    assertEquals(List.of("站" + (487 + i)), paint(sequence.frames(i * 1000L + 100)));
            }
            sequence.advance(13000);
            assertFalse(sequence.active(), mode.name());
        }
    }
}
