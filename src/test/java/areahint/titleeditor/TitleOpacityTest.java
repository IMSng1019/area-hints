package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleContext.Part;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 从渐变页编辑独立不透明度，核对字形、画稿、预设和归档的实际取样。 */
class TitleOpacityTest extends TitleControls {
    private record Sample(String text, String color, float alpha) {}

    private TitleProject project() { return panel.draft().project(); }
    private TitleProject.Layer main() { return panel.draft().style().layers.get(0); }
    private JsonObject format(JsonObject data) {
        return data.getAsJsonArray("styles").get(0).getAsJsonObject()
                .getAsJsonArray("layers").get(0).getAsJsonObject().getAsJsonObject("format");
    }
    private void openGradient() {
        width = 720;
        height = 450;
        click("tab_create", "show_appearance", "gradient_editor");
    }
    private void key(int code, boolean ctrl) { assertTrue(panel.key(code, ++now, ctrl, false)); }
    private List<Sample> sample(TitleProject p, String text, boolean hud) {
        var context = TitleContext.create("世界", null, null, "simple",
                new TitleContext.Node(text, 1, null, null, "#FF0000", null, null), n -> null);
        var run = new TitleSequence();
        run.trigger(p, context, TitleProject.Visit.FIRST, 0);
        var out = new ArrayList<Sample>();
        TitleLayout.draw(hud ? run.frames(1000) : TitleSequence.preview(p.styles.get(0), context, 1000),
                427, 240, 1, 1, 9, new TitleLayout.Painter() {
                    public float width(String s) { return 8; }
                    public List<String> wrap(String s, int w, float scale) { return List.of(s); }
                    public void decoration(float x, float y, float w, float a) {}
                    public void line(List<Part> parts, float x, float y, float scale, float a, long ms) {
                        for (Part part : parts) out.add(new Sample(part.text, part.color, a));
                    }
                });
        return out;
    }

    @Test void alphaOnlyRampPreservesBindingsAndMultipliesLayerAndAnimationOpacity(@TempDir Path dir) throws Exception {
        main().opacity = .8f;
        main().clips.get(0).animation.put(Property.OPACITY, new Key(0, .5f));
        openGradient();
        click("ramp_opacity");
        enter("ramp_alpha", "0");
        click("ramp_prev");
        enter("ramp_alpha", "0");
        click("ramp_add");
        enter("ramp_alpha", "100");
        click("ramp_ok");
        assertNull(main().color);
        assertEquals("", main().format.gradient);
        assertEquals(16, project().toJson().get("version").getAsInt());
        assertEquals(List.of(new Sample("乙", "#FF0000", .2f), new Sample("丙", "#FF0000", .4f),
                new Sample("丁", "#FF0000", .2f)), sample(project(), "甲乙丙丁戊", false));
        assertEquals(List.of(new Sample("港", "#FF0000", .4f)), sample(project(), "港", true));
        assertEquals(List.of(new Sample("é", "#FF0000", .4f)), sample(project(), "青é港", true));
        Path file = dir.resolve("雾.areahints");
        TitleArchive.write(file, new TitleDocument("雾", panel.draft()), new TitleMedia(dir, null), Set.of());
        var imported = TitleArchive.read(file, new TitleMedia(dir.resolve("clean"), null)).project;
        assertEquals(project().toJson(), imported.toJson());
        assertEquals(sample(project(), "东山海岸线", false), sample(imported, "东山海岸线", true));
        click("undo");
        assertTrue(project().toJson().get("version").getAsInt() < 16);
        click("redo");
        assertEquals(imported.toJson(), project().toJson());
    }

    @Test void colorAndAlphaMidpointsAreIndependentAndReversingReversesBoth() {
        openGradient();
        click("ramp_prev");
        enter("ramp_hex", "#0000FF");
        click("ramp_next");
        enter("ramp_midpoint", "25");
        click("ramp_opacity");
        enter("ramp_alpha", "20");
        enter("ramp_midpoint", "75");
        click("ramp_ok");
        List<Sample> out = sample(project(), "ABCDE", true);
        assertEquals("#800080", out.get(1).color());
        assertEquals(.6f, out.get(3).alpha(), .0001);
        assertEquals(.2f, out.get(0).alpha(), .0001);
        var restored = TitleProject.read(project().toJson());
        assertEquals(out, sample(restored, "ABCDE", false));
        click("gradient_editor", "ramp_reverse", "ramp_ok");
        List<Sample> reversed = sample(project(), "EDCBA", false);
        for (int i = 0; i < 5; i++) assertEquals(out.get(i), reversed.get(4 - i));
    }

    @Test void animatedEndpointsDoNotLockTheAlphaCurveOrOverwriteColorKeys() {
        var animation = main().clips.get(0).animation;
        animation.put(Property.COLOR, new Key(0, 0xFF1122));
        animation.put(Property.GRADIENT, new Key(0, 0x9988CC));
        openGradient();
        click("ramp_opacity");
        enter("ramp_alpha", "15");
        click("ramp_curve", "ramp_curve", "ramp_ok");
        var out = sample(project(), "星月湾", true);
        assertEquals(.15f, out.get(0).alpha(), .001);
        assertEquals(.15f, out.get(1).alpha(), .001);
        assertEquals(1f, out.get(2).alpha());
        assertEquals("#FF1122", out.get(0).color());
        assertEquals("#9988CC", out.get(2).color());
        assertEquals(2, animation.pointCount());
        assertNull(main().color);
    }

    @Test void alphaGraphDraggingCancelsAndUndoesLocallyWithoutChangingColorStops() {
        openGradient();
        click("ramp_add");
        enter("ramp_hex", "11AACC");
        var colorOnly = project().toJson();
        click("ramp_opacity", "ramp_add");
        enter("ramp_alpha", "36");
        var alpha = project().toJson();
        int[] spot = point("ramp_alpha_graph");
        panel.press(spot[0], spot[1], 0, ++now);
        panel.drag(spot[0] - 75, spot[1] - 3);
        assertNotEquals(alpha, project().toJson());
        key(256, false);
        panel.release();
        assertEquals(alpha, project().toJson());
        key(68, true);
        var copy = project().toJson();
        assertEquals(2, format(copy).getAsJsonObject("ramp").getAsJsonObject("opacity").getAsJsonArray("stops").size());
        key(90, true);
        assertEquals(alpha, project().toJson());
        click("ramp_reset");
        assertEquals(colorOnly, project().toJson());
        click("ramp_undo", "ramp_alpha_invert", "ramp_ok");
        var values = sample(project(), "A中B", false);
        assertEquals(1, values.size());
        assertEquals("#11AACC", values.get(0).color());
        assertEquals(.64f, values.get(0).alpha(), .001);
    }

    @Test void invalidMidpointAndOutOfOrderAlphaStopsCannotReachTheProject() {
        openGradient();
        click("ramp_opacity", "ramp_add");
        enter("ramp_alpha", "42");
        for (String id : List.of("ramp_midpoint", "ramp_alpha")) {
            click(id);
            "101".chars().forEach(panel::type);
            click("ramp_ok");
            point(id);
            key(256, false);
        }
        click("ramp_ok");
        var old = project().toJson();
        old.addProperty("version", 15);
        assertNull(TitleProject.read(old));
        for (String field : List.of("at", "value", "midpoint", "duplicate")) {
            var broken = project().toJson();
            var stops = format(broken).getAsJsonObject("ramp").getAsJsonObject("opacity").getAsJsonArray("stops");
            if (field.equals("duplicate")) stops.add(stops.get(0).deepCopy());
            else stops.get(0).getAsJsonObject().addProperty(field, field.equals("at") ? 0 : 101);
            assertNull(TitleProject.read(broken), field);
        }
    }

    @Test void independentAlphaCombinesWithBrushAlphaAndPersistsInLocalFavorites(@TempDir Path dir) throws Exception {
        panel.projects(dir, () -> {});
        click("tab_paint", "art_new", "paint_gradient");
        enter("paint_color_0", "80119933");
        enter("paint_color_1", "80119933");
        click("paint_ramp", "ramp_opacity", "ramp_add");
        enter("ramp_alpha", "25");
        click("ramp_gallery", "ramp_star", "ramp_back", "ramp_ok");
        TitlePaint paint = (TitlePaint) get(get(get(panel, "art"), "paint"), "p");
        assertEquals(0x20119933, paint.ramp.sample(paint.color, paint.secondary, .5));
        var loaded = new TitleGradientLibrary(dir);
        assertEquals(1, loaded.saved().size());
        assertTrue(loaded.saved().get(0).ramp.sameAs(paint.ramp));
        assertEquals(2, TitleArchive.parse(Files.readAllBytes(dir.resolve("title-gradients.json"))).get("version").getAsInt());
    }

    @Test void compactControlsSupportPreciseStopLocationAndOnlyActiveTrackIsReset() {
        width = 320;
        height = 180;
        click("tab_create", "properties", "prop_page", "jump_appearance", "gradient_editor", "ramp_opacity", "ramp_add");
        enter("ramp_position", "28.25");
        enter("ramp_alpha", "41");
        key(265, false);
        click("ramp_colors", "ramp_add", "ramp_reset", "ramp_ok");
        var row = format(project().toJson()).getAsJsonObject("ramp");
        assertEquals(0, row.getAsJsonArray("stops").size());
        var a = row.getAsJsonObject("opacity").getAsJsonArray("stops").get(0).getAsJsonObject();
        assertEquals(2825, a.get("at").getAsInt());
        assertEquals(42, a.get("value").getAsInt());
    }
}
