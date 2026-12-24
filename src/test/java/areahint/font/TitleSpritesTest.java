package areahint.font;

import areahint.font.TitleFont.Glyph;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.junit.jupiter.api.Assertions.*;

class TitleSpritesTest {
    private final BufferedImage gold = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);

    TitleSpritesTest() {
        gold.setRGB(0, 0, 0x80ffce57);
        gold.setRGB(1, 0, 0xff8b4819);
    }

    private static int pixel(Glyph g, int x, int y) {
        return g.page.pixels()[(g.v + y) * TitleFont.SIDE + g.u + x];
    }

    @Test void clipsTextureToActualTtfCoverageAndCachesAnUnchangedFrame() {
        TitleFont face = new TitleFont(new Font(Font.DIALOG, Font.PLAIN, 1));
        TitleSprites sprites = new TitleSprites(path -> fail("有字形的 TTF 不需要游戏字体"));
        Glyph original = face.cluster("H");
        sprites.begin(0);
        Glyph clipped = sprites.clip(gold, face, "H", 0, 0);
        assertEquals(original.dx, clipped.dx);
        assertEquals(original.dy, clipped.dy);
        assertEquals(original.width, clipped.width);
        assertTrue(clipped.page.slot >= TitleFont.PAGES * 2);
        int ink = 0, clear = 0;
        for (int y = 0; y < original.height; y++) {
            for (int x = 0; x < original.width; x++) {
                int mask = pixel(original, x, y) >>> 24;
                if (mask == 0) clear++;
                else ink++;
                int sample = gold.getRGB(Math.floorMod(x + original.dx, 2), 0);
                int actual = pixel(clipped, x, y);
                assertEquals((mask * (sample >>> 24) + 127) / 255, actual >>> 24);
                if ((actual >>> 24) > 0) assertEquals(sample & 0xffffff, actual & 0xffffff);
            }
        }
        assertTrue(ink > 0 && clear > 0);
        int revision = clipped.page.revision();
        sprites.begin(0);
        assertSame(clipped, sprites.clip(gold, face, "H", 0, 0));
        assertEquals(revision, clipped.page.revision());
        sprites.begin(0);
        sprites.clip(gold, face, "H", -1, 0);
        assertTrue(clipped.page.revision() > revision);
    }

    @Test void gameAsciiAndUnihexUseTheirRealPixelMasksAndMissingGlyphFallsBack() throws Exception {
        BufferedImage atlas = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        atlas.setRGB(8 * ('H' % 16), 8 * ('H' / 16), 0xffffffff);
        ByteArrayOutputStream ascii = new ByteArrayOutputStream(), zip = new ByteArrayOutputStream();
        ImageIO.write(atlas, "png", ascii);
        try (ZipOutputStream file = new ZipOutputStream(zip)) {
            file.putNextEntry(new ZipEntry("sample.hex"));
            file.write(("5317:" + "8000".repeat(16) + "\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            file.closeEntry();
        }
        TitleSprites sprites = new TitleSprites(path -> switch (path) {
            case "textures/font/ascii.png" -> new ByteArrayInputStream(ascii.toByteArray());
            case "font/unifont.zip" -> new ByteArrayInputStream(zip.toByteArray());
            default -> null;
        });
        sprites.begin(0);
        Glyph h = sprites.clip(gold, null, "H", 0, 0);
        assertEquals(0x80ffce57, pixel(h, 0, 0));
        assertEquals(0xff8b4819, pixel(h, 3, 3));
        assertEquals(0, pixel(h, 4, 3) >>> 24);
        Glyph north = sprites.clip(gold, null, "北", 1, 0);
        assertEquals(0xff8b4819, pixel(north, 0, 0));
        assertEquals(0, pixel(north, 2, 0) >>> 24);
        assertNull(sprites.clip(gold, null, "南", 0, 0));
        assertNull(sprites.clip(gold, null, "§lH", 0, 0));
    }

    @Test void pagesDoNotWrapAndOverwriteEarlierSpritesInTheSameFrame() {
        TitleSprites sprites = new TitleSprites(path -> null);
        sprites.begin(1);
        Glyph first = sprites.image(gold, .5f);
        assertEquals(1, first.width);
        for (int i = 0; i < TitleFont.SLOTS; i++) {
            BufferedImage full = new BufferedImage(TitleFont.SIDE, TitleFont.SIDE, BufferedImage.TYPE_INT_ARGB);
            sprites.image(full, 1);
        }
        assertEquals(0x80ffce57, pixel(first, 0, 0));
        assertNull(sprites.image(gold, 1));
        sprites.begin(1);
        Glyph shared = sprites.image(gold, 1);
        assertNotNull(shared);
        assertSame(shared, sprites.image(gold, 1));
    }

    @Test void parallelClipsShareMatchingGlyphsWithoutUsingAnotherPage() {
        TitleFont face = new TitleFont(new Font(Font.DIALOG, Font.PLAIN, 1));
        TitleSprites sprites = new TitleSprites(path -> null);
        sprites.begin(6);
        Glyph first = sprites.clip(gold, face, "H", 0, 0);
        assertNotNull(first);
        for (int i = 0; i < 9000; i++)
            assertSame(first, sprites.clip(gold, face, "H", i * 2, i));
        assertEquals(1, first.page.revision());
        assertNotSame(first, sprites.clip(gold, face, "H", 1, 0));
        assertNotSame(first, sprites.clip(gold, face, "I", 0, 0));
    }

    @Test void repeatedPartialRevealsShareTheirCrop() {
        TitleSprites sprites = new TitleSprites(path -> null);
        sprites.begin(8);
        Glyph first = sprites.image(gold, .5f);
        assertSame(first, sprites.image(gold, .5f));
        assertNotSame(first, sprites.image(gold, 1));
    }

    @Test void cropOriginChangesBothThePixelsAndTheCacheKey() {
        TitleSprites sprites = new TitleSprites(path -> null);
        sprites.begin(2);
        Glyph left = sprites.image(gold, 0, 1);
        Glyph right = sprites.image(gold, 1, 1);
        assertEquals(0x80ffce57, pixel(left, 0, 0));
        assertEquals(0xff8b4819, pixel(right, 0, 0));
        assertSame(left, sprites.image(gold, .5f));
        assertNull(sprites.image(gold, -1, 1));
        assertNull(sprites.image(gold, 1, 2));
        sprites.begin(2);
        assertEquals(0xff8b4819, pixel(sprites.image(gold, 1, 1), 0, 0));
    }

    @Test void sixLargeImagesLeaveTwoWholePagesForDistinctMasks() {
        TitleFont face = new TitleFont(new Font(Font.DIALOG, Font.PLAIN, 1));
        TitleSprites sprites = new TitleSprites(path -> null);
        BufferedImage full = new BufferedImage(512, 512, BufferedImage.TYPE_INT_ARGB);
        sprites.begin(6);
        int count = 0;
        Glyph next, first = sprites.clip(full, face, "H", 0, 0);
        assertNotNull(first);
        while ((next = sprites.clip(full, face, "H", ++count % 512, count / 512)) != null) {
            assertTrue(next.page.slot >= TitleFont.SLOTS - 2 && next.page.slot < TitleFont.SLOTS);
            assertTrue(count < 8192);
        }
        assertTrue(count > 400);
        assertSame(first, sprites.clip(full, face, "H", 0, 0));
        for (int i = 0; i < 6; i++) {
            Glyph image = sprites.image(new BufferedImage(512, 512, BufferedImage.TYPE_INT_ARGB), 1);
            assertNotNull(image);
            assertEquals(512, image.width);
        }
    }
}
