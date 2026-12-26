package areahint.titleeditor;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 在一个原稿层上分别编辑轮廓、矢量蒙版和运动路径，并检查独立副本与栅格化。 */
class TitleMultiPathTest extends TitleControls {
    @TempDir Path directory;
    private TitlePaint paint;
    private TitleMedia media;

    @BeforeEach void setup() {
        width = 720;
        height = 450;
        media = new TitleMedia(directory, null);
        panel.projects(directory, () -> {});
        click("tab_create", "tab_paint", "art_vector", "paint_path_rect");
        paint = (TitlePaint) get(get(get(panel,"art"),"paint"),"p");
        drag(2,2,19,19);
        click("paint_path_fill");
    }

    private void drag(int a, int b, int u, int v) {
        point("paint_canvas");
        Object hit = ((List<?>)get(panel,"hits")).stream().filter(p -> get(p,"id").equals("paint_canvas")).findFirst().orElseThrow();
        int x=(int)get(hit,"x"), y=(int)get(hit,"y"), w=(int)get(hit,"w"), h=(int)get(hit,"h");
        panel.press(x+(2*a+1)*w/64, y+(2*b+1)*h/64, 0, ++now);
        panel.drag(x+(2*u+1)*w/64, y+(2*v+1)*h/64);
        panel.release();
    }

    private void second() {
        click("paint_paths", "paint_path_new", "paint_palette_12", "paint_path_rect");
        drag(11,11,28,28);
        click("paint_path_fill");
    }
    private int sample(int x, int y) { return paint.preview(0).getRGB(x,y); }
    private JsonObject project() { return panel.draft().project().toJson(); }
    private JsonObject plane(JsonObject project) {
        return project.getAsJsonArray("artworks").get(0).getAsJsonObject().getAsJsonArray("layers").get(0).getAsJsonObject();
    }

    @Test void combineSubtractIntersectAndExcludeKeepGeometryAndHaveOneStepHistory() {
        second();
        assertEquals(1,paint.art.layers.size());
        assertEquals(0xffffce57,sample(4,4));
        assertEquals(0xff4bb8ff,sample(15,15));
        assertEquals(0xff4bb8ff,sample(25,25));
        click("paint_paths","paint_path_operation");
        assertEquals(0xffffce57,sample(4,4));
        assertEquals(0,sample(15,15));
        assertEquals(0,sample(25,25));
        click("paint_path_operation");
        assertEquals(0,sample(4,4));
        assertEquals(0xffffce57,sample(15,15));
        assertEquals(0,sample(25,25));
        click("paint_path_operation");
        assertEquals(0,sample(15,15));
        assertEquals(0xff4bb8ff,sample(25,25));
        click("paint_undo");
        assertEquals(0xffffce57,sample(15,15));
        click("paint_redo","paint_path_hide");
        assertEquals(0xffffce57,sample(15,15));
        assertEquals(0,sample(25,25));
        click("paint_path_hide","paint_path_operation","paint_path_down");
        assertEquals(0xffffce57,sample(15,15));
        assertEquals(0xff4bb8ff,paint.plane().path.color);
        click("paint_path_up","paint_path_remove");
        assertEquals(0,sample(25,25));
        click("paint_undo");
        assertEquals(0xff4bb8ff,sample(25,25));
    }

    @Test void twoMasksCutALocalHoleWithoutErasingTheDrawingAndCanRasterizeIndependently() {
        second();
        click("paint_mask","paint_paths","paint_path_new","paint_path_rect");
        drag(14,14,17,17);
        click("paint_mask","paint_paths","paint_path_operation","paint_path_back");
        assertEquals(0,sample(4,4));
        assertEquals(0xffffce57,sample(12,12));
        assertEquals(0,sample(16,16));
        click("paint_rasterize");
        assertNotNull(paint.plane().path);
        assertEquals(TitlePath.Mode.DRAW,paint.plane().path.mode);
        assertFalse(paint.plane().mask.isEmpty());
        assertEquals(0,sample(16,16));
        click("paint_undo","art_insert");
        assertEquals(14,project().get("version").getAsInt());
        assertEquals(3,plane(project()).getAsJsonArray("paths").size());
    }

    @Test void hiddenMotionPathsNeverTurnTheTextIntoAnEmptyTexture() {
        click("paint_path_motion","paint_paths","paint_path_hide");
        assertEquals(0, paint.art.motion(500, 1000, false));
        assertTrue(paint.art.missing(500, media));
        paint.plane().hidden = true;
        assertTrue(paint.art.missing(500, media));
        paint.plane().hidden = false;
        paint.plane().path.hidden = false;
        paint.plane().frame = 1;
        paint.art.frames = 2;
        assertTrue(paint.art.missing(0, media));
    }

    @Test void vectorLayerLimitNeverChangesTheActivePathIntoAPendingStroke() {
        while (paint.art.layers.size() < TitleArtwork.MAX_LAYERS) paint.art.layers.add(new TitleArtwork.Plane());
        point("paint_path_fill");
        assertThrows(AssertionError.class, () -> point("paint_path_add"));
        point("paint_path_fill");
    }

    @Test void vectorGradientAxisCanBeRedrawnReversedAndMovedWithTheWholeShape() {
        click("paint_path_gradient", "paint_path_axis");
        drag(3, 8, 16, 8);
        assertEquals(sample(7, 5), sample(7, 14));
        assertNotEquals(sample(7, 5), sample(13, 5));
        int before = sample(7, 5);
        click("paint_path_ramp", "ramp_reverse", "ramp_ok");
        assertNotEquals(before, sample(7, 5));
        click("paint_undo");
        assertEquals(before, sample(7, 5));
        panel.key(86, ++now);
        drag(5, 5, 10, 10);
        assertEquals(before, sample(12, 10));
        click("art_insert");
        assertEquals(17, project().get("version").getAsInt());
        var restored = TitleProject.read(project());
        assertNotNull(restored);
        assertEquals(before, restored.styles.get(0).layers.get(2).art.frame(0, media).getRGB(12, 10));
        var invalid = project();
        plane(invalid).getAsJsonObject("path").getAsJsonObject("axis").addProperty("a", 0);
        assertNull(TitleProject.read(invalid));
    }

    @Test void vectorAlphaAndItsMidpointsSurviveRasterizationInArtworkHistory() {
        click("paint_path_ramp", "ramp_opacity");
        enter("ramp_alpha", "0");
        enter("ramp_midpoint", "25");
        click("ramp_ok");
        int before = sample(6, 6);
        assertTrue((before >>> 24) > 110 && (before >>> 24) < 150);
        assertTrue((sample(15, 15) >>> 24) > 200);
        click("paint_rasterize", "art_insert");
        assertEquals(16, project().get("version").getAsInt());
        var restored = TitleProject.read(project());
        assertNotNull(restored);
        assertEquals(before, restored.styles.get(0).layers.get(2).art.frame(0, media).getRGB(6, 6));
        var old = project();
        old.addProperty("version", 13);
        assertNull(TitleProject.read(old));
    }

    @Test void motionPathAddsToDrawingCanBeReversedAndNeverAltersPrivateRaster() {
        click("paint_paths", "paint_path_new", "paint_path_line");
        drag(2,2,22,14);
        click("paint_path_motion");
        assertEquals(10f,paint.art.motion(500,1000,false));
        assertEquals(6f,paint.art.motion(500,1000,true));
        assertEquals(0xffffce57,sample(6,6));
        click("paint_paths","paint_path_reverse");
        assertEquals(-10f,paint.art.motion(500,1000,false));
        click("paint_path_hide");
        assertEquals(0f,paint.art.motion(500,1000,false));
        click("paint_path_hide","art_insert");
        var doc=TitleProject.read(project());
        assertNotNull(doc);
        assertEquals(-10f,doc.styles.get(0).layers.get(2).art.motion(500,1000,false));
    }

    @Test void duplicateAndTranslateRetainSeparateNodesAtLimitsAndAcrossCleanImport() throws Exception {
        click("paint_paths","paint_path_duplicate","paint_path_move");
        drag(4,4,29,25);
        assertEquals(2,paint.plane().path.nodes.get(0).x);
        assertEquals(0xffffce57,sample(30,30));
        click("paint_undo");
        assertEquals(0,sample(30,30));
        click("paint_redo","paint_path_ramp","ramp_add");
        enter("ramp_hex","FF87BB33");
        click("ramp_ok","art_insert");
        var data=project();
        assertEquals(14,data.get("version").getAsInt());
        var paths=plane(data).getAsJsonArray("paths");
        assertFalse(paths.get(0).getAsJsonObject().has("ramp"));
        assertTrue(paths.get(1).getAsJsonObject().has("ramp"));
        Path file=directory.resolve("窗棂.areahints");
        TitleArchive.write(file,new TitleDocument("窗棂",panel.draft()),media,Set.of());
        var received=TitleArchive.read(file,new TitleMedia(directory.resolve("clean"),null));
        assertEquals(data,received.project.toJson());
        var original=received.project.styles.get(0).layers.get(2).art;
        BufferedImage image=TitlePaintPanel.composite(original,media,0);
        assertEquals(0xffffce57,image.getRGB(4,4));
        assertTrue((image.getRGB(28,28)>>>24)>0);
        click("show_content","image_vector","paint_paths","paint_path_active+","paint_path_back");
        enter("paint_path_x","9");
        click("art_copy");
        assertNotEquals(data,project());
        assertEquals(data,received.project.toJson());
    }

    @Test void newPathWithoutAnyNodesDoesNotLeaveAnEmptyPathOnSave() {
        width=320; height=180;
        click("paint_paths","paint_path_new","art_insert");
        assertEquals(10,project().get("version").getAsInt());
        assertTrue(plane(project()).has("path"));
        assertFalse(plane(project()).has("paths"));
    }

    @Test void historyNeedsNewFormatEvenAfterCollapsingToOnePathAndPaintRemainsUndoable() {
        second();
        click("paint_paths","paint_path_remove","art_insert");
        assertEquals(14,project().get("version").getAsInt());
        assertTrue(plane(project()).has("path"));
        var loaded=TitleProject.read(project());
        assertNotNull(loaded);
        var opened=new TitlePaint(loaded.styles.get(0).layers.get(2).art,media);
        assertEquals(1,opened.plane().count());
        opened.restore(false);
        assertEquals(2,opened.plane().count());
        assertEquals(0xff4bb8ff,opened.preview(0).getRGB(25,25));
    }

    @Test void linkedMaskAndShapeDoNotFlattenWhenSwitchingLayers() {
        second();
        click("paint_paths","paint_path_active-","paint_path_hide","paint_path_back","paint_path_add");
        drag(2,2,8,8);
        assertEquals(2,paint.art.layers.size());
        assertEquals(2,paint.art.layers.get(0).count());
        assertTrue(paint.art.layers.get(0).path.hidden);
        assertEquals(1,paint.art.layers.get(1).count());
    }

    @Test void legacyAndNewFieldsCannotConflictAndLimitsApplyToHistoryAsWell() {
        second();
        click("art_insert");
        JsonObject invalid=project();
        JsonObject p=plane(invalid);
        p.add("path",p.getAsJsonArray("paths").get(0).deepCopy());
        assertNull(TitleProject.read(invalid));
        invalid=project();
        var paths=plane(invalid).getAsJsonArray("paths");
        paths.get(1).getAsJsonObject().addProperty("operation","BOGUS");
        assertNull(TitleProject.read(invalid));
        invalid=project();
        paths=plane(invalid).getAsJsonArray("paths");
        while(paths.size()<=16) paths.add(paths.get(0).deepCopy());
        assertNull(TitleProject.read(invalid));
        invalid=project();
        invalid.addProperty("version",10);
        assertNull(TitleProject.read(invalid));
    }
}
