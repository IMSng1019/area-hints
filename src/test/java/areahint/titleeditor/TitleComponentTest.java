package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleFormat.Anchor;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 组件库的多组引用必须在每份副本内部解析，不能被相邻组抢走。 */
class TitleComponentTest implements TitleEditorPanel.Canvas {
    private final TitleEditorPanel panel = new TitleEditorPanel(new ConfigData(), "Minecraft", false,
            key -> key.substring(key.lastIndexOf('.') + 1));
    private final Map<String, int[]> buttons = new HashMap<>();
    private final Map<Layer, TitleLayout.Bounds> boxes = new HashMap<>();
    private int left, top, width, height;
    private long now;

    @Override public void box(int l, int t, int r, int b, int color) {}
    @Override public void text(String s, int x, int y, int color) { buttons.put(s, new int[]{x, y}); }
    @Override public int width(String s) { return s.length() * 4; }
    @Override public void preview(int x, int y, int w, int h, String a, String b, TitleTiming.Frame frame, long ms) {
        left = x;
        top = y;
        width = w;
        height = h;
        boxes.clear();
        TitleLayout.draw(panel.frames(ms), 840, 480, 2, 1.5f, 9, new TitleLayout.Painter() {
            @Override public List<String> wrap(String s, int width, float scale) { return List.of(s); }
            @Override public float width(String s) { return 9 * s.length(); }
            @Override public void line(List<TitleContext.Part> parts, float x, float y, float scale, float opacity, long ms) {}
            @Override public void decoration(float x, float y, float width, float alpha) {}
        }, bounds -> {
            boxes.put(bounds.layer, bounds);
            panel.bounds(bounds);
        });
    }

    private void click(String... names) {
        for (String name : names) {
            buttons.clear();
            panel.draw(this, 840, 480, 0, 0, ++now);
            int[] pos = buttons.get(name);
            assertNotNull(pos, () -> name + " / " + buttons.keySet());
            panel.press(pos[0], pos[1], 0, now);
            panel.release();
        }
    }

    private List<Layer> rows() { return panel.draft().style().layers; }

    private static Layer ornament(String text, int group) {
        Layer layer = new Layer(Source.TEXT);
        layer.floating = true;
        layer.text = text;
        layer.group = group;
        layer.format.anchor = Anchor.GROUP;
        return layer;
    }

    private void save() {
        Layer main = new Layer(Source.CURRENT), sub = new Layer(Source.SUBTITLE);
        main.group = 1;
        sub.group = Integer.MAX_VALUE;
        main.floating = sub.floating = true;
        Layer direct = ornament("·", 0);
        direct.format.anchor = Anchor.LAYER;
        direct.format.relative = sub;
        rows().clear();
        rows().addAll(List.of(main, ornament("甲", main.group), sub, ornament("乙", sub.group), direct));
        click("create", "component");
        assertTrue(panel.key(65, ++now, true, false));
        click("+ save · component");
    }

    private static void links(List<Layer> layers, int offset, boolean grouped) {
        for (int i : new int[]{offset, offset + 2}) {
            Layer parent = layers.get(i), child = layers.get(i + 1);
            assertSame(parent, TitleFormat.parent(layers, child));
            assertEquals(grouped ? Anchor.GROUP : Anchor.LAYER, child.format.anchor);
            assertEquals(parent.group, child.group);
            assertEquals(grouped, parent.group > 0);
        }
        Layer direct = layers.get(offset + 4);
        assertEquals(0, direct.group);
        assertSame(layers.get(offset + 2), direct.format.relative);
    }

    private void checkInstances(int count) {
        assertEquals(5 * count, rows().size());
        Set<Integer> groups = new HashSet<>();
        for (int i = 0; i < count; i++) {
            links(rows(), i * 5, true);
            assertTrue(groups.add(rows().get(i * 5).group));
            assertTrue(groups.add(rows().get(i * 5 + 2).group));
        }
        links(panel.draft().project().components.get(0), 0, true);
    }

    private void preview(String sub, String expected) {
        TitleContext context = TitleContext.create("A", "主世界", null, "simple",
                new TitleContext.Node("桥", 1, null, null, null, sub, null), n -> null);
        TitleSequence hud = new TitleSequence();
        hud.trigger(panel.draft().project(), context, TitleProject.Visit.FIRST, 1000);
        for (TitleSequence.Frame frame : List.of(TitleSequence.preview(panel.draft().style(), context, 800).get(0),
                hud.frames(1800).get(0))) {
            StringBuilder visible = new StringBuilder();
            for (TitleSequence.Row row : frame.rows) {
                assertFalse(row.poses.isEmpty());
                visible.append(row.parts.get(0).text);
            }
            assertEquals(expected, visible.toString());
        }
    }

    @Test void insertingTwiceAndDuplicatingKeepsEachOriginalGroupAndDirectTarget(@TempDir Path dir) throws Exception {
        save();
        click("insert", "insert");
        checkInstances(3);
        preview("渡", "桥甲渡乙·".repeat(3));
        preview(null, "桥甲".repeat(3));
        assertTrue(panel.key(68, ++now, true, false));
        checkInstances(4);
        // 复制时只对根层加偏移，不能让附属层多移动一次。
        for (int i = 0; i < 5; i++) assertEquals(i == 0 || i == 2 ? 8 : 0, rows().get(15 + i).x);
        click("undo");
        checkInstances(3);
        click("redo");
        checkInstances(4);
        Collections.swap(rows(), 6, 13);
        assertSame(rows().get(12), TitleFormat.parent(rows(), rows().get(6)));
        assertSame(rows().get(5), TitleFormat.parent(rows(), rows().get(13)));
        Path file = dir.resolve("groups.areahints");
        TitleArchive.write(file, new TitleDocument("两组", panel.draft()), new TitleMedia(dir, null), Collections.emptySet());
        TitleDocument doc = TitleArchive.read(file, new TitleMedia(dir.resolve("receiver"), null));
        panel.load(new TitleDraft(doc, ""));
        click("create", "component", "insert");
        links(rows(), 20, true);
        assertSame(rows().get(12), TitleFormat.parent(rows(), rows().get(6)));
        assertSame(rows().get(5), TitleFormat.parent(rows(), rows().get(13)));
        preview(null, "桥甲桥桥甲甲桥甲桥甲");
    }

    @Test void ungroupPreservesLayoutAsDirectLinksAndUndoRestoresTheGroups() {
        save();
        click("insert", "ungroup");
        links(rows(), 0, true);
        links(rows(), 5, false);
        preview(null, "桥甲桥甲");
        click("undo");
        checkInstances(2);
    }

    @Test void reorderingBothOrnamentsBeforeTheirParentsAndRegroupingDoesNotCreateANewParent() {
        save();
        click("insert");
        Collections.swap(rows(), 5, 6);
        Collections.swap(rows(), 7, 8);
        Collections.swap(rows(), 6, 7);
        assertSame(rows().get(7), TitleFormat.parent(rows(), rows().get(5)));
        assertSame(rows().get(8), TitleFormat.parent(rows(), rows().get(6)));
        assertTrue(panel.key(71, ++now, true, false));
        assertSame(rows().get(7), TitleFormat.parent(rows(), rows().get(5)));
        assertSame(rows().get(8), TitleFormat.parent(rows(), rows().get(6)));
        preview(null, "桥甲甲桥");
    }

    @Test void draggingAnOrnamentMovesOnlyItsOwnGroupAndOffsetsItOnce() {
        save();
        click("insert");
        panel.workspace.select(null, false);
        panel.workspace.canvas.guides = false;
        Layer ornament = rows().get(8);
        ornament.x = 180;
        ornament.y = 110;
        panel.draw(this, 840, 480, 0, 0, ++now);
        TitleLayout.Bounds before = boxes.get(ornament);
        assertNotNull(before);
        int x = left + Math.round((before.left + before.right) * width / 1680f);
        int y = top + Math.round((before.top + before.bottom) * height / 960f);
        panel.press(x, y, 0, now);
        panel.drag(x + 30, y);
        panel.release();
        int dx = Math.round(30f * 840 / width);
        assertEquals(Set.of(rows().get(7), rows().get(8)), panel.workspace.selected);
        assertEquals(dx, rows().get(7).x);
        assertEquals(180, ornament.x);
        assertEquals(0, rows().get(2).x);
        assertEquals(0, rows().get(5).x);
        panel.draw(this, 840, 480, 0, 0, ++now);
        assertEquals(before.left + dx, boxes.get(ornament).left, .01);
    }

    @Test void aPlainComponentStillInsertsAsOneMovableGroup() {
        click("create", "component");
        assertTrue(panel.key(65, ++now, true, false));
        click("+ save · component", "insert", "insert");
        assertEquals(6, rows().size());
        assertTrue(rows().get(2).group > 0);
        assertEquals(rows().get(2).group, rows().get(3).group);
        assertEquals(rows().get(4).group, rows().get(5).group);
        assertNotEquals(rows().get(2).group, rows().get(4).group);
    }

    @Test void aPartialCopyWithoutTheOriginalParentCannotAdoptAnotherGroupMember() {
        save();
        Layer direct = rows().get(4);
        panel.workspace.select(direct, false);
        assertTrue(panel.key(68, ++now, true, false));
        assertEquals(6, rows().size());
        assertEquals(Anchor.FLOW, rows().get(5).format.anchor);
        assertNull(rows().get(5).format.relative);
        assertSame(rows().get(2), direct.format.relative);
        rows().get(2).locked = true;
        direct.group = rows().get(2).group;
        assertTrue(panel.key(65, ++now, true, false));
        click("+ save · component", "insert");
        List<Layer> template = panel.draft().project().components.get(1);
        assertEquals(Anchor.FLOW, template.get(2).format.anchor);
        assertNull(TitleFormat.parent(rows(), rows().get(8)));
        assertSame(rows().get(2), TitleFormat.parent(rows(), rows().get(3)));
    }

    @Test void circularComponentDoesNotChangeTheDraftOrSelection() {
        save();
        List<Layer> template = panel.draft().project().components.get(0);
        template.get(0).format.anchor = Anchor.LAYER;
        template.get(0).format.relative = template.get(1);
        assertNull(TitleProject.read(panel.draft().project().toJson()));
        int[] before = panel.workspace.selection();
        panel.workspace.insert(template, true);
        assertEquals(5, rows().size());
        assertArrayEquals(before, panel.workspace.selection());
    }
}
