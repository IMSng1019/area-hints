package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.file.FileManager;
import areahint.titleeditor.TitleEditorPanel.Action;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 从文件页真实命中区域驱动共享面板。验证草稿、磁盘快照和 HUD 配置三者独立。 */
class TitleLibraryTest implements TitleEditorPanel.Canvas {
    @TempDir Path dir;
    private ConfigData active;
    private TitleEditorPanel panel;
    private TitleLibrary library;
    private TitleMedia media;
    private int width = 427, height = 240;

    @BeforeEach void init() {
        active = new ConfigData();
        active.setFrequency(17);
        active.setTitleSize("custom:1.25");
        active.setSubtitleSize("large");
        active.setTitleStyle("full");
        active.setSoundEvent("test:musicbox");
        active.setSoundPitch(1.45f);
        active.setSoundLevel(.42f);
        media = new TitleMedia(dir, null);
        library = new TitleLibrary(dir, media);
        open();
    }

    private void open() {
        panel = new TitleEditorPanel(active, "Minecraft", false, key -> key.substring(key.lastIndexOf('.') + 1));
        panel.projects(dir, () -> {});
    }

    @Override public void box(int l, int t, int r, int b, int color) {
        assertTrue(l >= 0 && r <= width && r > l && t >= 0 && b <= height && b > t);
    }
    @Override public void text(String text, int x, int y, int color) {
        assertTrue(x >= 0 && x + width(text) <= width && y >= 0 && y + 8 <= height, text);
    }
    @Override public int width(String s) { return s.length() * 5; }
    @Override public void preview(int x, int y, int w, int h, String a, String b, TitleTiming.Frame frame, long ms) {
        assertTrue(w > 0 && h > 0);
    }

    private static Object get(Object obj, String key) {
        try {
            Field field = obj.getClass().getDeclaredField(key);
            field.setAccessible(true);
            return field.get(obj);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private Action click(String... ids) {
        Action result = Action.NONE;
        for (String id : ids) {
            panel.draw(this, width, height, 0, 0, 100);
            boolean found = false;
            for (Object hit : (List<?>) get(panel, "hits")) {
                if (!id.equals(get(hit, "id"))) continue;
                result = panel.press((int) get(hit, "x") + 1, (int) get(hit, "y") + 1, 0, 100);
                panel.release();
                found = true;
                break;
            }
            assertTrue(found, id);
        }
        return result;
    }

    private void name(String action, String name) {
        click(action);
        name.codePoints().forEach(cp -> assertTrue(panel.type(cp)));
        click("project_confirm");
    }

    @Test void savingAndApplyingAreIndependentEvenAfterReopeningAndUsingOldCommands() throws Exception {
        click("hold+", "projects");
        name("project_save", "江畔");
        String first = panel.draft().projectId();
        assertEquals(3050, library.open(first).doc.project.timing().holdMs());
        assertNull(active.getTitleProject());
        assertEquals(Action.APPLY, click("project_back", "apply"));
        panel.mergeInto(active);
        Path config = dir.resolve("config.json");
        assertTrue(FileManager.writeConfigData(config, active));
        active = FileManager.readConfigData(config);
        assertEquals(first, active.getTitleProjectId());
        assertEquals("minecraft", active.getTitleFontId());
        open();
        click("hold+", "projects", "project_save");
        assertEquals(3100, library.open(first).doc.project.timing().holdMs());
        assertEquals(3050, active.getTitleProject().timing().holdMs());
        assertEquals(Action.CANCEL, click("project_back", "cancel"));
        active.setSoundLevel(.12f);
        active.setTitleSize("small");
        open();
        assertEquals(.12f, panel.draft().volume());
        assertEquals("small", panel.draft().titleSize());
        click("projects", "project_open");
        assertEquals(.42f, panel.draft().volume());
        assertEquals("custom:1.25", panel.draft().titleSize());
        panel.mergeInto(active);
        assertEquals(17, active.getFrequency());
        assertEquals("full", active.getTitleStyle());
        assertEquals("test:musicbox", active.getSoundEvent());
        assertEquals(1.45f, active.getSoundPitch());
        assertEquals("large", active.getSubtitleSize());
    }

    @Test void copyRenameSaveAsAndSwitchKeepDistinctSnapshotsAndClearHistory() throws Exception {
        width = 320;
        height = 180;
        click("projects");
        name("project_new", "乙");
        assertEquals("medium", panel.draft().titleSize());
        click("hold+", "projects", "project_save", "project_confirm");
        String first = panel.draft().projectId();
        name("project_copy", "A");
        name("project_rename", "B");
        assertEquals(first, panel.draft().projectId());
        click("project_open");
        assertFalse(panel.canUndo());
        String second = panel.draft().projectId();
        assertNotEquals(first, second);
        assertEquals("B", library.open(second).doc.name);
        click("hold+", "projects");
        name("project_save_as", "C");
        String third = panel.draft().projectId();
        assertEquals(3100, library.open(third).doc.project.timing().holdMs());
        assertEquals(3050, library.open(second).doc.project.timing().holdMs());
        click("project_next", "project_open");
        assertEquals(first, panel.draft().projectId());
        click("projects", "project_prev", "project_open");
        assertEquals(third, panel.draft().projectId());
        click("projects", "project_defaults");
        panel.mergeInto(active);
        assertNull(active.getTitleProject());
        assertEquals(1, active.getSoundLevel());
        assertEquals("none", active.getSoundEvent());
        assertEquals(17, active.getFrequency());
    }

    @Test void escapeCancelFailedImportAndPendingSwitchProtectTheWholeDraft() throws Exception {
        click("hold+");
        assertTrue(panel.key(256, 100));
        click("project_back");
        assertEquals(3050, panel.draft().timing().holdMs());
        assertTrue(panel.key(90, 100, true, false));
        assertEquals(Action.CANCEL, click("cancel"));
        click("hold+", "projects", "project_new", "project_save");
        name("project_name", "保存后新建");
        name("project_name", "第二份");
        assertEquals(3000, panel.draft().timing().holdMs());
        library.refresh();
        assertEquals(1, library.entries.size());
        assertEquals("保存后新建", library.entries.get(0).name);
        click("hold+", "hold+");
        Path broken = Files.writeString(dir.resolve("bad.areahints"), "not a package");
        panel.importFiles(List.of(broken));
        click("project_discard", "project_back");
        assertEquals(3100, panel.draft().timing().holdMs());
        click("projects", "project_open", "project_back");
        assertEquals(3100, panel.draft().timing().holdMs());
        click("projects", "project_open", "project_discard");
        assertEquals(3050, panel.draft().timing().holdMs());
        click("hold+");
        assertEquals(Action.CANCEL, click("cancel", "project_discard"));
        assertNull(active.getTitleProject());
    }

    @Test void conflictsBadNamesAndFailedWritesDoNotAlterExistingFiles() throws Exception {
        for (String name : List.of("", " / ", ".", "..", "C:\\x", "aux", "one.", "a".repeat(81)))
            assertFalse(TitleDocument.validName(name), name);
        assertThrows(IOException.class, () -> library.open("../config"));
        TitleDocument doc = new TitleDocument("Pine", panel.draft());
        TitleLibrary.Saved first = library.save(doc, null);
        doc.name = "PINE";
        assertThrows(IOException.class, () -> library.save(doc, null));
        TitleLibrary.Saved second = library.save(doc, first);
        doc.name = "changed";
        assertThrows(IOException.class, () -> library.save(doc, first));
        assertEquals("PINE", library.open(second.id).doc.name);
        Path path = dir.resolve("title-projects").resolve(second.id + ".json");
        Files.writeString(path, "{\"schema\":999}");
        library.refresh();
        assertEquals(1, library.unreadable);
        assertThrows(IOException.class, () -> library.save(doc, second));
        assertEquals("{\"schema\":999}", Files.readString(path));
        assertEquals("changed", library.save(doc, null).doc.name);
    }

    @Test void nameCollisionAndUnsavedExitCanBeResolvedWithoutLosingEitherVersion() throws Exception {
        click("projects");
        name("project_save", "Pine");
        click("project_back", "hold+", "cancel", "project_save");
        assertEquals(3050, library.open(panel.draft().projectId()).doc.project.timing().holdMs());
        open();
        click("projects");
        name("project_save", "PINE");
        name("project_name", "Pine 2");
        click("project_back", "hold+", "cancel");
        assertEquals(Action.CANCEL, click("project_save"));
        library.refresh();
        assertEquals(2, library.entries.size());
        assertNull(active.getTitleProject());
    }

    private Path image() throws IOException {
        // 各加载器的测试工作目录不同，在临时目录中生成同名源图，保持它与素材库分离。
        Path png = dir.resolve("icon.png");
        assertTrue(ImageIO.write(new BufferedImage(2, 3, BufferedImage.TYPE_INT_ARGB), "png", png.toFile()));
        return png;
    }

    @Test void linkingTheSameBasenameLeavesTheActiveMissingReferenceUntouchedUntilApply() throws Exception {
        Path png = image();
        String id = png.getFileName().toString();
        active.setTitleImages(List.of(id));
        open();
        panel.key(262, 100);
        long head = ((PreviewTransport) get(panel, "transport")).position();
        click("projects", "project_export");
        panel.importFiles(List.of(png));
        String linked = panel.draft().images.get(0);
        assertNotEquals(id, linked);
        assertTrue(media.available(linked));
        assertFalse(media.available(active.getTitleImages().get(0)));
        assertEquals(head, ((PreviewTransport) get(panel, "transport")).position());
        click("project_back", "project_back");
        panel.key(90, 100, true, false);
        assertEquals(List.of(id), panel.draft().images);
        assertFalse(media.available(id));
        assertEquals(Action.CANCEL, click("cancel"));
    }

    @Test void shareReviewAndMissingImageRelinkAreUndoableAndKeepTheOriginal() throws Exception {
        Path png = image();
        String id = media.add(png);
        panel.draft().images.add(id);
        click("projects");
        name("project_save", "Print");
        click("project_export", "project_toggle", "project_confirm", "project_back");
        Path share = dir.resolve("title-exports/Print.areahints");
        assertTrue(Files.isRegularFile(share));
        panel.importFiles(List.of(share));
        String missing = panel.draft().images.get(0);
        assertNotEquals(id, missing);
        assertFalse(media.available(missing));
        panel.importFiles(List.of(png));
        assertEquals(List.of(id), panel.draft().images);
        click("project_back", "project_back");
        panel.key(90, 100, true, false);
        assertEquals(List.of(missing), panel.draft().images);
        panel.key(89, 100, true, false);
        panel.mergeInto(active);
        Path config = dir.resolve("config.json");
        assertTrue(FileManager.writeConfigData(config, active));
        ConfigData applied = FileManager.readConfigData(config);
        assertEquals(List.of(id), applied.getTitleImages());
        assertEquals("Print 2", new TitleDraft(applied).projectName());
        click("projects", "project_save", "project_confirm");
        assertEquals("Print 2", library.open(panel.draft().projectId()).doc.name);
        assertEquals("Print-2.areahints", library.export(new TitleDocument("Print", panel.draft()), Set.of()).getFileName().toString());
    }

    @Test void unknownOrMalformedFieldsAreNeverSilentlyDropped() {
        TitleDocument doc = new TitleDocument("分享", panel.draft());
        for (String field : List.of("schema", "soundEvent", "font", "titleSize", "volume", "pitch", "legacy")) {
            JsonObject data = doc.json();
            data.addProperty(field, "../other");
            assertThrows(IOException.class, () -> TitleDocument.read(data), field);
        }
        JsonObject data = doc.json();
        data.getAsJsonObject("project").addProperty("version", 8);
        assertThrows(IOException.class, () -> TitleDocument.read(data));
        JsonObject extra = doc.json();
        extra.getAsJsonObject("project").addProperty("unknown", true);
        assertThrows(IOException.class, () -> TitleDocument.read(extra));
    }
}
