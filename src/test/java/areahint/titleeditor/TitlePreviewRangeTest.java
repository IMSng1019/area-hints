package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 从编辑器快捷键和可见菜单试播，区间只约束播放，不限制定位和编辑。 */
class TitlePreviewRangeTest extends TitleControls {
    private PreviewTransport head() { return panel.workspace.transport; }
    private TitleProject.Style style() { return panel.draft().style(); }
    private void key(int k) { assertTrue(panel.key(k, now), "key " + k); }
    private void selection() { assertTrue(panel.key(32, now, false, true)); }
    private void clear() { assertTrue(panel.key(88, now, false, false, true)); }
    private void draw(long elapsed) { panel.draw(this, width, height, 0, 0, now += elapsed); }
    private void at(String row, long ms, int button, boolean shift) {
        int y = point(row)[1];
        var axis = (TitleTrackAxis) get(panel.workspace.tracks, "viewport");
        panel.press(axis.pixel(ms), y, button, now, false, shift, false);
        panel.release();
    }

    @Test void markInAndOutPlayOnceRestartAndClearWithoutEditingOrClampingScrubs() {
        var original = panel.draft().project().toJson();
        click("tab_create");
        enter("seek", "20");
        key(73);
        enter("seek", "31");
        key(79);
        key(268);
        assertEquals(0, head().position());
        key(32);
        assertEquals(1000, head().position());
        draw(630);
        assertEquals(1550, head().position());
        assertFalse(head().playing());
        click("expand", "restart");
        assertEquals(1000, head().position());
        draw(138);
        key(32);
        assertEquals(1138, head().position());
        key(32);
        draw(450);
        assertEquals(1550, head().position());
        clear();
        click("restart");
        assertEquals(0, head().position());
        draw(1600);
        assertEquals(1600, head().position());
        assertTrue(head().playing());
        assertEquals(original, panel.draft().project().toJson());
        assertFalse(panel.canUndo());
    }

    @Test void rightClickTargetsAbsoluteRulerTimeAndRangeCanBeClearedWithMouseAlone() {
        width = 320;
        height = 180;
        click("tab_create");
        at("ruler", 650, 1, false);
        click("context_range_in");
        at("ruler", 1100, 1, false);
        click("context_range_out");
        click("play");
        draw(600);
        assertFalse(head().playing());
        assertEquals(1100, head().position());
        click("range_clear");
        click("tab_quick", "restart");
        draw(1150);
        assertTrue(head().playing());
        assertEquals(1150, head().position());
        assertFalse(panel.canUndo());
    }

    @Test void loopClipKeepsSourceTimingFractionalSpeedAndCountsMultipleWraps() {
        click("tab_create");
        var clip = panel.workspace.clip();
        clip.trim(style(), 800, 1600);
        clip.stretch(style(), 875, 1275);
        at("lane_0", 1000, 1, false);
        click("context_loop_selection");
        assertTrue(head().playing());
        assertEquals(875, head().position());
        assertEquals(800, clip.source(style(), head().position()));
        long pass = head().pass();
        head().speed = .25f;
        draw(4803);
        assertEquals(875, head().position());
        assertEquals(pass + 3, head().pass());
        draw(1);
        assertEquals(876, head().position());
        assertTrue(head().loop);
        assertFalse(panel.canUndo());
        click("range_clear");
        assertFalse(head().loop);
    }

    @Test void shiftSpaceUsesPickedAudioAndVisualEdgesIncludingGaps() {
        width = 780;
        height = 450;
        var track = new TitleAudio.Track();
        var sound = new TitleAudio.Clip("test:harp", 412);
        sound.time.move(style(), 1650);
        track.clips.add(sound);
        style().audio.add(track);
        click("tab_create");
        panel.workspace.clip().trim(style(), 625, 1325);
        at("lane_0", 900, 0, false);
        at("audio_lane_0", 1800, 0, true);
        selection();
        assertEquals(625, head().position());
        draw(2062 - 625 + 20);
        assertEquals(645, head().position());
        assertTrue(head().playing());
        key(32);
        click("tab_audio");
        selection();
        assertEquals(1650, head().position());
        draw(420);
        assertEquals(1658, head().position());
        assertFalse(panel.canUndo());
    }

    @Test void keyAndJointSelectionsLoopOnlyTheirTimeSpanIgnoringHiddenKeys() {
        var a = style().layers.get(0).clips.get(0);
        a.animation.put(Property.X, new Key(250, 5));
        a.animation.put(Property.X, new Key(714, 10));
        a.animation.put(Property.Y, new Key(1850, 15));
        a.trim(style(), 500, 2350);
        style().layers.get(1).clips.get(0).animation.put(Property.X, new Key(2150, 7));
        click("tab_create", "view_keys");
        assertTrue(panel.key(65, now, true, false));
        selection();
        assertEquals(714, head().position());
        draw(1850 - 714 + 100);
        assertEquals(814, head().position());
        key(32);
        click("view_batch");
        assertTrue(panel.key(65, now, true, false));
        selection();
        draw(2150 - 714 + 3);
        assertEquals(717, head().position());
        assertFalse(panel.canUndo());
    }

    @Test void shorterStyleAndZeroLengthInvalidateRangeAndProjectSwitchResetsIt() {
        click("tab_create", "loop");
        enter("seek", "50");
        key(73);
        enter("seek", "70");
        key(79);
        style().timing = new TitleTiming(0, 0, 0);
        draw(1);
        key(32);
        assertFalse(head().playing());
        style().timing = TitleTiming.DEFAULT;
        key(32);
        assertEquals(0, head().position());
        key(32);
        enter("seek", "11");
        key(73);
        panel.draft().project().styles.add(style().copy());
        click("style");
        key(32);
        assertEquals(0, head().position());
        assertTrue(head().loop);
        key(32);
        enter("seek", "9");
        key(73);
        panel.load(new TitleDraft(new ConfigData()));
        key(32);
        assertEquals(0, head().position());
        assertFalse(head().loop);
    }
}
