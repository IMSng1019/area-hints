package areahint.titleeditor;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** 快捷键按实际焦点路由。轨道工具、标记与视口行为要和按钮一致。 */
class TitleNavigationTest extends TitleControls {
    private long at() { return panel.workspace.transport.position(); }
    private void key(int code) { assertTrue(panel.key(code, ++now), "key " + code); }
    private void ctrl(int code) { assertTrue(panel.key(code, ++now, true, false), "Ctrl+" + code); }

    @Test void splitAllKeepsLockedTracksUntouchedAndUndoesAsASingleEdit() {
        var style = panel.draft().style();
        var sound = new TitleAudio.Track();
        sound.clips.add(new TitleAudio.Clip("test:bell", 2100));
        style.audio.add(sound);
        style.audio.add(sound.copy());
        style.audio.get(1).locked = true;
        style.layers.add(new TitleProject.Layer(TitleProject.Source.CURRENT));
        style.layers.get(1).locked = true;
        click("tab_create");
        enter("seek", "20");
        assertTrue(panel.key(75, ++now, true, true));
        assertEquals(2, style.layers.get(0).clips.size());
        assertEquals(1, style.layers.get(1).clips.size());
        assertEquals(2, style.layers.get(2).clips.size());
        assertEquals(2, sound.clips.size());
        assertEquals(1, style.audio.get(1).clips.size());
        assertEquals(1000, sound.clips.get(1).time.start(style));
        ctrl(90);
        assertTrue(panel.draft().style().layers.stream().allMatch(l -> l.clips.size() == 1));
        assertTrue(panel.draft().style().audio.stream().allMatch(track -> track.clips.size() == 1));
        assertFalse(panel.canUndo());
    }

    @Test void filterAnimatedChannelsEaseTheChosenSegmentAndRevealKeysBeyondTheZoomedView() {
        width = 720;
        height = 450;
        click("tab_create", "key_x");
        enter("key_value", "0");
        enter("seek", "70");
        click("key_add");
        enter("key_value", "100");
        click("key_y", "view_tracks");
        key(85);
        point("key_lane_X");
        point("key_lane_Y");
        assertEquals(2, panel.workspace.tracks.keys.count());
        click("channel_X");
        key(74);
        key(298);
        var motion = panel.workspace.clip().animation;
        assertEquals(TitleAnimation.Curve.EASE, motion.keys(TitleAnimation.Property.X).get(0).curve);
        assertEquals(TitleAnimation.Curve.LINEAR, motion.keys(TitleAnimation.Property.Y).get(0).curve);
        click("zoom_in", "zoom_in");
        key(75);
        point("ruler");
        assertEquals(3500, at());
        assertTrue(((TitleTrackAxis)get(panel.workspace.tracks, "viewport")).visible(at()));
        click("key_scale");
        assertEquals(1, motion.keys(TitleAnimation.Property.SCALE).size());
        key(85);
        assertEquals(TitleAnimation.Property.values().length, panel.workspace.tracks.keys.count());
    }

    @Test void rippleDeleteClosesOneGapForPictureAndAudioAndRestoresTheOrdinaryTrimTool() {
        click("tab_create");
        var style = panel.draft().style();
        var audio = new TitleAudio.Track();
        var bell = new TitleAudio.Clip("test:note", 500);
        bell.time.move(style, 2000);
        audio.clips.add(bell);
        style.audio.add(audio);
        enter("seek", "20");
        ctrl(75);
        click("view_tracks");
        int[] lane = point("lane_0");
        panel.press(lane[0] - 82, lane[1], 0, ++now);
        panel.release();
        assertEquals(0, panel.workspace.clip().start(style));
        panel.key(261, ++now, false, true);
        assertEquals(1, panel.workspace.layer().clips.size());
        assertEquals(0, panel.workspace.clip().start(style));
        assertEquals(1000, bell.time.start(style));
        assertEquals(0, get(panel.workspace.tracks,"tool"));
        ctrl(90);
        assertEquals(2, panel.workspace.layer().clips.size());
    }

    @Test void manualWheelAndKeyboardNavigationPreserveUnfinishedNumbers() {
        click("tab_create", "prop_scale");
        "1.34".codePoints().forEach(panel::type);
        int[] where = point("canvas");
        panel.scroll(where[0], where[1], 1, false, false);
        assertEquals(1, panel.zoom());
        panel.key(256, ++now);
        click("prop_opacity");
        "4e-700000".codePoints().forEach(panel::type);
        assertTrue(panel.workspace.studio.invalid());
        panel.key(256, ++now);
        assertEquals(1, panel.workspace.layer().scale);
        assertFalse(panel.canUndo());
    }

    @Test void audioRippleDeleteMovesLaterUnlockedVisualClipExactlyOnce() {
        var style = panel.draft().style();
        var clip = style.layers.get(0).clips.get(0);
        clip.move(style, 2000);
        var track = new TitleAudio.Track();
        track.clips.add(new TitleAudio.Clip("test:chime", 500));
        style.audio.add(track);
        click("tab_audio");
        panel.key(261, ++now, false, true);
        assertEquals(0, track.clips.size());
        assertEquals(1500, clip.start(style));
        ctrl(90);
        assertEquals(2000, panel.draft().style().layers.get(0).clips.get(0).start(panel.draft().style()));
    }

    @Test void markersSnapAndLocateWithoutDuplicatingOrDiscardingAClip() {
        click("tab_create");
        enter("seek", "14");
        key(77);
        enter("seek", "42");
        key(77);
        assertEquals(List.of(700L, 2100L), panel.draft().style().markers);
        ctrl(263);
        assertEquals(700, at());
        ctrl(262);
        assertEquals(2100, at());
        key(77);
        assertEquals(List.of(700L), panel.draft().style().markers);
        key(83);
        assertFalse(panel.workspace.tracks.snap);
        ctrl(90);
        assertEquals(2, panel.draft().style().markers.size());
        assertFalse(panel.workspace.tracks.snap);
    }

    @Test void splitAtPlayheadAndNavigateEditPointsThenDeleteClipWithoutLosingTheLayer() {
        click("tab_create");
        enter("seek", "20");
        ctrl(75);
        assertEquals(2, panel.workspace.layer().clips.size());
        key(264);
        assertEquals(3800, at());
        key(265);
        assertEquals(1000, at());
        key(261);
        assertEquals(2, panel.draft().style().layers.size());
        assertEquals(1, panel.workspace.layer().clips.size());
        assertEquals(1000, panel.workspace.clip().length(panel.draft().style()));
        ctrl(90);
        assertEquals(2, panel.workspace.layer().clips.size());
        panel.workspace.layer().locked = true;
        enter("seek", "40");
        ctrl(75);
        assertEquals(2, panel.workspace.layer().clips.size());
    }

    @Test void usePreviousNextKeyAtAbsoluteTimesIgnoringTrimmedPoints() {
        click("tab_create", "key_x");
        enter("seek", "24");
        click("key_add");
        enter("seek", "46");
        click("key_add");
        enter("seek", "20");
        ctrl(75);
        assertEquals(2, panel.workspace.layer().clips.size());
        key(75);
        assertEquals(1200, at());
        key(75);
        assertEquals(2300, at());
        key(74);
        assertEquals(1200, at());
        key(74);
        assertEquals(1200, at());
        key(261);
        assertEquals(2, panel.workspace.clip().animation.keys(TitleAnimation.Property.X).size());
    }

    @Test void copyPasteKeepsBindingsIsolatedAndCutCanBeUndone() {
        click("tab_create");
        var layers = panel.draft().style().layers;
        var a = layers.get(0);
        var b = layers.get(1);
        a.floating = true;
        b.format.anchor = TitleFormat.Anchor.LAYER;
        b.format.relative = a;
        ctrl(65);
        ctrl(67);
        ctrl(86);
        assertEquals(4, layers.size());
        assertSame(layers.get(2), layers.get(3).format.relative);
        assertNotSame(a, layers.get(2));
        assertEquals(8, layers.get(2).x);
        assertEquals(0, layers.get(3).x);
        ctrl(88);
        assertEquals(2, layers.size());
        ctrl(90);
        assertEquals(4, panel.draft().style().layers.size());
    }

    @Test void clipboardForLayersCannotPasteIntoAnotherProjectOrAnInput() {
        click("tab_create");
        ctrl(67);
        click("prop_x");
        ctrl(86);
        assertEquals(2, panel.draft().style().layers.size());
        key(256);
        panel.load(new TitleDraft(new areahint.data.ConfigData()));
        click("tab_create");
        ctrl(86);
        assertEquals(2, panel.draft().style().layers.size());
    }

    @Test void pasteAppearanceWithoutRebindingOrMovingTheSubtitle() {
        click("tab_create");
        var main = panel.workspace.layer();
        main.format.font = "river.ttf";
        main.format.glow = 4;
        main.color = "#7041BA";
        var sub = panel.draft().style().layers.get(1);
        sub.x = 29;
        sub.format.anchor = TitleFormat.Anchor.LAYER;
        sub.format.relative = main;
        panel.key(67, ++now, true, true);
        panel.workspace.select(sub, false);
        panel.key(86, ++now, true, true);
        assertEquals("#7041BA", sub.color);
        assertEquals("river.ttf", sub.format.font);
        assertEquals(4, sub.format.glow);
        assertEquals(29, sub.x);
        assertEquals(TitleProject.Source.SUBTITLE, sub.source);
        assertSame(main, sub.format.relative);
        ctrl(90);
        assertNull(panel.workspace.layer().color);
    }

    @Test void clipboardStaysWithCopiedItemWhenMovingToTheRuler() {
        click("tab_create", "key_x");
        enter("key_value", "127");
        ctrl(67);
        enter("seek", "23");
        ctrl(86);
        var keys = panel.workspace.clip().animation.keys(TitleAnimation.Property.X);
        assertEquals(2, keys.size());
        assertEquals(1150, keys.get(1).ms);
        assertEquals(127, keys.get(1).value);
        click("view_tracks", "lane_0");
        ctrl(67);
        enter("seek", "54");
        ctrl(86);
        assertEquals(2, panel.workspace.layer().clips.size());
        assertEquals(2700, panel.workspace.clip().start(panel.draft().style()));
        assertNotSame(keys, panel.workspace.clip().animation.keys(TitleAnimation.Property.X));
    }

    @Test void audioShortcutCopiesEnvelopeAndSplitsAtPlayheadWithoutChangingVisualLayers() {
        var track = new TitleAudio.Track();
        var clip = new TitleAudio.Clip("test:tone", 2000);
        clip.time.animation.put(TitleAnimation.Property.OPACITY, new TitleAnimation.Key(100, .3f));
        track.clips.add(clip);
        panel.draft().style().audio.add(track);
        click("tab_audio");
        ctrl(67);
        enter("seek", "42");
        ctrl(86);
        assertEquals(2, track.clips.size());
        assertEquals(2100, track.clips.get(1).time.start(panel.draft().style()));
        enter("seek", "45");
        ctrl(75);
        assertEquals(3, track.clips.size());
        assertEquals(.3f, panel.workspace.audio.clip().time.animation.value(TitleAnimation.Property.OPACITY, 200));
        assertEquals(2, panel.draft().style().layers.size());
        ctrl(88);
        assertEquals(2, track.clips.size());
        ctrl(90);
        assertEquals(3, panel.draft().style().audio.get(0).clips.size());
    }

    @Test void zoomRulerAtPointerThenPanAndResetWithoutChangingTheProject() {
        click("tab_create");
        int[] ruler = point("ruler");
        long at = at();
        var before = (TitleTrackAxis) get(panel.workspace.tracks, "viewport");
        int cursor = (ruler[0] + before.x) / 2;
        long stamp = before.time(cursor);
        panel.scroll(cursor, ruler[1], 1, false, false);
        point("ruler");
        var after = (TitleTrackAxis) get(panel.workspace.tracks, "viewport");
        assertTrue(after.span < before.span);
        assertEquals(stamp, after.time(cursor), 1);
        panel.scroll(cursor, ruler[1], -1, false, true);
        point("ruler");
        var shifted = (TitleTrackAxis) get(panel.workspace.tracks, "viewport");
        assertTrue(shifted.start > after.start);
        panel.press(cursor, ruler[1], 2, ++now);
        panel.drag(cursor + 25, ruler[1]);
        panel.release();
        point("ruler");
        assertTrue(((TitleTrackAxis) get(panel.workspace.tracks, "viewport")).start < shifted.start);
        key(92);
        point("ruler");
        assertEquals(before.span, ((TitleTrackAxis) get(panel.workspace.tracks, "viewport")).span);
        assertEquals(at, at());
        assertFalse(panel.canUndo());
    }

    @Test void linkedAndLockedSelectionsMoveOnlyOnce() {
        click("tab_create");
        var layers = panel.draft().style().layers;
        layers.get(1).format.anchor = TitleFormat.Anchor.LAYER;
        layers.get(1).format.relative = layers.get(0);
        ctrl(65);
        assertTrue(panel.key(262, ++now, false, true));
        assertEquals(10, layers.get(0).x);
        assertEquals(0, layers.get(1).x);
        layers.get(0).locked = true;
        key(262);
        assertEquals(10, layers.get(0).x);
    }
}
