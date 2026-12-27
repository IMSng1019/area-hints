package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.font.TitleFontStore;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 系统字形和随屏缩放是可编辑的工程属性，旧工程仍使用原来的 GUI 像素。 */
class TitlePresetFormatTest extends TitleControls {
    @TempDir Path dir;

    @Test void logicalFacesResolveWithoutFontFilesAndSurviveAnExport() throws Exception {
        var store = new TitleFontStore(dir);
        for (String id : List.of("system:sans", "system:sans_bold", "system:serif", "system:serif_bold", "system:italic")) {
            var face = store.resolve(id, null);
            assertNotNull(face, id);
            assertSame(face, store.resolve(id, null));
            assertNotNull(face.cluster("A"));
            assertNull(store.resolve("system:unknown", face));
            var doc = new TitleDocument("风", panel.draft());
            doc.project.styles.get(0).layers.get(0).format.font = id;
            assertTrue(TitleResources.files(doc).isEmpty());
            assertEquals(18, doc.project.toJson().get("version").getAsInt());
            var file = dir.resolve(id.substring(7) + ".areahints");
            var media = new TitleMedia(dir, null);
            TitleArchive.write(file, doc, media, Set.of());
            assertTrue(doc.project.sameAs(TitleArchive.read(file, media).project));
        }
        assertTrue(store.names().isEmpty());
        assertFalse(TitleMedia.validId("system:sans"));
        var old = new TitleDocument("风", new TitleDraft(new ConfigData()));
        assertEquals(1, old.project.toJson().get("version").getAsInt());
    }

    @Test void screenScalingIsOptInPerStyleAndUndoable() {
        var initial = panel.draft().project().toJson();
        click("quick_settings", "scale_to_screen");
        JsonObject json = panel.draft().project().toJson();
        assertEquals(18, json.get("version").getAsInt());
        assertTrue(json.getAsJsonArray("styles").get(0).getAsJsonObject().get("scaleToScreen").getAsBoolean());
        var project = TitleProject.read(json);
        assertNotNull(project);
        assertTrue(project.sameAs(panel.draft().project()));
        var a = bounds(project, 480, 270);
        var b = bounds(project, 960, 540);
        assertEquals(2 * a.left, b.left, .01);
        assertEquals(2 * a.top, b.top, .01);
        assertEquals(2 * a.bottom, b.bottom, .01);
        assertTrue(panel.key(90, now, true, false));
        assertEquals(initial, panel.draft().project().toJson());
        a = bounds(panel.draft().project(), 480, 270);
        b = bounds(panel.draft().project(), 960, 540);
        assertEquals(a.right - a.left, b.right - b.left, .01);
        json.addProperty("version", 8);
        assertNull(TitleProject.read(json));
    }

    private TitleLayout.Bounds bounds(TitleProject project, int w, int h) {
        var context = TitleSamples.create(k -> "灯塔", 1, TitleSamples.Kind.NORMAL, "simple");
        var frames = TitleSequence.preview(project.styles.get(0), context, 1500);
        var boxes = new ArrayList<TitleLayout.Bounds>();
        TitleLayout.draw(frames, w, h, 2, 1, 9, new Metrics(), boxes::add);
        return boxes.get(0);
    }

    private static class Metrics implements TitleLayout.Painter {
        @Override public float width(String text) { return text.length() * 9; }
        @Override public List<String> wrap(String text, int width, float size) { return List.of(text); }
        @Override public void line(List<TitleContext.Part> parts, float x, float y, float scale, float alpha, long ms) {}
        @Override public void decoration(float x, float y, float width, float alpha) {}
    }
}
