package areahint.titleeditor;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 经屏幕公开投递入口导入 SVG，再从矢量页改节点、导出、复读，包含损坏文件的原子性检查。 */
class TitleSvgTest extends TitleControls {
    @TempDir Path root;
    private Path original;

    @BeforeEach void start() {
        width = 720;
        height = 450;
        panel.projects(root, () -> {});
        click("tab_create");
    }

    private static String svg(String elements) {
        return "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 64 64'>" + elements + "</svg>";
    }

    private void drop(String content) throws IOException {
        original = root.resolve("海岬.SVG");
        Files.writeString(original, content);
        panel.importFiles(List.of(original));
    }

    private TitlePaint paint() {
        assertNotNull(get(panel, "art"), "拖入矢量文件后应进入绘画");
        var editor = get(get(panel, "art"), "paint");
        assertNotNull(editor, "SVG 必须保留为可编辑矢量");
        return (TitlePaint) get(editor, "p");
    }

    private void export(String name) {
        click("art_svg");
        enter("svg_name", name);
        click("svg_export");
        point("svg_done");
        click("svg_done");
    }

    private Path file(String name) { return root.resolve("title-exports").resolve(name + ".svg"); }
    private int pixel(int x, int y) { return paint().preview(0).getRGB(x, y); }

    @Test void importComplexCommandsKeepsBezierHandlesThenProjectsReopenWithoutTheSourceFile() throws Exception {
        drop(svg("<path d='M3 3h40 v12 L40 20 Q36 26,30 20 T19 20 c-2 -3 -5 -3 -7 0 "
                + "s-4 2 -5 0 A 5 7 0 0 1 3 13 z' fill='#5be' stroke='#333' stroke-width='2'/>"));
        var path = paint().path();
        assertTrue(path.closed && path.fill);
        assertEquals(0xff55bbee, path.color);
        assertEquals(0xff333333, path.stroke);
        assertEquals(2, path.size);
        assertEquals(43, path.nodes.get(1).x);
        assertEquals(15, path.nodes.get(2).y);
        assertNotEquals(0, path.nodes.get(3).outY);
        assertTrue(path.nodes.size() >= 9);
        assertTrue(path.nodes.get(7).outX != 0 || path.nodes.get(7).outY != 0);
        enter("paint_path_x", "5");
        click("art_insert");
        var data = panel.draft().project().toJson();
        assertEquals(17, data.get("version").getAsInt());
        assertFalse(data.toString().contains("海岬"));
        var art = panel.workspace.layer().art;
        assertEquals(5, art.layers.get(0).path.nodes.get(0).x);
        var archive = root.resolve("海湾.areahints");
        TitleArchive.write(archive, new TitleDocument("海湾", panel.draft()), new TitleMedia(root, null), Set.of());
        TitleMedia clean = new TitleMedia(root.resolve("receiver"), null);
        TitleDocument doc = TitleArchive.read(archive, clean);
        assertTrue(TitleResources.files(doc).isEmpty());
        assertTrue(TitleArtwork.same(art, doc.project.styles.get(0).layers.get(2).art));
        click("undo");
        assertEquals(2, panel.draft().style().layers.size());
    }

    @Test void viewBoxAndLocalUseHonorTransformAndPresentationInheritance() throws Exception {
        drop("<svg xmlns='http://www.w3.org/2000/svg' width='128px' height='64' viewBox='-10 -10 64 64'>"
                + "<defs><rect id='stone' width='10' height='12' rx='2'/></defs>"
                + "<g transform='translate(4 2)' style='fill:rgb(12, 215, 89);fill-opacity:0.5'>"
                + "<use href='#stone' x='6' y='4'/><use href='#stone' x='22' y='4' fill='#ff0000'/>"
                + "</g><path display='none' d='M1 1 L5 6'/></svg>");
        assertEquals(128, paint().art.width);
        assertEquals(64, paint().art.height);
        assertEquals(128, pixel(56, 21) >>> 24);
        assertEquals(12, pixel(56, 21) >>> 16 & 255, 1);
        assertEquals(215, pixel(56, 21) >>> 8 & 255, 1);
        assertEquals(89, pixel(56, 21) & 255, 1);
        assertEquals(0xff0000, pixel(72, 21) & 0xffffff);
        assertEquals(0, pixel(12, 10));
        assertEquals(2, paint().plane().count());
        assertTrue(paint().plane().path.nodes.size() >= 8);
    }

    @Test void commonGeometryAndEllipticArcsScaleIntoTheCanvasWithoutRasterInk() throws Exception {
        drop("<svg width='1024' height='512' viewBox='0 0 128 64'>"
                + "<circle cx='12' cy='32' r='8' fill='red'/><ellipse cx='35' cy='32' rx='8' ry='5'/>"
                + "<polygon points='48,22 52,36 63,22'/><polyline fill='none' stroke='#fff' points='66,22 73,36 75,22'/>"
                + "<line x1='76' y1='24' x2='88' y2='42' stroke='blue'/>"
                + "<path d='M90 32 A12,9 35 1,1 118,32 12 9 35 1 1 90 32Z' fill='#ffd860'/></svg>");
        assertEquals(512, paint().art.width);
        assertEquals(256, paint().art.height);
        var layer = paint().plane();
        assertEquals(6, layer.count());
        assertEquals("", layer.ink);
        assertEquals("", layer.source);
        assertEquals(0xffff0000, pixel(48, 128));
        assertTrue(layer.path(5).nodes.size() >= 4);
        assertTrue(layer.path(5).nodes.stream().anyMatch(n -> n.outX != 0 || n.outY != 0));
    }

    @Test void gradientDirectionAndOpacityStayEditableAfterRoundTripAndExternalRecolor() throws Exception {
        drop(svg("<defs><linearGradient id='dawn' x1='0%' y1='0%' x2='100%' y2='0%'>"
                + "<stop offset='0' stop-color='#ff0000' stop-opacity='.2'/>"
                + "<stop offset='50%' style='stop-color:#00ff00;stop-opacity:1'/>"
                + "<stop offset='1' stop-color='#0000ff' stop-opacity='.8'/></linearGradient></defs>"
                + "<rect x='2' y='3' width='60' height='55' fill='url(#dawn)'/>"));
        var path = paint().path();
        assertTrue(path.gradient);
        assertTrue(path.ramp.usesOpacity());
        assertEquals(1, path.ramp.stops.size());
        assertEquals(pixel(12, 12), pixel(12, 43));
        assertTrue((pixel(31, 14) >>> 24) > 245);
        assertTrue((pixel(12, 20) >>> 24) < (pixel(45, 20) >>> 24));
        var before = paint().art.copy();
        export("晨风");
        assertTrue(TitleArtwork.same(before, paint().art));
        String xml = Files.readString(file("晨风"));
        assertTrue(xml.contains("<linearGradient") && xml.contains("<path") && xml.contains("stop-opacity"));
        assertFalse(xml.contains("data:image") || xml.contains("海岬") || xml.contains("file:"));
        click("art_cancel");
        panel.importFiles(List.of(file("晨风")));
        assertTrue(TitleArtwork.same(before, paint().art));
        click("art_cancel");
        drop(svg("<rect x='4' y='4' width='55' height='55' fill='#123456'/>"));
        export("更新");
        click("art_cancel");
        String changed = Files.readString(file("更新")).replace("#123456", "#654321");
        drop(changed);
        assertEquals(0xff654321, pixel(22, 22), "外部修改后的标准 SVG 内容应生效");
    }

    @Test void radialGradientAndNestedTransformsUseTheActualShapeCoordinateSystem() throws Exception {
        drop(svg("<defs><radialGradient id='light' cx='50%' cy='50%' r='50%'>"
                + "<stop offset='0' stop-color='white'/><stop offset='100%' stop-color='#040506'/>"
                + "</radialGradient></defs><g transform='translate(32,32) rotate(90)'>"
                + "<rect x='-20' y='-10' width='40' height='20' fill='url(#light)'/></g>"));
        assertTrue((pixel(32, 32) & 255) > 210);
        assertTrue((pixel(32, 49) & 255) < 50);
        assertEquals(0, pixel(45, 32));
        assertEquals(TitleGradient.Geometry.RADIAL, paint().path().ramp.geometry);
        click("paint_path_ramp", "ramp_opacity", "ramp_add");
        enter("ramp_alpha", "30");
        click("ramp_ok", "art_insert");
        var p = panel.draft().project();
        assertEquals(17, p.toJson().get("version").getAsInt());
        assertTrue(p.sameAs(TitleProject.read(p.toJson())));
    }

    @Test void compoundHolesDoNotEraseAnEarlierShapeAndExportKeepsContourOperations() throws Exception {
        drop(svg("<rect x='3' y='3' width='58' height='58' fill='#5A11CC'/>"
                + "<path d='M7 7H55V55H7Z M20 20 h20 v20 h-20Z' fill='#EEE' fill-rule='evenodd'/>"));
        assertEquals(0xff5a11cc, pixel(31, 31));
        assertEquals(0xffeeeeee, pixel(11, 11));
        assertEquals(2, paint().art.layers.size());
        var before = paint().art.copy();
        export("方环");
        assertTrue(Files.readString(file("方环")).contains("<mask"));
        click("art_cancel");
        panel.importFiles(List.of(file("方环")));
        assertTrue(TitleArtwork.same(before, paint().art));
        assertEquals(0xff5a11cc, pixel(31, 31));
    }

    @Test void dropAppendsLayersAsOneUndoStepAndDoesNotDisturbTheTimelineOrExistingStrokes() throws Exception {
        click("tab_paint", "art_new", "paint_canvas");
        var before = paint().art.copy();
        drop(svg("<circle cx='32' cy='32' r='14' fill='#f00'/>"));
        assertEquals(32, paint().art.width);
        assertEquals(2, paint().art.layers.size());
        assertEquals(0xffff0000, pixel(16, 16));
        click("paint_undo");
        assertTrue(TitleArtwork.same(before, paint().art));
        click("paint_redo");
        assertEquals(2, paint().art.layers.size());
        click("art_svg");
        enter("svg_name", "混合");
        click("svg_export");
        assertFalse(Files.exists(file("混合")), "包含像素原稿的可见画面不能静默漏层");
        click("svg_scope", "svg_export");
        assertTrue(Files.isRegularFile(file("混合")));
        click("svg_done","art_cancel","art_cancel");
        assertFalse(panel.canUndo());
    }

    @Test void explicitExportHasSafeNamesAndNeverOverwritesOrExposesHiddenArtwork() throws Exception {
        drop(svg("<rect x='2' y='2' width='55' height='55' fill='#112233'/>"
                + "<circle cx='30' cy='30' r='14' fill='#ddff88'/>"));
        click("paint_paths","paint_path_hide","paint_path_back");
        assertTrue(panel.key(69, ++now, true, true));
        enter("svg_name", "../bad");
        click("svg_export");
        assertFalse(Files.exists(root.resolve("bad.svg")));
        enter("svg_name", "本地试验");
        click("svg_export", "svg_done");
        String result = Files.readString(file("本地试验"));
        assertFalse(result.contains("#112233") || result.contains(String.valueOf(0xff112233)));
        export("本地试验");
        assertEquals(result, Files.readString(file("本地试验")));
        assertTrue(Files.isRegularFile(file("本地试验-2")));
        assertFalse(TitleMedia.validId("本地试验.svg"), "原始 SVG 不能作为媒体引用夹带进工程");
    }

    @Test void simpleClassStylesFollowPresentationSpecificityWithoutFetchingResources() throws Exception {
        drop(svg("<defs><style type='text/css'>/* local */ .sea,.ink{fill:#33bbff;stroke:#442288;stroke-width:2}"
                + "rect.sea {fill:#55AA77} #beach {fill:#AA3300}</style></defs>"
                + "<rect class='sea' width='18' height='30' x='2' y='4' fill='#000000'/>"
                + "<rect class='sea' id='beach' x='24' y='4' width='14' height='30'/>"
                + "<rect class='ink' style='fill: #ffeebb' width='14' height='30' x='42' y='4'/>"));
        assertEquals(0xff55aa77, pixel(12, 16));
        assertEquals(0xffaa3300, pixel(30, 12));
        assertEquals(0xffffeebb, pixel(48, 12));
        assertEquals(2, paint().plane().path.size);
        var before = paint().art.copy();
        drop(svg("<style>@import url(https://example.org);</style><circle cx='5' cy='5' r='2'/>"));
        assertTrue(TitleArtwork.same(before, paint().art));
        drop(svg("<style>circle{fill:url(https://example.org/a)}</style><circle cx='5' cy='5' r='2'/>"));
        assertTrue(TitleArtwork.same(before, paint().art));
    }

    @Test void svgClipPathBecomesAnEditableMaskWithoutModifyingUnderlyingLayers() throws Exception {
        drop(svg("<defs><clipPath id='window'><circle cx='20' cy='20' r='12'/></clipPath></defs>"
                + "<rect x='1' y='1' width='62' height='62' fill='#204060'/>"
                + "<g transform='translate(8 10)' clip-path='url(#window)'>"
                + "<rect width='42' height='36' fill='#ffd877'/></g>"));
        assertEquals(2, paint().art.layers.size());
        assertTrue(paint().plane().has(TitlePath.Mode.MASK));
        assertEquals(0xffffd877, pixel(28, 30));
        assertEquals(0xff204060, pixel(10, 13));
        var before = paint().art.copy();
        export("窗");
        click("art_cancel");
        panel.importFiles(List.of(file("窗")));
        assertTrue(TitleArtwork.same(before, paint().art));
        click("paint_paths", "paint_path_active", "paint_path_hide");
        assertEquals(0xffffd877, pixel(10, 13));
    }

    @Test void symbolReuseMapsViewboxesSeparatelyAndCyclesAreRejected() throws Exception {
        drop(svg("<defs><symbol id='dot' viewBox='0 0 10 10'><circle cx='5' cy='5' r='4'/></symbol></defs>"
                + "<use href='#dot' x='4' y='4' width='20' height='20' fill='#e03020'/>"
                + "<use href='#dot' x='32' y='25' width='30' height='30' fill='#42f5d4'/>"));
        assertEquals(0xffe03020, pixel(14, 14));
        assertEquals(0xff42f5d4, pixel(47, 40));
        assertEquals(0, pixel(26, 28));
        var copy = paint().art.copy();
        drop(svg("<defs><symbol id='loop' viewBox='0 0 20 20'><use href='#loop'/></symbol></defs><use href='#loop'/>"));
        assertTrue(TitleArtwork.same(copy, paint().art));
    }

    @Test void repeatedSubpathCommandsPreserveNonzeroIslandsRegardlessOfSubpathOrder() throws Exception {
        drop(svg("<path fill='#3388ee' d='M22 22h18v18h-18z M3 3h58v58h-58z M12 12v40h40v-40z'/>"));
        assertEquals(0xff3388ee, pixel(6, 6));
        assertEquals(0, pixel(15, 15));
        assertEquals(0xff3388ee, pixel(30, 30));
    }

    @Test void fractionalNodesHandlesAndStrokeSurviveUndoReversalAndRepeatedExports() throws Exception {
        drop(svg("<path fill='none' stroke='#00ff66' stroke-linecap='round' stroke-linejoin='round' "
                + "stroke-width='1.5' d='M4.25 7.125 C9.5 10.75 23.125 29.625 31.75 41.125'/>"));
        var original = paint().art.copy();
        export("细线");
        String text = Files.readString(file("细线"));
        assertTrue(text.contains("M4.25 7.125C9.5 10.75 23.125 29.625 31.75 41.125"));
        assertTrue(text.contains("stroke-width=\"1.5\""));
        click("paint_paths", "paint_path_reverse");
        export("反向");
        assertTrue(Files.readString(file("反向")).contains("M31.75 41.125C23.125 29.625 9.5 10.75 4.25 7.125"));
        click("paint_undo");
        assertTrue(TitleArtwork.same(original, paint().art));
        click("art_insert");
        var doc = panel.draft().project().toJson();
        assertEquals(17, doc.get("version").getAsInt());
        assertTrue(TitleArtwork.same(original, TitleProject.read(doc).styles.get(0).layers.get(2).art));
        doc.addProperty("version", 10);
        assertNull(TitleProject.read(doc));
    }

    @Test void nativeExportOfIntegerSvgCoordinatesPreservesCanvasEdges() throws Exception {
        drop(svg("<rect width='64' height='64' fill='#7de2ea'/>"));
        assertEquals(0xff7de2ea, pixel(0, 0));
        assertEquals(0xff7de2ea, pixel(63, 63));
        export("完整");
        assertTrue(Files.readString(file("完整")).contains("M0 0L64 0L64 64L0 64Z"));
    }

    @Test void externalRecolorOfExportedClipUsesTheStandardLuminanceMask() throws Exception {
        drop(svg("<defs><clipPath id='cut'><circle cx='32' cy='32' r='13'/></clipPath></defs>"
                + "<rect clip-path='url(#cut)' x='4' y='4' width='56' height='56' fill='#beef04'/>"));
        export("遮罩");
        String changed = Files.readString(file("遮罩")).replace("#BEEF04", "#087C55");
        click("art_cancel");
        drop(changed);
        assertEquals(0xff087c55, pixel(30, 30));
        assertEquals(0, pixel(12, 12));
        assertTrue(paint().plane().has(TitlePath.Mode.MASK));
    }

    @Test void blackVectorInAWhiteMaskMakesARealHole() throws Exception {
        drop(svg("<defs><mask id='ring'><rect width='100%' height='100%' fill='white'/>"
                + "<rect x='22' y='22' width='20' height='20' fill='black'/></mask></defs>"
                + "<circle cx='32' cy='32' r='25' fill='gold' mask='url(#ring)'/>"));
        assertEquals(0, pixel(32, 32));
        assertEquals(0xffffd700, pixel(15, 32));
        assertEquals(0, pixel(4, 32));
    }

    @Test void windowsLineEndingsRetainOriginalCurveDataAndHiddenNodesStayPrivate() throws Exception {
        drop(svg("<path d='M5.125 3H50V55H5.125Z' fill='#3366ee'/>"));
        click("paint_path_ramp","ramp_add","ramp_curve","ramp_opacity","ramp_add");
        enter("ramp_alpha", "55");
        click("ramp_ok");
        var art = paint().art.copy();
        export("换行");
        String xml = Files.readString(file("换行"));
        click("art_cancel","art_cancel");
        drop("\ufeff" + xml.replace("\n", "\r\n"));
        assertTrue(TitleArtwork.same(art, paint().art));
    }

    @Test void gradientTransformUsesActualCurveExtremaRatherThanTheControlHull() throws Exception {
        drop(svg("<defs><linearGradient id='v' x1='0' y1='0' x2='0' y2='1'>"
                + "<stop offset='0' stop-color='white'/><stop offset='1' stop-color='black'/>"
                + "</linearGradient></defs><path d='M4 30Q32 6 60 30V55H4Z' fill='url(#v)'/>"));
        assertEquals(18, paint().path().axis.y, .000001);
        assertEquals(37, paint().path().axis.b, .000001);
        assertThrows(IllegalArgumentException.class, () -> TitleSvgPath.parse("M1 1Q5 6"));
    }

    @Test void reflectedFillInAWideShapeKeepsItsDirectionWhenOnlyStandardSvgRemains() throws Exception {
        drop(svg("<rect x='6' y='8' width='40' height='20' fill='#222'/>"));
        click("paint_path_ramp");
        enter("ramp_hex", "FF000000");
        click("ramp_prev");
        enter("ramp_hex", "FFFFFFFF");
        click("ramp_geometry", "ramp_geometry", "ramp_ok");
        var before = paint().preview(0);
        export("映照");
        var standard = Files.readString(file("映照")).replaceFirst("(?s)<metadata[^>]*>.*?</metadata>", "");
        click("art_cancel","art_cancel");
        drop(standard);
        for (int[] p : List.of(new int[]{26, 10}, new int[]{8, 17}, new int[]{34, 22}))
            assertEquals(before.getRGB(p[0], p[1]), pixel(p[0], p[1]));
    }

    @Test void handEditedBezierFallbackKeepsCurveBoundsAndNeverReadsHiddenMetadata() throws Exception {
        drop(svg("<path d='M5 30Q30 2 55 30V50H5Z' fill='#EEE'/>"));
        click("paint_path_ramp","ramp_geometry","ramp_ok");
        export("远山");
        var xml = Files.readString(file("远山"));
        assertTrue(xml.contains("gradientTransform=\"matrix(25 0 0 17 30 33)\""), xml.substring(xml.indexOf("<defs>")));
        click("art_cancel","art_cancel");
        drop(xml.replaceFirst("(?s)<metadata[^>]*>.*?</metadata>", ""));
        assertEquals(TitleGradient.Geometry.RADIAL, paint().path().ramp.geometry);
        assertEquals(17, paint().path().axis.d, .0001);
    }

    @Test void unsupportedOrUntrustedSvgCannotAlterAnExistingArtwork() throws Exception {
        click("tab_paint", "art_vector", "paint_path_rect", "paint_canvas");
        var before = paint().art.copy();
        for (String bad : List.of("<!DOCTYPE svg [<!ENTITY a 'bad'>]>" + svg("<title>&a;</title>"),
                svg("<script/>"), svg("<image href='https://example.org/remote.png'/>"),
                svg("<path onload='none' d='M1 1 L20 20'/>"), svg("<use href='#loop' id='loop'/>"),
                svg("<rect width='5' height='7' fill='url(file:///ignored)'/>"), svg("<text>域名</text>"),
                svg("<path d='M0 0 C1 1 4 3'/>"), svg("<path d='M0 0 A3 5 0 7 2 16 16'/>"),
                svg("<path d='M0 0 L1e999 2'/>"), svg("<rect width='-1' height='12'/>"),
                svg("<g>".repeat(40) + "<rect width='5' height='5'/>" + "</g>".repeat(40)),
                svg("<path d='M0 0" + " L1 1".repeat(129) + "'/>"), "<svg>")) {
            drop(bad);
            assertTrue(TitleArtwork.same(before, paint().art), bad);
            assertNotNull(get(get(panel,"art"), "message"), bad);
        }
        assertFalse(Files.exists(root.resolve("title-exports")));
    }
}
