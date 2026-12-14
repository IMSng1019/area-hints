package areahint.font;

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

    @Test void missingOrDamagedFileKeepsTheGameFont() throws Exception {
        TitleFontStore store = new TitleFontStore(dir);
        assertNull(store.current());
        store.edit().save();
        Path file = dir.resolve("title-font.ttf");
        assertFalse(Files.exists(file));
        Files.writeString(file, "broken");
        assertNull(new TitleFontStore(dir).current());
    }

    @Test void droppingPreviewsAndSavingCopiesOnlyOneFont() throws Exception {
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
