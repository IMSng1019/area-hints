package areahint.titleeditor;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class TitleGuideTest extends TitleControls {
    private final List<String> labels = new ArrayList<>();

    @Override public void text(String s, int x, int y, int color) {
        super.text(s, x, y, color);
        labels.add(s);
    }

    @Test void helpOpensOnTimelineGesturesAfterUsingAClipOrKey() {
        click("tab_create", "lane_0");
        assertTrue(panel.key(290, ++now));
        labels.clear();
        point("help_close");
        assertTrue(labels.contains("timeline_menu"));
        assertTrue(labels.contains("razor_hint"));
        assertTrue(labels.contains("clip_pick"));
        assertTrue(labels.contains("clip_copy_drag"));
        click("help_close", "view_keys");
        assertTrue(panel.key(290, ++now));
        labels.clear();
        point("help_close");
        assertTrue(labels.contains("timeline_menu"));
    }

    @Test void helpIsContextualScrollableAndDoesNotPassCommandsOrWheelThrough(@TempDir Path dir) {
        panel.projects(dir, () -> {});
        for (int[] size : new int[][]{{320,180},{427,240},{720,450}}) {
            width = size[0];
            height = size[1];
            click("tab_create", "shortcuts");
            labels.clear();
            int[] next = point("help_next");
            assertTrue(labels.contains("Ctrl + ↔") || labels.stream().anyMatch(text -> text.contains("Ctrl")));
            long before = panel.workspace.transport.position();
            assertTrue(panel.key(261, ++now));
            assertTrue(panel.key(32, ++now));
            assertTrue(panel.scroll(next[0], next[1], -1, false, false));
            click("help_tracks", "help_paint", "help_color", "help_quick");
            assertEquals(before, panel.workspace.transport.position());
            assertFalse(panel.workspace.transport.playing());
            assertEquals(2, panel.draft().style().layers.size());
            assertEquals(1, panel.zoom());
            assertTrue(panel.key(256, ++now));
            click("tab_paint", "art_new");
            assertTrue(panel.key(290, ++now));
            labels.clear();
            click("help_close");
            assertTrue(labels.stream().anyMatch(text -> text.contains("B /")));
            click("art_cancel");
            assertFalse(panel.canUndo());
        }
    }

    @Test void compactWorkspaceKeepsCommonTabNamesReadableWithoutAnEllipsis(@TempDir Path dir) {
        panel.projects(dir, () -> {});
        width = 427; height = 240;
        click("tab_create");
        labels.clear();
        point("tab_paint");
        for (String id : List.of("quick", "rules", "layers", "create", "audio", "paint"))
            assertTrue(labels.contains(id), id + " " + labels);
        click("projects", "project_back", "tab_create");
    }

    @Test void drawerHasDirectNavigationAndEscapeClosesOnlyTheMenu() {
        width = 320; height = 180;
        click("tab_create", "properties", "prop_page", "jump_appearance");
        assertEquals(TitleInspector.APPEARANCE, panel.workspace.inspector.page);
        click("prop_page");
        assertTrue(panel.key(256, ++now));
        point("swatch_gradient");
        assertFalse(panel.canUndo());
    }

    @Test void dragFieldsApplyAnExactBoundedStepAndEscapeAndUndoStayLocal() {
        width = 720; height = 450;
        click("tab_create");
        int[] x = point("prop_x");
        panel.press(x[0], x[1], 0, ++now);
        panel.drag(x[0] + 10, x[1]);
        panel.drag(x[0] + 20, x[1]);
        panel.release();
        assertEquals(10, panel.workspace.layer().x);
        assertFalse(panel.workspace.studio.editing());
        click("undo");
        assertEquals(0, panel.workspace.layer().x);
        assertFalse(panel.canUndo());
        int[] scale = point("prop_scale");
        panel.press(scale[0], scale[1], 0, ++now);
        panel.drag(scale[0] + 20, scale[1]);
        assertEquals(1.1f, panel.workspace.layer().scale);
        assertTrue(panel.key(256, ++now));
        panel.release();
        assertEquals(1, panel.workspace.layer().scale);
        assertFalse(panel.canUndo());
        click("prop_opacity");
        assertTrue(panel.key(265, ++now));
        assertEquals(1, panel.workspace.layer().opacity);
        assertTrue(panel.key(264, ++now, false, true));
        assertEquals(.9f, panel.workspace.layer().opacity);
        panel.key(257, ++now);
        click("undo");
        assertEquals(1, panel.workspace.layer().opacity);
    }

    @Test void colorDialogTakesPriorityOverCanvasAndWheelAdjustsOnlyTheHoveredChannel() {
        click("tab_create");
        panel.workspace.showProperties(TitleInspector.CONTENT);
        click("swatch_color");
        int[] red = point("picker_r");
        panel.scroll(red[0], red[1], -1, false, true);
        assertEquals("#F5FFFF", panel.workspace.layer().color);
        assertEquals(1, panel.zoom());
        panel.key(256, ++now);
        assertNull(panel.workspace.layer().color);
        assertFalse(panel.canUndo());
    }
}
