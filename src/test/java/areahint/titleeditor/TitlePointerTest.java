package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Clip;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** 用面板真实的标尺和轨道坐标操作，涵盖按下、拖动过程中重绘、取消与松手。 */
class TitlePointerTest extends TitleControls {
    private Style style() { return panel.draft().style(); }
    private long head() { return panel.workspace.transport.position(); }
    private TitleTrackAxis axis() { return (TitleTrackAxis) get(panel.workspace.tracks, "viewport"); }
    private int x(long ms) { return axis().pixel(ms); }
    private int y(String id) { return point(id)[1]; }
    private void undo() { assertTrue(panel.key(90, ++now, true, false)); }
    private void press(int x, int y) { panel.press(x, y, 0, ++now); }
    private void drag(int x, int y) {
        panel.drag(x, y);
        panel.draw(this, width, height, x, y, ++now);
    }

    @Test void hoverDescribesTheActualGripAndTheShortcutToSelectClips() {
        click("tab_create");
        int row = y("lane_0");
        panel.draw(this, width, height, x(0) + 1, row, ++now);
        assertTrue(String.valueOf(get(panel, "tooltip")).contains("trim"));
        panel.draw(this, width, height, x(1100), row, ++now);
        assertTrue(String.valueOf(get(panel, "tooltip")).contains("clip_pick"));
        click("razor");
        panel.draw(this, width, height, x(1100), row, ++now);
        assertTrue(String.valueOf(get(panel, "tooltip")).contains("razor_hint"));
    }

    @Test void grabbingOffCentreDoesNotMoveASingleKeyOnVerticalDrag() {
        var key = new TitleAnimation.Key(1234, 15);
        style().layers.get(0).clips.get(0).animation.put(TitleAnimation.Property.X, key);
        click("tab_create", "view_keys");
        int row = y("key_lane_X"), start = x(1234) + 4;
        press(start, row);
        drag(start, row - 7);
        panel.release();
        assertEquals(1234, key.ms);
        assertFalse(panel.canUndo());
        press(start, row);
        panel.drag(start + 11, row, 0, false, false, true);
        panel.release();
        assertEquals(1234 + axis().delta(11), key.ms);
    }

    @Test void clickingOffGridClipWithOnePixelOfJitterKeepsExactTiming() {
        click("tab_create");
        Clip clip = panel.workspace.clip();
        clip.trim(style(), 237, 2487);
        int row = y("lane_0"), start = x(800);
        press(start, row);
        drag(start + 1, row + 1);
        panel.release();
        assertEquals(237, clip.start(style()));
        assertFalse(panel.canUndo());
    }

    @Test void verticalAudioDragChangesTrackWithoutRoundingItsOffset() {
        width = 720;
        height = 450;
        var source = new TitleAudio.Track();
        var sound = new TitleAudio.Clip("test:bell", 1300);
        sound.time.move(style(), 267);
        source.clips.add(sound);
        style().audio.add(source);
        style().audio.add(new TitleAudio.Track());
        click("tab_audio");
        int a = y("audio_lane_0"), b = y("audio_lane_1");
        press(x(900), a);
        drag(x(900) + 1, b);
        panel.release();
        assertEquals(267, sound.time.start(style()));
        assertTrue(source.clips.isEmpty());
        assertSame(sound, style().audio.get(1).clips.get(0));
    }

    @Test void undoAndEscapeKeepZoomAndHorizontalPositionAfterFineEditing() {
        click("tab_create");
        int[] ruler = point("ruler");
        panel.scroll(axis().pixel(2750), ruler[1], 3, true, false);
        int row = y("lane_0");
        long start = axis().start, span = axis().span;
        assertTrue(start > 0);
        press(x(2700), row);
        drag(x(2850), row);
        panel.release();
        undo();
        row = y("lane_0");
        assertEquals(start, axis().start);
        assertEquals(span, axis().span);
        press(x(2700), row);
        drag(x(2850), row);
        assertTrue(panel.key(256, ++now));
        panel.release();
        point("lane_0");
        assertEquals(start, axis().start);
        assertEquals(span, axis().span);
        assertTrue(panel.canRedo());
    }

    @Test void dragMarkerAcrossAnotherMarkerPreservesExactOriginAndMakesOneEdit() {
        style().markers.addAll(List.of(687L, 1250L));
        click("tab_create");
        int row = y("ruler") - 2;
        int start = x(687) + 1;
        press(start, row);
        assertEquals(687, head());
        drag(start + 18, row);
        assertNotEquals(687L, style().markers.get(0));
        drag(start + x(1250) - x(687), row);
        assertEquals(2, style().markers.stream().distinct().count());
        drag(start + x(1750) - x(687), row);
        panel.release();
        assertEquals(List.of(1250L, 1750L), style().markers);
        assertEquals(1750, head());
        undo();
        assertEquals(List.of(687L, 1250L), style().markers);
        assertFalse(panel.canUndo());
    }

    @Test void markerIgnoresJitterSupportsFineDragAndDoesNotStealThePhaseHandle() {
        style().markers.add(500L);
        click("tab_create");
        int row = y("ruler") - 2, start = x(500);
        press(start, row);
        drag(start + 1, row);
        panel.release();
        assertEquals(List.of(500L), style().markers);
        assertFalse(panel.canUndo());
        press(start, row);
        panel.drag(start + 17, row, 0, false, false, true);
        assertEquals(List.of(500L + axis().delta(17)), style().markers);
        assertTrue(panel.key(256, ++now));
        panel.release();
        assertEquals(List.of(500L), style().markers);
        assertFalse(panel.canUndo());
        int stripe = y("ruler") + 5;
        press(x(500), stripe);
        drag(x(800), stripe);
        panel.release();
        assertEquals(800, style().timing.enterMs());
        assertEquals(List.of(500L), style().markers);
    }

    @Test void visualTailSnapsToPlayheadButAltKeepsTheUnroundedDelta() {
        click("tab_create");
        Clip clip = panel.workspace.clip();
        clip.trim(style(), 0, 815);
        panel.workspace.tracks.seek(1817);
        int row = y("lane_0"), start = x(300);
        int dest = start + x(1817) - x(815) + 2;
        press(start, row);
        drag(dest, row);
        assertEquals(1817, clip.end(style()));
        assertEquals(1817, head());
        panel.drag(dest, row, 0, false, false, true);
        assertEquals(axis().delta(dest - start), clip.start(style()));
        panel.release();
        assertEquals(815, clip.length(style()));
        undo();
        assertEquals(0, panel.workspace.clip().start(style()));
    }

    @Test void audioTailMatchesMarkerAndTrimFindsThePlayhead() {
        var track = new TitleAudio.Track();
        var sound = new TitleAudio.Clip("test:cue", 983);
        track.clips.add(sound);
        style().audio.add(track);
        style().markers.add(1969L);
        click("tab_audio");
        int row = y("audio_lane_0"), start = x(400);
        press(start, row);
        drag(start + x(1969) - x(983) - 1, row);
        panel.release();
        assertEquals(1969, sound.time.end(style()));
        panel.workspace.tracks.seek(1473);
        row = y("audio_lane_0");
        press(x(1969) - 1, row);
        drag(x(1473), row);
        panel.release();
        assertEquals(1473, sound.time.end(style()));
        assertEquals(986, sound.time.start(style()));
    }

    @Test void razorCutsAtCursorOnRepeatedClicksThenReturnsToSelectionWithoutExtraUndo() {
        style().markers.add(1267L);
        click("tab_create", "razor");
        int row = y("lane_1");
        press(x(1267) + 1, row);
        panel.release();
        var clips = style().layers.get(1).clips;
        assertEquals(2, clips.size());
        assertEquals(1267, clips.get(1).start(style()));
        assertSame(clips.get(1), panel.workspace.clip());
        assertEquals(1, style().layers.get(0).clips.size());
        assertEquals(1267, head());
        row = y("lane_1");
        press(x(2100), row);
        panel.release();
        assertEquals(3, clips.size());
        assertEquals(2100, clips.get(2).start(style()));
        assertTrue(panel.key(256, ++now));
        row = y("lane_1");
        press(x(3000), row);
        panel.release();
        assertEquals(3, clips.size());
        undo();
        assertEquals(2, style().layers.get(1).clips.size());
        undo();
        assertFalse(panel.canUndo());
    }

    @Test void shiftRazorCutsPictureAndAudioInOneStepAndRespectsLocksAndEdges() {
        var track = new TitleAudio.Track();
        track.clips.add(new TitleAudio.Clip("test:cue", 2000));
        style().audio.add(track);
        style().audio.add(track.copy());
        style().audio.get(1).locked = true;
        style().layers.get(1).locked = true;
        click("tab_create");
        assertTrue(panel.key(67, ++now));
        int row = y("lane_1");
        press(x(900), row);
        panel.release();
        assertFalse(panel.canUndo());
        row = y("lane_0");
        panel.press(x(1000), row, 0, ++now, false, true, false);
        panel.release();
        assertEquals(2, style().layers.get(0).clips.size());
        assertEquals(1, style().layers.get(1).clips.size());
        assertEquals(2, track.clips.size());
        assertEquals(1000, track.clips.get(1).time.start(style()));
        assertEquals(1, style().audio.get(1).clips.size());
        row = y("lane_0");
        press(x(1000), row);
        panel.release();
        assertEquals(2, style().layers.get(0).clips.size());
        undo();
        assertFalse(panel.canUndo());
        assertEquals(1, style().audio.get(0).clips.size());
    }

    @Test void audioRazorFineCutPreservesEnvelopeAndTheVisualTimelineCanCutAudioInPlace() {
        width = 800;
        height = 450;
        var track = new TitleAudio.Track();
        var sound = new TitleAudio.Clip("test:cue", 2500);
        sound.fadeInMs = 2100;
        track.clips.add(sound);
        style().audio.add(track);
        click("tab_audio", "razor");
        int row = y("audio_lane_0"), at = x(1312);
        long time = axis().time(at);
        float before = sound.gain(style(), time);
        panel.press(at, row, 0, ++now, false, false, true);
        panel.release();
        assertEquals(2, track.clips.size());
        assertEquals(time, track.clips.get(1).time.start(style()));
        assertEquals(before, track.clips.get(1).gain(style(), time));
        assertTrue(panel.key(86, ++now));
        click("tab_create", "razor");
        row = y("audio_lane_0");
        press(x(1700), row);
        panel.release();
        assertEquals(3, track.clips.size());
        assertFalse(panel.workspace.studio.audio());
        assertEquals(1, style().layers.get(0).clips.size());
    }
}
