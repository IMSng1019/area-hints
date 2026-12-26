package areahint.titleeditor;

import areahint.font.TitleFont;
import areahint.font.TitleSprites;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 图片图层没有伪造的地名，即使维度中没有普通域名也能独立播放。 */
class TitleArtworkLayoutTest implements TitleLayout.Painter {
    private final TitleProject project = new TitleProject(TitleTiming.DEFAULT);
    private final TitleProject.Style style = project.styles.get(0);
    private final Layer main = style.layers.get(0);
    private final List<TitleLayout.Bounds> boxes = new ArrayList<>();
    private final List<Draw> calls = new ArrayList<>();
    private final java.util.Map<TitleFont.Page, Integer> submissions = new java.util.IdentityHashMap<>();
    private final TitleMedia media;
    private final TitleSprites sprites;
    private record Draw(int argb, int width, float x, float y, float scale, float alpha) {}

    TitleArtworkLayoutTest(@TempDir Path dir) throws IOException {
        media = new TitleMedia(dir, null);
        BufferedImage atlas = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        atlas.setRGB(8 * ('H' % 16), 8 * ('H' / 16), 0xffffffff);
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        ImageIO.write(atlas, "png", file);
        sprites = new TitleSprites(path -> new ByteArrayInputStream(file.toByteArray()));
    }

    @Override public TitleMedia media() { return media; }
    @Override public TitleSprites sprites() { return sprites; }
    @Override public void sprite(TitleFont.Glyph glyph, float x, float y, float scale, float alpha, boolean shadow) {
        assertEquals(submissions.computeIfAbsent(glyph.page, page -> page.revision()), glyph.page.revision(),
                "同一次绘制不能边提交边改图集");
        int argb = glyph.page.pixels()[glyph.v * TitleFont.SIDE + glyph.u];
        calls.add(new Draw(argb, glyph.width, x, y, scale, alpha));
    }
    @Override public float width(String text) { return 6; }
    @Override public List<String> wrap(String text, int width, float scale) { return List.of(text); }
    @Override public void line(List<Part> parts, float x, float y, float scale, float alpha, long ms) {
        calls.add(new Draw(0, 0, x, y, scale, alpha));
    }
    @Override public void decoration(float left, float top, float width, float alpha) { fail(); }

    private List<Draw> render(List<TitleSequence.Frame> frames) {
        calls.clear();
        submissions.clear();
        boxes.clear();
        TitleLayout.draw(frames, 640, 360, 1, 1, 9, this, boxes::add);
        return List.copyOf(calls);
    }

    private TitleContext name(String value) {
        return TitleContext.create("world", null, null, "simple",
                new TitleContext.Node(value, 1, null, null, null, null, null), unused -> null);
    }

    private TitleArtwork art() throws IOException {
        TitleArtwork art = new TitleArtwork(2, 1);
        BufferedImage image = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xffffce57);
        image.setRGB(1, 0, 0xff8b4819);
        TitleArtwork.Plane plane = new TitleArtwork.Plane();
        plane.source = media.store(image);
        art.layers.add(plane);
        return art;
    }

    @Test void linkedArtworkAndGlyphClippingShareOneAtlasAndKeepTheirInstanceTransforms() throws IOException {
        Layer banner = new Layer(Source.IMAGE);
        banner.art = art();
        banner.motion = TitleProject.Motion.STATIC;
        banner.floating = true;
        project.components.add(new ArrayList<>(List.of(banner)));
        Layer link = TitleComponents.instance(project,0);
        link.x=10; link.y=4; link.scale=2;
        project.components.add(new ArrayList<>(List.of(link)));
        Layer root = TitleComponents.instance(project,1);
        root.opacity=.5f;
        root.x=15;
        style.layers.clear();
        style.layers.add(root);
        style.layers.add(banner.copy());
        var first=render(TitleSequence.preview(style,name("H"),500));
        assertEquals(2,first.size());
        assertEquals(0xffffce57,first.get(0).argb);
        assertEquals(.5f,first.get(0).alpha,.001);
        assertEquals(first.get(1).scale*2,first.get(0).scale,.01);
        assertSame(root,boxes.get(0).layer);
        assertTrue(boxes.get(0).contains(345,95));
        var loaded=TitleProject.read(project.toJson());
        assertNotNull(loaded);
        var hud=new TitleSequence();
        hud.trigger(loaded,name("H"),TitleProject.Visit.FIRST,5000);
        assertEquals(first,render(hud.frames(5500)));
    }

    @Test void imageLayerCanExistWithoutText() throws IOException {
        Layer layer = new Layer(Source.IMAGE);
        layer.art = art();
        layer.scale = 3;
        layer.opacity = .5f;
        layer.rotation = 90;
        layer.format.anchor = TitleFormat.Anchor.SCREEN;
        layer.format.pivotX = layer.format.pivotY = 50;
        style.layers.clear();
        style.layers.add(layer);
        TitleContext context = TitleContext.create("world", null, null, "simple", null, unused -> null);
        assertTrue(context.parts(layer).isEmpty());
        assertEquals(List.of(new Draw(0xffffce57, 2, 317, 178.5f, 12, .5f)),
                render(TitleSequence.preview(style, context, 500)));
        assertTrue(boxes.get(0).contains(320, 182));
        assertFalse(boxes.get(0).contains(322, 180));
    }

    @Test void textureFollowsLiveNameAndSourceClockAcrossSplitsSeekingAndHud() throws IOException {
        main.art = art();
        main.textureSpeed = 1;
        Layer image = new Layer(Source.IMAGE);
        image.art = art();
        image.format.anchor = TitleFormat.Anchor.LAYER;
        image.format.relative = main;
        image.format.pivotX = 100;
        image.x = 8;
        style.layers.add(image);
        List<Draw> shortName = render(TitleSequence.preview(style, name("H"), 500));
        assertEquals(2, shortName.size());
        assertEquals(8, boxes.get(1).left - boxes.get(0).right, .0001);
        assertEquals(0xffffce57, shortName.get(0).argb);
        List<Draw> longName = render(TitleSequence.preview(style, name("HHH"), 1000));
        assertEquals(4, longName.size());
        assertEquals(0xff8b4819, longName.get(0).argb);
        assertEquals(8, boxes.get(1).left - boxes.get(0).right, .0001);
        assertNotNull(TitleTimeline.split(style, main, main.clips.get(0), 800));
        TitleSequence hud = new TitleSequence();
        hud.trigger(project, name("HHH"), TitleProject.Visit.FIRST, 3500);
        assertEquals(longName, render(hud.frames(4500)));
        assertEquals(shortName, render(TitleSequence.preview(style, name("H"), 500)));
        main.source = Source.SUBTITLE;
        assertTrue(render(TitleSequence.preview(style, name("H"), 500)).isEmpty());
    }

    @Test void movingTheClipMovesTheFrameClockAndRevealsOnlyTheLeftPart() throws IOException {
        main.source = Source.IMAGE;
        main.art = art();
        main.art.frames = 2;
        main.art.layers.get(0).frame = 0;
        TitleArtwork.Plane second = main.art.layers.get(0).copy();
        second.frame = 1;
        second.flipX = true;
        main.art.layers.add(second);
        main.motion = TitleProject.Motion.STATIC;
        TitleTimeline.Clip clip = main.clips.get(0);
        clip.move(style, 100);
        clip.animation.put(TitleAnimation.Property.REVEAL, new TitleAnimation.Key(0, 50));
        assertTrue(render(TitleSequence.preview(style, name("H"), 99)).isEmpty());
        Draw start = render(TitleSequence.preview(style, name("H"), 100)).get(0);
        assertEquals(1, start.width);
        assertEquals(0xffffce57, start.argb);
        assertEquals(0xff8b4819, render(TitleSequence.preview(style, name("H"), 200)).get(0).argb);
        assertEquals(start, render(TitleSequence.preview(style, name("H"), 300)).get(0));
    }

    @Test void excludedTextureFallsBackToLiveTextWithoutHidingValidFrames() throws IOException {
        main.art = art();
        main.art.frames = 2;
        main.art.layers.get(0).frame = 0;
        TitleArtwork.Plane missing = new TitleArtwork.Plane();
        missing.source = "excluded.png";
        missing.frame = 1;
        main.art.layers.add(missing);
        assertEquals(0xffffce57, render(TitleSequence.preview(style, name("H"), 600)).get(0).argb);
        assertEquals(0, render(TitleSequence.preview(style, name("H"), 700)).get(0).width);
        assertEquals(0xffffce57, render(TitleSequence.preview(style, name("H"), 800)).get(0).argb);
    }

    @Test void screenFittedArtworkUsesItsFinalWidthForLeftAndRightAnchors() throws IOException {
        main.source = Source.IMAGE;
        main.art = art();
        main.format.fit = TitleFormat.Fit.MATCH_WIDTH;
        main.format.anchor = TitleFormat.Anchor.SCREEN;
        main.format.padding = 12;
        for (int x : new int[]{0, 100}) {
            main.format.pivotX = x;
            render(TitleSequence.preview(style, name("H"), 500));
            assertEquals(12, boxes.get(0).left);
            assertEquals(628, boxes.get(0).right);
        }
    }

    @Test void twoCrossfadingTitlesFinishTheirAtlasBeforeDrawing() throws IOException {
        main.art = art();
        main.textureSpeed = 10;
        project.mode = TitleProject.Mode.CROSSFADE;
        TitleSequence hud = new TitleSequence();
        hud.trigger(project, name("H"), TitleProject.Visit.FIRST, 0);
        hud.trigger(project, name("HH"), TitleProject.Visit.FIRST, 700);
        assertEquals(3, render(hud.frames(800)).size());
    }

    @Test void fittedArtworkTracksAFollowingLayerAndClipsAroundItsCentre() throws IOException {
        Layer rule = new Layer(Source.IMAGE);
        rule.art = art();
        rule.art.width = 8;
        rule.format.anchor = TitleFormat.Anchor.LAYER;
        rule.format.relative = main;
        rule.format.padding = 20;
        rule.format.minWidth = 64;
        rule.format.maxWidth = 100;
        style.layers.add(0, rule);
        rule.format.fit = TitleFormat.Fit.valueOf("MATCH_WIDTH");
        rule.clips.get(0).animation.put(TitleAnimation.Property.valueOf("APERTURE"), new TitleAnimation.Key(0, 50));
        for (int n : new int[]{1, 6, 20}) {
            Draw line = render(TitleSequence.preview(style, name("H".repeat(n)), 500)).get(0);
            float width = Math.max(64, Math.min(100, n * 6 + 40));
            assertEquals(width, boxes.get(0).right - boxes.get(0).left);
            assertEquals(1, boxes.get(0).bottom - boxes.get(0).top);
            assertEquals(320 - width / 4, line.x);
            assertEquals(width / 2, line.width * line.scale / TitleFont.SCALE);
        }
        assertEquals(7, project.toJson().get("version").getAsInt());
        assertTrue(project.sameAs(TitleProject.read(project.toJson())));
    }

    @Test void manyLargeImagesCannotEvictTheTitleOrEachOther() throws IOException {
        main.art = art();
        for (int i = 0; i < 10; i++) {
            Layer ornament = new Layer(Source.IMAGE);
            ornament.art = main.art.copy();
            ornament.art.width = ornament.art.height = 512;
            ornament.floating = true;
            ornament.scale = .25f;
            style.layers.add(0, ornament);
        }
        List<Draw> draws = render(TitleSequence.preview(style, name("H"), 700));
        assertEquals(11, draws.size());
        for (int i = 0; i < 10; i++) {
            assertEquals(128, draws.get(i).width * draws.get(i).scale / 4, .001);
            assertEquals(128, boxes.get(i).right - boxes.get(i).left);
        }
        assertEquals(0xffffce57, draws.get(10).argb);
    }
}
