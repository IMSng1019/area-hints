package areahint.titleeditor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** 用面板真实焦点和按键验证编辑中的选择、撤销与快捷键隔离。 */
class TitleInputTest extends TitleControls {
    private void type(String text) { text.codePoints().forEach(cp -> assertTrue(panel.type(cp))); }

    @Test void escapeCancelsQuickNumberBeforeItCanCloseTheEditor(@TempDir Path dir) {
        panel.projects(dir, () -> {});
        click("hold");
        type("140");
        assertEquals(7000, panel.draft().timing().holdMs());
        assertTrue(panel.key(256, ++now));
        assertEquals(3000, panel.draft().timing().holdMs());
        assertFalse(panel.canUndo());
        click("hold+");
        assertEquals(3050, panel.draft().timing().holdMs());
    }

    @Test void caretAndSelectionEditNumbersWithoutSeekingOrStartingPlayback() {
        click("hold");
        long before = panel.workspace.transport.position();
        assertTrue(panel.key(268, ++now));
        assertTrue(panel.key(262, ++now, false, true));
        type("8");
        assertEquals(4000, panel.draft().timing().holdMs());
        panel.key(32, ++now);
        assertFalse(panel.workspace.transport.playing());
        panel.key(256, ++now);
        assertEquals(before, panel.workspace.transport.position());
        assertEquals(3000, panel.draft().timing().holdMs());
    }

    @Test void fixedTextUsesWholeCodePointsAndLocalUndoBeforeCommittingOneStep() {
        click("tab_layers");
        TitleProject.Layer row = panel.draft().style().layers.get(0);
        row.source = TitleProject.Source.TEXT;
        row.text = "东🌉港";
        click("fixed");
        assertTrue(panel.key(269, ++now));
        assertTrue(panel.key(263, ++now));
        assertTrue(panel.key(259, ++now));
        assertEquals("东港", row.text);
        type("沙");
        assertEquals("东沙港", row.text);
        assertTrue(panel.key(90, ++now, true, false));
        assertEquals("东港", row.text);
        assertTrue(panel.key(89, ++now, true, false));
        assertEquals("东沙港", row.text);
        assertTrue(panel.key(65, ++now, true, false));
        type("渡口");
        assertTrue(panel.key(257, ++now));
        assertEquals("渡口", row.text);
        panel.key(90, ++now, true, false);
        assertEquals("东🌉港", panel.draft().style().layers.get(0).text);
        assertFalse(panel.canUndo());
    }

    @Test void clipboardAndMouseSelectionKeepOtherLayersAndFullUnicodeIntact() {
        String[] clipboard = {"湖畔🌁\r\n小径"};
        panel.clipboard(() -> clipboard[0], text -> clipboard[0] = text);
        click("tab_layers");
        var row = panel.draft().style().layers.get(0);
        row.source = TitleProject.Source.TEXT;
        click("fixed");
        assertTrue(panel.key(86, ++now, true, false));
        assertEquals("湖畔🌁\n小径", row.text);
        panel.key(268, ++now);
        panel.key(262, ++now, false, true);
        panel.key(262, ++now, false, true);
        assertTrue(panel.key(88, ++now, true, false));
        assertEquals("湖畔", clipboard[0]);
        assertEquals("🌁\n小径", row.text);
        panel.key(65, ++now, true, false);
        "归来🌉".chars().forEach(cp -> assertTrue(panel.type(cp)));
        int[] position = point("fixed");
        Object field = ((java.util.List<?>) get(panel, "hits")).stream().filter(hit -> get(hit, "id").equals("fixed")).findFirst().orElseThrow();
        panel.press((int) get(field, "x") + 3, position[1], 0, ++now);
        panel.drag(position[0] + 19, position[1]);
        panel.release();
        panel.key(67, ++now, true, false);
        assertEquals("归来🌉", clipboard[0]);
        panel.key(256, ++now);
        assertEquals("", row.text);
    }

    @Test void tooLongPasteAndUnavailableClipboardLeaveTextSelectedAndIntact() {
        panel.clipboard(() -> "987654321", value -> { throw new IllegalStateException(); });
        click("hold");
        panel.key(86, ++now, true, false);
        panel.key(88, ++now, true, false);
        assertEquals(3000, panel.draft().timing().holdMs());
        type("35");
        panel.key(257, ++now);
        assertEquals(1750, panel.draft().timing().holdMs());
        click("reset", "hold");
        type("99");
        panel.key(256, ++now);
        assertTrue(panel.draft().legacy());
    }

    @Test void projectNameSupportsCursorEditsWithoutTriggeringWorkspaceShortcuts(@TempDir Path dir) {
        panel.projects(dir, () -> {});
        click("projects", "project_new");
        type("云乡");
        panel.key(263, ++now);
        type("水");
        panel.key(257, ++now);
        assertEquals("云水乡", panel.projectHeading().replace("* ", ""));
    }
}
