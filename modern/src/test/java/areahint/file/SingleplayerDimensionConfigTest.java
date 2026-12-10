package areahint.file;

import areahint.data.ConfigData;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SingleplayerDimensionConfigTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final String END = "minecraft:the_end";
    private static final String NAMES = "singleplayerDimensionNames";

    @TempDir Path folder;

    @Test void newAndUpgradedConfigsContainTheOriginalNames() throws IOException {
        Path fresh = folder.resolve("fresh.json");
        FileManager.createDefaultConfigFile(fresh);
        assertOriginalNames(read(fresh));

        Path old = folder.resolve("old.json");
        Files.writeString(old, "{\"enabled\":false, \"recordKey\":71}");
        ConfigData upgraded = FileManager.readConfigData(old);
        assertFalse(upgraded.isEnabled());
        assertEquals(71, upgraded.getRecordKey());
        assertOriginalNames(read(old));
    }

    @Test void namesRoundTripWithCommentsAndInvalidSiblings() throws IOException {
        Path file = folder.resolve("config.json");
        String custom = "群岛 // 北部 \"星港\" \\ 港口";
        JsonObject names = new JsonObject();
        names.addProperty(OVERWORLD, custom);
        names.add(NETHER, new JsonObject());
        names.addProperty(END, "\u3000 ");
        Files.writeString(file, "{\n  \"enabled\":false, // 保留旧配置的行尾注释\n"
                + "  \"" + NAMES + "\":" + names + "\n}");

        ConfigData saved = FileManager.readConfigData(file);
        assertFalse(saved.isEnabled());
        assertTrue(FileManager.writeConfigData(file, saved.copy()));
        JsonObject result = read(file).getAsJsonObject(NAMES);
        assertNotNull(result);
        assertEquals(custom, result.get(OVERWORLD).getAsString());
        assertEquals("恶堕之域", result.get(NETHER).getAsString());
        assertEquals("终末之地", result.get(END).getAsString());
    }

    @Test void malformedGroupKeepsOtherSettings() throws IOException {
        Path file = folder.resolve("config.json");
        Files.writeString(file, "{\"frequency\":8.5, \"" + NAMES + "\":false}");
        assertEquals(8.5, FileManager.readConfigData(file).getFrequency());
        assertOriginalNames(read(file));
    }

    @Test void editsAreIsolatedUntilTheDraftIsSaved() throws IOException {
        ConfigData current = new ConfigData();
        current.setSingleplayerDimensionName(OVERWORLD, "故乡");
        ConfigData draft = current.copy();
        draft.setSingleplayerDimensionName(OVERWORLD, "   ");
        draft.setSingleplayerDimensionName(NETHER, "  深渊  ");
        assertEquals("故乡", current.getSingleplayerDimensionName(OVERWORLD));
        assertEquals("恶堕之域", current.getSingleplayerDimensionName(NETHER));

        Path file = folder.resolve("config.json");
        assertTrue(FileManager.writeConfigData(file, draft));
        ConfigData reloaded = FileManager.readConfigData(file);
        assertEquals("蛮荒大陆", reloaded.getSingleplayerDimensionName(OVERWORLD));
        assertEquals("深渊", reloaded.getSingleplayerDimensionName(NETHER));
        assertEquals("终末之地", reloaded.getSingleplayerDimensionName(END));
    }

    private static JsonObject read(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    private static void assertOriginalNames(JsonObject config) {
        JsonObject names = config.getAsJsonObject(NAMES);
        assertNotNull(names);
        assertEquals("蛮荒大陆", names.get(OVERWORLD).getAsString());
        assertEquals("恶堕之域", names.get(NETHER).getAsString());
        assertEquals("终末之地", names.get(END).getAsString());
    }
}
