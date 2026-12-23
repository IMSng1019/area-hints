package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.file.FileManager;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TitleProjectTest {
    @TempDir Path folder;

    @Test void existingSettingsAreReadWithoutCreatingAProjectOrSavingThePreview() throws IOException {
        Path file = folder.resolve("config.json");
        ConfigData active = new ConfigData();
        active.setTitleStyle("simple");
        active.setTitleSize("custom:1.75");
        active.setSubtitleSize("auto");
        active.setSoundEvent("minecraft:block.note_block.harp");
        active.setSoundLevel(0.42f);
        active.setSoundPitch(1.25f);
        assertTrue(FileManager.writeConfigData(file, active));
        String original = Files.readString(file);
        assertFalse(original.contains("titleProject"));

        TitleDraft draft = new TitleDraft(active);
        assertEquals(3800, draft.timing().totalMs());
        assertEquals("custom:1.75", draft.titleSize());
        assertEquals("auto", draft.subtitleSize());
        draft.size(false, "large");
        draft.size(true, "custom:1.25");
        draft.timing(new TitleTiming(507, 5000, 300));
        assertNull(active.getTitleProject());
        assertEquals("custom:1.75", active.getTitleSize());
        assertEquals("auto", active.getSubtitleSize());
        assertEquals(original, Files.readString(file));

        ConfigData applied = active.copy();
        draft.mergeInto(applied);
        assertTrue(FileManager.writeConfigData(file, applied));
        ConfigData next = FileManager.readConfigData(file);
        assertEquals("simple", next.getTitleStyle());
        assertEquals("large", next.getTitleSize());
        assertEquals("custom:1.25", next.getSubtitleSize());
        assertEquals("minecraft:block.note_block.harp", next.getSoundEvent());
        assertEquals(0.42f, next.getSoundLevel());
        assertEquals(1.25f, next.getSoundPitch());
        assertEquals(5807, next.getTitleProject().timing().totalMs());

        // 用旧指令修改的仍是同一份公共字号，不能重置时间轴。
        next.setTitleSize("extra_small");
        next.setSubtitleSize("auto");
        assertTrue(FileManager.writeConfigData(file, next.copy()));
        TitleDraft reopened = new TitleDraft(FileManager.readConfigData(file));
        assertEquals("extra_small", reopened.titleSize());
        assertEquals("auto", reopened.subtitleSize());
        assertEquals(5507, reopened.timing().exitStartMs());
        reopened.resetTiming();
        reopened.mergeInto(next);
        assertTrue(FileManager.writeConfigData(file, next));
        assertFalse(Files.readString(file).contains("titleProject"));
    }

    @Test void invalidOrNewerProjectDoesNotReplaceLegacyOptions() throws IOException {
        Path file = folder.resolve("config.json");
        for (String json : new String[]{"[]", "{\"version\":2,\"layers\":[]}",
                "{\"version\":1,\"timing\":{\"enterMs\":-1,\"holdMs\":10,\"exitMs\":10}}",
                "{\"version\":1,\"timing\":{\"enterMs\":1,\"holdMs\":1e999,\"exitMs\":0}}"}) {
            Files.writeString(file, "{\"titleSize\":\"large\",\"titleProject\":" + json + "}");
            ConfigData loaded = FileManager.readConfigData(file).copy();
            assertEquals("large", loaded.getTitleSize());
            assertNull(loaded.getTitleProject());
            TitleDraft draft = new TitleDraft(loaded);
            assertFalse(draft.canEditTiming());
            draft.size(false, "small");
            draft.resetTiming();
            draft.mergeInto(loaded);
            assertEquals("small", loaded.getTitleSize());
            assertTrue(FileManager.writeConfigData(file, loaded));
            assertEquals(JsonParser.parseString(json),
                    JsonParser.parseString(Files.readString(file)).getAsJsonObject().get("titleProject"));
        }
    }

    @Test void defaultAndRetimedExitAreIndependentOfTheFrameRate() {
        TitleTiming original = TitleTiming.DEFAULT;
        assertEquals(70, original.exitStartMs() / 50);
        assertEquals(76, original.totalMs() / 50);
        TitleTiming longer = new TitleTiming(500, 5000, 300);
        assertEquals(0, longer.at(0).alpha);
        assertEquals(0.875f, longer.at(250).alpha);
        assertEquals(1, longer.at(70 * 50).alpha);
        assertEquals(0, longer.at(110 * 50).offsetY);
        assertEquals(0.875f, longer.at(113 * 50).alpha);
        assertEquals(-1.875f, longer.at(113 * 50).offsetY);
        assertTrue(longer.at(116 * 50).finished);
        assertEquals(0, longer.at(116 * 50).alpha);
        assertThrows(IllegalArgumentException.class, () -> new TitleTiming(0, -1, 300));
        assertThrows(IllegalArgumentException.class, () -> new TitleTiming(Long.MAX_VALUE, 0, 0));
    }

    @Test void pausedAndScrubbedPreviewUsesNoGameClock() {
        TitleTiming t = new TitleTiming(500, 5000, 300);
        PreviewTransport head = new PreviewTransport(t);
        assertEquals(500, head.position());
        head.toggle(800, t);
        head.advance(927, t);
        assertEquals(127, head.position());
        head.toggle(940, t);
        head.advance(50_000, t);
        assertEquals(140, head.position());
        head.seek(5500, t);
        head.toggle(51_000, t);
        head.advance(51_150, t);
        assertEquals(-1.875f, t.at(head.position()).offsetY);
        head.advance(52_000, t);
        assertFalse(head.playing());
        assertEquals(5800, head.position());
        head.toggle(53_000, t);
        assertEquals(0, head.position());
        head.seek(-1, t);
        assertFalse(head.playing());
        assertEquals(0, head.position());
    }
}
