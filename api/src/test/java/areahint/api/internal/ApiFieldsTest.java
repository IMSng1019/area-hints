package areahint.api.internal;

import areahint.api.v1.*;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static areahint.api.v1.FieldWriteStatus.*;
import static org.junit.jupiter.api.Assertions.*;

// 使用真实维度文件和各加载器的几何索引，替身仅隔离玩家列表及发包。
class ApiFieldsTest {
    private static final String DIM = "minecraft:overworld";
    private static final String POLYGON = "[{\"x\":0,\"z\":0},{\"x\":8,\"z\":0},{\"x\":8,\"z\":8},{\"x\":0,\"z\":8}]";
    private static final String SOURCE = "[{\"name\":\"王宫\",\"level\":1,\"vertices\":" + POLYGON
        + ",\"second-vertices\":" + POLYGON + ",\"base-name\":null,\"legacy\":true}]";
    private final FieldRegistry music = Extensions.registry("api_test_music");
    private final FieldRegistry quest = Extensions.registry("api_test_quest");
    private final List<Boolean> saved = new ArrayList<>();
    private final Host host = new Host() {
        @Override public Position position(UUID playerId) { return null; }
        @Override public Iterable<UUID> online() { return Collections.emptyList(); }
        @Override public void saved(String dimensionId, boolean sync) {
            assertEquals(DIM, dimensionId);
            saved.add(sync);
        }
        @Override public EditResult edit(UUID actor, AreaEdit edit) { throw new AssertionError(); }
    };

    @TempDir Path directory;

    private Path file() { return directory.resolve("overworld.json"); }

    private void open(String json) throws IOException {
        Files.write(file(), json.getBytes(StandardCharsets.UTF_8));
        ApiRuntime.SERVER.start(DataSource.SERVER, host);
        ApiRuntime.SERVER.publish(DIM, "主世界", json, file(), false);
    }

    private String persisted() throws IOException {
        return new String(Files.readAllBytes(file()), StandardCharsets.UTF_8);
    }

    private static JsonObject row(String json) {
        return new JsonParser().parse(json).getAsJsonArray().get(0).getAsJsonObject();
    }

    private static AreaView area() {
        return AreasHintApi.server().snapshot(DIM).value().get().findByName("王宫").get(0);
    }

    @AfterEach void stop() { ApiRuntime.SERVER.stop(); }

    @Test void writesAreVersionedAndIsolatedByOwner() throws IOException {
        AreaField<Boolean> enabled = music.register("enabled", Boolean.class, FieldVisibility.SYNCED);
        AreaField<Boolean> questEnabled = quest.register("enabled", Boolean.class);
        open(SOURCE);
        AreaView old = area();
        assertEquals(CREATED, enabled.set(old, false));
        assertFalse(enabled.get(old).isPresent());
        assertEquals(CONFLICT, enabled.set(old, true));
        AreaView paused = area();
        assertEquals(UNCHANGED, enabled.set(paused, false));
        assertEquals(CREATED, questEnabled.set(paused, true));
        assertEquals(Boolean.FALSE, enabled.get(area()).get());
        assertEquals(Boolean.TRUE, questEnabled.get(area()).get());
        assertEquals(UPDATED, enabled.set(area(), true));
        assertEquals(Boolean.FALSE, enabled.get(paused).get());
        assertEquals(REMOVED, enabled.remove(area()));
        assertEquals(UNCHANGED, enabled.remove(area()));
        assertEquals(Boolean.TRUE, questEnabled.get(area()).get());
        assertFalse(row(persisted()).getAsJsonObject("extensions").has("api_test_music"));
        assertEquals(Arrays.asList(true, false, true, true), saved);
        assertEquals(REMOVED, questEnabled.remove(area()));
        JsonObject stored = row(persisted());
        assertFalse(stored.has("extensions"));
        assertTrue(stored.get("legacy").getAsBoolean());
        assertTrue(stored.get("base-name").isJsonNull());
    }

    @Test void reloadPreservesPrivateValuesButSyncAndSplitUseIndependentFilters() throws IOException {
        AreaField<Integer> rank = quest.register("rank", Integer.class, FieldVisibility.SERVER_ONLY, true);
        AreaField<String> track = music.register("track", String.class, FieldVisibility.SYNCED);
        open(SOURCE);
        assertEquals(CREATED, rank.set(area(), 0));
        assertEquals(CREATED, track.set(area(), ""));
        AreaView previous = area();
        String json = persisted();
        ApiRuntime.SERVER.stop();
        open(json);
        assertEquals(CONFLICT, track.remove(previous));
        assertEquals(Integer.valueOf(0), rank.get(area()).get());
        assertEquals("", track.get(area()).get());
        JsonObject synced = row(Extensions.outbound(json)).getAsJsonObject("extensions");
        assertFalse(synced.has("api_test_quest"));
        assertEquals("", synced.getAsJsonObject("api_test_music").get("track").getAsString());
        JsonObject split = Extensions.split(row(json).getAsJsonObject("extensions"));
        assertFalse(split.has("api_test_music"));
        assertEquals(0, split.getAsJsonObject("api_test_quest").get("rank").getAsInt());
    }

    @Test void registryRejectsIncompatibleDefinitionsAndMalformedValues() throws IOException {
        AreaField<Double> volume = music.register("volume", Double.class);
        assertSame(volume, music.register("volume", Double.class));
        assertThrows(IllegalStateException.class, () -> music.register("volume", Long.class));
        assertThrows(IllegalStateException.class, () -> music.register("volume", Double.class, FieldVisibility.SYNCED));
        assertThrows(IllegalArgumentException.class, () -> music.register("bad/key", Integer.class));
        assertThrows(IllegalArgumentException.class, () -> music.register("object", Object.class));
        AreaField<Integer> priority = quest.register("priority", Integer.class, FieldVisibility.SYNCED);
        String json = SOURCE.replace("\"legacy\":true", "\"extensions\":{\"api_test_quest\":{\"priority\":1.5}}");
        open(json);
        assertFalse(priority.get(area()).isPresent());
        assertFalse(row(Extensions.outbound(json)).has("extensions"));
        assertEquals(INVALID, volume.set(area(), Double.NaN));
        assertEquals(INVALID, volume.set(area(), Double.POSITIVE_INFINITY));
        assertEquals(INVALID, volume.set(area(), null));
        assertTrue(saved.isEmpty());
        assertEquals(json, persisted());
    }

    @Test void externalChangesAreNotOverwritten() throws IOException {
        AreaField<Long> price = quest.register("price", Long.class);
        open(SOURCE);
        AreaView baseline = area();
        String external = SOURCE.replace("王宫", "内殿");
        Files.write(file(), external.getBytes(StandardCharsets.UTF_8));
        assertEquals(CONFLICT, price.set(baseline, 500L));
        assertEquals(external, persisted());
        assertTrue(saved.isEmpty());
    }
}
