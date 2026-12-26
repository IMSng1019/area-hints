package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleProject.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class TitleQuickPanelTest extends TitleControls {
    @Test void legacyMainKeepsTheSubtitleFontVisibleInSettingsAndCanRestoreInheritance() {
        var config = new ConfigData();
        var project = new TitleProject(TitleTiming.DEFAULT);
        var style = project.styles.get(0);
        style.layers.get(0).source = Source.CURRENT;
        style.layers.get(0).format.font = "main.ttf";
        project.legacyLayout = true;
        config.setTitleProject(project);
        assertFalse(config.isCustomTitleFont(), "原主字幕不使用被旁路的域名层字体");
        style.layers.get(1).format.font = "sub.ttf";
        config.setTitleProject(project);
        assertTrue(config.isCustomTitleFont(), "独立副字幕仍使用图层字体");
        open(config, key -> key.substring(key.lastIndexOf('.') + 1));
        panel.openFonts();
        click("public_font_mode", "public_back", "apply");
        panel.mergeInto(config);
        assertFalse(config.isCustomTitleFont());
        assertTrue(config.getTitleProject().legacyLayout);
        assertEquals("sub.ttf", config.getTitleProject().styles.get(0).layers.get(1).format.font);
        config.useLegacyTitleFont(false);
        assertTrue(config.isCustomTitleFont());
    }

    @Test void quickEditsKeepIndependentSubtitleAndRuleAssignmentsThroughArchive(@TempDir Path root) throws Exception {
        ConfigData config = new ConfigData();
        var project = new TitleProject(TitleTiming.DEFAULT);
        var style = project.styles.get(0);
        var sub = style.layers.get(1);
        sub.format.font = "sub.ttf";
        sub.scale = .8f;
        sub.clips.get(0).animation.put(TitleAnimation.Property.X, new TitleAnimation.Key(100, 8));
        style.audio.add(new TitleAudio.Track());
        style.audio.get(0).clips.add(new TitleAudio.Clip("test:track", 800));
        project.styles.add(style.copy());
        project.styles.get(1).layers.get(0).scale = 1.3f;
        Rule rule = new Rule();
        rule.level = 7;
        rule.style = 1;
        project.rules.add(rule);
        config.setTitleProject(project);
        open(config, key -> key.substring(key.lastIndexOf('.') + 1));
        var sound = new TitleSound(root, (namespace, file) -> null, (id, gain, pitch) -> null);
        sound.event("test:bell", 1.25f, 3, "note_block");
        sound.attach(panel);
        panel.fonts(List.of("body.ttf", "sub.ttf"));
        for (var size : List.of(new int[]{320,180}, new int[]{427,240}, new int[]{720,450})) {
            width = size[0]; height = size[1];
            click("quick_settings", "quick_style_1");
            assertEquals(1, panel.draft().styleIndex());
            click("quick_settings", "quick_style_0");
            assertEquals(0, panel.draft().styleIndex());
            assertEquals(1, panel.draft().project().rules.get(0).style);
        }
        click("quick_settings", "public_font", "public_font_1");
        assertEquals("body.ttf", panel.draft().fontId());
        panel.key(90, now, true, false);
        assertEquals("", panel.draft().fontId());
        panel.key(89, now, true, false);
        enter("main", "1.7");
        click("quick_settings", "public_format", "format_full");
        assertTrue(panel.frames(500).get(0).rows.get(0).parts.size() > 1);
        click("quick_settings", "public_format", "format_simple");
        assertEquals(1, panel.frames(500).get(0).rows.get(0).parts.size());
        click("quick_settings", "public_sound", "public_event_0");
        assertEquals("test:bell", panel.draft().soundEvent());
        assertEquals(1.25f, panel.draft().pitch());
        assertEquals("none", config.getSoundEvent());
        assertEquals(TitleEditorPanel.Action.APPLY, click("apply"));
        panel.mergeInto(config);
        assertEquals("custom:1.7", config.getTitleSize());
        config.useLegacyTitleStyle(true);
        var reopened = new TitleDraft(config);
        var effective = reopened.project().effectiveStyle(1);
        assertEquals("sub.ttf", effective.layers.get(1).format.font);
        assertEquals(.8f, effective.layers.get(1).scale);
        assertEquals(8, effective.layers.get(1).clips.get(0).animation.value(TitleAnimation.Property.X, 100));
        assertEquals(1.3f, reopened.project().styles.get(1).layers.get(0).scale);
        assertEquals("test:track", reopened.project().styles.get(1).audio.get(0).clips.get(0).id);
        var file = root.resolve("test.areahints");
        TitleArchive.write(file, new TitleDocument("A", reopened), sound.media(), Set.of("sub.ttf", "body.ttf"));
        var imported = TitleArchive.read(file, new TitleMedia(root.resolve("clean"), null));
        assertTrue(imported.project.sameAs(reopened.project()));
        assertEquals("simple", imported.titleStyle);
        assertEquals("body.ttf", imported.font);
        assertEquals("test:bell", imported.soundEvent);
    }
}
