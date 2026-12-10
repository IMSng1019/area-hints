package areahint.vizedit;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LocalVizEditTest {
    private static final String OVERWORLD = "minecraft:overworld";
    @TempDir Path folder;

    @Test void quickCreationCanBeEditedAfterRejoiningAndRemainsPrivateToItsFolderAndDimension() throws Exception {
        JsonObject input = area("北岸");
        input.addProperty("gamemode", "creative");
        input.addProperty("type", "urban");
        input.addProperty("signature", "other");
        assertEquals("overworld.json", LocalVizEdit.create(folder, OVERWORLD, "主世界", input, "Alice"));

        LocalVizEdit reopened = LocalVizEdit.open(folder, OVERWORLD, "主世界");
        JsonObject saved = reopened.snapshot().getAsJsonArray("areas").get(0).getAsJsonObject();
        assertEquals("Alice", saved.get("signature").getAsString());
        assertFalse(saved.has("gamemode"));
        assertFalse(saved.has("type"));
        assertEquals(4, saved.getAsJsonArray("second-vertices").size());

        JsonObject update = new JsonObject();
        update.addProperty("name", "渡口");
        update.addProperty("description", "北岸渡口");
        reopened.save("update", "北岸", update, "Alice");
        JsonObject updated = LocalVizEdit.open(folder, OVERWORLD, "主世界").snapshot();
        assertEquals("渡口", updated.getAsJsonArray("areas").get(0).getAsJsonObject().get("name").getAsString());
        assertEquals("北岸渡口", updated.getAsJsonObject("descriptions").getAsJsonObject("渡口.json").get("description").getAsString());
        assertEquals(0, LocalVizEdit.open(folder.resolve("other-server"), OVERWORLD, "主世界")
            .snapshot().getAsJsonArray("areas").size());
        assertEquals(0, LocalVizEdit.open(folder, "minecraft:the_nether", "下界").snapshot().getAsJsonArray("areas").size());

        LocalVizEdit.open(folder, OVERWORLD, "主世界").save("delete", "渡口", new JsonObject(), "Alice");
        assertEquals(0, LocalVizEdit.open(folder, OVERWORLD, "主世界").snapshot().getAsJsonArray("areas").size());
    }

    @Test void conflictingDescriptionPreservesBothDocumentsAndUnrelatedEditsAreMerged() throws Exception {
        JsonObject first = area("A");
        first.addProperty("description", "原描述");
        LocalVizEdit.create(folder, OVERWORLD, "主世界", first, "Alice");
        LocalVizEdit draft = LocalVizEdit.open(folder, OVERWORLD, "主世界");
        LocalVizEdit.create(folder, OVERWORLD, "主世界", area("B"), "Alice");

        Path description = folder.resolve("database/overworld/A.json");
        JsonObject changed = JsonParser.parseString(Files.readString(description)).getAsJsonObject();
        changed.addProperty("description", "外部变更");
        Files.writeString(description, changed.toString());
        JsonObject fields = new JsonObject();
        fields.addProperty("color", "#0000FF");
        fields.addProperty("description", "我的草稿");
        var conflict = assertThrows(VizEditChangeService.EditException.class, () -> draft.save("update", "A", fields, "Alice"));
        assertEquals("vizedit.error.conflict", conflict.getMessage());
        assertEquals("外部变更", JsonParser.parseString(Files.readString(description)).getAsJsonObject().get("description").getAsString());

        JsonObject snapshot = LocalVizEdit.open(folder, OVERWORLD, "主世界").snapshot();
        var areas = VizEditChangeService.index(snapshot.getAsJsonArray("areas"));
        assertEquals("#FFFFFF", areas.get("A").get("color").getAsString());
        assertTrue(areas.containsKey("B"));
        fields.remove("description");
        draft.save("update", "A", fields, "Alice");
        areas = VizEditChangeService.index(LocalVizEdit.open(folder, OVERWORLD, "主世界").snapshot().getAsJsonArray("areas"));
        assertEquals("#0000FF", areas.get("A").get("color").getAsString());
        assertTrue(areas.containsKey("B"));
    }

    @Test void unsupportedDimensionCannotWriteOverworldAndCorruptAreasAreKeptForRecovery() throws Exception {
        var dimension = assertThrows(VizEditChangeService.EditException.class,
            () -> LocalVizEdit.create(folder, "other:overworld", "Other", area("A"), "Alice"));
        assertEquals("vizedit.error.dimension", dimension.getMessage());
        Path file = folder.resolve("overworld.json");
        assertFalse(Files.exists(file));
        Files.writeString(file, "{broken");
        assertThrows(IOException.class, () -> LocalVizEdit.create(folder, OVERWORLD, "主世界", area("A"), "Alice"));
        assertEquals("{broken", Files.readString(file));
    }

    @Test void reopeningPersonalWorldRecoversInterruptedAreaAndDescriptionWrite() throws Exception {
        JsonObject original = area("海湾");
        original.addProperty("description", "旧描述");
        LocalVizEdit.create(folder, OVERWORLD, "主世界", original, "Alice");
        Path areas = folder.resolve("overworld.json");
        Path description = folder.resolve("database/overworld/海湾.json");
        JsonObject before = new JsonObject();
        before.add("overworld.json", JsonParser.parseString(Files.readString(areas)));
        before.add("database/overworld/海湾.json", JsonParser.parseString(Files.readString(description)));
        JsonObject after = before.deepCopy();
        after.getAsJsonArray("overworld.json").get(0).getAsJsonObject().addProperty("color", "#000000");
        after.getAsJsonObject("database/overworld/海湾.json").addProperty("description", "新描述");
        JsonObject journal = new JsonObject();
        journal.addProperty("world", folder.toAbsolutePath().normalize().toString());
        journal.addProperty("committed", false);
        journal.add("before", before);
        journal.add("after", after);
        Path pending = folder.resolve(".personal-edit-transaction");
        Files.writeString(pending, journal.toString());
        Files.writeString(areas, after.get("overworld.json").toString());

        LocalVizEdit.recover(folder);
        assertFalse(Files.exists(pending));
        assertEquals(before.get("overworld.json"), JsonParser.parseString(Files.readString(areas)));
        assertEquals(before.get("database/overworld/海湾.json"), JsonParser.parseString(Files.readString(description)));
    }

    private static JsonObject area(String name) {
        JsonObject area = new JsonObject();
        area.addProperty("name", name);
        area.addProperty("level", 1);
        JsonArray vertices = JsonParser.parseString("[{\"x\":0,\"z\":0},{\"x\":10,\"z\":0},{\"x\":10,\"z\":10}]").getAsJsonArray();
        area.add("vertices", vertices);
        return area;
    }
}
