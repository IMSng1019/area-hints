package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleProject.Source;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** 用中文控件从新建工程制作四行、饰线和声音，默认样式和四级规则共享同一份工程。 */
class TitleAuthoringTest extends TitleControls {
    @TempDir Path dir;
    final List<String> labels = new ArrayList<>();
    @Override public void text(String s, int x, int y, int color) {
        super.text(s, x, y, color);
        labels.add(s);
    }

    private void local(Path root, ConfigData config) throws Exception {
        Path repo = Path.of("").toAbsolutePath();
        while (repo != null && !Files.isDirectory(repo.resolve("docs/area-title-examples"))) repo = repo.getParent();
        var lang = JsonParser.parseString(Files.readString(repo.resolve("src/main/resources/assets/areas-hint/lang/zh_cn.json"))).getAsJsonObject();
        open(config, k -> lang.has(k) ? lang.get(k).getAsString() : k);
        new TitleSound(root, (ns,path) -> null, (id,gain,pitch) -> () -> {}).attach(panel);
        panel.projects(root, () -> {});
    }

    private List<String> textRows() {
        var frames = panel.frames(1100);
        assertEquals(1, frames.size());
        return frames.get(0).rows.stream().filter(row -> row.layer.source != Source.IMAGE)
                .map(r -> r.parts.get(0).text).toList();
    }

    @Test void authorWithControlsThenReopenAndRebindOnCleanClient() throws Exception {
        width = 720;
        height = 450;
        ConfigData config = new ConfigData();
        local(dir, config);
        click("projects", "project_new");
        "渡口".codePoints().forEach(cp -> assertTrue(panel.type(cp)));
        click("project_confirm", "tab_rules", "add_rule", "tab_layers", "layer_source", "add_layer");
        enter("layer_n", "2");
        click("layer_up", "layer_up", "add_layer", "layer_source");
        assertEquals(List.of("白鹭渡","北门","往来皆是客","望川郡"), textRows());
        click("tab_create");
        var bar = new BufferedImage(28, 2, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 28; i++) bar.setRGB(i, 0, 0xff55cc99);
        Path png = dir.resolve("bar.png");
        ImageIO.write(bar, "png", png.toFile());
        panel.importFiles(List.of(png));
        click("asset_place", "image_anchor", "anchor", "anchor", "relative_layer", "relative_layer");
        assertEquals(Source.SUBTITLE, panel.workspace.layer().format.relative.source);
        enter("pivot_y", "100");
        click("show_transform");
        enter("prop_y", "2");
        click("key_x", "view_tracks");
        panel.importFiles(List.of(Files.write(dir.resolve("bell.wav"), TitleArchiveTest.silence(8000))));
        click("audio_insert", "tab_simulate", "sample_no_sub");
        assertEquals(3, textRows().size());
        assertFalse(panel.frames(1100).get(0).rows.stream().anyMatch(r -> r.layer.source == Source.IMAGE));
        click("match_details", "inspect_layer", "inspect_layer");
        labels.clear();
        point("match_back");
        assertTrue(labels.stream().anyMatch(s -> s.startsWith("无副字幕 · ")), labels.toString());
        click("match_back");
        enter("sample_level", "7");
        assertEquals(0, panel.draft().styleIndex());
        enter("sample_level", "4");
        click("sample_missing");
        assertEquals(List.of("北门", "往来皆是客"), textRows());
        click("sample_surface");
        assertNotEquals("北门", textRows().get(1));
        click("sample_example", "tab_quick", "quick_settings", "public_font", "public_font_0");
        enter("hold", "100");
        click("tab_create");
        assertEquals(1, panel.draft().style().audio.size());
        assertEquals(4, panel.draft().project().rules.get(0).level);
        click("save_project", "project_confirm", "project_open", "projects", "project_export", "project_confirm", "project_back");
        assertEquals(TitleEditorPanel.Action.APPLY, click("apply"));
        panel.mergeInto(config);
        assertEquals(5000, config.getTitleProject().styles.get(1).timing.holdMs());
        assertFalse(config.titleProjectJson().contains("北门"));
        panel.closeAudio();
        local(dir.resolve("receiver"), new ConfigData());
        panel.importFiles(List.of(dir.resolve("title-exports/渡口.areahints")));
        assertEquals(List.of("白鹭渡","北门","往来皆是客","望川郡"), textRows());
        click("tab_simulate", "edit_sample");
        enter("preview_name", "海角");
        enter("preview_subtitle", "跨世界");
        assertEquals(List.of("白鹭渡", "海角", "跨世界", "望川郡"), textRows());
        click("tab_quick", "hold+", "projects", "project_export", "project_confirm");
        var next = TitleArchive.read(dir.resolve("receiver/title-exports/渡口.areahints"), new TitleMedia(dir.resolve("again"), null));
        assertEquals(5050, next.project.styles.get(1).timing.holdMs());
        assertFalse(next.json().toString().contains("海角"));
        assertEquals(2, TitleResources.files(next).size());
        panel.closeAudio();
    }
}
