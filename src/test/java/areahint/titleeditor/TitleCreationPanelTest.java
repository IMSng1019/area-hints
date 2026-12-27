package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleProject.Source;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 用实际命中区域从素材抽屉拖进画布和共享时间轴，视口切换不应修改草稿。 */
class TitleCreationPanelTest extends TitleControls {
    @TempDir Path dir;
    private TitleSound sound;
    private Path png;
    private final List<String> labels = new ArrayList<>();

    @BeforeEach void init() throws Exception {
        width = 720;
        height = 450;
        sound = new TitleSound(dir, (ns, file) -> null, (event, level, pitch) -> () -> {});
        sound.event("test:bell", 1, 1, "note_block");
        sound.attach(panel);
        panel.projects(dir, () -> {});
        BufferedImage image = new BufferedImage(20, 10, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 20; i++) for (int j = 0; j < 10; j++) image.setRGB(i, j, 0xffb67224);
        png = dir.resolve("banner.png");
        ImageIO.write(image, "png", png.toFile());
        click("tab_create");
    }

    @Override public void text(String s, int x, int y, int color) {
        super.text(s, x, y, color);
        labels.add(s);
    }

    private void drag(String from, String to) {
        int[] start = point(from), end = point(to);
        panel.press(start[0], start[1], 0, ++now);
        panel.drag(end[0], end[1]);
        panel.draw(this, width, height, end[0], end[1], ++now);
        panel.release();
    }

    @Test void placeImageAtCanvasAndOpenToolsWithoutBakingOrChangingThePlayhead() {
        enter("seek", "26");
        panel.importFiles(List.of(png));
        drag("asset_0", "canvas");
        var layer = panel.workspace.layer();
        assertEquals(Source.IMAGE, layer.source);
        assertEquals("banner.png", layer.art.layers.get(0).source);
        assertEquals(20, layer.art.width);
        assertEquals(10, layer.art.height);
        assertEquals(0, layer.x, 3);
        assertEquals(107, layer.y, 3);
        assertEquals(1300, panel.workspace.transport.position());
        assertTrue(panel.projectHeading().startsWith("*"));
        click("image_mirror", "paint_mirror_x", "art_copy");
        assertTrue(layer.art.layers.get(0).flipX);
        click("image_crop", "paint_crop", "art_cancel", "image_mask", "art_cancel");
        click("undo");
        assertFalse(panel.workspace.layer().art.layers.get(0).flipX);
        click("undo");
        assertEquals(2, panel.draft().style().layers.size());
        click("redo");
        assertEquals(Source.IMAGE, panel.workspace.layer().source);
        click("save_project", "project_confirm", "project_back");
        assertFalse(panel.projectHeading().startsWith("*"));
    }

    @Test void imagesDroppedOntoAScaledPresetUseTheSameDesignCoordinatesAtDifferentGuiScales() {
        click("tab_quick", "project_presets", "preset_genshin", "preset_use", "tab_create");
        panel.importFiles(List.of(png));
        for (int scale : new int[]{1, 2}) {
            now += 400;
            panel.workspace.showLibrary();
            width = 480 * scale;
            height = 270 * scale;
            drag("asset_0", "canvas");
            var layer = panel.workspace.layer();
            assertEquals(Source.IMAGE, layer.source);
            assertEquals(0, layer.x, 3);
            assertEquals(270 / 2 - 270 / 4 - layer.art.height / 2, layer.y, 3);
            click("undo");
            assertEquals(2, panel.draft().style().layers.size());
        }
    }

    @Test void dragSoundOntoVisualTimeAndIntoTheSameTrackAndPreserveSelectionAcrossDrawers() throws Exception {
        var selected = panel.workspace.layer();
        Path audio = Files.write(dir.resolve("bell.wav"), TitleArchiveTest.silence(8000));
        panel.importFiles(List.of(audio));
        enter("audio_search", "bell");
        enter("seek", "20");
        click("marker");
        drag("asset_0", "lane_0");
        var style = panel.draft().style();
        assertEquals(1, style.audio.size());
        assertEquals(1900, style.audio.get(0).clips.get(0).time.start(style));
        drag("asset_0", "audio_lane_0");
        assertEquals(2, style.audio.get(0).clips.size());
        assertEquals(List.of(1000L), style.markers);
        click("track_height", "view_keys", "view_curve", "view_tracks");
        for (var size : List.of(new int[]{320,180}, new int[]{427,240}, new int[]{720,450})) {
            width = size[0];
            height = size[1];
            click("show_library", "show_library", "fold_ribbon", "fold_ribbon");
            point("asset_0");
            assertSame(selected, panel.workspace.layer());
            assertEquals(1000, panel.workspace.transport.position());
        }
    }

    @Test void localFoldersAndFavoritesSurviveClosingTheEditorWithoutEnteringTheProject() {
        panel.importFiles(List.of(png));
        String bytes = panel.draft().project().toJson().toString();
        click("asset_star");
        enter("asset_folder", "港口");
        click("assign_folder", "asset_filter");
        point("asset_0");
        assertEquals(bytes, panel.draft().project().toJson().toString());
        assertTrue(panel.draft().images.isEmpty());
        panel.closeAudio();
        open(new ConfigData(), key -> key.substring(key.lastIndexOf('.') + 1));
        sound.attach(panel);
        panel.projects(dir, () -> {});
        click("tab_create", "asset_filter");
        labels.clear();
        point("asset_0");
        assertTrue(labels.contains("banner.png"));
        click("asset_filter");
        labels.clear();
        point("asset_0");
        assertTrue(labels.stream().anyMatch(s -> s.contains("港口")));
    }

    @Test void translatedDrawersKeepTheirHitTargetsAcrossCompactAndWideWindows() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("src/main/resources/assets/areas-hint/lang"))) root = root.getParent();
        assertNotNull(root);
        try (var languages = Files.list(root.resolve("src/main/resources/assets/areas-hint/lang"))) {
            for (Path path : languages.filter(p -> p.toString().endsWith(".json")).toList()) {
                var strings = com.google.gson.JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                open(new ConfigData(), key -> strings.has(key) ? strings.get(key).getAsString() : key);
                sound.attach(panel);
                panel.projects(dir, () -> {});
                width = 320;
                height = 180;
                click("tab_create");
                panel.importFiles(List.of(png));
                point("asset_0");
                click("library_details");
                point("audio_search");
                point("asset_filter");
                click("asset_place");
                assertEquals(Source.IMAGE, panel.workspace.layer().source);
                for (var size : List.of(new int[]{320,180}, new int[]{427,240}, new int[]{720,450})) {
                    width = size[0];
                    height = size[1];
                    click("image_fit", "nine_slice", "slice_toggle", "frame_back", "frame_union", "frame_back");
                    click("show_library", "fold_ribbon", "fold_ribbon", "show_library");
                    click("prop_prev", "prop_prev", "prop_prev", "prop_prev", "prop_prev", "prop_prev");
                    point("image_paint");
                }
            }
        }
    }
}
