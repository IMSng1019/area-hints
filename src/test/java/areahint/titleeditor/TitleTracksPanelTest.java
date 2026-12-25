package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleAnimation.Curve;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Clip;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 用实际面板的文字、轨道和控制柄坐标模拟鼠标，验证绘制、命中及历史共用一份工程。 */
class TitleTracksPanelTest implements TitleEditorPanel.Canvas {
    private final Map<String, int[]> labels = new HashMap<>();
    private final TitleEditorPanel panel = new TitleEditorPanel(new ConfigData(), "Minecraft", false,
            key -> key.substring(key.lastIndexOf('.') + 1));
    private int width = 800, height = 450;
    private int first, last, handleX, handleY, rulerY;
    private int now;

    @Override public void box(int l, int t, int r, int b, int argb) {
        assertTrue(l >= 0 && t >= 0 && r <= width && b <= height && l < r && t < b,
                () -> l + "," + t + " " + r + "," + b + " #" + Integer.toHexString(argb));
        if (argb == 0xff111b29) rulerY = t + 44;
        if (argb == 0xff263849 || argb == 0xff203647) {
            first = l + 2;
            last = r - 3;
        }
        if (argb == 0xff72aefa && r - l == 7) {
            handleX = l + 3;
            handleY = t + 3;
        }
    }

    @Override public void text(String s, int x, int y, int argb) {
        assertTrue(x >= 0 && x + width(s) <= width && y >= 0 && y + 8 <= height, s);
        labels.put(s, new int[]{x, y});
    }
    @Override public int width(String s) { return s.length() * 3; }
    @Override public void preview(int x, int y, int w, int h, String title, String sub, TitleTiming.Frame frame, long ms) {}

    private Style style() { return panel.draft().style(); }
    private Layer main() { return style().layers.get(0); }
    private void draw() {
        labels.clear();
        panel.draw(this, width, height, 0, 0, ++now);
    }

    private int[] find(String label) {
        int[] point = labels.get(label);
        assertNotNull(point, () -> label + " / " + labels.keySet());
        return point;
    }

    private void click(String label) {
        draw();
        int[] point = find(label);
        panel.press(point[0], point[1], 0, now);
        panel.release();
    }

    private void type(String field, String value) {
        click(field);
        value.codePoints().forEach(cp -> assertTrue(panel.type(cp)));
        assertTrue(panel.key(257, now));
    }

    private int pixel(long ms) { return first + (int) Math.round((last - first) * (double) ms / style().totalMs()); }

    private void drag(String row, int from, int to, boolean multi) {
        draw();
        assertTrue(last > first);
        int y = find(row)[1] + 3;
        int x = pixel(from), end = pixel(to);
        panel.press(x, y, 0, now, multi);
        panel.drag((x + end) / 2, y);
        draw();
        panel.drag(end, y);
        panel.release();
    }

    @Test void batchDragIsOneEditAndLockedTracksStayPut() {
        click("create");
        drag("2 sub", 1500, 2500, true);
        for (Layer layer : style().layers) assertEquals(1000, layer.clips.get(0).start(style()));
        click("undo");
        for (Layer layer : style().layers) assertEquals(0, layer.clips.get(0).start(style()));
        click("redo");
        click("lock");
        assertTrue(main().locked);
        drag("1 legacy", 1600, 2600, false);
        assertEquals(1000, main().clips.get(0).start(style()));
        click("hide");
        assertFalse(style().visible(main()));
        click("hide");
        click("solo");
        assertFalse(style().visible(style().layers.get(1)));
        click("solo");
        assertTrue(style().visible(style().layers.get(1)));
    }

    @Test void splitRollStretchDuplicateAndRippleKeepTheirDistinctTimings() {
        click("create");
        click("split");
        List<Clip> clips = main().clips;
        assertEquals(2, clips.size());
        assertEquals(500, clips.get(1).start(style()));
        click("trim");
        click("ripple");
        drag("1 legacy", 500, 750, false);
        assertEquals(750, clips.get(0).end(style()));
        assertEquals(750, clips.get(1).start(style()));
        assertEquals(3800, clips.get(1).end(style()));
        click("roll");
        drag("1 legacy", 3800, 3100, false);
        assertEquals(3100, clips.get(1).end(style()));
        assertEquals(3800, clips.get(1).source(style(), 3100));
        click("duplicate");
        assertEquals(3, clips.size());
        assertEquals(3100, clips.get(2).start(style()));
        click("stretch_time");
        click("trim");
        // 公共切点左一像素属于第一段的右修剪柄。
        drag("1 legacy", 740, 590, false);
        assertEquals(600, clips.get(0).end(style()));
        assertEquals(600, clips.get(1).start(style()));
        assertEquals(2950, clips.get(2).start(style()));
        click("remove");
        assertEquals(2, clips.size());
        assertEquals(0, clips.get(0).start(style()));
    }

    @Test void keyPointsFollowThePlayheadAndTheCurveUsesEditableHandles() {
        click("create");
        click("keys");
        click("+ keys");
        type("= 0", "12");
        for (int i = 0; i < 10; i++) panel.key(262, now);
        click("+ keys");
        type("= 12", "36");
        List<Key> points = panel.workspace.clip().animation.keys(Property.X);
        assertEquals(2, points.size());
        assertEquals(500, points.get(0).ms);
        assertEquals(1000, points.get(1).ms);
        drag("X · 36", 500, 750, false);
        assertEquals(750, points.get(0).ms);
        assertEquals(24, panel.workspace.clip().animation.value(Property.X, 875));
        click("curve");
        click("bezier");
        type("X1 0.25", "0.33");
        Key key = points.get(0);
        assertEquals(Curve.BEZIER, key.curve);
        assertEquals(.33f, key.x1);
        draw();
        assertTrue(handleX > 0 && handleY > 0);
        panel.press(handleX, handleY, 0, now);
        panel.drag(handleX + 28, handleY - 10);
        panel.release();
        assertTrue(key.x1 > .33f && key.y1 > .1f);
        panel.key(68, now, true, false);
        assertEquals(3, points.size());
        panel.key(261, now);
        assertEquals(2, points.size());
        assertEquals(2, style().layers.size());
        ConfigData saved = new ConfigData();
        panel.mergeInto(saved);
        assertTrue(saved.getTitleProject().sameAs(panel.draft().project()));
    }

    @Test void unitsMarkersAndCurvePaneWorkInCompactAndWideViews() {
        click("create");
        type("hold 60", "100");
        assertEquals(5500, style().timing.exitStartMs());
        assertEquals(5800, style().totalMs());
        click("marker");
        assertEquals(List.of(500L), style().markers);
        click("ticks");
        type("hold 5", "5.007");
        click("s");
        assertEquals("5007", panel.workspace.tracks.format(style().timing.holdMs()));
        click("ms");
        assertEquals("100.14", panel.workspace.tracks.format(style().timing.holdMs()));
        click("snap");
        assertFalse(panel.workspace.tracks.snap);
        click("keys");
        click("+ keys");
        click("curve");
        click("bezier");
        for (int[] size : new int[][]{{320, 180}, {427, 240}, {1920, 1080}}) {
            width = size[0];
            height = size[1];
            draw();
            click("tracks");
            click("keys");
            click("curve");
            draw();
        }
    }

    @Test void boundPointFollowsExitAndItsEditedOffsetAcrossUndoAndReopen() {
        click("create");
        click("keys");
        click("+ keys");
        type("10 ticks", "70");
        click("fixed_time");
        click("start");
        click("enter_end");
        type("70 ticks", "71");
        type("hold 60", "100");
        draw();
        find("exit_start");
        find("111 ticks");
        click("undo");
        draw();
        find("71 ticks");
        click("redo");
        draw();
        find("111 ticks");
        ConfigData saved = new ConfigData();
        panel.mergeInto(saved);
        assertEquals(8, saved.getTitleProject().toJson().get("version").getAsInt());
        assertTrue(saved.getTitleProject().sameAs(panel.draft().project()));
        click("exit_start");
        click("end");
        click("ratio");
        type("hold 100", "120");
        draw();
        find("fixed_time");
        find("111 ticks");
    }

    @Test void splitOnlyExposesTheRightHandPointAndKeepsTheCutInterpolated(@TempDir Path folder) throws Exception {
        click("create");
        click("keys");
        click("+ keys");
        type("10 ticks", "0");
        type("0 / 76", "76");
        click("+ keys");
        type("= 0", "100");
        type("76 / 76", "20");
        click("tracks");
        click("split");
        click("keys");
        Clip right = panel.workspace.clip();
        assertEquals(1000, right.start(style()));
        assertEquals(100f * 20 / 76, right.animation.value(Property.X, right.source(style(), 1000)), 1e-5);
        draw();
        find("= 100");
        click("curve");
        click("<");
        click(">");
        draw();
        find("1/1 · 100");
        click("keys");
        click("76 ticks");
        panel.type('1');
        panel.type('9');
        panel.key(256, now);
        assertEquals(3800, right.animation.keys(Property.X).get(1).ms);
        panel.key(261, now);
        assertEquals(1, right.animation.keys(Property.X).size());
        assertEquals(0, right.animation.keys(Property.X).get(0).ms);
        panel.key(68, now, true, false);
        panel.key(261, now);
        assertEquals(1, right.animation.keys(Property.X).size());
        click("undo");
        right = panel.workspace.clip();
        assertEquals(100f * 20 / 76, right.animation.value(Property.X, right.source(style(), 1000)), 1e-5);
        drag("X · 100", 3800, 3000, false);
        assertEquals(3000, right.animation.keys(Property.X).get(1).ms);
        type("60 ticks", "70");
        panel.key(68, now, true, false);
        assertEquals(3, right.animation.keys(Property.X).size());
        assertEquals(0, right.animation.keys(Property.X).get(0).ms);
        assertEquals(3500, right.animation.keys(Property.X).get(1).ms);
        assertEquals(2, main().clips.get(0).animation.keys(Property.X).size());
        assertEquals(3800, main().clips.get(0).animation.keys(Property.X).get(1).ms);
        Path file = folder.resolve("cut.areahints");
        TitleArchive.write(file, new TitleDocument("cut", panel.draft()), new TitleMedia(folder, null), Set.of());
        TitleDocument received = TitleArchive.read(file, new TitleMedia(folder.resolve("clean"), null));
        assertTrue(received.project.sameAs(panel.draft().project()));
    }

    @Test void sourceBoundsProtectHiddenKeysOnStretchedSplitAndRestoreAfterUntrimming() {
        click("create");
        Clip clip = panel.workspace.clip();
        clip.animation.put(Property.X, new Key(0, 0));
        clip.animation.put(Property.X, new Key(3800, 100));
        clip.stretch(style(), 0, 7600);
        Clip right = TitleTimeline.split(style(), main(), clip, 1001);
        assertNotNull(right);
        right.trim(style(), 1001, 6000);
        panel.workspace.selectClip(right);
        panel.workspace.transport.seek(1001, style());
        TitleKeyPanel keys = new TitleKeyPanel(panel.workspace, panel.workspace.tracks);
        assertNull(keys.current());
        keys.openCurve();
        keys.skip(-1);
        keys.delete();
        keys.duplicate();
        Key hidden = right.animation.keys(Property.X).get(0);
        assertFalse(keys.moveSource(hidden, 720));
        assertEquals(0, hidden.ms);
        assertEquals(2, right.animation.keys(Property.X).size());
        keys.insert();
        Key added = keys.current();
        assertEquals(500, added.ms);
        assertEquals(100f * 500 / 3800, added.value, 1e-5f);
        assertEquals(1001, panel.workspace.transport.position());
        assertFalse(keys.moveSource(added, 499));
        assertFalse(keys.moveSource(added, 3001));
        assertEquals(500, added.ms);
        right.trim(style(), 0, 7600);
        keys.skip(-1);
        assertSame(hidden, keys.current());
        keys.delete();
        assertEquals(2, right.animation.keys(Property.X).size());
        assertEquals(0, clip.animation.keys(Property.X).get(0).ms);
    }

    @Test void compressedHiddenPointSharingTheFirstPixelCannotBeDraggedIntoTheClip() {
        click("create");
        Clip clip = panel.workspace.clip();
        clip.animation.put(Property.X, new Key(999, 5));
        clip.stretch(style(), 0, 1900);
        clip.trim(style(), 500, 1300);
        assertEquals(500, clip.absolute(style(), 999));
        assertEquals(1000, clip.source(style(), 500));
        click("keys");
        drag("X · 5", 500, 900, false);
        assertEquals(999, clip.animation.keys(Property.X).get(0).ms);
        draw();
        assertFalse(labels.containsKey("= 5"));
    }

    @Test void inspectorBindsAnIndependentSixTickClipToTheExitAndSurvivesReopening() {
        click("create");
        click("clip");
        type("enter 10 ticks", "0");
        type("hold 60 ticks", "0");
        click("binding · start");
        click("binding · enter_end");
        Clip exit = main().clips.get(0);
        assertEquals(3500, exit.start(style()));
        assertEquals(3800, exit.end(style()));
        type("hold 60", "100");
        assertEquals(5500, exit.start(style()));
        assertEquals(5800, exit.end(style()));
        assertEquals(5800, style().totalMs());
        ConfigData saved = new ConfigData();
        panel.mergeInto(saved);
        Style restored = new TitleDraft(saved).style();
        assertEquals(5500, restored.layers.get(0).clips.get(0).start(restored));
        click("undo");
        assertEquals(3500, main().clips.get(0).start(style()));
        click("redo");
        assertEquals(5500, main().clips.get(0).start(style()));
    }

    @Test void draggingTheHoldBoundaryUpdatesTheTimingFieldAndKeepsTheExitLength() {
        click("create");
        click("-");
        draw();
        // 缩小一级后视口显示 152 刻，右侧留空即可把停留结束从 70 拖到 110。
        panel.press(pixel(1750), rulerY, 0, now);
        panel.drag(pixel(2750), rulerY);
        panel.release();
        assertEquals(5000, style().timing.holdMs());
        assertEquals(300, style().timing.exitMs());
        assertEquals(5500, panel.workspace.transport.position());
        assertEquals(5800, main().clips.get(0).end(style()));
        draw();
        find("hold 100");
        click("undo");
        assertEquals(3000, style().timing.holdMs());
    }

    @Test void axisSnapsToMarkersAndClipEdgesWithoutRoundingAnExactOffset() {
        Style s = style();
        s.markers.add(677L);
        main().clips.get(0).move(s, 1234);
        TitleTrackAxis snapped = new TitleTrackAxis(10, 1010, 0, 4000, s, true);
        assertEquals(677, snapped.snap(680, null, true));
        assertEquals(1234, snapped.snap(1235, null, true));
        assertEquals(1500, snapped.snap(1511, null, true));
        TitleTrackAxis free = new TitleTrackAxis(10, 1010, 0, 4000, s, false);
        assertEquals(1511, free.snap(1511, null, true));
        assertEquals(800, free.time(free.pixel(800)));
    }
}
