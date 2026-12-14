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
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    private boolean acceptsSync = true;
    private final Host host = new Host() {
        @Override public Position position(UUID playerId) { return null; }
        @Override public Iterable<UUID> online() { return Collections.emptyList(); }
        @Override public boolean fits(String data) { return acceptsSync && Host.super.fits(data); }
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

    @Test void detailedResultsKeepLegacyStatusAndReportActualUtf8Length() throws IOException {
        AreaField<String> track = music.register("detail_track", String.class);
        open(SOURCE);
        String longName = String.join("", Collections.nCopies(6000, "域"));
        ApiResult<FieldWriteStatus> result = track.setDetailed(area(), longName);
        assertFalse(result.success());
        assertEquals(INVALID, result.status());
        assertEquals(ErrorCode.FIELD_TOO_LARGE, result.error());
        assertEquals("AH-6002", result.code());
        assertEquals("api_test_music:detail_track", result.details().get("field"));
        assertEquals(18000, result.details().get("actualBytes"));
        assertEquals(16384, result.details().get("maxBytes"));
        assertThrows(UnsupportedOperationException.class, () -> result.details().clear());
        assertEquals(INVALID, track.set(area(), longName));
        assertEquals(ErrorCode.INVALID_FIELD_VALUE, track.setDetailed(area(), "\uD83D").error());
        assertEquals(SOURCE, persisted());
        assertEquals(CREATED, track.setDetailed(area(), "序曲").status());
        assertEquals(REMOVED, track.removeDetailed(area()).status());
        assertEquals(ErrorCode.OK, track.removeDetailed(area()).error());
    }

    @Test @SuppressWarnings({"rawtypes", "unchecked"})
    void detailedValidationDistinguishesTypeSizeAndNesting() throws IOException {
        open(SOURCE);
        AreaField raw = music.register("number", Long.class);
        assertEquals(ErrorCode.FIELD_TYPE_MISMATCH, raw.setDetailed(area(), "1").error());
        AreaField<List<String>> titles = music.registerList("titles", String.class);
        String escaped = String.join("", Collections.nCopies(12000, "\u0001"));
        ApiResult<FieldWriteStatus> result = titles.setDetailed(area(), Collections.singletonList(escaped));
        assertEquals(ErrorCode.FIELD_TOO_LARGE, result.error());
        assertEquals(72004, result.details().get("actualBytes"));
        assertEquals(65536, result.details().get("maxBytes"));
        String block = String.join("", Collections.nCopies(16000, "x"));
        ApiResult<FieldWriteStatus> interrupted = titles.setDetailed(area(), Collections.nCopies(6, block));
        assertEquals(ErrorCode.FIELD_TOO_LARGE, interrupted.error());
        assertEquals(80000, interrupted.details().get("minimumBytes"));
        assertFalse(interrupted.details().containsKey("actualBytes"));
        assertEquals(ErrorCode.FIELD_COMPLEXITY_LIMIT, titles.setDetailed(area(), Collections.nCopies(4096, "")).error());
        assertEquals(ErrorCode.FIELD_TYPE_MISMATCH, titles.setDetailed(area(), Arrays.asList("一", null)).error());
        assertTrue(saved.isEmpty());
    }

    @Test void transactionsKeepFirstFailureAndRejectReusingCommittedObjects() throws IOException {
        open(SOURCE);
        AreaField<String> score = music.register("song_score", String.class);
        AreaField<String> foreign = quest.register("song_score", String.class);
        FieldTransaction batch = music.transaction(area()).set(score, "曲目").remove(foreign).set(score, null);
        ApiResult<FieldWriteStatus> result = batch.commitDetailed();
        assertEquals(DENIED, result.status());
        assertEquals(ErrorCode.FIELD_OWNER_MISMATCH, result.error());
        assertEquals(ErrorCode.TRANSACTION_CLOSED, assertThrows(ApiStateException.class, batch::commit).error());
        assertEquals(ErrorCode.TRANSACTION_CLOSED,
                assertThrows(ApiStateException.class, () -> batch.remove(score)).error());
        assertEquals(ErrorCode.INVALID_FIELD_DEFINITION,
                assertThrows(ApiArgumentException.class, () -> music.register("bad/key", String.class)).error());
        assertEquals(ErrorCode.FIELD_ALREADY_REGISTERED,
                assertThrows(ApiStateException.class, () -> music.register("song_score", UUID.class)).error());
        FieldTransaction many = music.transaction(area());
        for (int i = 0; i <= 256; i++) many.set(music.register("number_" + i, Integer.class), i);
        assertEquals(ErrorCode.TRANSACTION_TOO_LARGE, many.commitDetailed().error());
        assertEquals(UNCHANGED, music.transaction(area()).commitDetailed().status());
        assertEquals(SOURCE, persisted());
        assertTrue(saved.isEmpty());
    }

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

    @Test void syncCapacityIsIndependentOfIndividualFieldLimits() throws IOException {
        AreaField<Integer> local = music.register("private_gain", Integer.class);
        AreaField<String> title = music.register("public_title", String.class, FieldVisibility.SYNCED);
        open(SOURCE);
        acceptsSync = false;
        ApiResult<FieldWriteStatus> result = music.transaction(area()).set(local, 5).set(title, "曲").commitDetailed();
        assertEquals(INVALID, result.status());
        assertEquals(ErrorCode.SYNC_TOO_LARGE, result.error());
        assertEquals(INVALID, title.set(area(), "曲"));
        assertEquals(SOURCE, persisted());
        assertTrue(saved.isEmpty());
        assertTrue(local.setDetailed(area(), 5).success());
        assertEquals(Collections.singletonList(false), saved);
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

    @Test void transactionsRejectForeignAndInvalidValuesBeforeTouchingDisk() throws IOException {
        AreaField<String> title = music.register("mix", String.class, FieldVisibility.SYNCED);
        AreaField<UUID> composer = music.register("composer", UUID.class);
        AreaField<Integer> foreign = quest.register("score", Integer.class);
        open(SOURCE);
        AreaView before = area();
        String initial = persisted();
        assertEquals(DENIED, music.transaction(before).set(title, "首曲").remove(foreign).commit());
        assertEquals(INVALID, music.transaction(before).set(title, "首曲").set(composer, null).commit());
        assertTrue(saved.isEmpty());
        assertEquals(initial, persisted());

        UUID id = UUID.randomUUID();
        FieldTransaction both = music.transaction(before).set(title, "首曲").set(composer, id).set(title, "尾声");
        List<AreaSnapshot> snapshots = new ArrayList<>();
        try (Subscription ignored = AreasHintApi.server().onSnapshotChanged(snapshots::add)) {
            both.commit();
        }
        assertEquals(1, snapshots.size());
        AreaView changed = snapshots.get(0).findByName("王宫").get(0);
        assertEquals("尾声", title.get(changed).get());
        assertEquals(id, composer.get(changed).get());
        assertEquals(Collections.singletonList(true), saved);
        assertThrows(IllegalStateException.class, both::commit);
        assertEquals(CONFLICT, music.transaction(before).remove(title).remove(composer).commit());
        assertEquals(UNCHANGED, music.transaction(area()).set(title, "尾声").set(composer, id).commit());
        assertFalse(Extensions.outbound(persisted()).contains(id.toString()));
        assertEquals("尾声", title.get(area()).get());
        assertEquals(id, composer.get(area()).get());
        music.transaction(area()).remove(title).remove(composer).commit();
        assertFalse(row(persisted()).has("extensions"));
        assertEquals(Arrays.asList(true, true), saved);
    }

    @Test void typedListsAndNestedJsonAreImmutableAndPreserveExactNumbers() throws IOException {
        AreaField<List<UUID>> players = quest.registerList("players", UUID.class);
        AreaField<Map<String, Object>> rules = quest.registerJson("rules", FieldVisibility.SYNCED, true, false);
        assertThrows(IllegalStateException.class, () -> quest.registerList("players", String.class));
        assertThrows(IllegalArgumentException.class, () -> quest.registerList("bad", List.class));
        open(SOURCE);
        UUID id = UUID.randomUUID();
        List<UUID> input = new ArrayList<>(Collections.singletonList(id));
        List<Object> values = new ArrayList<>(Arrays.asList(null, "曲目", 9007199254740993L, false));
        Map<String, Object> object = new LinkedHashMap<>();
        object.put("steps", values);
        object.put("flags", Collections.singletonMap("extensions", "保留同名键"));
        FieldTransaction batch = quest.transaction(area()).set(players, input).set(rules, object);
        input.clear();
        values.clear();
        object.clear();
        batch.commit();
        String json = persisted();
        open(json);
        assertEquals(Collections.singletonList(id), players.get(area()).get());
        assertThrows(UnsupportedOperationException.class, () -> players.get(area()).get().clear());
        Map<String, Object> decoded = rules.get(area()).get();
        assertThrows(UnsupportedOperationException.class, decoded::clear);
        assertThrows(UnsupportedOperationException.class, () -> ((List<?>) decoded.get("steps")).clear());
        assertEquals(Arrays.asList(null, "曲目", new BigDecimal("9007199254740993"), false), decoded.get("steps"));
        assertTrue(Extensions.outbound(json).contains("保留同名键"));
        assertFalse(Extensions.outbound(json).contains(id.toString()));
        assertFalse(Extensions.forEditor(row(json)).getAsJsonObject().has("extensions"));
        JsonObject source = row(json).getAsJsonObject("extensions");
        Extensions.split(source).getAsJsonObject("api_test_quest").getAsJsonObject("rules").remove("steps");
        assertTrue(source.getAsJsonObject("api_test_quest").getAsJsonObject("rules").has("steps"));
        assertEquals(INVALID, players.set(area(), Arrays.asList(id, null)));
        open(json.replace(id.toString(), "1-1-1-1-1"));
        assertFalse(players.get(area()).isPresent());
    }

    @Test void structuredValuesRejectCyclesExcessiveDepthOversizedPayloadsAndMalformedText() throws IOException {
        AreaField<Map<String, Object>> field = quest.registerJson("limits");
        AreaField<String> label = quest.register("limits_label", String.class);
        open(SOURCE);
        Map<String, Object> cyclic = new LinkedHashMap<>();
        cyclic.put("self", cyclic);
        assertEquals(INVALID, field.set(area(), cyclic));
        Map<String, Object> nested = Collections.emptyMap();
        for (int i = 0; i < 16; i++) nested = Collections.singletonMap("next", nested);
        assertEquals(INVALID, field.set(area(), nested));
        assertEquals(INVALID, field.set(area(), Collections.singletonMap("many", Collections.nCopies(4096, true))));
        assertEquals(INVALID, field.set(area(), Collections.singletonMap("bad", Double.NaN)));
        assertEquals(INVALID, field.set(area(), Collections.singletonMap("bad", new Object())));
        String escaped = String.join("", Collections.nCopies(12000, "\u0001"));
        assertEquals(INVALID, field.set(area(), Collections.singletonMap("escaped", escaped)));
        assertEquals(INVALID, label.set(area(), String.join("", Collections.nCopies(6000, "域"))));
        assertEquals(INVALID, label.set(area(), "\uD83D"));
        assertTrue(saved.isEmpty());
        assertEquals(CREATED, label.set(area(), "🎵"));
    }

    @Test void codecErrorsAreIsolatedAndNeverPersistBrokenValues() throws IOException {
        FieldCodec<StringBuilder> codec = new FieldCodec<StringBuilder>() {
            public Object encode(StringBuilder title) {
                if (title.length() == 0) throw new IllegalArgumentException();
                return Collections.singletonMap("title", title.toString());
            }
            public StringBuilder decode(Object json) {
                String text = (String) ((Map<?, ?>) json).get("title");
                if ("无效".equals(text)) throw new IllegalStateException();
                return new StringBuilder(text);
            }
        };
        AreaField<StringBuilder> field = music.registerCodec("custom", StringBuilder.class, codec, FieldVisibility.SYNCED);
        assertSame(field, music.registerCodec("custom", StringBuilder.class, codec, FieldVisibility.SYNCED));
        open(SOURCE);
        assertEquals(INVALID, field.set(area(), new StringBuilder()));
        assertEquals(INVALID, field.set(area(), new StringBuilder("无效")));
        assertEquals(ErrorCode.FIELD_CODEC_FAILED, field.setDetailed(area(), new StringBuilder()).error());
        assertEquals(ErrorCode.FIELD_CODEC_FAILED,
                music.transaction(area()).set(field, new StringBuilder("无效")).commitDetailed().error());
        assertEquals(CREATED, field.set(area(), new StringBuilder("国王")));
        field.get(area()).get().append("城堡");
        assertEquals("国王", field.get(area()).get().toString());
        String malformed = persisted().replace("国王", "无效");
        open(malformed);
        assertFalse(field.get(area()).isPresent());
        assertFalse(Extensions.outbound(malformed).contains("custom"));
        assertEquals(malformed, persisted());
    }

    @Test void inheritanceIsOptInAndUsesOnlyTheSuppliedSnapshot() throws IOException {
        AreaField<Integer> amount = quest.register("reward", Integer.class, FieldVisibility.SERVER_ONLY, false, true);
        AreaField<String> local = quest.register("reward_label", String.class);
        String child = row(SOURCE).toString().replace("王宫", "内殿").replace("\"level\":1", "\"level\":2")
            .replace("\"base-name\":null", "\"base-name\":\"王宫\"");
        open("[" + row(SOURCE) + "," + child + "]");
        quest.transaction(area()).set(amount, 5).set(local, "宝石").commit();
        AreaView old = child();
        assertFalse(amount.get(old).isPresent());
        assertFalse(local.getInherited(old).isPresent());
        assertEquals(Integer.valueOf(5), amount.getInherited(old).get());
        amount.set(child(), 0);
        assertEquals(Integer.valueOf(0), amount.getInherited(child()).get());
        amount.remove(child());
        amount.set(area(), 10);
        assertEquals(Integer.valueOf(10), amount.getInherited(child()).get());
        assertEquals(Integer.valueOf(5), amount.getInherited(old).get());
    }

    private static AreaView child() {
        return AreasHintApi.server().snapshot(DIM).value().get().findByName("内殿").get(0);
    }

    @Test void editorBindingsAreScopedAndRemovedIndependentlyOfFieldData() {
        AreaField<Boolean> enabled = music.register("editor", Boolean.class, FieldVisibility.SYNCED);
        FieldEditor editor = new FieldEditor() {
            public String label() { return "曲目选择"; }
            public void open(AreaView area) { throw new AssertionError(); }
        };
        assertEquals("api_test_music", enabled.owner());
        assertTrue(music.fields().contains(enabled));
        assertFalse(quest.fields().contains(enabled));
        assertThrows(UnsupportedOperationException.class, () -> music.fields().clear());
        assertThrows(IllegalArgumentException.class, () -> quest.registerEditor(enabled, editor));
        Subscription closed = music.registerEditor(enabled, editor);
        closed.close();
        try (Subscription ignored = music.registerEditor(enabled, editor)) {
            closed.close();
            assertTrue(Extensions.editors().contains(editor));
            assertThrows(IllegalStateException.class, () -> music.registerEditor(enabled, editor));
        }
        assertFalse(Extensions.editors().contains(editor));
    }
}
