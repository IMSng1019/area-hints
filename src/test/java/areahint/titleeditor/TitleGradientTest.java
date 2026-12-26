package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleProject.Layer;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

/** 使用真实色标控件和排版、像素合成、归档读取检查同一个渐变。 */
class TitleGradientTest extends TitleControls {
    private Layer main() { return panel.draft().style().layers.get(0); }
    private JsonObject json() { return panel.draft().project().toJson(); }
    private JsonObject ramp(JsonObject project) {
        return project.getAsJsonArray("styles").get(0).getAsJsonObject().getAsJsonArray("layers")
                .get(0).getAsJsonObject().getAsJsonObject("format").getAsJsonObject("ramp");
    }

    private void openText() {
        width = 720; height = 450;
        click("tab_create", "show_appearance");
    }

    private List<String> colors(TitleProject project, String text, long ms, boolean hud) {
        TitleContext area = TitleContext.create("world", "world", null, "simple",
                new TitleContext.Node(text, 1, null, null, "#FF0000", null, null), n -> null);
        TitleSequence sequence = new TitleSequence();
        sequence.trigger(project, area, TitleProject.Visit.FIRST, 0);
        List<String> colors = new ArrayList<>();
        TitleLayout.draw(hud ? sequence.frames(ms) : TitleSequence.preview(project.styles.get(0), area, ms),
                427, 240, 1, 1, 9, new TitleLayout.Painter() {
                    public List<String> wrap(String s, int limit, float factor) { return List.of(s); }
                    public float width(String s) { return 8; }
                    public void line(List<Part> parts, float x, float y, float scale, float alpha, long clock) {
                        for (Part part : parts) colors.add(part.color.toUpperCase(java.util.Locale.ROOT));
                    }
                    public void decoration(float x, float y, float w, float alpha) {}
                }, null);
        return colors;
    }

    @Test void dynamicStartMultipleStopsAndOldGradientFormatRoundTrip(@TempDir Path dir) throws Exception {
        openText();
        enter("gradient", "0000ff");
        assertEquals(4,json().get("version").getAsInt());
        click("gradient_editor","ramp_add","swatch_ramp");
        enter("picker_hex","00FF00");
        click("picker_ok","ramp_ok");
        assertNull(main().color);
        assertEquals(13,json().get("version").getAsInt());
        var expected = List.of("#FF0000","#808000","#00FF00","#008080","#0000FF");
        assertEquals(expected,colors(panel.draft().project(),"新城西码头",800,false));
        assertEquals(expected,colors(panel.draft().project(),"新城西码头",800,true));
        assertEquals(List.of("#FF0000","#00FF00","#0000FF"),colors(panel.draft().project(),"é🌁港",800,true));
        var file = dir.resolve("霞光.areahints");
        TitleArchive.write(file,new TitleDocument("霞光",panel.draft()),new TitleMedia(dir,null), Set.of());
        var received = TitleArchive.read(file,new TitleMedia(dir.resolve("clean"),null));
        assertTrue(received.project.sameAs(panel.draft().project()));
        assertEquals(expected,colors(received.project,"海陆空车站",800,true));
        click("undo");
        assertEquals(4,json().get("version").getAsInt());
        click("redo","clear_gradient");
        assertTrue(json().get("version").getAsInt()<13);
        assertEquals("",main().format.gradient);
    }

    @Test void repositionReverseCancelAndEditEveryEndpointWithoutAccidentalHistory() {
        openText();
        var original = json();
        click("gradient_editor","ramp_add");
        enter("ramp_hex","AACCFF");
        enter("ramp_position","35.25");
        click("ramp_add","ramp_reverse","ramp_curve","ramp_cancel");
        assertEquals(original,json());
        assertFalse(panel.canUndo());
        click("gradient_editor","ramp_add");
        enter("ramp_hex","00FF00");
        enter("ramp_position","25");
        click("ramp_next");
        enter("ramp_hex","0000FF");
        click("ramp_reverse","ramp_ok");
        assertEquals("#00FF00",colors(panel.draft().project(),"12345",500,true).get(3));
        assertEquals("#0000FF",colors(panel.draft().project(),"12345",500,true).get(0));
        assertNull(main().color);
        click("undo");
        assertEquals(original,json());
        assertFalse(panel.canUndo());
    }

    @Test void anUnspecifiedEndTracksTheStartUntilPinnedAndCanReturnToInheritance() {
        openText();
        click("gradient_editor");
        enter("ramp_hex", "#235689");
        click("ramp_add", "ramp_ok");
        assertEquals("", main().format.gradient);
        assertEquals(List.of("#235689", "#235689", "#235689"), colors(panel.draft().project(), "新码头", 500, true));
        click("gradient_editor", "ramp_prev");
        enter("ramp_hex", "#347AC8");
        click("ramp_next");
        enter("ramp_hex", "#347CDD");
        click("ramp_ok");
        assertEquals("#347AC8", main().format.gradient);
        click("gradient_editor", "ramp_inherit", "ramp_prev", "ramp_inherit", "ramp_ok");
        assertNull(main().color);
        assertEquals("", main().format.gradient);
        assertEquals(List.of("#FF0000", "#235689", "#FF0000"), colors(panel.draft().project(), "新码头", 500, true));
        click("undo");
        assertEquals("#347CDD", main().color);
        assertEquals("#347AC8", main().format.gradient);
    }

    @Test void draggableBarAndNumericInputRespectNeighborsAndTransformFormatCopies() {
        openText();
        click("gradient_editor");
        int[] center = point("ramp_bar");
        panel.press(center[0],center[1],0,++now);
        panel.drag(center[0]-37,center[1]);
        panel.release();
        enter("ramp_hex","ab12cd");
        click("ramp_ok");
        var stops = ramp(json()).getAsJsonArray("stops");
        assertEquals(1,stops.size());
        assertTrue(stops.get(0).getAsJsonObject().get("at").getAsInt() < 5000);
        click("gradient_editor","ramp_add");
        enter("ramp_position","75");
        click("ramp_ok");
        assertEquals(2,ramp(json()).getAsJsonArray("stops").size());
        panel.key(67,++now,true,true);
        panel.workspace.select(panel.draft().style().layers.get(1),false);
        panel.key(86,++now,true,true);
        assertTrue(main().format.sameAs(panel.workspace.layer().format));
        click("gradient_editor","ramp_next","ramp_remove","ramp_ok");
        assertFalse(main().format.sameAs(panel.workspace.layer().format));
        assertEquals(2,ramp(json()).getAsJsonArray("stops").size());
    }

    @Test void clampHandlesRejectDuplicateStopsAndKeepCompactControlsInsideBounds() {
        openText();
        click("gradient_editor", "ramp_add");
        enter("ramp_position","25");
        click("ramp_add");
        enter("ramp_position","75");
        for (String raw : List.of("0","25","100","50.003","1e10000")) {
            click("ramp_position");
            raw.chars().forEach(panel::type);
            click("ramp_ok");
            point("ramp_position");
            panel.key(256,++now);
        }
        click("ramp_ok");
        var stops = ramp(json()).getAsJsonArray("stops");
        assertEquals(7500,stops.get(1).getAsJsonObject().get("at").getAsInt());
        for (int[] size : new int[][]{{320,180},{427,240},{640,356},{1280,720}}) {
            width = size[0]; height = size[1];
            if (height < 236) click("properties");
            click("gradient_editor", "ramp_add", "swatch_ramp", "picker_preset_1","picker_ok","ramp_cancel");
        }
        assertEquals(2,ramp(json()).getAsJsonArray("stops").size());
    }

    @Test void holdAndSmoothKeepTheExactColorsAtStopsAndOneCharacterUsesOnlyTheBase() {
        openText();
        enter("gradient","0000FF");
        click("gradient_editor","ramp_add");
        enter("ramp_hex","00FF00");
        click("ramp_curve","ramp_curve","ramp_ok");
        assertEquals(List.of("#FF0000","#FF0000","#00FF00","#00FF00","#0000FF"),
                colors(panel.draft().project(),"左上中下右",600,true));
        assertEquals(List.of("#FF0000"),colors(panel.draft().project(),"港",600,true));
        click("gradient_editor","ramp_curve","ramp_curve","ramp_ok");
        assertEquals("#D72800",colors(panel.draft().project(),"123456789",700,true).get(1));
    }

    @Test void animatedEndpointsDriveTheSameRampWithoutOverwritingKeys() {
        openText();
        var motion = main().clips.get(0).animation;
        motion.put(Property.COLOR,new Key(0,0x112233));
        motion.put(Property.COLOR,new Key(1000,0x334455));
        motion.put(Property.GRADIENT,new Key(0,0x987654));
        click("gradient_editor","ramp_add");
        enter("ramp_hex","123456");
        click("ramp_ok");
        assertEquals(List.of("#223344","#123456","#987654"),colors(panel.draft().project(),"渡口边",500,true));
        assertEquals(2,motion.keys(Property.COLOR).size());
        assertNull(main().color);
        assertEquals("",main().format.gradient);
    }

    @Test void gradientLibraryKeepsFavoritesLocallyWithoutMakingThemPartOfTheProject(@TempDir Path dir) throws Exception {
        panel.projects(dir, () -> {});
        openText();
        var before = json();
        click("gradient_editor");
        enter("ramp_hex", "2166AA");
        click("ramp_prev");
        enter("ramp_hex", "EEE17D");
        click("ramp_add");
        enter("ramp_hex", "228855");
        click("ramp_curve", "ramp_reverse", "ramp_gallery", "ramp_star", "ramp_back", "ramp_cancel");
        assertEquals(before, json());
        assertFalse(panel.canUndo());
        Path path = dir.resolve("title-gradients.json");
        assertTrue(java.nio.file.Files.isRegularFile(path));
        assertFalse(java.nio.file.Files.readString(path).contains("sample"));
        open(new areahint.data.ConfigData(), k -> k.substring(k.lastIndexOf('.') + 1));
        panel.projects(dir, () -> {});
        openText();
        click("gradient_editor", "ramp_gallery", "ramp_favorites", "ramp_choice_0", "ramp_ok");
        assertEquals(List.of("#EEE17D", "#228855", "#2166AA"), colors(panel.draft().project(), "新码头", 500, true));
        assertEquals(TitleGradient.Curve.SMOOTH, main().format.ramp.curve);
        assertTrue(main().format.ramp.reverse);
        click("undo");
        assertEquals(before, json());
        assertTrue(java.nio.file.Files.isRegularFile(path));
        click("redo","gradient_editor","ramp_gallery","ramp_star","ramp_favorites","ramp_back","ramp_cancel");
        var saved = TitleArchive.parse(java.nio.file.Files.readAllBytes(path));
        assertEquals(0, saved.getAsJsonArray("gradients").size());
    }

    @Test void textGalleryConvertsTransparentStopsAndPreservesAnimatedColors(@TempDir Path dir) {
        panel.projects(dir, () -> {});
        click("tab_paint","art_new","paint_gradient","paint_ramp","ramp_add");
        enter("ramp_hex","6011AA33");
        click("ramp_geometry","ramp_gallery","ramp_star","ramp_back","ramp_cancel","art_cancel");
        openText();
        var motion = main().clips.get(0).animation;
        motion.put(Property.COLOR, new Key(0, 0x1100AA));
        motion.put(Property.GRADIENT, new Key(0, 0xAA1177));
        click("gradient_editor","ramp_gallery","ramp_favorites","ramp_choice_0","ramp_ok");
        assertEquals(List.of("#1100AA", "#11AA33", "#AA1177"), colors(panel.draft().project(), "小村庄", 500, true));
        assertEquals(TitleGradient.Geometry.LINEAR, main().format.ramp.geometry);
        assertNull(main().color);
        assertEquals("", main().format.gradient);
        assertEquals(0xff11aa33, main().format.ramp.stops.get(0).argb);
        assertTrue(panel.draft().project().sameAs(TitleProject.read(json())));
    }

    @Test void gradientEditsHavePrivateUndoUntilConfirmedAndEscOnlyCancelsTheActiveStroke() {
        openText();
        var original = json();
        click("gradient_editor", "ramp_add");
        enter("ramp_hex", "99AACC");
        var one = json();
        click("swatch_ramp", "picker_preset_1", "picker_cancel");
        assertEquals(one, json());
        panel.key(68, ++now, true, false);
        assertEquals(2, main().format.ramp.stops.size());
        assertEquals(0xff99aacc, main().format.ramp.stops.get(1).argb);
        var two = json();
        panel.key(90, ++now, true, false);
        assertEquals(one, json());
        int[] p = point("ramp_bar");
        panel.press(p[0], p[1], 0, ++now);
        panel.drag(p[0] + 70, p[1]);
        assertNotEquals(one, json());
        panel.key(256, ++now);
        panel.release();
        assertEquals(one, json());
        panel.key(89, ++now, true, false);
        assertEquals(two, json());
        click("ramp_ok", "undo");
        assertEquals(original, json());
        assertFalse(panel.canUndo());
        click("redo");
        assertEquals(two, json());
    }

    @Test void altDragCopiesOneStopAndShiftSnapsItsPositionWithAReversibleGesture() {
        openText();
        click("gradient_editor", "ramp_add");
        enter("ramp_hex", "225599");
        int[] p = point("ramp_bar");
        panel.press(p[0], p[1], 0, ++now, false, true, true);
        for (int dx : new int[]{-12, 66, 72, 148}) panel.drag(p[0] + dx, p[1]);
        panel.release();
        assertEquals(2, main().format.ramp.stops.size());
        assertEquals(5000, main().format.ramp.stops.get(0).at);
        assertEquals(7500, main().format.ramp.stops.get(1).at);
        assertEquals(0xff225599, main().format.ramp.stops.get(1).argb);
        panel.key(90, ++now, true, false);
        assertEquals(1, main().format.ramp.stops.size());
        click("ramp_cancel");
        assertFalse(panel.canUndo());
    }

    @Test void galleryPagesAndLocalUndoButtonsKeepEditsSeparateFromTheParentHistory(@TempDir Path dir) {
        panel.projects(dir, () -> {});
        width = 320; height = 180;
        click("tab_create", "properties", "prop_page", "jump_appearance", "gradient_editor");
        var original = json();
        click("ramp_gallery");
        int[] first = point("ramp_choice_0");
        assertTrue(panel.scroll(first[0], first[1], -1, false, false));
        click("ramp_choice_6");
        var applied = json();
        assertNotEquals(original, applied);
        click("ramp_undo");
        assertEquals(original, json());
        click("ramp_redo");
        assertEquals(applied, json());
        click("ramp_gallery");
        panel.key(267, ++now);
        panel.key(257, ++now);
        assertEquals(applied, json());
        click("ramp_undo", "ramp_cancel");
        assertFalse(panel.canUndo());
    }

    @Test void gradientFavoritesKeepBothAlphaEndpointsDefaultRampsAndFullSizeEntries(@TempDir Path dir) throws Exception {
        var saved = new TitleGradientLibrary(dir);
        for (int i = 0; i < TitleGradientLibrary.LIMIT; i++) {
            var ramp = new TitleGradient();
            if (i > 0) for (int j = 1; j <= TitleGradient.LIMIT; j++) ramp.add(j * 520, 0x888fcc42 + i + j);
            saved.toggle(new TitleGradientLibrary.Entry(0x10010203 + i, 0xa0987654, ramp));
        }
        var reopened = new TitleGradientLibrary(dir);
        assertEquals(TitleGradientLibrary.LIMIT, reopened.saved().size());
        for (int i = 0; i < reopened.saved().size(); i++) assertTrue(saved.saved().get(i).same(reopened.saved().get(i)));
        assertThrows(java.io.IOException.class, () -> reopened.toggle(TitleGradientLibrary.BUILTINS.get(0)));
        reopened.toggle(saved.saved().get(3));
        assertEquals(TitleGradientLibrary.LIMIT - 1, new TitleGradientLibrary(dir).saved().size());
    }

    @Test void malformedLocalGradientFavoritesAreReadOnlyAndBuiltinsRemainUsable(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("title-gradients.json");
        java.nio.file.Files.writeString(file, "{\"version\":82,\"gradients\":[]}");
        panel.projects(dir, () -> {});
        width = 320; height = 180;
        click("tab_create","properties","prop_page","jump_appearance","gradient_editor",
                "ramp_gallery","ramp_choice_0","ramp_gallery","ramp_star","ramp_back","ramp_ok");
        assertEquals("{\"version\":82,\"gradients\":[]}", java.nio.file.Files.readString(file));
        assertFalse(main().format.ramp.stops.isEmpty());
        assertNotNull(TitleProject.read(json()));
    }

    @Test void malformedOrDowngradedGradientsCannotSilentlyReplaceProjects() {
        openText();
        click("gradient_editor","ramp_add","ramp_ok");
        JsonObject a = json();
        a.addProperty("version",12);
        assertNull(TitleProject.read(a));
        JsonObject b = json();
        var list = ramp(b).getAsJsonArray("stops");
        list.add(list.get(0).deepCopy());
        assertNull(TitleProject.read(b));
        JsonObject c = json();
        ramp(c).getAsJsonArray("stops").get(0).getAsJsonObject().addProperty("at",10000);
        assertNull(TitleProject.read(c));
        JsonObject d = json();
        ramp(d).getAsJsonArray("stops").get(0).getAsJsonObject().addProperty("color","#80112233");
        assertNull(TitleProject.read(d));
    }

    private void stroke(int x1, int y1, int x2, int y2) {
        point("paint_canvas");
        Object board = ((List<?>)get(panel,"hits")).stream().filter(hit -> get(hit,"id").equals("paint_canvas")).findFirst().orElseThrow();
        int x=(int)get(board,"x"), y=(int)get(board,"y"), w=(int)get(board,"w"), h=(int)get(board,"h");
        panel.press(x+(2*x1+1)*w/64,y+(2*y1+1)*h/64,0,++now);
        panel.drag(x+(2*x2+1)*w/64,y+(2*y2+1)*h/64);
        panel.release();
    }

    @Test void gradientMaskUsesTheIndependentOpacityProfileAndKeepsTheInk(@TempDir Path dir) {
        panel.projects(dir, () -> {});
        click("tab_paint", "art_new", "paint_fill", "paint_canvas", "paint_mask",
                "paint_gradient", "paint_ramp", "ramp_opacity", "ramp_add");
        enter("ramp_alpha", "0");
        click("ramp_ok");
        stroke(4, 16, 28, 16);
        click("art_insert");
        var pixels = TitlePaintPanel.composite(panel.workspace.layer().art, new TitleMedia(dir, null), 0);
        assertEquals(255, pixels.getRGB(4, 16) >>> 24);
        assertEquals(0, pixels.getRGB(16, 16) >>> 24);
        assertEquals(255, pixels.getRGB(28, 16) >>> 24);
    }

    @Test void pixelGradientUsesIntermediateAlphaAndRadialDistance(@TempDir Path dir) {
        panel.projects(dir, () -> {});
        click("tab_paint","art_new","paint_gradient","paint_ramp","ramp_add");
        enter("ramp_hex","8011AA33");
        click("ramp_geometry","ramp_ok");
        stroke(16,16,28,16);
        click("art_insert");
        var art = panel.workspace.layer().art;
        var pixels = TitlePaintPanel.composite(art,new TitleMedia(dir,null),0);
        assertEquals(0x8011AA33,pixels.getRGB(22,16));
        assertEquals(0x8011AA33,pixels.getRGB(16,10));
        assertEquals(1,art.history.size());
        assertEquals(6,json().get("version").getAsInt(),"绘画结果已经是像素");
    }

    @Test void vectorGradientRemainsEditableAndUndoIsAtomicEvenInCompactWindows(@TempDir Path dir) {
        panel.projects(dir, () -> {});
        width=320; height=180;
        click("tab_paint","art_vector","paint_path_rect");
        stroke(2,2,28,28);
        click("paint_path_ramp","ramp_add");
        enter("ramp_hex","FF00C0FF");
        click("ramp_ok","paint_undo","art_insert");
        assertFalse(panel.workspace.layer().art.layers.get(0).path.gradient);
        click("properties","prop_page","jump_content","image_vector","paint_path_ramp","ramp_add");
        enter("ramp_hex","FF00C0FF");
        click("ramp_ok","art_copy");
        var copy = TitleProject.read(json());
        assertNotNull(copy);
        assertEquals(13,json().get("version").getAsInt());
        var art = copy.styles.get(0).layers.get(2).art;
        assertTrue(art.layers.get(0).path.gradient);
        var image = TitlePaintPanel.composite(art,new TitleMedia(dir,null),0);
        assertEquals(0xff00c0ff,image.getRGB(15,15));
        assertFalse(art.history.get(art.history.size()-1).layers.get(0).path.gradient);
    }
}
