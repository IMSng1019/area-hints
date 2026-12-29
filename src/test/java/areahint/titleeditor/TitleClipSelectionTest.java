package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Clip;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 同层多段与视听混选。以实际点击和拖动验证，不通过测试入口直接设定选择。 */
class TitleClipSelectionTest extends TitleControls {
    private Style style() { return panel.draft().style(); }
    private List<Clip> clips(int layer) { return style().layers.get(layer).clips; }
    private TitleTrackAxis axis() { return (TitleTrackAxis) get(panel.workspace.tracks, "viewport"); }
    private long start(int layer, int clip) { return clips(layer).get(clip).start(style()); }
    private long audio() { return style().audio.get(0).clips.get(0).time.start(style()); }
    private void key(int code, boolean ctrl) { assertTrue(panel.key(code, ++now, ctrl, false)); }
    private void nudge(int code, boolean shift) { assertTrue(panel.key(code, ++now, false, shift, true)); }

    private void openTracks() {
        width = 780;
        height = 450;
        for (int layer = 0; layer < 2; layer++) {
            clips(layer).clear();
            for (int start : new int[]{200, 1200, 2400}) {
                Clip clip = new Clip();
                clip.timing(new TitleTiming(0, 600, 0));
                clip.move(style(), start);
                clips(layer).add(clip);
            }
        }
        var track = new TitleAudio.Track();
        var audio = new TitleAudio.Clip("test:cue", 500);
        audio.time.move(style(), 1250);
        audio.time.animation.put(Property.OPACITY, new Key(120, .67f));
        track.clips.add(audio);
        style().audio.add(track);
        click("tab_create");
    }

    private void pick(String lane, int ms, boolean shift) {
        int y = point(lane)[1];
        panel.press(axis().pixel(ms), y, 0, ++now, false, shift, false);
        panel.release();
    }

    private void drag(String row, int from, String toRow, int to, boolean shift) {
        int y1 = point(row)[1], y2 = point(toRow)[1];
        int x1 = axis().pixel(from), x2 = axis().pixel(to);
        panel.press(x1, y1, 0, ++now, false, shift, false);
        panel.drag((x1 + x2) / 2, (y1 + y2) / 2);
        panel.draw(this, width, height, (x1 + x2) / 2, (y1 + y2) / 2, ++now);
        panel.drag(x2, y2);
        panel.release();
    }

    @Test void shiftClickMovesOnlyPickedPiecesNotTheirOtherSiblings() {
        openTracks();
        pick("lane_0", 400, false);
        pick("lane_0", 2600, true);
        pick("lane_1", 1400, true);
        drag("lane_0", 2600, "lane_0", 3000, false);
        assertEquals(600, start(0, 0));
        assertEquals(1200, start(0, 1));
        assertEquals(2800, start(0, 2));
        assertEquals(200, start(1, 0));
        assertEquals(1600, start(1, 1));
        assertEquals(2400, start(1, 2));
        key(90, true);
        assertEquals(200, start(0, 0));
        assertFalse(panel.canUndo());
        pick("lane_0", 2600, true);
        key(261, false);
        assertEquals(2, clips(0).size());
        assertEquals(2, clips(1).size());
        assertEquals(2400, start(0, 1));
        assertEquals(2400, start(1, 1));
    }

    @Test void rectangleSpansAudioAndVideoIgnoresLocksAndUndoRestoresThePicks() {
        openTracks();
        style().layers.get(0).locked = true;
        drag("lane_1", 1000, "audio_lane_0", 2000, false);
        assertFalse(panel.canUndo());
        nudge(262, false);
        assertEquals(1250, start(1, 1));
        assertEquals(1200, start(0, 1));
        assertEquals(1300, audio());
        key(90, true);
        assertFalse(panel.canUndo());
        key(261, false);
        assertEquals(3, clips(0).size());
        assertEquals(2, clips(1).size());
        assertTrue(style().audio.get(0).clips.isEmpty());
        assertEquals(2, style().layers.size());
        key(90, true);
        assertEquals(1250, audio());
        assertTrue(panel.key(256, ++now));
        assertFalse(panel.canUndo());
    }

    @Test void groupPasteRetainsSubtickOffsetsAndCopiesEachEnvelopeOnce() {
        openTracks();
        pick("lane_0", 1300, false);
        pick("audio_lane_0", 1500, true);
        assertFalse(panel.workspace.studio.audio());
        key(67, true);
        enter("seek", "62");
        key(86, true);
        assertEquals(4, clips(0).size());
        assertEquals(3100, start(0, 3));
        var sounds = style().audio.get(0).clips;
        assertEquals(2, sounds.size());
        assertEquals(3150, sounds.get(1).time.start(style()));
        assertNotSame(sounds.get(0).time.animation, sounds.get(1).time.animation);
        assertEquals(.67f, sounds.get(1).time.animation.keys(Property.OPACITY).get(0).value);
        key(90, true);
        assertFalse(panel.canUndo());
        assertEquals(1, style().audio.get(0).clips.size());
    }

    @Test void singleClipNudgesClampAndDoNotHijackKeyframesOrNavigation() {
        openTracks();
        pick("lane_0", 400, false);
        nudge(263, true);
        assertEquals(0, start(0, 0));
        click("snap");
        nudge(262, true);
        assertEquals(10, start(0, 0));
        long head = panel.workspace.transport.position();
        key(262, false);
        assertEquals(head + TitleTiming.TICK_MS, panel.workspace.transport.position());
        click("key_x");
        var point = panel.workspace.clip().animation.keys(Property.X).get(0);
        long before = point.ms;
        nudge(263, false);
        assertEquals(before - 1, point.ms);
        assertEquals(10, start(0, 0));
    }

    @Test void selectionDoesNotBleedIntoCanvasOrOtherWorkspaces() {
        openTracks();
        drag("lane_1", 1000, "audio_lane_0", 2000, false);
        click("track_1");
        key(261, false);
        assertEquals(1, style().layers.size());
        assertEquals(3, clips(0).size());
        assertEquals(1250, audio());
    }

    @Test void emptyLaneDeselectsWithoutHidingToolsOrDeletingAnUnrelatedClip() {
        openTracks();
        pick("lane_0", 500, false);
        key(67, true);
        pick("lane_0", 2000, false);
        key(261, false);
        assertEquals(3, clips(0).size());
        point("razor");
        key(86, true);
        assertEquals(4, clips(0).size());
        assertEquals(2000, start(0, 3));
        key(90, true);
        assertFalse(panel.canUndo());
    }

    @Test void shiftBoxWorksOnFullRowsAndMouseMenuDeletesTheWholePickOnly() {
        openTracks();
        drag("lane_1", 350, "lane_0", 550, true);
        point("clips_delete");
        int y = point("lane_0")[1];
        panel.press(axis().pixel(450), y, 1, ++now);
        panel.release();
        click("context_remove");
        assertEquals(2, clips(0).size());
        assertEquals(2, clips(1).size());
        assertEquals(1200, start(0, 0));
        assertEquals(1200, start(1, 0));
        assertEquals(1250, audio());
        key(90, true);
        assertFalse(panel.canUndo());
        click("clips_forward");
        assertEquals(250, start(0, 0));
        assertEquals(250, start(1, 0));
    }

    @Test void linkedGroupMovesOnceAndCancelledDragRestoresSelectionAndTimings() {
        openTracks();
        var sound = style().audio.get(0).clips.get(0).time;
        sound.follow(style(), style().layers.get(0));
        sound.move(style(), 1250);
        pick("lane_0", 400, false);
        pick("audio_lane_0", 1500, true);
        int y = point("lane_0")[1];
        panel.press(axis().pixel(400), y, 0, ++now);
        panel.drag(axis().pixel(650), y);
        assertEquals(450, start(0, 0));
        assertEquals(1500, audio());
        key(256, false);
        panel.release();
        assertEquals(200, start(0, 0));
        assertEquals(1250, audio());
        assertFalse(panel.canUndo());
        click("clips_back");
        assertEquals(150, start(0, 0));
        assertEquals(1200, audio());
    }

    @Test void duplicateAndPasteRefusePartialGroupsWhenAnotherTrackIsFullOrLocked() {
        openTracks();
        pick("lane_0", 400, false);
        pick("audio_lane_0", 1500, true);
        key(67, true);
        var track = style().audio.get(0);
        track.locked = true;
        key(86, true);
        assertEquals(3, clips(0).size());
        assertEquals(1, track.clips.size());
        assertFalse(panel.canUndo());
        track.locked = false;
        while (track.clips.size() < TitleTimeline.MAX_CLIPS) track.clips.add(track.clips.get(0).copy());
        key(86, true);
        assertEquals(3, clips(0).size());
        assertEquals(TitleTimeline.MAX_CLIPS, track.clips.size());
        assertFalse(panel.canUndo());
    }

    @Test void groupDuplicateUsesFreeSpaceAfterTheLastSiblingThenMovesTheCopiesOnly() {
        openTracks();
        pick("lane_0", 400, false);
        pick("lane_0", 1400, true);
        key(68, true);
        assertEquals(5, clips(0).size());
        assertEquals(3000, start(0, 3));
        assertEquals(4000, start(0, 4));
        nudge(262, false);
        assertEquals(200, start(0, 0));
        assertEquals(3050, start(0, 3));
        assertEquals(4050, start(0, 4));
    }

    @Test void marqueeScrollsFromTwoVisibleVisualLanesToTheHiddenAudioLane() {
        openTracks();
        width = 427;
        height = 240;
        int y = point("lane_1")[1], right = axis().pixel(1850);
        panel.press(axis().pixel(950), y, 0, ++now);
        panel.drag(right, height - 2);
        for (int i = 0; i < 3; i++) panel.draw(this, width, height, right, height - 2, now += 150);
        panel.release();
        point("audio_lane_0");
        click("clips_forward");
        assertEquals(1250, start(0, 1));
        assertEquals(1250, start(1, 1));
        assertEquals(1300, audio());
        assertEquals(2400, start(0, 2));
    }

    @Test void splitOnlySelectedPictureAndAudioPiecesAndKeepRightSidesSelected() {
        openTracks();
        pick("lane_1", 1500, false);
        pick("audio_lane_0", 1450, true);
        enter("seek", "30");
        key(75, true);
        assertEquals(4, clips(1).size());
        assertEquals(3, clips(0).size());
        var sounds = style().audio.get(0).clips;
        assertEquals(2, sounds.size());
        nudge(262, false);
        assertEquals(1550, start(1, 2));
        assertEquals(1550, sounds.get(1).time.start(style()));
        assertEquals(1250, audio());
        key(90, true);
        key(90, true);
        assertEquals(3, clips(1).size());
        assertEquals(1, style().audio.get(0).clips.size());
        assertFalse(panel.canUndo());
    }

    @Test void cuttingAndPastingAcrossTracksNeverEditsInvisibleVisualRowsFromAudioPage() {
        openTracks();
        pick("lane_0", 400, false);
        pick("audio_lane_0", 1350, true);
        key(67, true);
        click("tab_audio");
        key(86, true);
        assertEquals(3, clips(0).size());
        assertEquals(1, style().audio.get(0).clips.size());
        assertFalse(panel.canUndo());
    }

    @Test void pasteIntoGapUsesTheClickedTrackAndEmptySelectionDoesNotSplitOtherClips() {
        openTracks();
        pick("lane_0", 400, false);
        key(67, true);
        pick("lane_1", 1000, false);
        enter("seek", "8");
        key(75, true);
        assertEquals(3, clips(0).size());
        assertEquals(3, clips(1).size());
        enter("seek", "20");
        key(86, true);
        assertEquals(3, clips(0).size());
        assertEquals(4, clips(1).size());
        assertEquals(1000, start(1, 3));
    }

    @Test void visualTimelineDragsAndTrimsAudioInPlaceAndStillOpensItOnClick() {
        openTracks();
        drag("audio_lane_0", 1400, "audio_lane_0", 1800, false);
        assertFalse(panel.workspace.studio.audio());
        assertEquals(1650, audio());
        assertEquals(1200, start(0, 1));
        nudge(262, false);
        assertEquals(1700, audio());
        assertEquals(1200, start(0, 1));
        drag("audio_lane_0", 2200, "audio_lane_0", 2050, false);
        assertFalse(panel.workspace.studio.audio());
        assertEquals(2050, style().audio.get(0).clips.get(0).time.end(style()));
        pick("audio_lane_0", 1950, false);
        assertTrue(panel.workspace.studio.audio());
        assertEquals(1950, panel.workspace.transport.position());
    }

    @Test void ctrlDragShowsPendingGroupAndOnlyCommitsOneIndependentCopyOnRelease() {
        openTracks();
        pick("lane_1", 1500, false);
        pick("audio_lane_0", 1350, true);
        int y = point("lane_1")[1], x = axis().pixel(1500), target = axis().pixel(3400);
        panel.press(x, y, 0, ++now, true, false, false);
        panel.drag(target, y);
        panel.draw(this, width, height, target, y, ++now);
        assertEquals(3, clips(1).size());
        assertEquals(1200, start(1, 1));
        assertEquals(1250, audio());
        panel.release();
        assertEquals(4, clips(1).size());
        assertEquals(3100, start(1, 3));
        var sounds = style().audio.get(0).clips;
        assertEquals(2, sounds.size());
        assertEquals(3150, sounds.get(1).time.start(style()));
        assertNotSame(sounds.get(0).time.animation, sounds.get(1).time.animation);
        key(90, true);
        assertFalse(panel.canUndo());
        assertEquals(3, clips(1).size());
        assertEquals(1, style().audio.get(0).clips.size());
    }

    @Test void singleCtrlDragCancelsCleanlyAndNeverMovesTheOriginal() {
        openTracks();
        pick("lane_0", 400, false);
        int y = point("lane_0")[1], x = axis().pixel(400), target = axis().pixel(3350);
        panel.press(x, y, 0, ++now, true, false, false);
        panel.drag(target, y);
        key(256, false);
        panel.release();
        assertFalse(panel.canUndo());
        assertEquals(200, start(0, 0));
        y = point("lane_0")[1];
        panel.press(x, y, 0, ++now, true, false, false);
        panel.drag(target, y);
        panel.drag(x, y);
        panel.release();
        assertFalse(panel.canUndo());
        y = point("lane_0")[1];
        panel.press(x, y, 0, ++now, true, false, false);
        panel.drag(target, y);
        panel.release();
        assertEquals(200, start(0, 0));
        assertEquals(3150, start(0, 3));
        assertEquals(3, clips(1).size());
    }

    @Test void ctrlDragAlsoCopiesAnAlreadyHighlightedDefaultClipWithoutAPreliminaryClick() {
        openTracks();
        int y = point("lane_0")[1];
        panel.press(axis().pixel(400), y, 0, ++now, true, false, false);
        panel.drag(axis().pixel(3350), y);
        panel.release();
        assertEquals(200, start(0, 0));
        assertEquals(3150, start(0, 3));
        assertSame(clips(0).get(3), panel.workspace.clip());
        enter("seek", "65");
        click("key_x");
        assertTrue(clips(0).get(0).animation.keys(Property.X).isEmpty());
        assertEquals(100, clips(0).get(3).animation.keys(Property.X).get(0).ms);
        key(90, true);
        assertTrue(clips(0).get(3).animation.keys(Property.X).isEmpty());
        key(90, true);
        assertEquals(3, clips(0).size());
        assertFalse(panel.canUndo());
    }

    @Test void singleBoxAndShiftToggleUpdateTheInspectorAndCurrentClip() {
        openTracks();
        drag("lane_1", 950, "lane_1", 1900, false);
        assertSame(clips(1).get(1), panel.workspace.clip());
        pick("lane_0", 2700, true);
        pick("lane_1", 1300, true);
        assertSame(clips(0).get(2), panel.workspace.clip());
        assertFalse(panel.canUndo());
    }

    @Test void singleSelectedAudioDuplicateOpensItsOwnGainCurve() {
        openTracks();
        click("tab_audio");
        pick("audio_lane_0", 1450, true);
        click("clips_duplicate");
        var track = style().audio.get(0);
        assertEquals(2, track.clips.size());
        assertSame(track.clips.get(1), panel.workspace.audio.clip());
        click("view_keys");
        assertSame(track.clips.get(1).time.animation.keys(Property.OPACITY).get(0), panel.workspace.audio.keys.current());
    }

    @Test void undoFromAudioCannotRestoreAnEditableInvisibleVisualSelection() {
        openTracks();
        pick("lane_0", 400, false);
        pick("audio_lane_0", 1500, true);
        key(261, false);
        click("tab_audio");
        key(90, true);
        key(261, false);
        assertEquals(3, clips(0).size());
        assertTrue(style().audio.get(0).clips.isEmpty());
    }

    @Test void razorAndContextOnMixedAudioKeepDeleteAwayFromVisualLayers() {
        openTracks();
        click("razor");
        pick("audio_lane_0", 1500, false);
        point("razor");
        key(261, false);
        assertEquals(2, style().layers.size());
        assertEquals(3, clips(0).size());
        assertEquals(1, style().audio.get(0).clips.size());
        assertEquals(1250, audio());
        key(90, true);
        key(90, true);
        int y = point("audio_lane_0")[1];
        panel.press(axis().pixel(1500), y, 1, ++now);
        panel.release();
        click("context_split");
        key(261, false);
        assertEquals(2, style().layers.size());
        assertEquals(3, clips(0).size());
        assertEquals(1, style().audio.get(0).clips.size());
    }
}
