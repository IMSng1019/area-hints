package areahint.dimensional;

import areahint.data.DimensionalNameData;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DimensionalNameDefaultsTest {
    @TempDir Path root;

    @Test void singleplayerSeedsThreeNamesFromTheSavedPreferences() throws Exception {
        Path preferences = root.resolve("config.json");
        Files.writeString(preferences, "{\"singleplayerDimensionNames\":{\"minecraft:overworld\":\"山海 // 纪元\","
            + "\"minecraft:the_nether\":\"赤焰城\"}}");
        Path file = root.resolve("单人世界/dimensional_names.json");

        DimensionalNameManager.createDefaultFile(file, preferences);

        assertEquals(List.of(
            new DimensionalNameData("minecraft:overworld", "山海 // 纪元"),
            new DimensionalNameData("minecraft:the_nether", "赤焰城"),
            new DimensionalNameData("minecraft:the_end", "终末之地")
        ), readNames(file));
    }

    @Test void multiplayerUsesTheOriginalNames() throws Exception {
        Path file = root.resolve("服务器/dimensional_names.json");

        DimensionalNameManager.createDefaultFile(file, null);

        assertEquals(List.of(
            new DimensionalNameData("minecraft:overworld", "蛮荒大陆"),
            new DimensionalNameData("minecraft:the_nether", "恶堕之域"),
            new DimensionalNameData("minecraft:the_end", "终末之地")
        ), readNames(file));
    }

    @Test void existingWorldKeepsItsNamesColorsAndSignatures() throws Exception {
        Path file = root.resolve("dimensional_names.json");
        String existing = "[{\"dimensionId\":\"minecraft:overworld\",\"displayName\":\"西洲\","
            + "\"color\":\"#ABCDEF\",\"signature\":\"建造者\"}]";
        Files.writeString(file, existing);

        DimensionalNameManager.createDefaultFile(file, root.resolve("config.json"));

        assertEquals(existing, Files.readString(file));
    }

    private static List<DimensionalNameData> readNames(Path file) throws Exception {
        return Arrays.asList(new Gson().fromJson(Files.readString(file), DimensionalNameData[].class));
    }
}
