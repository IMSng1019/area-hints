package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleProject.Layer;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 使用真实排版得到命中框，再按缩放后的界面坐标点击，不给画布注入预期选择。 */
class TitleWorkspaceTest implements TitleEditorPanel.Canvas {
    private final ConfigData config = new ConfigData();
    private final Map<String, int[]> labels = new HashMap<>();
    private TitleEditorPanel panel = open();
    private int width = 840, height = 480, left, top, w, h;
    private long time;
    private final Map<Layer, TitleLayout.Bounds> bounds = new HashMap<>();

    private TitleEditorPanel open() {
        return new TitleEditorPanel(config, "Minecraft", false, key -> key.substring(key.lastIndexOf('.') + 1));
    }

    @Override public void box(int l, int t, int r, int b, int color) {
        assertTrue(l >= 0 && t >= 0 && r <= width && b <= height && r > l && b > t);
    }
    @Override public void text(String text, int x, int y, int color) {
        assertTrue(x >= 0 && y >= 0 && x + width(text) <= width && y + 8 <= height, text);
        labels.put(text, new int[]{x, y});
    }
    @Override public int width(String text) { return 3 * text.length(); }
    @Override public void preview(int x, int y, int w, int h, String main, String sub, TitleTiming.Frame frame, long ms) {
        left = x;
        top = y;
        this.w = w;
        this.h = h;
        assertTrue(w > 0 && h > 0);
        TitleLayout.draw(panel.frames(ms), width, height, 2, 1.5f, 10, new TitleLayout.Painter() {
            @Override public float width(String text) { return 9 * text.length(); }
            @Override public List<String> wrap(String text, int room, float scale) { return List.of(text.split("\n")); }
            @Override public void line(List<TitleContext.Part> p, float x, float y, float scale, float a, long ms) {}
            @Override public void decoration(float x, float y, float length, float alpha) {}
        }, b -> {
            bounds.put(b.layer, b);
            panel.bounds(b);
        });
    }

    private void draw() {
        labels.clear();
        bounds.clear();
        panel.draw(this, width, height, 0, 0, ++time);
    }

    private void click(String text) {
        draw();
        int[] pos = labels.get(text);
        assertNotNull(pos, () -> text + " / " + labels.keySet());
        panel.press(pos[0], pos[1], 0, time);
        panel.release();
    }

    private void enter(String label, String text) {
        click(label);
        text.codePoints().forEach(cp -> assertTrue(panel.type(cp)));
        assertTrue(panel.key(257, time));
    }

    private int x(float x) { return left + Math.round(w * x / width); }
    private int y(float y) { return top + Math.round(h * y / height); }

    private void drag(int x, int y, int dx, int dy) {
        panel.press(x, y, 0, time);
        panel.drag(x + dx / 2, y + dy / 2);
        draw();
        panel.drag(x + dx, y + dy);
        panel.release();
    }

    private Layer layer(int i) { return panel.draft().style().layers.get(i); }

    private void move(int i, int dx, int dy) {
        draw();
        TitleLayout.Bounds b = bounds.get(layer(i));
        drag(x((b.left + b.right) / 2), y((b.top + b.bottom) / 2), dx, dy);
    }

    @Test void arrowsNudgeOnlyCanvasSelectionAndPageKeysStepWithoutMovingObjects() {
        click("create");
        move(0, 0, 0);
        long at = panel.workspace.transport.position();
        assertTrue(panel.key(262, time));
        assertTrue(panel.key(265, time, false, true));
        assertEquals(1, layer(0).x);
        assertEquals(-10, layer(0).y);
        assertEquals(at, panel.workspace.transport.position());
        panel.key(267, time);
        assertEquals(at + 50, panel.workspace.transport.position());
        click("undo");
        assertEquals(0, layer(0).y);
        assertEquals(1, layer(0).x);
        click("undo");
        assertFalse(panel.canUndo());
    }

    @Test void draggingThenEscapeRollsBackWithoutClosingOrConsumingRedo() {
        click("create");
        move(0, 20, 20);
        click("undo");
        draw();
        var b = bounds.get(layer(0));
        int mx = x((b.left + b.right) / 2), my = y((b.top + b.bottom) / 2);
        panel.press(mx, my, 0, time);
        panel.drag(mx + 23, my + 38);
        assertNotEquals(0, layer(0).x);
        assertTrue(panel.key(256, ++time));
        panel.release();
        assertEquals(0, layer(0).x);
        assertEquals(0, layer(0).y);
        assertFalse(panel.canUndo());
        assertTrue(panel.canRedo());
    }

    @Test void rightClickTargetsTheObjectEvenWithKeyframesOpenAndDeleteDoesNotRemoveAKeyInstead() {
        click("create");
        panel.workspace.keyframe(Property.X);
        draw();
        var b = bounds.get(layer(1));
        panel.press(x((b.left + b.right) / 2), y((b.top + b.bottom) / 2), 1, time);
        panel.release();
        assertSame(layer(1), panel.workspace.layer());
        assertEquals(TitleInspector.CONTENT, panel.workspace.inspector.page);
        panel.key(261, time);
        assertEquals(1, panel.draft().style().layers.size());
        assertEquals(1, layer(0).clips.get(0).animation.keys(Property.X).size());
    }

    @Test void shiftConstrainsMovementAndCtrlDragDuplicatesWithOneUndo() {
        click("create");
        draw();
        var box = bounds.get(layer(0));
        int mx = x((box.left + box.right) / 2), my = y((box.top + box.bottom) / 2);
        panel.press(mx, my, 0, ++time, true, true, false);
        panel.drag(mx + 32, my + 5);
        panel.release();
        assertEquals(3, panel.draft().style().layers.size());
        assertEquals(0, layer(0).x);
        assertEquals(0, layer(0).y);
        assertEquals(0, layer(2).y);
        assertEquals(32f * width / w, layer(2).x, 1);
        assertSame(layer(2), panel.workspace.layer());
        draw();
        var visible = bounds.get(layer(2));
        assertEquals(box.top, visible.top, 1, "复制自动排版层后应保持指针与图层的相对位置");
        assertEquals(box.left + 32f * width / w, visible.left, 1);
        click("undo");
        assertEquals(2, panel.draft().style().layers.size());
        assertFalse(panel.canUndo());
    }

    @Test void altClickCyclesVisibleLayerStackWithoutActivatingDoubleClickOrMovingTheFront() {
        click("create");
        layer(0).floating = true;
        layer(1).hidden = true;
        var layers = panel.draft().style().layers;
        layers.add(layer(0).copy());
        layers.add(layer(0).copy());
        layers.add(layer(0).copy());
        layer(3).locked = true;
        panel.workspace.select(layer(4), false);
        draw();
        var box = bounds.get(layer(0));
        int mx = x((box.left + box.right) / 2), my = y((box.top + box.bottom) / 2);
        for (int i : new int[]{0, 2, 3, 4}) assertEquals(box.top, bounds.get(layer(i)).top, .01);
        for (int index : new int[]{2, 0, 4, 2}) {
            draw();
            panel.press(mx, my, 0, ++time, false, false, true);
            panel.release();
            assertEquals(index, panel.workspace.index());
            assertFalse(panel.workspace.studio.editing());
            assertFalse(panel.canUndo());
        }
        draw();
        drag(mx, my, 25, 10);
        assertNotEquals(0, layer(2).x);
        assertEquals(0, layer(0).x);
        assertEquals(0, layer(4).x);
        click("undo");
        draw();
        panel.workspace.select(layer(4), false);
        panel.press(mx, my, 0, ++time, false, false, true);
        panel.drag(mx + 25, my + 10);
        panel.release();
        assertNotEquals(0, layer(4).x);
        assertEquals(0, layer(2).x);
    }

    @Test void pointerZoomMiddleDragAndReleasingAnotherButtonDoNotAccidentallyMoveALayer() {
        click("create");
        draw();
        int sx = left + w / 3, sy = top + h / 4;
        panel.scroll(sx, sy, 1, false, false);
        assertTrue(panel.zoom() > 1);
        float px = (sx - left) * width / (float) w;
        assertEquals(px, panel.viewX() + px / panel.zoom(), .01);
        float before = panel.viewX();
        draw();
        panel.press(sx, sy, 2, time);
        panel.release(0);
        panel.drag(sx - 10, sy);
        panel.release();
        assertTrue(panel.viewX() > before);
        assertEquals(0, layer(0).x);
        assertFalse(panel.canUndo());
    }

    @Test void duplicationOfFlowSubtitleUsesItsOwnMeasuredRowOffsetWithoutChangingOriginals() {
        click("create");
        draw();
        var sub = bounds.get(layer(1));
        int mx = x((sub.left + sub.right) / 2), my = y((sub.top + sub.bottom) / 2);
        panel.press(mx, my, 0, ++time, true, false, true);
        panel.drag(mx + 20, my + 14);
        panel.release();
        draw();
        assertEquals(sub.top, bounds.get(layer(1)).top);
        assertEquals(sub.top + 14f * height / h, bounds.get(layer(2)).top, 1);
        assertTrue(layer(2).floating);
        assertFalse(layer(1).floating);
    }

    @Test void canvasAppliesInverseScaleAndCoalescesTwoDimensionalDragsAcrossTabs() {
        click("create");
        move(1, 30, 19);
        int dx = Math.round(30f * width / w), dy = Math.round(19f * height / h);
        assertEquals(dx, layer(1).x);
        assertEquals(dy, layer(1).y);
        assertEquals(0, layer(0).x);
        assertSame(layer(1), panel.workspace.layer());
        click("quick");
        click("create");
        assertSame(layer(1), panel.workspace.layer());
        click("undo");
        assertEquals(0, layer(1).x);
        assertEquals(0, layer(1).y);
        panel.key(90, time, true, true);
        assertEquals(dx, layer(1).x);
        assertSame(layer(1), panel.workspace.layer());
        enter("X  " + dx, "102");
        assertEquals(102, layer(1).x);
        panel.key(90, time, true, false);
        assertEquals(dx, layer(1).x);
        enter("Y  " + dy, "10");
        assertFalse(panel.canRedo());
        assertNull(config.getTitleProject());
    }

    @Test void alignmentGuidesSnapTheBottomEdgeToTheCenterOnlyInsideTheTolerance() {
        width = 427;
        height = 240;
        click("create");
        draw();
        int centered = height / 2 - height / 4 - 20;
        int dy = Math.round(centered * (float) h / height) - 2;
        move(0, 0, dy);
        assertEquals(centered, layer(0).y);
        click("undo");
        panel.workspace.canvas.guides = false;
        move(0, 0, dy);
        assertEquals(Math.round(dy * (float) height / h), layer(0).y);
        assertNotEquals(centered, layer(0).y);
    }

    @Test void marqueeGroupDuplicateAndUndoKeepIndependentEditableMembers() {
        click("create");
        draw();
        drag(left + 2, top + 2, w - 5, h - 5);
        assertEquals(2, panel.workspace.selected.size());
        click("group");
        int group = layer(0).group;
        assertTrue(group > 0);
        assertEquals(group, layer(1).group);
        move(0, 22, 12);
        assertTrue(layer(0).x > 0 && layer(0).y > 0);
        assertEquals(layer(0).x, layer(1).x);
        assertEquals(layer(0).y, layer(1).y);
        panel.key(68, time, true, false);
        assertEquals(4, panel.draft().style().layers.size());
        assertNotEquals(group, layer(2).group);
        assertEquals(layer(2).group, layer(3).group);
        click("ungroup");
        assertEquals(0, layer(3).group);
        click("undo");
        assertTrue(layer(3).group > 0);
        assertEquals(2, panel.workspace.selected.size());
        click("undo");
        assertEquals(2, panel.draft().style().layers.size());
        click("redo");
        assertEquals(4, panel.draft().style().layers.size());
        panel.key(261, time);
        assertEquals(2, panel.draft().style().layers.size());
    }

    @Test void resizeAndRotateHandlesUpdatePropertiesWithoutChangingLegacySizes() {
        click("create");
        draw();
        TitleLayout.Bounds b = bounds.get(layer(0));
        drag(x(b.right) + 2, y(b.bottom) + 2, 13, 4);
        assertTrue(layer(0).scale > 1);
        assertNotEquals(1, layer(0).stretch);
        draw();
        b = bounds.get(layer(0));
        drag((x(b.left) + x(b.right)) / 2, y(b.top) - 11, 14, 12);
        assertTrue(layer(0).rotation > 15);
        click("undo");
        assertEquals(0, layer(0).rotation);
        assertEquals("medium", panel.draft().titleSize());
        layer(0).locked = true;
        int old = layer(0).x;
        move(0, 33, 12);
        assertEquals(old, layer(0).x);
    }

    @Test void legacySoundKeepsCanvasSelectionOnDraftLayersAndHudOnItsOwnSnapshot() {
        TitleAudio.Track track = new TitleAudio.Track();
        TitleAudio.Clip sound = new TitleAudio.Clip("minecraft:block.note_block.harp", 5000);
        sound.time.animation.put(Property.OPACITY, new TitleAnimation.Key(0, .2f));
        sound.time.animation.put(Property.OPACITY, new TitleAnimation.Key(800, .9f));
        track.clips.add(sound);
        panel.draft().style().audio.add(track);
        click("create");
        move(0, 20, 0);
        int expected = Math.round(20f * width / w);
        assertEquals(expected, layer(0).x);
        click("undo");
        click("audio");
        click("legacy_sound");
        click("create");
        TitleProject project = panel.draft().project();
        assertTrue(project.legacySound);
        assertTrue(project.effectiveStyle(0).audio.isEmpty());
        TitleSequence hud = new TitleSequence();
        TitleContext entry = TitleContext.create("world", null, null, "simple",
                new TitleContext.Node("港", 1, null, null, null, null, null), key -> null);
        hud.trigger(project, entry, TitleProject.Visit.FIRST, 0);

        draw();
        drag(x(width / 2f), y(height / 4f + 10), 20, 0);
        assertEquals(1, panel.workspace.selected.size());
        assertSame(layer(0), panel.workspace.layer());
        assertEquals(expected, layer(0).x);
        assertEquals(0, hud.frames(500).get(0).rows.get(0).layer.x);
        assertTrue(hud.frames(4000).isEmpty(), "旧提示音不保留多轨尾声");
        draw();
        TitleLayout.Bounds b = bounds.get(layer(0));
        assertNotNull(b);
        drag(x(b.right) + 2, y(b.bottom) + 2, 13, 4);
        assertTrue(layer(0).scale > 1);
        click("undo");
        assertEquals(1, layer(0).scale);
        assertEquals(expected, layer(0).x);
        draw();
        drag(left + 2, top + 2, w - 5, h - 5);
        assertEquals(2, panel.workspace.selected.size());
        assertTrue(panel.workspace.selected.containsAll(panel.draft().style().layers));

        click("apply");
        panel.mergeInto(config);
        panel = open();
        assertEquals(expected, layer(0).x);
        assertTrue(panel.draft().project().legacySound);
        click("audio");
        click("custom_sound");
        assertFalse(panel.draft().project().legacySound);
        assertTrue(TitleAudio.same(List.of(track), panel.draft().style().audio));
        click("create");
        panel.workspace.canvas.guides = false;
        move(0, 20, 0);
        assertEquals(2 * expected, layer(0).x);
    }

    @Test void componentsAndMotionLibrarySaveBindingsAndKeysWithoutSampleText() {
        click("create");
        click("effects");
        click("+ effects");
        click("slide");
        click("+ effects");
        click("↑");
        TitleAnimation active = panel.workspace.clip().animation;
        assertEquals(TitleAnimation.Kind.ZOOM, active.effects.get(0).kind);
        enter("amount  1", "1.5");
        click("+ zoom");
        assertFalse(active.effects.get(0).enabled);
        click("transform");
        panel.workspace.keyframe(Property.X);
        enter("= 0", "27");
        click("component");
        click("+ save · motion");
        panel.key(65, time, true, false);
        click("+ save · component");
        click("insert");
        assertEquals(4, panel.draft().style().layers.size());
        TitleAnimation copy = layer(2).clips.get(0).animation;
        assertEquals(27, copy.value(Property.X, 500));
        assertNotSame(active, copy);
        copy.effects.clear();
        assertEquals(2, active.effects.size());
        click("apply");
        assertEquals(2, layer(2).clips.get(0).animation.effects.size());
        panel.mergeInto(config);
        assertFalse(config.titleProjectJson().contains("sample_"));
        config.setTitleSize("large");
        config.useLegacyTitleStyle(true);
        assertEquals(2, config.getTitleProject().effectiveStyle(0).layers.size());
        config.useLegacyTitleStyle(false);
        panel = open();
        click("create");
        click("component");
        click("insert");
        assertEquals(6, panel.draft().style().layers.size());
        assertEquals("large", panel.draft().titleSize());
        assertEquals(27, layer(4).clips.get(0).animation.value(Property.X, 500));
        assertEquals(TitleProject.Source.SUBTITLE, layer(5).source);
    }

    @Test void panAndZoomAreLocalAndCanvasDragUsesTheZoomedCoordinateSystem() {
        click("create");
        click("view");
        draw();
        panel.workspace.canvas.zoom(2);
        assertEquals(2, panel.zoom());
        click("pan");
        draw();
        float originalX = panel.viewX();
        drag(left + w / 2, top + h / 2, 9, 0);
        assertTrue(panel.viewX() < originalX);
        click("pan");
        assertFalse(panel.canUndo());
        draw();
        TitleLayout.Bounds b = bounds.get(layer(0));
        int sx = x(((b.left + b.right) / 2 - panel.viewX()) * panel.zoom());
        int sy = y(((b.top + b.bottom) / 2 - panel.viewY()) * panel.zoom());
        drag(sx, sy, 30, 0);
        assertEquals(Math.round(15f * width / w), layer(0).x);
        click("quick");
        assertEquals(1, panel.zoom());
        click("create");
        assertEquals(2, panel.zoom());
        click("undo");
        assertEquals(0, layer(0).x);
        assertEquals(1, panel.draft().project().toJson().get("version").getAsInt());
    }

    @Test void movingOrDuplicatingAllUnionMembersAppliesTheOffsetOnlyOnce() {
        click("create");
        Layer plate = new Layer(TitleProject.Source.IMAGE);
        plate.art = new TitleArtwork(20, 10);
        plate.art.layers.add(new TitleArtwork.Plane());
        plate.floating = true;
        plate.format.backdrop.union = true;
        plate.format.backdrop.targets.add(layer(0));
        layer(0).floating = true;
        panel.draft().style().layers.add(plate);
        panel.key(65, time, true, false);
        panel.workspace.canvas.guides = false;
        draw();
        float edge = bounds.get(plate).left;
        move(0, 26, 0);
        draw();
        assertEquals(Math.round(26f * width / w), layer(0).x);
        assertEquals(0, plate.x);
        assertEquals(edge + layer(0).x, bounds.get(plate).left, .001);
        panel.key(68, time, true, false);
        draw();
        assertSame(layer(3), layer(5).format.backdrop.targets.get(0));
        assertEquals(8, bounds.get(layer(5)).left - bounds.get(plate).left, .001);
        click("undo");
        assertEquals(3, panel.draft().style().layers.size());
    }

    @Test void smallViewportAndDoubleClickEditOnlyFixedText() {
        click("create");
        Layer layer = layer(0);
        layer.source = TitleProject.Source.TEXT;
        layer.text = "Entrance";
        draw();
        int mx = x(width / 2f), my = y(height / 4f + 10);
        for (int i = 0; i < 2; i++) {
            panel.press(mx, my, 0, ++time);
            panel.release();
        }
        "发现新域名".codePoints().forEach(cp -> assertTrue(panel.type(cp)));
        panel.key(257, time);
        assertEquals("发现新域名", layer.text);
        for (int[] viewport : new int[][]{{320, 180}, {427, 240}, {640, 360}, {1920, 1080}}) {
            width = viewport[0];
            height = viewport[1];
            for (int page = 0; page < 7; page++) {
                panel.workspace.showProperties(page);
                draw();
            }
        }
        panel.key(90, time, true, false);
        assertEquals("Entrance", layer(0).text);
    }
}
