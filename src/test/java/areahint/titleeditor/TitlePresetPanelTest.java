package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleEditorPanel.Action;
import areahint.titleeditor.TitleProject.Source;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 从小窗真实入口切换预设，检查候选预览、编辑中草稿、磁盘工程和已应用配置的边界。 */
class TitlePresetPanelTest extends TitleControls {
    @TempDir Path dir;
    ConfigData active;
    List<TitleSequence.Frame> frames;
    long position;

    @BeforeEach void init() {
        active = new ConfigData();
        active.setSoundEvent("test:bell");
        active.setSoundLevel(.45f);
        active.setSoundPitch(1.35f);
        active.setTitleStyle("full");
        active.setFrequency(17);
        open(active, key -> key.substring(key.lastIndexOf('.') + 1));
        panel.projects(dir, () -> {});
    }

    @Override public void preview(int x, int y, int w, int h, String main, String sub, TitleTiming.Frame frame, long ms) {
        assertTrue(x >= 0 && y >= 0 && w > 0 && h > 0 && x + w <= width && y + h <= height);
        frames = panel.frames(ms);
        position = ms;
    }

    @Test void browsingShowsActualLayersWithoutReplacingTheDraftOrEatingUndo() throws Exception {
        width = 320;
        height = 180;
        click("hold+", "project_presets", "preset_hollow_knight");
        var original = panel.draft();
        point("preset_use");
        assertTrue(frames.get(0).rows.stream().anyMatch(r -> r.layer.source == Source.IMAGE));
        click("preset_visit");
        point("preset_use");
        assertFalse(frames.get(0).rows.stream().anyMatch(r -> r.layer.source == Source.IMAGE));
        assertTrue(panel.key(256, now));
        assertSame(original, panel.draft());
        assertEquals(3050, panel.draft().timing().holdMs());
        assertTrue(panel.key(90, now, true, false));
        assertEquals(3000, panel.draft().timing().holdMs());
        assertNull(active.getTitleProject());
        assertFalse(Files.exists(dir.resolve("title-projects")));
    }

    @Test void loadingNeedsAnExplicitChoiceIfDirtyAndOnlyApplyChangesTheHud() {
        click("hold+", "projects", "project_presets", "preset_star_rail", "preset_use");
        click("project_back");
        assertEquals(3050, panel.draft().timing().holdMs());
        click("project_presets", "preset_star_rail", "preset_use", "project_discard");
        assertTrue(panel.draft().project().hasCustomLayout());
        assertFalse(panel.canUndo());
        assertTrue(panel.draft().projectId().isEmpty());
        assertNull(active.getTitleProject());
        assertEquals(Action.APPLY, click("apply"));
        panel.mergeInto(active);
        assertNotNull(active.getTitleProject());
        assertEquals(17, active.getFrequency());
        assertEquals("test:bell", active.getSoundEvent());
        assertEquals(.45f, active.getSoundLevel());
        assertEquals(1.35f, active.getSoundPitch());
    }

    @Test void savingBeforeSwitchAndLoadingAgainNeverOverwriteTheSavedCopy() throws Exception {
        click("hold+", "project_presets", "preset_genshin", "preset_use", "project_save", "project_confirm");
        var library = new TitleLibrary(dir, new TitleMedia(dir, null));
        library.refresh();
        assertEquals(1, library.entries.size());
        assertEquals(3050, library.open(library.entries.get(0).id).doc.project.timing().holdMs());
        long hold = panel.draft().timing().holdMs();
        click("hold+", "projects", "project_save", "project_confirm", "project_back");
        String saved = panel.draft().projectId();
        String name = panel.draft().projectName();
        click("project_presets", "preset_genshin", "preset_use");
        assertTrue(panel.draft().projectId().isEmpty());
        assertNotEquals(name, panel.draft().projectName());
        assertEquals(hold, panel.draft().timing().holdMs());
        assertEquals(hold + 50, library.open(saved).doc.project.timing().holdMs());
        click("project_presets", "preset_endfield", "preset_use");
        point("apply");
    }

    @Test void aNormalWindowListsAllPresetsAndCanCompareFullScreenWithoutLoading() {
        click("project_presets");
        for (String id : TitlePresets.IDS) point("preset_" + id);
        click("preset_expand");
        point("preset_collapse");
        assertTrue(panel.key(264, now));
        point("preset_collapse");
        assertTrue(frames.get(0).rows.stream().anyMatch(r -> r.layer.source == Source.IMAGE));
        assertTrue(panel.key(256, now));
        click("preset_use");
        assertEquals("preset_star_rail", panel.draft().projectName());
    }

    @Test void pagingSamplesAndPlaybackStayInsideTheBrowser() {
        width = 320;
        height = 180;
        click("projects", "project_presets", "preset_next");
        point("preset_genshin_danger");
        click("preset_prev", "preset_play");
        now += 120;
        point("preset_use");
        assertEquals(120, position);
        assertTrue(panel.key(32, now));
        now += 500;
        point("preset_use");
        assertEquals(120, position);
        click("preset_sample", "preset_sample");
        point("preset_use");
        assertFalse(frames.get(0).rows.stream().anyMatch(r -> r.layer.source == Source.SUBTITLE));
        click("project_back", "project_back");
        assertEquals(Action.CANCEL, click("cancel"));
    }
}
