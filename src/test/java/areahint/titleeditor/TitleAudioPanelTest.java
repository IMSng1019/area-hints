package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleAudio.Clip;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 通过界面真正的矩形与指针事件编辑。原生事件只计数，单元测试不需要扬声器。 */
class TitleAudioPanelTest implements TitleEditorPanel.Canvas {
    @TempDir Path folder;
    private final ConfigData config = new ConfigData();
    private TitleEditorPanel panel = new TitleEditorPanel(config, "Minecraft", false,
            id -> id.substring(id.lastIndexOf('.') + 1));
    private int width = 720, height = 450, started, stopped;
    private long now = 1000;
    private TitleSound sound;

    @BeforeEach void open() {
        sound = new TitleSound(folder, (ns, path) -> null, (id, volume, pitch) -> {
            started++;
            return () -> stopped++;
        });
        sound.event("minecraft:block.note_block.bass", 1, 12, "note_block");
        sound.event("minecraft:block.note_block.harp", .5f, 0, "note_block");
        sound.attach(panel);
    }

    @Override public void box(int l, int t, int r, int b, int color) {
        assertTrue(l >= 0 && r > l && r <= width && t >= 0 && b > t && b <= height,
                () -> l + "," + t + " → " + r + "," + b);
    }

    @Override public void text(String text, int x, int y, int color) {
        assertTrue(x >= 0 && x + width(text) <= width && y >= 0 && y + 8 <= height, text);
    }
    @Override public int width(String s) { return 4 * s.length(); }
    @Override public void preview(int x, int y, int w, int h, String main, String sub, TitleTiming.Frame frame, long ms) {
        assertTrue(w > 0 && h > 0);
        panel.frames(ms);
    }

    private void draw() { panel.draw(this, width, height, 0, 0, ++now); }
    private TitleProject.Style style() { return panel.draft().style(); }

    // 与实机测试驱动读取相同的命中区域，按钮文字可因语言、视口宽度而变化。
    private Object read(Object target, String name) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private record Box(int x, int y, int w, int h) {
        int left() { return x + 2; }
        int cx() { return x + w / 2; }
        int cy() { return y + h / 2; }
    }

    private Box find(String id) {
        draw();
        for (Object hit : (List<?>) read(panel, "hits")) {
            if (id.equals(read(hit, "id"))) return new Box((int) read(hit, "x"), (int) read(hit, "y"),
                    (int) read(hit, "w"), (int) read(hit, "h"));
        }
        throw new AssertionError(id);
    }

    private void click(String... ids) {
        for (String id : ids) {
            Box box = find(id);
            panel.press(box.cx(), box.cy(), 0, now);
            panel.release();
        }
    }

    private void enter(String field, String text) {
        click(field);
        text.codePoints().forEach(cp -> assertTrue(panel.type(cp)));
        assertTrue(panel.key(257, now));
    }

    private void drag(int x, int y, int dx, int dy) {
        panel.press(x, y, 0, now);
        panel.drag((x + dx) / 2, (y + dy) / 2);
        draw();
        panel.drag(dx, dy);
        panel.release();
    }

    private void drop() {
        Box asset = find("asset_0"), empty = find("audio_empty");
        drag(asset.cx(), asset.cy(), empty.left(), empty.cy());
    }

    @Test void twoTracksHaveIndependentLevelsAndCurvesAcrossPreviewUndoAndReopening() {
        click("tab_audio");
        enter("audio_search", "harp");
        drop();
        assertEquals(.5f, style().audio.get(0).clips.get(0).pitch);
        enter("audio_search", "bass");
        drop();
        assertEquals(2, style().audio.size());
        enter("audio_rate", "0.5");
        enter("track_volume", "75");
        enter("audio_volume", "60");
        enter("fade_in", "50");
        enter("fade_out", "100");
        enter("seek", "0");
        click("audio_key_add");
        enter("audio_key_value", "25");
        click("audio_key_curve", "audio_key_curve");
        enter("seek", "4");
        click("audio_key_add");
        enter("audio_key_value", "80");
        Clip clip = style().audio.get(1).clips.get(0);
        assertEquals(.75f, style().audio.get(1).volume);
        assertEquals(.6f, clip.volume);
        assertEquals(.5, clip.speed(style()));
        List<Key> keys = clip.time.animation.channel(Property.OPACITY);
        assertEquals(2, keys.size());
        assertEquals(TitleAnimation.Curve.EASE, keys.get(0).curve);
        assertEquals(100, keys.get(1).ms);
        assertEquals(.8f, keys.get(1).value);
        assertEquals(.315f, clip.gain(style(), 100), 1e-5);
        click("tab_quick");
        enter("master", "35");
        assertEquals(.35f, panel.draft().volume());
        assertNull(config.getTitleProject());
        click("tab_audio", "undo");
        assertEquals(1, panel.draft().volume());
        click("redo", "view_tracks");
        assertSame(style().audio.get(1), panel.workspace.audio.track());
        panel.mergeInto(config);
        assertEquals(.35f, config.getSoundLevel());
        assertTrue(config.getTitleProject().sameAs(panel.draft().project()));
        assertEquals(.315f, config.getTitleProject().styles.get(0).audio.get(1).clips.get(0).gain(style(), 100), 1e-5);
    }

    @Test void trimAndSplitPreserveSourceTimeAndReplaceDoesNotResetTheEnvelope() {
        click("tab_audio");
        drop();
        enter("seek", "10");
        click("audio_key_add", "view_tracks", "audio_split");
        Clip right = style().audio.get(0).clips.get(1);
        assertEquals(500, right.time.source(style(), 500));
        enter("audio_trim_left", "11");
        assertEquals(550, right.time.source(style(), 550));
        assertEquals(550, right.time.start(style()));
        enter("audio_trim_left", "10");
        assertEquals(500, right.time.start(style()));
        Box lane = find("audio_lane_0");
        int edge = lane.left() + (int) Math.round((lane.w - 5) * 1000.0 / style().totalMs()) - 1;
        drag(edge, lane.cy(), edge - 24, lane.cy());
        assertTrue(right.time.end(style()) < 1000);
        long duration = right.time.length(style());
        enter("audio_search", "harp");
        click("audio_replace");
        assertTrue(right.id.endsWith("harp"));
        assertEquals(duration, right.time.length(style()));
        assertEquals(500, right.time.animation.channel(Property.OPACITY).get(0).ms);
        click("audio_lock_0");
        panel.key(261, now);
        assertEquals(2, style().audio.get(0).clips.size());
        click("audio_lock_0", "audio_mute_0", "audio_solo_0");
        assertTrue(style().audio.get(0).muted && style().audio.get(0).solo);
        click("legacy_sound");
        assertTrue(panel.draft().project().legacySound);
        assertEquals(2, style().audio.get(0).clips.size());
    }

    @Test void outerPendingVolumeSurvivesUnrelatedEditsAndLegacySelectionKeepsTheMix() {
        ConfigData outer = config.copy();
        outer.setSoundLevel(.27f);
        click("tab_audio");
        drop();
        enter("audio_volume", "42");
        panel.mergeInto(outer);
        assertEquals(.27f, outer.getSoundLevel());
        outer.useLegacySound();
        assertFalse(outer.customTitleSound());
        TitleDraft restored = new TitleDraft(outer);
        assertEquals(.42f, restored.style().audio.get(0).clips.get(0).volume);
        restored.project().legacySound = false;
        restored.mergeInto(outer);
        assertTrue(outer.customTitleSound());
        enter("master", "39");
        panel.mergeInto(outer);
        assertEquals(.39f, outer.getSoundLevel());
    }

    @Test void gainPointDragMovesTimeAndValueWithOneUndo() {
        click("tab_audio");
        drop();
        enter("seek", "5");
        click("audio_key_add");
        Box lane = find("audio_lane_0");
        int at = lane.left() + (int) Math.round((lane.w - 5) * 250.0 / style().totalMs());
        drag(at, lane.y + 4, at + 32, lane.cy());
        Key key = panel.workspace.audio.keys.current();
        assertTrue(key.ms > 250);
        assertEquals(.5f, key.value, .05f);
        click("undo");
        key = panel.workspace.audio.keys.current();
        assertEquals(250, key.ms);
        assertEquals(1, key.value);
        click("audio_key_delete");
        assertNull(panel.workspace.audio.keys.current());
    }

    @Test void gainDragAtACompressedCutAddsAPointWithoutMovingTheHiddenNeighbor() {
        click("tab_audio");
        drop();
        click("view_keys");
        Clip clip = panel.workspace.audio.clip();
        clip.time.stretch(style(), 0, 500);
        clip.time.trim(style(), 250, 500);
        Key hidden = new Key(499, .25f);
        clip.time.animation.put(Property.OPACITY, hidden);
        assertEquals(250, clip.time.absolute(style(), hidden.ms));
        assertEquals(500, clip.time.source(style(), 250));
        assertNull(panel.workspace.audio.keys.current());
        Box lane = find("audio_lane_0");
        int at = lane.left() + (int) Math.round((lane.w - 5) * 250.0 / style().totalMs());
        drag(at, lane.cy(), at + 12, lane.cy());
        assertEquals(499, hidden.ms);
        assertEquals(.25f, hidden.value);
        assertEquals(2, clip.time.animation.channel(Property.OPACITY).size());
        assertTrue(panel.workspace.audio.keys.current().ms >= 500);
    }

    @Test void auditionAndSeekingAreIndependentOfTheDraftAndDoNotRetriggerEvents() {
        click("tab_audio", "audio_audition");
        draw();
        draw();
        assertEquals(1, started);
        assertTrue(style().audio.isEmpty());
        click("audio_insert");
        draw();
        assertEquals(1, stopped);
        click("clip_audition");
        draw();
        assertEquals(2, started);
        click("restart");
        draw();
        assertEquals(2, stopped);
        assertEquals(2, started);
        now += 500;
        draw();
        draw();
        assertEquals(3, started);
        click("play");
        draw();
        enter("seek", "10");
        draw();
        assertEquals(3, stopped);
        assertEquals(3, started);
        click("audio_audition");
        draw();
        panel.closeAudio();
        assertEquals(4, stopped);
    }

    @Test void legacySoundFromTheAudioPageIsAudibleInSimulationOnlyWhenItsQueueItemStarts() {
        config.setSoundEvent("minecraft:block.note_block.harp");
        TitleProject project = new TitleProject(TitleTiming.DEFAULT);
        project.mode = TitleProject.Mode.QUEUE;
        config.setTitleProject(project);
        panel = new TitleEditorPanel(config, "Minecraft", false, id -> id.substring(id.lastIndexOf('.') + 1));
        sound.attach(panel);
        click("tab_audio");
        drop();
        click("legacy_sound", "tab_simulate", "trigger");
        long first = now;
        draw();
        assertEquals(1, started);
        click("repeat", "trigger");
        draw();
        assertEquals(1, started);
        now = first + 3798;
        draw();
        assertEquals(1, stopped);
        assertEquals(1, started);
        draw();
        assertEquals(2, started);
        click("stop");
        draw();
        panel.closeAudio();
        assertEquals(2, stopped);
        assertTrue(panel.draft().project().legacySound);
        assertEquals(1, style().audio.size());
    }

    @Test void visualAndAudioTargetButtonsFollowTheSubtitleAndUndoTogetherWithTheirOwnClip() {
        click("tab_create", "show_clip", "clip_follow", "clip_anchor", "clip_anchor");
        var visual = panel.workspace.clip();
        assertSame(style().layers.get(1), visual.target);
        assertEquals(3500, visual.start(style()));
        click("tab_audio");
        drop();
        click("audio_follow", "audio_follow", "audio_anchor", "audio_anchor");
        enter("audio_start", "71");
        Clip note = panel.workspace.audio.clip();
        assertSame(style().layers.get(1), note.time.target);
        assertEquals(3550, note.time.start(style()));
        click("audio_follow");
        assertFalse(note.time.linked);
        click("undo");
        note = panel.workspace.audio.clip();
        assertSame(style().layers.get(1), note.time.target);
        click("tab_simulate", "sample_no_sub", "tab_audio", "restart");
        now += 3550;
        draw();
        assertEquals(0, started);
        click("tab_simulate", "sample_example", "tab_audio", "restart");
        now += 3550;
        draw();
        assertEquals(1, started);
        draw();
        panel.closeAudio();
        assertEquals(1, stopped);
    }

    @Test void singleAxisDragsPreserveUnsnappedTimeAndFractionalGain() {
        click("tab_audio");
        drop();
        enter("seek", "4.34");
        click("audio_key_add");
        enter("audio_key_value", "33");
        Box lane = find("audio_lane_0");
        int px = lane.left() + (int) Math.round((lane.w - 5) * 217.0 / style().totalMs());
        int py = lane.y + lane.h - 4 - Math.round((lane.h - 8) * .33f);
        drag(px, py, px, py - 7);
        Key key = panel.workspace.audio.keys.current();
        assertEquals(217, key.ms);
        assertTrue(key.value > .33f);
        click("undo");
        draw();
        drag(px, py, px + 40, py);
        key = panel.workspace.audio.keys.current();
        assertTrue(key.ms > 217);
        assertEquals(.33f, key.value);
    }

    @Test void compactDrawerFailedImportAndVisualSummaryStayWithinBounds() throws Exception {
        width = 427;
        height = 240;
        click("tab_audio");
        drop();
        drop();
        click("audio_drawer");
        enter("audio_pitch", "1.25");
        assertEquals(1.25f, style().audio.get(1).clips.get(0).pitch);
        panel.importFiles(List.of(Files.writeString(folder.resolve("bad.wav"), "invalid")));
        assertEquals("asset_error", panel.workspace.audio.library.status());
        assertEquals(2, style().audio.size());
        for (int[] viewport : new int[][]{{320, 180}, {427, 240}, {720, 450}, {1920, 1080}}) {
            width = viewport[0];
            height = viewport[1];
            click("view_keys", "audio_key_add", "view_curve", "view_tracks", "tab_create", "tab_audio");
            draw();
        }
    }
}
