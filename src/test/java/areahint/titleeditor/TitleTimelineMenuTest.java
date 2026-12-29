package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleProject.Style;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** 右键必须使用命中的片段、通道或标记，关闭菜单不能触发其下方的按钮。 */
class TitleTimelineMenuTest extends TitleControls {
    private Style style() { return panel.draft().style(); }
    private TitleTrackAxis axis() { return (TitleTrackAxis) get(panel.workspace.tracks, "viewport"); }
    private void undo() { assertTrue(panel.key(90, ++now, true, false)); }
    private void right(String row, long ms) {
        int y = point(row)[1];
        panel.press(axis().pixel(ms), y, 1, ++now);
        panel.release(1);
    }

    @Test void markerMenuTargetsItsOwnTimeAndDismissesWithoutPassingThrough() {
        click("tab_create");
        int[] apply = point("apply");
        long head = panel.workspace.transport.position();
        right("ruler", 1300);
        int[] marker = point("context_marker");
        panel.scroll(marker[0], marker[1], 3, true, false);
        assertEquals(TitleEditorPanel.Action.NONE, panel.press(apply[0], apply[1], 0, ++now));
        panel.release();
        assertEquals(head, panel.workspace.transport.position());
        assertEquals(style().totalMs(), axis().span);
        assertTrue(style().markers.isEmpty());
        assertFalse(panel.canUndo());
        right("ruler", 1300);
        click("context_marker");
        assertEquals(List.of(1300L), style().markers);
        right("ruler", 1300);
        click("context_marker");
        assertTrue(style().markers.isEmpty());
        undo();
        assertEquals(List.of(1300L), style().markers);
    }

    @Test void menuSplitUsesPointerAndRippleDeletesOnlyTheTargetedPiece() {
        width = 320;
        height = 180;
        click("tab_create");
        right("lane_0", 1300);
        click("context_split");
        assertEquals(2, style().layers.get(0).clips.size());
        assertEquals(1300, style().layers.get(0).clips.get(1).start(style()));
        right("lane_0", 150);
        click("context_ripple");
        assertEquals(1, style().layers.get(0).clips.size());
        assertEquals(0, panel.workspace.clip().start(style()));
        assertEquals(2500, panel.workspace.clip().length(style()));
        undo();
        assertEquals(2, style().layers.get(0).clips.size());
    }

    @Test void dismissKeepsSelectionAndKeyboardActionsInsideTheMenu() {
        click("tab_create");
        var original = panel.workspace.layer();
        right("lane_1", 3000);
        point("context_remove");
        assertTrue(panel.key(261, ++now));
        assertTrue(panel.key(256, ++now));
        assertSame(original, panel.workspace.layer());
        assertEquals(2, style().layers.size());
        assertFalse(panel.canUndo());
        point("view_keys");
        style().layers.get(1).locked = true;
        right("lane_1", 3000);
        point("context_properties");
        assertThrows(AssertionError.class, () -> point("context_remove"));
        assertTrue(panel.key(256, ++now));
    }

    @Test void keyMenuChangesSelectedChannelsTogetherAndBlankLaneInsertsAtCursor() {
        width = 720;
        height = 450;
        var animation = style().layers.get(0).clips.get(0).animation;
        animation.put(Property.X, new Key(500, 10));
        animation.put(Property.Y, new Key(1300, 20));
        click("tab_create", "view_keys");
        assertTrue(panel.key(65, ++now, true, false));
        right("key_lane_Y", 1300);
        click("context_ease");
        assertEquals(Curve.EASE, animation.keys(Property.X).get(0).curve);
        assertEquals(Curve.EASE, animation.keys(Property.Y).get(0).curve);
        undo();
        assertFalse(panel.canUndo());
        right("key_lane_Y", 2200);
        click("context_add_key");
        assertEquals(2200, panel.workspace.clip().animation.keys(Property.Y).get(1).ms);
        assertEquals(1, panel.workspace.clip().animation.keys(Property.X).size());
    }

    @Test void mixedTimelineMenusKeepAudioAndJointKeysOnTheirOwnTracks() {
        width = 800;
        height = 450;
        var track = new TitleAudio.Track();
        var clip = new TitleAudio.Clip("test:cue", 3000);
        track.clips.add(clip);
        style().audio.add(track);
        clip.time.animation.put(Property.OPACITY, new Key(1050, .8f));
        click("tab_create");
        right("audio_lane_0", 1500);
        click("context_split");
        assertEquals(2, track.clips.size());
        assertFalse(panel.workspace.studio.audio());
        assertEquals(1, style().layers.get(0).clips.size());
        click("view_batch");
        right("batch_lane_A0_0", 1050);
        click("context_step");
        assertEquals(Curve.HOLD, clip.time.animation.keys(Property.OPACITY).get(0).curve);
        click("tab_audio", "view_keys");
        right("audio_lane_0", 1050);
        click("context_linear");
        assertEquals(Curve.LINEAR, clip.time.animation.keys(Property.OPACITY).get(0).curve);
        assertEquals(Curve.LINEAR, track.clips.get(1).time.animation.keys(Property.OPACITY).get(0).curve);
    }

    @Test void translatedMenusAndHelpRemainReachableAcrossAllWindowSizes() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("src/main/resources/assets/areas-hint/lang"))) root = root.getParent();
        assertNotNull(root);
        try (var files = Files.list(root.resolve("src/main/resources/assets/areas-hint/lang"))) {
            for (var file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                var lang = com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                for (String id : List.of("razor", "razor_hint", "split_here", "timeline_menu", "marker_drag",
                        "clip_pick", "clip_nudge", "clip_conflict", "clip_copy_drag", "pick_below"))
                    assertFalse(lang.get("areahint.title_editor." + id).getAsString().isBlank(), file + " " + id);
                for (var size : List.of(new int[]{320, 180}, new int[]{427, 240}, new int[]{720, 450})) {
                    width = size[0];
                    height = size[1];
                    open(new areahint.data.ConfigData(), k -> lang.has(k) ? lang.get(k).getAsString() : k);
                    click("tab_create");
                    right("lane_0", 3750);
                    point("context_ripple");
                    click("context_close");
                    click("view_keys", "key_add");
                    right("key_lane_X", 500);
                    point("context_elastic");
                    click("context_ease");
                    assertEquals(Curve.EASE, panel.workspace.tracks.keys.current().curve);
                    assertTrue(panel.key(290, ++now));
                    click("help_next", "help_prev", "help_close");
                }
            }
        }
    }
}
