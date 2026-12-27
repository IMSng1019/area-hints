package areahint.font;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleProject;
import areahint.titleeditor.TitleTiming;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TitleFontTest {
    @TempDir Path dir;

    @Test void systemSansAndSerifDoNotBothFallBackToTheSameChineseGlyph() {
        var store = new TitleFontStore(dir);
        if (!Files.isRegularFile(Path.of("C:/Windows/Fonts/msyh.ttc"))) return;
        var sans = store.resolve("system:sans_bold", null).cluster("帆");
        var serif = store.resolve("system:serif_bold", null).cluster("帆");
        assertNotNull(sans);
        assertNotNull(serif);
        assertFalse(java.util.Arrays.equals(mask(sans), mask(serif)));
    }

    private static int[] mask(TitleFont.Glyph glyph) {
        int[] pixels = new int[glyph.width * glyph.height];
        for (int y = 0; y < glyph.height; y++)
            System.arraycopy(glyph.page.pixels(), (glyph.v + y) * TitleFont.SIDE + glyph.u,
                    pixels, glyph.width * y, glyph.width);
        return pixels;
    }

    @Test void largeSystemTypeUsesSharperCachedGlyphsWithoutChangingMetricsOrClippingMasks() {
        var font = new TitleFontStore(dir).resolve("system:sans_bold", null);
        var normal = font.cluster("H");
        assertSame(normal, font.display("H", 1));
        var large = font.display("H", 7);
        assertTrue(large.height >= normal.height * 4);
        assertEquals(normal.advance, large.advance);
        assertSame(large, font.display("H", 7.1f));
        assertSame(normal, font.cluster("H"));
        var custom = new TitleFont(new java.awt.Font(java.awt.Font.DIALOG, java.awt.Font.PLAIN, 1));
        assertSame(custom.cluster("H"), custom.display("H", 7));
    }

    @Test void missingOrDamagedFileKeepsTheGameFont() throws Exception {
        TitleFontStore store = new TitleFontStore(dir);
        assertNull(store.current());
        store.edit().save();
        Path file = dir.resolve("title-font.ttf");
        assertFalse(Files.exists(file));
        Files.writeString(file, "broken");
        assertNull(new TitleFontStore(dir).current());
    }

    @Test void droppingPreviewsAndSavingReplacesThePublicFont() throws Exception {
        TitleFontStore store = new TitleFontStore(dir);
        Path source = sampleFont();
        var draft = store.edit();
        assertTrue(draft.drop(List.of(source)));
        assertNotNull(draft.preview());
        assertNull(store.current());
        assertNull(store.edit().preview());
        byte[] original = Files.readAllBytes(source);
        Files.delete(source);
        draft.save();
        assertSame(draft.preview(), store.current());
        Path file = dir.resolve("title-font.ttf");
        assertArrayEquals(original, Files.readAllBytes(file));
        store = new TitleFontStore(dir);
        assertNotNull(store.current());
        var reset = store.edit();
        reset.reset();
        assertNull(reset.preview());
        assertNotNull(store.current());
        assertTrue(Files.exists(file));
        reset.save();
        assertNull(store.current());
        assertFalse(Files.exists(file));
    }

    @Test void invalidDropDoesNotReplaceThePreviousFont() throws Exception {
        var store = new TitleFontStore(dir);
        var draft = store.edit();
        Path good = sampleFont();
        assertTrue(draft.drop(List.of(good)));
        var preview = draft.preview();
        assertFalse(draft.drop(List.of(good, good)));
        assertFalse(draft.drop(List.of(Files.copy(good, dir.resolve("wrong.otf")))));
        assertFalse(draft.drop(List.of(Files.writeString(dir.resolve("fake.ttf"), "invalid"))));
        assertFalse(draft.drop(List.of(Files.createDirectory(dir.resolve("folder.ttf")))));
        assertSame(preview, draft.preview());
        draft.save();
        assertArrayEquals(Files.readAllBytes(good), Files.readAllBytes(dir.resolve("title-font.ttf")));
    }

    @Test void replacingAndResettingDraftKeepsTheSavedCopyUntilConfirmation() throws Exception {
        var store = new TitleFontStore(dir);
        var first = store.edit();
        Path source = sampleFont();
        assertTrue(first.paste("\"" + source + "\""));
        first.save();
        var second = store.edit();
        assertTrue(second.drop(List.of(source)));
        assertNotSame(second.preview(), store.current());
        second.reset();
        assertNotNull(store.edit().preview());
        assertTrue(second.drop(List.of(source)));
        second.save();
        assertSame(second.preview(), store.current());
        assertNotSame(first.preview(), store.current());
        assertTrue(Files.isRegularFile(source));
    }

    @Test void failedSaveLeavesTheActiveFontAlone() throws Exception {
        var store = new TitleFontStore(dir);
        var draft = store.edit();
        assertTrue(draft.drop(List.of(sampleFont())));
        Files.createDirectory(dir.resolve("title-font.ttf"));
        assertThrows(java.io.IOException.class, draft::save);
        assertNull(store.current());
    }

    @Test void mixedLineUsesOneAdvancePerCodePointAndSkipsColorCodes() throws Exception {
        var draft = new TitleFontStore(dir).edit();
        assertTrue(draft.drop(List.of(sampleFont())));
        TitleFont font = draft.preview();
        String missing = new String(Character.toChars(0x10fffd));
        List<Integer> colors = new ArrayList<>();
        List<String> fallback = new ArrayList<>();
        float width = font.walk("§cA§r" + missing, s -> 11, (glyph, text, x, rgb, index) -> {
            colors.add(rgb);
            if (glyph == null) fallback.add(text);
            else {
                assertTrue(glyph.width > 0 && glyph.height > 0);
                assertTrue(java.util.Arrays.stream(glyph.page.pixels()).anyMatch(pixel -> pixel >>> 24 > 0));
            }
        });
        assertEquals(List.of(missing), fallback);
        assertEquals(List.of(0xff5555, -1), colors);
        float a = font.width("A", s -> fail("Expected TTF"));
        assertEquals(a + 11, width, .01f);
        assertEquals(List.of("A", missing, "A"), font.wrap("A" + missing + "A", 11, s -> 11));
        assertEquals(width, font.width("A" + missing, s -> 11), .01f);
    }

    @Test void independentFontsUseASeparateAtlasAndFallBackAsWholeClusters() throws Exception {
        TitleFontStore store = new TitleFontStore(dir);
        var draft = store.edit();
        Path source = sampleFont();
        assertTrue(draft.drop(List.of(source)));
        assertTrue(store.names().isEmpty());
        assertFalse(Files.exists(dir.resolve("title-fonts")));
        draft.save();
        Path second = Files.copy(source, dir.resolve("title-fonts/Second.ttf"));
        assertEquals(List.of("Second.ttf", "测试.TTF"), store.names());
        TitleFont first = store.resolve("测试.TTF", store.current());
        TitleFont other = store.resolve("Second.ttf", store.current());
        assertSame(first, store.resolve("测试.TTF", null));
        assertNotSame(first, other);
        assertSame(store.current(), store.resolve("", store.current()));
        assertNull(store.resolve("minecraft", first));
        assertNotNull(first.cluster("e\u0301"));
        assertSame(first.cluster("e\u0301"), first.cluster("e\u0301"));
        String missing = new String(Character.toChars(0x10fffd));
        assertNull(first.cluster("e" + missing));
        assertNull(first.cluster("§lA"));
        TitleFont.Glyph a = first.cluster("A"), b = other.cluster("A");
        assertNotSame(a, b);
        assertSame(a.page, b.page);
        assertTrue(a.u != b.u || a.v != b.v);
        assertNotEquals(store.current().cluster("A").page.slot, a.page.slot);
        Files.delete(second);
        assertSame(other, store.resolve("Second.ttf", null));
        store.releaseLayers();
        assertNull(store.resolve("Second.ttf", store.current()));
        var reset = store.edit();
        reset.reset();
        reset.save();
        assertNull(store.current());
        assertNotNull(new TitleFontStore(dir).resolve("测试.TTF", null));
    }

    @Test void collisionsKeepPreviousResourcesAndBrokenFilesRetryOnlyAfterRefresh() throws Exception {
        TitleFontStore store = new TitleFontStore(dir);
        Path source = sampleFont();
        Path library = Files.createDirectory(dir.resolve("title-fonts"));
        Path broken = Files.writeString(library.resolve("测试.TTF"), "broken");
        for (int i = 0; i < 2; i++) {
            var draft = store.edit();
            assertTrue(draft.drop(List.of(source)));
            draft.save();
        }
        assertEquals(List.of("测试-2.ttf", "测试.TTF"), store.names());
        assertEquals("broken", Files.readString(broken));
        assertNull(store.resolve("测试.TTF", store.current()));
        Files.write(broken, Files.readAllBytes(source));
        assertNull(store.resolve("测试.TTF", null));
        store.names();
        assertNotNull(store.resolve("测试.TTF", null));
        for (String invalid : List.of("../测试.TTF", "..\\测试.TTF", "L:\\x.ttf", "x.ttf:ads.ttf", "test.otf",
                "folder/x.ttf", "bad\n.ttf", ".hidden.ttf", "x".repeat(256) + ".ttf")) {
            assertFalse(TitleFontStore.validId(invalid), invalid);
            assertNull(store.resolve(invalid, store.current()));
        }
    }

    @Test void legacyFontCanBeSwitchedWithoutResettingLayerReferencesOrTitleStyle() {
        ConfigData config = new ConfigData();
        TitleProject project = new TitleProject(TitleTiming.DEFAULT);
        project.styles.get(0).layers.get(0).format.font = "测试.TTF";
        project.styles.get(0).layers.get(1).format.font = "minecraft";
        config.setTitleProject(project);
        assertTrue(config.isCustomTitleFont());
        assertFalse(config.isCustomTitleStyle());
        config.useLegacyTitleFont(true);
        ConfigData copy = config.copy();
        assertFalse(copy.isCustomTitleFont());
        copy.useLegacyTitleFont(false);
        assertTrue(copy.isCustomTitleFont());
        assertFalse(copy.isCustomTitleStyle());
        assertEquals("测试.TTF", copy.getTitleProject().styles.get(0).layers.get(0).format.font);
        assertEquals("minecraft", copy.getTitleProject().styles.get(0).layers.get(1).format.font);
    }

    @Test void aDeferredFrameMustNotReplacePagesItAlreadySubmitted() {
        TitleFont font = new TitleFont(new java.awt.Font(java.awt.Font.DIALOG, java.awt.Font.PLAIN, 1));
        TitleFont.Page[] pages = new TitleFont.Page[TitleFont.PAGES];
        String overflow = null;
        TitleFont.Glyph first = font.cluster("seed");
        try (TitleFont.Batch ignored = new TitleFont.Batch()) {
            assertSame(first, font.cluster("seed"));
            for (int i = 0; i < 2000; i++) {
                String key = "sample-" + i;
                TitleFont.Glyph glyph = font.cluster(key);
                if (glyph == null) {
                    overflow = key;
                    break;
                }
                int slot = glyph.page.slot;
                if (pages[slot] != null) assertSame(pages[slot], glyph.page, "同帧图集槽 " + slot);
                pages[slot] = glyph.page;
            }
            assertSame(first, font.cluster("seed"));
            for (TitleFont.Page page : pages) assertNotNull(page);
            assertNotNull(overflow);
        }
        assertNotNull(font.cluster(overflow));
    }

    @Test void disconnectReleasesPagesAndRebuildsBothAtlasesWithoutLosingPublicFont() throws Exception {
        var store = new TitleFontStore(dir);
        var draft = store.edit();
        assertTrue(draft.drop(List.of(sampleFont())));
        draft.save();
        var active = store.current();
        var before = active.cluster("A");
        var layer = store.resolve("测试.TTF", null);
        var original = layer.cluster("A");
        store.releasePages();
        assertSame(active, store.current());
        assertNotSame(before.page, active.cluster("A").page);
        assertNotSame(original.page, store.resolve("测试.TTF", null).cluster("A").page);
    }

    private Path sampleFont() throws Exception {
        // 使用开发机已有字体，避免把有版权的字体打入项目。
        for (String path : List.of("C:/Windows/Fonts/arial.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                "/System/Library/Fonts/Supplemental/Arial.ttf")) {
            if (Files.isRegularFile(Path.of(path))) return Files.copy(Path.of(path), dir.resolve("测试.TTF"));
        }
        assumeTrue(false, "No local TrueType sample");
        throw new AssertionError();
    }
}
