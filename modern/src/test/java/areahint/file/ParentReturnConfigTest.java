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

class ParentReturnConfigTest {
    private static final String KEY = "hideParentTitleOnReturn";
    @TempDir Path folder;

    @Test void newAndUpgradedConfigsShowParentTitlesByDefault() throws IOException {
        Path fresh = folder.resolve("fresh.json");
        FileManager.createDefaultConfigFile(fresh);
        assertOff(fresh);

        Path old = folder.resolve("old.json");
        Files.writeString(old, "{\"frequency\":7}");
        assertEquals(7, FileManager.readConfigData(old).getFrequency());
        assertOff(old);
    }

    @Test void enabledPreferenceSurvivesCopySaveAndReload() throws IOException {
        Path file = folder.resolve("config.json");
        Files.writeString(file, "{\"" + KEY + "\":true}");
        ConfigData draft = FileManager.readConfigData(file).copy();
        assertTrue(draft.shouldHideParentTitleOnReturn());
        assertTrue(FileManager.writeConfigData(file, draft));
        assertTrue(FileManager.readConfigData(file).shouldHideParentTitleOnReturn());
    }

    private static void assertOff(Path file) throws IOException {
        JsonObject json = read(file);
        assertTrue(json.has(KEY));
        assertFalse(json.get(KEY).getAsBoolean());
    }

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }
}
