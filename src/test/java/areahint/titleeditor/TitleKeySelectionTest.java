package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleTimeline.Anchor;
import areahint.titleeditor.TitleTimeline.Clip;
import org.junit.jupiter.api.Test;

import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static areahint.titleeditor.TitleAnimation.Property.*;

/** 按真实时间尺和行位置框选，逐项核对落点、曲线、裁切边界以及历史。 */
class TitleKeySelectionTest extends TitleControls {
    private TitleTrackAxis axis;
    private int x, y;

    private Clip clip() { return panel.workspace.clip(); }
    private TitleProject.Style style() { return panel.draft().style(); }
    private List<Key> keys(Property p) { return clip().animation.keys(p); }
    private Key add(Property property, int ms, int value) {
        Key k = new Key(ms, value);
        clip().animation.put(property, k);
        return k;
    }
    private List<Long> times(Property property) {
        return keys(property).stream().map(k -> clip().keyTime(style(), k)).toList();
    }
    private void setup() {
        width = 800;
        height = 490;
        click("tab_create");
        add(X, 500, 20);
        add(X, 1000, 40).bind(style().timing, Anchor.ENTER);
        add(X, 2250, 80);
        add(Y, 750, 10).bind(style().timing, Anchor.RATIO);
        add(Y, 1850, 50);
        add(OPACITY, 3700, 1);
        click("view_keys");
        x = point("key_lane_X")[1];
        y = point("key_lane_Y")[1];
        axis = (TitleTrackAxis)get(panel.workspace.tracks, "viewport");
    }

    private void drag(int a, int row, int b, int other, boolean shift, boolean alt) {
        panel.draw(this, width, height, 0, 0, ++now);
        panel.press(axis.pixel(a), row, 0, now, false, shift, alt);
        if (a != b || row != other) {
            panel.drag((axis.pixel(a) + axis.pixel(b)) / 2, (row + other) / 2);
            panel.draw(this, width, height, axis.pixel(b), other, ++now);
            panel.drag(axis.pixel(b), other);
        }
        panel.release();
    }
    private void key(int key, boolean ctrl) { assertTrue(panel.key(key, ++now, ctrl, false)); }
    private void box() { drag(350, x - 4, 1200, y + 4, false, false); }

    @Test void boxSpansPropertiesDragIsOneUndoAndPreservesBindings() {
        setup();
        box();
        assertFalse(panel.canUndo());
        drag(500, x, 800, x, false, false);
        assertEquals(List.of(800L, 1300L, 2250L), times(X));
        assertEquals(List.of(1050L, 1850L), times(Y));
        assertEquals(Anchor.ENTER, keys(X).get(1).anchor);
        assertEquals(Anchor.RATIO, keys(Y).get(0).anchor);
        assertNotNull(TitleProject.read(panel.draft().project().toJson()));
        key(90, true);
        assertEquals(List.of(500L,1000L,2250L), times(X));
        assertFalse(panel.canUndo());
        key(261, false);
        assertEquals(List.of(2250L),times(X));
        assertEquals(List.of(1850L),times(Y));
        assertEquals(List.of(3700L),times(OPACITY));
    }

    @Test void openingTheCurveFromTheLastSelectedPointKeepsTheIncomingBezierAndThePlayhead() {
        setup();
        keys(X).get(1).curve = Curve.BEZIER;
        drag(2250, x, 2250, x, false, false);
        click("view_curve");
        point("handle_0");
        assertEquals(2250, panel.workspace.transport.position());
        assertSame(keys(X).get(1), panel.workspace.tracks.keys.current());
        enter("curve_x0", "0.65");
        assertEquals(.65f, keys(X).get(1).x1);
        assertEquals(.25f, keys(X).get(2).x1);
        key(90, true);
        point("handle_1");
        assertEquals(.25f, keys(X).get(1).x1);
        click("view_keys");
        key(261, false);
        assertEquals(List.of(500L, 2250L), times(X));
    }

    @Test void openingACurveNeverSilentlyAddsAnUnselectedPointToAMultiChannelGroup() {
        setup();
        drag(2250, x, 2250, x, false, false);
        drag(750, y, 750, y, true, false);
        click("view_curve");
        key(298, false);
        assertEquals(Curve.LINEAR, keys(X).get(1).curve);
        assertEquals(Curve.EASE, keys(X).get(2).curve);
        assertEquals(Curve.EASE, keys(Y).get(0).curve);
        key(261, false);
        assertEquals(List.of(500L, 1000L), times(X));
        assertEquals(List.of(1850L), times(Y));
    }

    @Test void modifiedChannelButtonsSelectAndToggleOnlyTheVisibleKeysOnThatChannel() {
        setup();
        for (String name : List.of("X", "Y", "X")) {
            int[] label = point("channel_" + name);
            panel.press(label[0], label[1], 0, ++now, name.equals("Y"), name.equals("X"), false);
            panel.release();
        }
        key(298, false);
        assertTrue(keys(X).stream().allMatch(k -> k.curve == Curve.LINEAR));
        assertTrue(keys(Y).stream().allMatch(k -> k.curve == Curve.EASE));
        assertEquals(Curve.LINEAR, keys(OPACITY).get(0).curve);
        key(90, true);
        key(261, false);
        assertEquals(List.of(500L,1000L,2250L), times(X));
        assertTrue(keys(Y).isEmpty());
    }

    private void nudge(int direction, boolean ten) {
        assertTrue(panel.key(direction < 0 ? 263 : 262, ++now, false, ten, true));
    }

    @Test void altArrowsMoveOneOrTenStepsAndAnOccupiedDestinationKeepsBindingsAndHistory() {
        setup();
        box();
        nudge(1, false);
        assertEquals(List.of(550L, 1050L, 2250L), times(X));
        assertEquals(List.of(800L, 1850L), times(Y));
        assertEquals(Anchor.ENTER, keys(X).get(1).anchor);
        nudge(-1, true);
        assertEquals(List.of(50L, 550L, 2250L), times(X));
        nudge(-1, true);
        assertEquals(List.of(50L, 550L, 2250L), times(X));
        key(90, true);
        key(90, true);
        assertFalse(panel.canUndo());
        key(83, false);
        nudge(-1, false);
        assertEquals(List.of(499L, 999L, 2250L), times(X));
        assertEquals(List.of(749L, 1850L), times(Y));
        key(90, true);
        // 撤销会恢复整组选区，先按 Esc 取消多选，再移动单点。
        key(256, false);
        drag(500, x, 500, x, false, false);
        key(83, false);
        nudge(1, true);
        assertEquals(List.of(500L, 1000L, 2250L), times(X));
        assertFalse(panel.canUndo());
        nudge(-1, false);
        assertEquals(List.of(450L, 1000L, 2250L), times(X));
        assertEquals(450L, panel.workspace.transport.position());
        panel.workspace.layer().locked = true;
        nudge(-1, false);
        assertEquals(List.of(450L, 1000L, 2250L), times(X));
    }

    @Test void shiftToggleAndCurveChangeAffectOnlyTheRemainingSelection() {
        setup();
        drag(500, x, 500, x, false, false);
        drag(1000, x, 1000, x, true, false);
        drag(750, y, 750, y, true, false);
        drag(1000, x, 1000, x, true, false);
        key(298, false);
        assertEquals(Curve.EASE,keys(X).get(0).curve);
        assertEquals(Curve.EASE,keys(Y).get(0).curve);
        assertEquals(Curve.LINEAR,keys(X).get(1).curve);
        key(90, true);
        key(261, false);
        assertEquals(List.of(1000L,2250L), times(X));
        assertEquals(List.of(1850L), times(Y));
    }

    @Test void numericSpanAndAltDragStretchFromOppositeEndpointWithNoRoundingDrift() {
        setup();
        box();
        enter("key_span", "20");
        assertEquals(List.of(500L,1500L,2250L),times(X));
        assertEquals(List.of(1000L,1850L),times(Y));
        key(90, true);
        drag(1000, x, 1500, x, false, true);
        assertEquals(1500, times(X).get(1), 6);
        assertEquals(1000, times(Y).get(0), 6);
        key(90, true);
        drag(500, x, 100, x, false, true);
        assertEquals(100, times(X).get(0), 6);
        assertEquals(1000, times(X).get(1));
        assertEquals(550, times(Y).get(0), 6);
    }

    @Test void groupMoveRejectsOccupiedTimesAndCancellingDoesNotDiscardRedo() {
        setup();
        box();
        click("key_time");
        "35".chars().forEach(panel::type);
        assertTrue(panel.workspace.studio.invalid());
        key(256, false);
        assertEquals(List.of(500L,1000L,2250L),times(X));
        assertFalse(panel.canUndo());
        enter("key_time", "20");
        assertEquals(List.of(1000L,1500L,2250L),times(X));
        assertEquals(List.of(1250L,1850L),times(Y));
        key(90, true);
        point("key_lane_X");
        panel.press(axis.pixel(500), x, 0, ++now);
        panel.drag(axis.pixel(0),x);
        assertEquals(List.of(0L,500L,2250L),times(X));
        key(256, false);
        panel.release();
        assertEquals(List.of(500L,1000L,2250L),times(X));
        assertTrue(panel.canRedo());
    }

    @Test void groupCopyPreservesTimeDifferencesAndPasteIsAtomic() {
        setup();
        box();
        key(67, true);
        enter("seek","60");
        key(86, true);
        assertEquals(List.of(500L,1000L,2250L,3000L,3500L),times(X));
        assertEquals(List.of(750L,1850L,3250L),times(Y));
        assertEquals(Anchor.RATIO, keys(Y).get(2).anchor);
        key(88,true);
        assertEquals(List.of(500L,1000L,2250L),times(X));
        enter("seek","32");
        key(86,true);
        assertEquals(3,keys(X).size(),"Y 在 1850 已占用，不能粘贴半个选择");
        assertEquals(2,keys(Y).size());
        enter("seek","70");
        key(86,true);
        assertEquals(3,keys(X).size(),"不能把右端挤到裁切边界");
        assertEquals(2,keys(Y).size());
    }

    @Test void invalidMouseDropRestoresEveryOriginalPointEvenAfterAValidIntermediateFrame() {
        setup();
        box();
        var before = panel.draft().project().toJson();
        drag(500,x,1750,x,false,false);
        assertEquals(before, panel.draft().project().toJson());
        assertFalse(panel.canUndo());
        key(256,false);
        point("key_add");
    }

    @Test void duplicateAndChangeBindingDoNotDestroyUnselectedKeysOrTheirCurves() {
        setup();
        keys(X).get(0).curve = Curve.BEZIER;
        keys(X).get(0).x1 = .375f;
        box();
        enter("seek","55");
        key(68,true);
        assertEquals(List.of(500L,1000L,2250L,2750L,3250L),times(X));
        assertEquals(List.of(750L,1850L,3000L),times(Y));
        assertEquals(.375f,keys(X).get(3).x1);
        click("key_anchor");
        assertEquals(Anchor.START,keys(X).get(3).anchor);
        assertEquals(Anchor.START,keys(Y).get(2).anchor);
        assertEquals(Anchor.RATIO,keys(Y).get(0).anchor);
        assertNotNull(TitleProject.read(panel.draft().project().toJson()));
    }

    @Test void ctrlAIsScopedToVisibleSourceTimeAndLockedClipsStayReadOnly() {
        setup();
        clip().trim(style(),700,2000);
        key(65,true);
        key(261,false);
        assertEquals(2, style().layers.size());
        assertEquals(List.of(-1L,-1L),times(X));
        assertTrue(keys(Y).isEmpty());
        assertEquals(1,keys(OPACITY).size());
        key(90,true);
        panel.workspace.layer().locked = true;
        var before = panel.draft().project().toJson();
        key(65,true);
        key(261,false);
        assertEquals(before,panel.draft().project().toJson());
    }

    @Test void volumePointsMoveTogetherAndKeepTheirRelativeGain() {
        width = 720;
        height = 450;
        var track = new TitleAudio.Track();
        var sound = new TitleAudio.Clip("test:sample", 3000);
        track.clips.add(sound);
        style().audio.add(track);
        var animation = sound.time.animation;
        animation.put(OPACITY,new Key(500,.25f));
        animation.put(OPACITY,new Key(1100,.75f));
        animation.put(OPACITY,new Key(2100,1));
        click("tab_audio","view_keys");
        int[] lane = point("audio_lane_0");
        int h = (int)get(panel.workspace.audio,"step") - 1;
        axis = (TitleTrackAxis)get(panel.workspace.tracks,"viewport");
        drag(500,lane[1],500,lane[1],false,false);
        drag(1100,lane[1],1100,lane[1],true,false);
        drag(500,lane[1],850,lane[1] - h,false,false);
        var points = animation.keys(OPACITY);
        assertEquals(850,points.get(0).ms);
        assertEquals(1450,points.get(1).ms);
        assertEquals(2100,points.get(2).ms);
        assertEquals(.5f,points.get(0).value, .001f);
        assertEquals(1,points.get(1).value,.001f);
        key(90,true);
        assertEquals(500,panel.workspace.audio.clip().time.animation.keys(OPACITY).get(0).ms);
        nudge(1, false);
        var shifted = panel.workspace.audio.clip().time.animation.keys(OPACITY);
        assertEquals(List.of(550L, 1150L, 2100L), shifted.stream().map(k -> k.ms).toList());
        assertEquals(.25f, shifted.get(0).value);
    }
}
