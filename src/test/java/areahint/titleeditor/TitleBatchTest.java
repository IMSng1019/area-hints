package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleTimeline.Anchor;
import areahint.titleeditor.TitleTimeline.Clip;
import com.google.gson.JsonObject;
import java.util.List;
import org.junit.jupiter.api.Test;

import static areahint.titleeditor.TitleAnimation.Property.*;
import static org.junit.jupiter.api.Assertions.*;

/** 使用真实命中行测试视觉、音频与不同速度片段之间的联合编辑。 */
class TitleBatchTest extends TitleControls {
    private TitleProject.Style style() { return panel.draft().style(); }
    private Layer main() { return style().layers.get(0); }
    private Layer subtitle() { return style().layers.get(1); }
    private Clip first() { return main().clips.get(0); }
    private Clip second() { return main().clips.get(1); }
    private Clip subClip() { return subtitle().clips.get(0); }
    private Clip volume() { return style().audio.get(0).clips.get(0).time; }
    private TitleTrackAxis axis() { return (TitleTrackAxis) get(panel.workspace.tracks, "viewport"); }
    private JsonObject json() { return panel.draft().project().toJson(); }
    private void key(int code, boolean ctrl) { assertTrue(panel.key(code, ++now, ctrl, false)); }
    private void nudge(boolean ten) { assertTrue(panel.key(262, ++now, false, ten, true)); }

    private void setup() {
        width = 880; height = 540;
        first().stretch(style(), 0, 1900);
        var x = new Key(1000, 8);
        x.bind(first().playTiming(style()), Anchor.RATIO);
        first().animation.put(X, x);
        Clip next = new Clip();
        next.move(style(), 1900);
        next.animation.put(X, new Key(500, 28));
        main().clips.add(next);
        subClip().stretch(style(), 0, 7600);
        subClip().animation.put(Y, new Key(500, -4));
        var track = new TitleAudio.Track();
        track.clips.add(new TitleAudio.Clip("test:volume", 7000));
        style().audio.add(track);
        volume().animation.put(OPACITY, new Key(1500, .4f));
        click("tab_create", "view_batch");
    }

    private List<Long> times(Clip clip, Property property) {
        return clip.animation.keys(property).stream().map(k -> clip.keyTime(style(), k)).toList();
    }

    private void assertTimes(long first, long sub, long sound, long next) {
        assertEquals(List.of(first), times(first(), X));
        assertEquals(List.of(sub), times(subClip(), Y));
        assertEquals(List.of(sound), times(volume(), OPACITY));
        assertEquals(List.of(next), times(second(), X));
    }

    private void drag(String a, int from, String b, int to, boolean shift, boolean alt) {
        int y = point("batch_lane_" + a)[1], end = point("batch_lane_" + b)[1];
        int x = axis().pixel(from), right = axis().pixel(to);
        panel.press(x, y, 0, ++now, false, shift, alt);
        if (from != to || y != end) {
            panel.drag((x + right) / 2, (end + y) / 2);
            panel.draw(this, width, height, right, end, ++now);
            panel.drag(right, end);
        }
        panel.release();
    }

    private void box() { drag("V1_0_Y", 150, "A0_0", 2700, false, false); }

    @Test void marqueeAcrossFourClipsMovesInProjectTimeThenUndoRestoresTheSelection() {
        setup();
        assertTimes(500, 1000, 1500, 2400);
        box();
        assertFalse(panel.canUndo());
        enter("batch_time", "12");
        assertTimes(600, 1100, 1600, 2500);
        assertEquals(1200, first().animation.keys(X).get(0).source(first().playTiming(style())));
        assertEquals(Anchor.RATIO, first().animation.keys(X).get(0).anchor);
        assertEquals(550, subClip().animation.keys(Y).get(0).ms);
        assertEquals(.4f, volume().animation.keys(OPACITY).get(0).value);
        assertNotNull(TitleProject.read(json()));
        key(90, true);
        assertFalse(panel.canUndo());
        assertTimes(500, 1000, 1500, 2400);
        key(261, false);
        assertTrue(times(first(), X).isEmpty());
        assertTrue(times(second(), X).isEmpty());
        assertTrue(times(subClip(), Y).isEmpty());
        assertTrue(times(volume(), OPACITY).isEmpty());
        assertEquals(2, style().layers.size());
        key(90, true);
        key(298, false);
        for (var clip : List.of(first(), second(), subClip(), volume())) {
            for (var p : Property.values()) for (var k : clip.animation.keys(p)) assertEquals(Curve.EASE, k.curve);
        }
    }

    @Test void numericTimeScaleUsesGlobalEndpointsAndAltDragNeverAccumulatesRounding() {
        setup();
        key(65, true);
        enter("batch_span", "57");
        assertTimes(500, 1250, 2000, 3350);
        key(90, true);
        drag("V0_1_X", 2400, "V0_1_X", 3350, false, true);
        assertEquals(500, times(first(), X).get(0));
        assertEquals(1250, times(subClip(), Y).get(0), 6);
        assertEquals(2000, times(volume(), OPACITY).get(0), 6);
        assertEquals(3350, times(second(), X).get(0), 6);
        key(90, true);
        drag("A0_0", 1500, "A0_0", 1700, false, false);
        assertTimes(700, 1200, 1700, 2600);
    }

    @Test void occupiedDestinationAndClipLimitsRejectTheWholeGroupWithoutConsumingHistory() {
        setup();
        volume().animation.put(OPACITY, new Key(2000, 1f));
        box();
        drag("A0_0", 2000, "A0_0", 2000, true, false);
        var original = json();
        nudge(true);
        assertEquals(original, json());
        assertFalse(panel.canUndo());
        click("batch_time");
        "47".chars().forEach(panel::type);
        assertTrue(panel.workspace.studio.invalid());
        key(256, false);
        assertEquals(original, json());
        assertFalse(panel.canUndo());
        nudge(false);
        assertEquals(List.of(550L), times(first(), X));
        assertEquals(List.of(1550L, 2000L), times(volume(), OPACITY));
        key(90, true);
        assertTrue(panel.canRedo());
        int y = point("batch_lane_V0_0_X")[1];
        panel.press(axis().pixel(500), y, 0, ++now);
        panel.drag(axis().pixel(650), y);
        key(256, false);
        panel.release();
        assertEquals(original, json());
        assertTrue(panel.canRedo());
    }

    @Test void shiftToggleAndCtrlAExcludeLockedClipsAndTrimmedKeys() {
        setup();
        subtitle().locked = true;
        first().animation.put(X, new Key(200, -2));
        first().trim(style(), 300, 1900);
        key(65, true);
        drag("A0_0", 1500, "A0_0", 1500, true, false);
        key(261, false);
        assertEquals(List.of(-1L), times(first(), X));
        assertEquals(List.of(1000L), times(subClip(), Y));
        assertEquals(List.of(1500L), times(volume(), OPACITY));
        assertTrue(times(second(), X).isEmpty());
        key(90, true);
        key(256, false);
        key(261, false);
        assertEquals(2, style().layers.size());
        assertEquals(2, main().clips.size());
        assertEquals(List.of(-1L, 500L), times(first(), X));
    }

    @Test void groupClipboardFindsTheNextClipOnTheSameTrackAndCannotPartiallyPaste() {
        setup();
        drag("V1_0_Y", 250, "V0_0_X", 1200, false, false);
        key(67, true);
        enter("seek", "48");
        var original = json();
        key(86, true);
        assertEquals(original, json(), "后一个片段的 X 已占用，副字幕的 Y 也不能写入");
        enter("seek", "60");
        key(86, true);
        assertEquals(List.of(2400L, 3000L), times(second(), X));
        assertEquals(List.of(1000L, 3500L), times(subClip(), Y));
        assertEquals(8, second().animation.keys(X).get(1).value);
        assertEquals(Anchor.RATIO, second().animation.keys(X).get(1).anchor);
        key(88, true);
        assertEquals(original, json());
        enter("seek", "70");
        key(86, true);
        assertEquals(List.of(2400L, 3500L), times(second(), X));
        assertEquals(List.of(1000L, 4000L), times(subClip(), Y));
        assertNotNull(TitleProject.read(json()));
    }

    @Test void jointPageInAudioWorkspaceSharesSelectionAndTheOneStepHistory() {
        setup();
        click("tab_audio", "view_batch");
        key(65, true);
        nudge(false);
        assertTimes(550, 1050, 1550, 2450);
        key(90, true);
        assertTimes(500, 1000, 1500, 2400);
        click("batch_anchor");
        assertEquals(first().animation.keys(X).get(0).anchor, volume().animation.keys(OPACITY).get(0).anchor);
        assertEquals(first().animation.keys(X).get(0).anchor, second().animation.keys(X).get(0).anchor);
        assertTimes(500, 1000, 1500, 2400);
        click("view_tracks", "tab_create");
        assertTrue(panel.key(85, ++now, false, true));
        point("batch_lane_V0_0_X");
        key(74, false);
        assertEquals(500, panel.workspace.transport.position());
    }

    @Test void singleClickFocusesTheOwningClipAndDoubleClickOpensNumericEditingForTheExactKey() {
        setup();
        drag("V0_1_X", 2400, "V0_1_X", 2400, false, false);
        assertSame(second(), panel.workspace.clip());
        drag("V0_1_X", 2400, "V0_1_X", 2400, false, false);
        enter("key_value", "43");
        assertEquals(43, second().animation.keys(X).get(0).value);
        assertEquals(8, first().animation.keys(X).get(0).value);
        click("view_batch");
        drag("V1_0_Y", 1000, "V1_0_Y", 1000, false, false);
        assertSame(subtitle(), panel.workspace.layer());
        drag("A0_0", 1500, "A0_0", 1500, false, false);
        drag("A0_0", 1500, "A0_0", 1500, false, false);
        enter("audio_key_value", "65");
        assertEquals(.65f, volume().animation.keys(OPACITY).get(0).value, .001);
        assertTrue(panel.workspace.studio.audio());
    }

    @Test void copiedGroupRejectsAmbiguousTargetsAndLocksEvenWhenSourcePointsHaveBeenCut() {
        setup();
        Clip overlap = second().copy();
        overlap.animation.keys(X).clear();
        main().clips.add(overlap);
        click("batch_row_V0_0_X");
        key(88, true);
        var cut = json();
        enter("seek", "60");
        key(86, true);
        assertEquals(cut, json());
        main().clips.remove(overlap);
        main().locked = true;
        var locked = json();
        key(86, true);
        assertEquals(locked, json());
        main().locked = false;
        key(86, true);
        assertEquals(List.of(2400L, 3000L), times(second(), X));
    }

    @Test void draggingPastTheBottomInTheSmallestWindowIncludesScrolledRows() {
        setup();
        width = 320; height = 180;
        int y = point("batch_lane_V1_0_Y")[1];
        int start = axis().pixel(100), end = axis().pixel(2750);
        panel.press(start, y, 0, ++now);
        panel.drag(end, height + 12);
        for (int i = 0; i < 4; i++) panel.draw(this, width, height, end, height + 12, now += 150);
        panel.release();
        nudge(false);
        assertTimes(550, 1050, 1550, 2450);
    }

    @Test void changingTheFilterNeverPastesIntoRowsOutsideTheCurrentScope() {
        setup();
        key(65, true);
        key(67, true);
        click("batch_scope");
        enter("seek", "12");
        var before = json();
        key(86, true);
        assertEquals(before, json());
        assertFalse(panel.canUndo());
        click("batch_scope", "batch_scope", "batch_scope");
        key(86, true);
        assertEquals(List.of(1500L, 1600L), times(volume(), OPACITY));
        assertEquals(List.of(500L, 600L), times(first(), X));
    }

    @Test void trackFilterAndPagingKeepCompactRowsEditable() {
        setup();
        width = 320; height = 180;
        point("batch_lane_V1_0_Y");
        click("tracks_down");
        point("batch_lane_V0_0_X");
        click("batch_scope");
        key(65, true);
        nudge(false);
        assertTimes(550, 1050, 1500, 2450);
        click("batch_scope");
        point("batch_lane_A0_0");
        key(65, true);
        nudge(false);
        assertTimes(550, 1050, 1550, 2450);
        click("batch_scope");
        key(65, true);
        key(68, true);
        assertEquals(2, times(first(), X).size());
        assertEquals(2, times(second(), X).size());
        assertEquals(1, times(volume(), OPACITY).size());
        assertEquals(1, times(subClip(), Y).size());
    }
}
