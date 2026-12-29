package areahint.titleeditor;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

/** 工程查找、切换和原地保存必须区分列表选中项、当前草稿和游戏生效快照。 */
class TitleProjectNavigationTest extends TitleControls {
    @TempDir Path dir;
    private TitleLibrary library;
    private final List<String> labels = new ArrayList<>();

    @BeforeEach void init() throws Exception {
        panel.projects(dir, () -> {});
        library = new TitleLibrary(dir, new TitleMedia(dir, null));
        for (String name : List.of("A", "B", "C", "Estuary Dusk", "Estuary Dawn", "山口", "港口")) {
            library.save(new TitleDocument(name, panel.draft()), null);
        }
        width = 320;
        height = 180;
    }

    @Override public void text(String s, int x, int y, int color) {
        super.text(s, x, y, color);
        labels.add(s);
    }

    private void ctrl(int key) { assertTrue(panel.key(key, ++now, true, false)); }
    private void key(int key) { assertTrue(panel.key(key, ++now)); }
    private void type(String value) { value.codePoints().forEach(cp -> assertTrue(panel.type(cp))); }
    private void saved() {
        click("projects", "project_save");
        type("北岸");
        click("project_confirm", "project_back");
    }

    @Test void filterResultsByNameAndOpenWithArrowsAndEnter() {
        ctrl(79);
        type("ESTUARY");
        point("project_row_0");
        key(264);
        key(257);
        assertEquals("Estuary Dusk", panel.projectHeading());
        assertFalse(panel.canUndo());
        ctrl(79);
        type("港");
        click("project_open");
        assertEquals("港口", panel.projectHeading());
    }

    @Test void emptySearchCannotOpenAnUnrelatedProjectAndEscapeFirstResetsTheList() {
        click("hold+", "projects", "project_search");
        type("未知");
        key(257);
        point("project_search_clear");
        assertThrows(AssertionError.class, () -> point("project_open"));
        key(256);
        point("project_open");
        key(256);
        point("hold");
        assertTrue(panel.canUndo());
        assertEquals(3050, panel.draft().timing().holdMs());
    }

    @Test void filteredOperationsUseStableProjectIdsEvenWhenSavingBeforeSwitching() throws Exception {
        saved();
        String old = panel.draft().projectId();
        click("hold+", "projects");
        ctrl(70);
        type("山口");
        key(257);
        click("project_save");
        assertEquals(3050, library.open(old).doc.project.timing().holdMs());
        assertEquals("山口", panel.projectHeading());
        assertEquals(3000, panel.draft().timing().holdMs());
        click("projects", "project_search");
        type("港口");
        click("project_rename");
        type("南岸");
        click("project_confirm", "project_open");
        assertEquals("南岸", panel.projectHeading());
    }

    @Test void ctrlNSharesTheUnsavedGuardAndCancellingKeepsTheDraft() {
        click("hold+");
        ctrl(78);
        click("project_back");
        assertEquals(3050, panel.draft().timing().holdMs());
        ctrl(78);
        click("project_discard");
        type("北风");
        key(257);
        assertEquals("* 北风", panel.projectHeading());
        assertEquals(3000, panel.draft().timing().holdMs());
    }

    @Test void quickSaveKeepsPlaybackSelectionUndoAndTheActivePage() throws Exception {
        width = 720;
        height = 450;
        saved();
        String id = panel.draft().projectId();
        click("tab_create", "track_1");
        enter("prop_x", "16");
        enter("seek", "23");
        click("play");
        ctrl(83);
        labels.clear();
        point("prop_x");
        assertTrue(labels.stream().anyMatch(s -> s.contains("saved")), labels.toString());
        assertTrue(panel.workspace.transport.playing());
        assertEquals(1, panel.workspace.index());
        assertEquals(16, library.open(id).doc.project.styles.get(0).layers.get(1).x);
        assertFalse(panel.projectHeading().startsWith("*"));
        ctrl(90);
        assertTrue(panel.projectHeading().startsWith("*"));
        assertEquals(0, panel.workspace.layer().x);
        click("save_project");
        point("prop_x");
        assertEquals(0, library.open(id).doc.project.styles.get(0).layers.get(1).x);
    }

    @Test void quickSaveNeverOverwritesANewerDiskCopyAndStillOffersSaveAs() throws Exception {
        saved();
        String id = panel.draft().projectId();
        var latest = library.open(id);
        latest.doc.name = "外部修改";
        library.save(latest.doc, latest);
        click("hold+");
        ctrl(83);
        labels.clear();
        point("project_save_as");
        assertTrue(labels.contains("project_write_error"));
        assertEquals("外部修改", library.open(id).doc.name);
        assertEquals(3050, panel.draft().timing().holdMs());
        click("project_save_as");
        type("副本");
        click("project_confirm", "project_back");
        assertEquals("副本", panel.projectHeading());
        assertNotEquals(id, panel.draft().projectId());
    }
}
