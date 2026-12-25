package areahint.titleeditor;

import areahint.font.TitleFont;
import areahint.font.TitleSprites;
import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 用真实图集坐标检查边角、切口和可见并集，避免只验证序列化字段。 */
class TitleBackdropTest implements TitleLayout.Painter {
    private final TitleProject project = new TitleProject(TitleTiming.DEFAULT);
    private final TitleProject.Style style = project.styles.get(0);
    private final Layer main = style.layers.get(0), sub = style.layers.get(1), art = new Layer(Source.IMAGE);
    private final TitleBackdrop frame = art.format.backdrop;
    private final List<TitleLayout.Bounds> bounds = new ArrayList<>();
    private final List<Piece> pieces = new ArrayList<>();
    private final TitleMedia media;
    private final TitleSprites atlas;
    private TitleFont selectedFont;
    private record Piece(float x, float y, float width, int u, int v, float alpha) {}

    TitleBackdropTest(@TempDir Path dir) throws Exception {
        media = new TitleMedia(dir, null);
        BufferedImage sheet = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 8; i++) for (int j = 0; j < 8; j++) sheet.setRGB(64+i, 32+j, 0xffffffff);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(sheet, "png", out);
        atlas = new TitleSprites(id -> new ByteArrayInputStream(out.toByteArray()));
        art.art = new TitleArtwork(12, 8);
        var plane = new TitleArtwork.Plane();
        plane.source = media.store(sheet.getSubimage(64, 32, 12, 8));
        art.art.layers.add(plane);
        style.layers.add(0, art);
        frame.union = frame.nineSlice = true;
        frame.targets.add(main);
        frame.targets.add(sub);
        java.util.Arrays.fill(frame.slice, 2);
        frame.padding[0] = 7;
        frame.padding[1] = 5;
        frame.padding[2] = 9;
        frame.padding[3] = 4;
    }

    public TitleMedia media() { return media; }
    public TitleSprites sprites() { return atlas; }
    public TitleFont typeface() { return selectedFont; }
    public Object metricsKey() { return selectedFont == null ? this : selectedFont; }
    public float advance(TitleContext.Part part) {
        var glyph = selectedFont == null ? null : selectedFont.cluster(part.text);
        return glyph == null ? width(part.text) : glyph.advance;
    }
    public float width(String s) { return 8 * s.length(); }
    public List<String> wrap(String s, int w, float z) { throw new AssertionError(); }
    public void decoration(float x, float y, float w, float a) { fail(); }
    public void line(List<TitleContext.Part> parts, float x, float y, float z, float a, long ms) {}
    public void sprite(TitleFont.Glyph g, float x, float y, float z, float a, boolean shadow) {
        pieces.add(new Piece(x + g.dx * z / 4, y + g.dy * z / 4, g.width * z / 4, g.u, g.v, a));
    }

    private void draw(String name, String subtitle, long ms) {
        bounds.clear();
        pieces.clear();
        TitleContext entry = TitleContext.create("world", null, null, "simple",
                new TitleContext.Node(name, 1, null, null, "#123456", subtitle, null), key -> null);
        TitleLayout.draw(TitleSequence.preview(style, entry, ms), 320, 180, 1, 1, 9, this, bounds::add);
    }

    @Test void unionUsesFinalTextBoundsAndCollapsesMissingSubtitle() {
        main.clips.get(0).animation.units.target = TitleUnits.Target.CHARACTER;
        draw("HH", "HHHH/nH", 150);
        assertEquals(3, bounds.size());
        var box = bounds.get(0);
        assertEquals(137, box.left);
        assertEquals(185, box.right);
        assertEquals(40, box.top);
        assertEquals(82, box.bottom);
        draw("HH", "HHHH/nH", 550);
        assertEquals(box.left, bounds.get(0).left);
        assertEquals(box.bottom, bounds.get(0).bottom);
        assertEquals(9, pieces.size());
        assertEquals(new Piece(137, 40, 2, 0, 0, 1), pieces.get(0));
        assertEquals(new Piece(183, 80, 2, 10, 6, 1), pieces.get(8));
        assertEquals(44, pieces.get(4).width);
        draw("HH", null, 550);
        assertEquals(2, bounds.size());
        assertEquals(145, bounds.get(0).left);
        assertEquals(58, bounds.get(0).bottom);
        main.hidden = true;
        draw("HH", null, 550);
        assertTrue(bounds.isEmpty());
        assertTrue(pieces.isEmpty());
    }

    @Test void smallTargetsAndCenterWipeRespectMarginsAndClampWithoutNegativeSlices() {
        frame.maxHeight = art.format.maxWidth = 3;
        draw("HH", null, 550);
        assertEquals(4, pieces.size());
        for (Piece piece : pieces) assertEquals(1.5f, piece.width);
        frame.maxHeight = art.format.maxWidth = 0;
        art.clips.get(0).animation.put(Property.APERTURE, new Key(0, 50));
        draw("HH", null, 550);
        assertEquals(3, pieces.size());
        for (Piece piece : pieces) {
            assertEquals(153, piece.x);
            assertEquals(16, piece.width, .001);
        }
    }

    @Test void exactRevealClipsGlyphPixelsInsteadOfFadingTheWholeCharacter() {
        style.layers.remove(art);
        main.format.backdrop.glyphCrop = true;
        main.clips.get(0).animation.put(Property.REVEAL, new Key(0, 50));
        draw("H", null, 550);
        assertEquals(1, pieces.size());
        assertEquals(4, pieces.get(0).width);
        assertEquals(1, pieces.get(0).alpha);
        main.art = art.art;
        main.textureSpeed = 4;
        main.clips.get(0).animation.put(Property.REVEAL, new Key(0, 100));
        main.clips.get(0).animation.put(Property.APERTURE, new Key(0, 50));
        draw("H", null, 550);
        assertEquals(1, pieces.size());
        assertEquals(158, pieces.get(0).x);
        assertEquals(4, pieces.get(0).width);
        assertEquals(1, pieces.get(0).alpha);
    }

    @Test void realTypefacesUseTheirOwnGlyphAdvancesForCutEdgesAndBounds(@TempDir Path root) throws Exception {
        var files = List.of("C:/Windows/Fonts/arial.ttf", "C:/Windows/Fonts/times.ttf",
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSerif.ttf",
                "/System/Library/Fonts/Supplemental/Arial.ttf", "/System/Library/Fonts/Supplemental/Times New Roman.ttf")
                .stream().map(Path::of).filter(java.nio.file.Files::isRegularFile).limit(2).toList();
        org.junit.jupiter.api.Assumptions.assumeTrue(files.size() == 2);
        main.format.backdrop.glyphCrop = true;
        main.clips.get(0).animation.put(Property.APERTURE, new Key(0, 50));
        for (Path file : files) {
            var draft = new areahint.font.TitleFontStore(root).edit();
            assertTrue(draft.drop(List.of(file)));
            selectedFont = draft.preview();
            draw("H", null, 550);
            float w = selectedFont.cluster("H").advance;
            assertEquals(w + 16, bounds.get(0).right - bounds.get(0).left, .001);
            assertEquals(10, pieces.size());
            Piece glyph = pieces.get(9);
            assertEquals(160 - w / 4, glyph.x, .26);
            assertEquals(w / 2, glyph.width, .26);
            assertEquals(1, glyph.alpha);
        }
    }

    @Test void nestedUnionMovesWithItsTargetsAndDetachesDeletedLayersWithoutRetargeting() {
        Layer outside = art.copy();
        outside.format.backdrop.targets.clear();
        outside.format.backdrop.targets.add(art);
        style.layers.add(0, outside);
        assertFalse(TitleFormat.accepts(style.layers, main, outside));
        draw("HH", "H", 550);
        float x = bounds.get(0).left;
        assertEquals(bounds.get(1).left - 7, x, .001);
        for (Layer layer : List.of(main, sub)) layer.clips.get(0).animation.put(Property.X, new Key(0, 13));
        draw("HH", "H", 550);
        assertEquals(x + 13, bounds.get(0).left, .001);
        style.layers.remove(art);
        TitleFormat.detach(style.layers);
        assertTrue(outside.format.backdrop.targets.isEmpty());
        draw("HH", "H", 550);
        assertEquals(2, bounds.size());
        assertTrue(pieces.isEmpty());
    }

    @Test void copyReorderAndSaveKeepInternalReferencesAndMixedCyclesAreRejected() {
        assertFalse(TitleFormat.accepts(style.layers, main, art));
        java.util.Collections.swap(style.layers, 0, 2);
        var copy = project.copy();
        assertTrue(project.sameAs(copy));
        var layers = copy.styles.get(0).layers;
        assertEquals(List.of(layers.get(1), layers.get(0)), layers.get(2).format.backdrop.targets);
        assertEquals(11, copy.toJson().get("version").getAsInt());
        assertTrue(copy.sameAs(TitleProject.read(copy.toJson())));
        main.format.anchor = TitleFormat.Anchor.LAYER;
        main.format.relative = art;
        assertNull(TitleProject.read(project.toJson()));
    }

    @Test void realGalleryBordersRemainFixedWhileExitsCropOrMoveThem() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !java.nio.file.Files.isDirectory(root.resolve("docs/area-title-examples"))) root = root.getParent();
        assertNotNull(root);
        for (String file : List.of("06-band", "09-side", "11-hud")) {
            var doc = TitleArchive.read(root.resolve("docs/area-title-examples/" + file + ".areahints"), media);
            var current = doc.project.styles.get(0);
            Layer image = current.layers.stream().filter(l -> l.source == Source.IMAGE).findFirst().orElseThrow();
            assertEquals(TitleFormat.Fit.MATCH_WIDTH, image.format.fit);
            image.format.backdrop.nineSlice = true;
            java.util.Arrays.fill(image.format.backdrop.slice, 4);
            long exit = current.timing.exitStartMs();
            for (String name : List.of("渡", "沿岸渡口".repeat(10), "Zürich・港・서울")) {
                TitleContext context = TitleContext.create("world", null, null, "simple",
                        new TitleContext.Node(name, 1, null, null, "#ffeecc", "西/n岸", null), key -> null);
                for (int w : new int[]{320, 427, 720}) {
                    float start = 0;
                    for (long ms : new long[]{exit, exit + current.timing.exitMs() / 2}) {
                        bounds.clear();
                        pieces.clear();
                        TitleLayout.draw(TitleSequence.preview(current, context, ms), w, w * 9 / 16,
                                2, 1, 9, this, bounds::add);
                        assertTrue(bounds.stream().anyMatch(b -> b.layer.source == Source.CURRENT));
                        var box = bounds.stream().filter(b -> b.layer == image).findFirst().orElseThrow();
                        assertFalse(pieces.isEmpty(), file);
                        float l = pieces.get(0).x;
                        float r = pieces.get(pieces.size() - 1).x + pieces.get(pieces.size() - 1).width;
                        if (ms == exit) {
                            start = l;
                            assertEquals(9, pieces.size(), file);
                            assertEquals(box.left, l, .001);
                            assertEquals(box.right, r, .001);
                            assertEquals(4, pieces.get(0).width, .001);
                            assertEquals(4, pieces.get(8).width, .001);
                            assertEquals(image.art.width - 4, pieces.get(8).u);
                            assertEquals(image.art.height - 4, pieces.get(8).v);
                        } else if (file.equals("09-side")) {
                            assertEquals(start - 9, l, .01);
                            assertEquals(4, pieces.get(0).width, .001);
                        } else {
                            assertEquals((box.right - box.left) / 2, r - l, .01);
                            assertEquals(file.equals("06-band") ? (box.right - box.left) / 4 : 0, l - box.left, .01);
                        }
                    }
                }
            }
        }
    }

    @Test void imageAndGlyphControlsRoundTripThroughArchiveAndUndo(@TempDir Path dir) throws Exception {
        var config = new areahint.data.ConfigData();
        config.setTitleProject(project);
        var ui = new TitleControls();
        ui.open(config, k -> k.substring(k.lastIndexOf('.') + 1));
        ui.width = 720;
        ui.height = 450;
        ui.click("tab_create", "show_typography", "nine_slice");
        ui.enter("slice_left", "3");
        ui.click("frame_back", "frame_union", "union_select", "frame_back", "frame_padding");
        ui.enter("pad_bottom", "12");
        ui.enter("min_height", "24");
        ui.click("track_1", "show_visual", "glyph_crop");
        assertTrue(ui.panel.workspace.layer().format.backdrop.glyphCrop);
        ui.click("undo");
        assertFalse(ui.panel.workspace.layer().format.backdrop.glyphCrop);
        ui.click("redo");
        Path file = dir.resolve("plate.areahints");
        TitleArchive.write(file, new TitleDocument("plate", ui.panel.draft()), media, java.util.Set.of());
        var clean = new TitleMedia(dir.resolve("clean"), null);
        var received = TitleArchive.read(file, clean);
        var rows = received.project.styles.get(0).layers;
        var plate = rows.get(0).format.backdrop;
        assertEquals(3, plate.slice[0]);
        assertEquals(12, plate.padding[3]);
        assertEquals(24, plate.minHeight);
        assertEquals(List.of(rows.get(2)), plate.targets);
        assertTrue(rows.get(1).format.backdrop.glyphCrop);
        assertTrue(received.project.sameAs(ui.panel.draft().project()));
        ui.panel.load(new TitleDraft(received, ""));
        ui.click("tab_create", "show_typography", "nine_slice");
        ui.enter("slice_left", "4");
        Path next = dir.resolve("revised.areahints");
        TitleArchive.write(next, new TitleDocument("revised", ui.panel.draft()), clean, java.util.Set.of());
        var reread = TitleArchive.read(next, new TitleMedia(dir.resolve("second"), null));
        assertEquals(4, reread.project.styles.get(0).layers.get(0).format.backdrop.slice[0]);
        assertEquals(3, plate.slice[0]);
    }
}
