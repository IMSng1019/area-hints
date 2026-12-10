package areahint.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PreventMobSpawningConfigTest {
    @TempDir Path directory;

    @Test
    void addsTheDisabledDefaultToNewAndExistingConfigs() throws IOException {
        Path file = directory.resolve("server-config.json");
        ServerConfig.load(file);
        assertEquals(-1, ServerConfig.getPreventMobSpawning());
        Files.writeString(file, "{\"custom\":true}");
        ServerConfig.load(file);
        JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertTrue(saved.get("custom").getAsBoolean());
        assertEquals("-1", saved.get("PreventMobSpawning").toString());
    }

    @Test
    void acceptsOnlyTheDimensionLevelPositiveIntegersAndDisabled() throws IOException {
        Path file = directory.resolve("server-config.json");
        for (String valid : new String[]{"0.5", "1", "2", "2147483647", "-1"}) {
            Files.writeString(file, "{\"PreventMobSpawning\":" + valid + "}");
            ServerConfig.load(file);
            assertEquals(Double.parseDouble(valid), ServerConfig.getPreventMobSpawning(), valid);
            assertEquals(Double.parseDouble(valid), ServerConfig.toJson().get("PreventMobSpawning").getAsDouble(), valid);
        }
        for (String invalid : new String[]{"true", "\"2\"", "0", "-2", "0.51", "1.5", "2147483648", "null"}) {
            Files.writeString(file, "{\"PreventMobSpawning\":" + invalid + "}");
            ServerConfig.load(file);
            assertEquals(-1, ServerConfig.getPreventMobSpawning(), invalid);
            JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            assertEquals("-1", saved.get("PreventMobSpawning").toString(), invalid);
        }
    }
}
