package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

/** 查找只使用临时预览内容。只有玩家确认的轨道名可以保存、撤销和随包分享。 */
class TitleTrackFinderTest extends TitleControls {
    private void ctrl(int key) { assertTrue(panel.key(key, ++now, true, false)); }
    private void key(int code) { assertTrue(panel.key(code, ++now)); }
    private void type(String value) { value.codePoints().forEach(cp -> assertTrue(panel.type(cp))); }
    private JsonObject layer(int i) { return panel.draft().project().toJson().getAsJsonArray("styles").get(0)
            .getAsJsonObject().getAsJsonArray("layers").get(i).getAsJsonObject(); }
    private void right(String id) {
        int[] p = point(id);
        panel.press(p[0], p[1], 1, ++now);
        panel.release();
    }

    @Test void labelAloneIsUndoableAndNeverChangesTheHudOrDynamicBinding() {
        var original = panel.draft().project().toJson();
        click("tab_create");
        ctrl(82);
        type("地名 · 近景");
        key(257);
        assertEquals("地名 · 近景", layer(0).get("label").getAsString());
        assertFalse(panel.draft().project().hasCustomLayout());
        assertEquals(Source.TITLE, panel.workspace.layer().source);
        assertEquals("", panel.workspace.layer().text);
        ConfigData config = new ConfigData();
        panel.mergeInto(config);
        assertEquals(panel.draft().project().toJson(), new TitleDraft(config).project().toJson());
        ctrl(90);
        assertEquals(original, panel.draft().project().toJson());
        assertFalse(panel.canUndo());
        ctrl(89);
        right("track_0");
        click("track_label_reset");
        assertEquals(original, panel.draft().project().toJson());
    }

    @Test void findByTextRevealsAnOffscreenLayerAndSeeksIntoItsNearestClipOnlyWhenNecessary() {
        width = 320;
        height = 180;
        var style = panel.draft().style();
        for (int i = 0; i < 12; i++) {
            Layer row = new Layer(Source.TEXT);
            row.text = i == 10 ? "雾港 Lighthouse" : "装饰 " + i;
            row.clips.get(0).trim(style, 1600, 2000);
            style.layers.add(row);
        }
        var target = style.layers.get(12);
        var before = panel.draft().project().toJson();
        click("tab_create", "find_track");
        type("LIGHTHOUSE");
        key(257);
        assertSame(target, panel.workspace.layer());
        point("track_12");
        long at = panel.workspace.transport.position();
        assertTrue(at >= 1600 && at < 2000);
        enter("seek", "35");
        ctrl(70);
        type("V13");
        click("track_go");
        assertEquals(1750, panel.workspace.transport.position());
        ctrl(70);
        type("v1");
        key(257);
        assertEquals(0, panel.workspace.index(), "V1 应排在 V10 等前缀相同的结果之前");
        assertEquals(before, panel.draft().project().toJson());
        assertFalse(panel.canUndo());
    }

    @Test void trackNameSearchSelectsTheRightAudioFileAndSurvivesArchiveRoundTrip(@TempDir Path dir) throws Exception {
        var style = panel.draft().style();
        var track = new TitleAudio.Track();
        track.clips.add(new TitleAudio.Clip("test:one", 650));
        var cue = new TitleAudio.Clip("test:harbor_bell", 200);
        cue.time.move(style, 1800);
        track.clips.add(cue);
        style.audio.add(track);
        click("tab_create");
        ctrl(70);
        type("harbor_bell");
        key(257);
        assertTrue(panel.workspace.studio.audio());
        assertSame(cue, panel.workspace.audio.clip());
        right("audio_track_0");
        type("靠岸提示");
        click("track_label_ok");
        ctrl(70);
        type("靠岸");
        point("track_result_0");
        click("track_go");
        var media = new TitleMedia(dir, null);
        var file = dir.resolve("轨道名.areahints");
        TitleArchive.write(file, new TitleDocument("测试", panel.draft()), media, Set.of());
        var copy = TitleArchive.read(file, media).project;
        assertTrue(copy.sameAs(panel.draft().project()));
        assertTrue(copy.toJson().toString().contains("靠岸提示"));
        assertEquals("test:harbor_bell", copy.styles.get(0).audio.get(0).clips.get(1).id);
        ctrl(90);
        assertFalse(panel.draft().project().toJson().toString().contains("靠岸提示"));
    }

    @Test void cancelAndLockedRowsPreserveDraftSelectionAndClipboard() {
        var style = panel.draft().style();
        style.layers.get(1).locked = true;
        var original = panel.draft().project().toJson();
        click("tab_create");
        right("track_1");
        point("lane_0");
        ctrl(70);
        type("V2");
        assertThrows(AssertionError.class, () -> point("track_rename"));
        key(256);
        key(256);
        right("track_0");
        type("临时名");
        key(256);
        assertSame(style.layers.get(0), panel.workspace.layer());
        assertEquals(original, panel.draft().project().toJson());
        assertFalse(panel.canUndo());
    }

    @Test void invalidLabelsDoNotBecomeFormattingCodesOrMultilineControls() {
        panel.draft().style().layers.get(0).x = 1;
        var raw = panel.draft().project().toJson();
        var row = raw.getAsJsonArray("styles").get(0).getAsJsonObject().getAsJsonArray("layers").get(0).getAsJsonObject();
        for (String label : List.of("§4error", "X\nY", "长".repeat(49), "\ud800")) {
            row.addProperty("label", label);
            assertNull(TitleProject.read(raw));
        }
        row.addProperty("label", "⚓ 岸边");
        assertNotNull(TitleProject.read(raw));
        assertTrue(TitleProject.read(raw).copy().toJson().toString().contains("⚓ 岸边"));
    }

    @Test void twoTracksUseACompactDialogAndDoNotOfferEmptyPages() {
        width = 720;
        height = 450;
        click("tab_create", "find_track");
        int y = point("track_search")[1];
        assertTrue(point("track_go")[1] - y < 100);
        assertThrows(AssertionError.class, () -> point("track_find_next"));
        type("V2");
        assertEquals(y, point("track_search")[1]);
        key(256);
        key(256);
        for (int i = 0; i < 28; i++) panel.draft().style().layers.add(new Layer(Source.CURRENT));
        click("find_track");
        point("track_find_prev");
        type("V27");
        assertThrows(AssertionError.class, () -> point("track_find_next"));
        key(257);
        assertEquals(26, panel.workspace.index());
    }

    @Test void namesSurviveDuplicationAndComponentCopiesWithoutChangingTextOrKeys() {
        var style = panel.draft().style();
        var layer = style.layers.get(0);
        layer.source = Source.TEXT;
        layer.text = "欢迎";
        layer.clips.get(0).animation.put(TitleAnimation.Property.X, new TitleAnimation.Key(600, 10));
        click("tab_create");
        right("track_0");
        type("题头");
        key(257);
        click("duplicate");
        assertEquals("题头", panel.workspace.layer().label);
        panel.draft().project().components.add(panel.workspace.copies());
        var copy = TitleProject.read(panel.draft().project().toJson());
        assertNotNull(copy);
        var item = copy.components.get(0).get(0);
        assertEquals("题头", item.label);
        assertEquals("欢迎", item.text);
        assertEquals(600, item.clips.get(0).animation.keys(TitleAnimation.Property.X).get(0).ms);
        assertEquals("题头", style.layers.get(0).label);
    }

    @Test void renameOnASingleAudioSelectionInCreateCannotChangeTheVisualTrack() {
        width = 740;
        height = 450;
        var track = new TitleAudio.Track();
        track.clips.add(new TitleAudio.Clip("test:beacon", 3800));
        panel.draft().style().audio.add(track);
        click("tab_create");
        int[] p = point("audio_lane_0");
        panel.press(p[0], p[1], 0, now, false, true, false);
        panel.release();
        ctrl(82);
        type("信号");
        key(257);
        assertFalse(layer(0).has("label"));
        assertEquals("信号", panel.draft().project().toJson().getAsJsonArray("styles").get(0)
                .getAsJsonObject().getAsJsonArray("audio").get(0).getAsJsonObject().get("label").getAsString());
    }

    @Test void translatedWorkflowsStayReachableWithShortAndLongLabels(@TempDir Path dir) throws Exception {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("src/main/resources/assets/areas-hint/lang"))) root = root.getParent();
        assertNotNull(root);
        try (var files = Files.list(root.resolve("src/main/resources/assets/areas-hint/lang"))) {
            for (var file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                var lang = com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                for (String id : List.of("range_in", "range_out", "range_clear", "loop_selection", "range_empty",
                        "project_no_match", "find_track", "track_query", "track_no_match", "track_go",
                        "track_rename", "track_label_hint", "track_label_error"))
                    assertFalse(lang.get("areahint.title_editor." + id).getAsString().isBlank(), file + " " + id);
                for (var size : List.of(new int[]{320, 180}, new int[]{427, 240}, new int[]{720, 450})) {
                    width = size[0];
                    height = size[1];
                    open(new ConfigData(), k -> lang.has(k) ? lang.get(k).getAsString() : k);
                    panel.projects(dir, () -> {});
                    click("tab_create", "find_track", "track_rename");
                    type("🌙".repeat(48));
                    click("track_label_ok", "track_go");
                    assertEquals("🌙".repeat(48), panel.workspace.layer().label);
                    key(73);
                    point("range_clear");
                    click("expand", "range_clear", "collapse");
                    ctrl(79);
                    type("zz");
                    click("project_search_clear", "project_back");
                    point("find_track");
                }
            }
        }
    }
}
