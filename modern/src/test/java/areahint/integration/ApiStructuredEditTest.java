package areahint.integration;

import areahint.api.internal.ApiRuntime;
import areahint.api.internal.Host;
import areahint.api.internal.Position;
import areahint.api.v1.*;
import areahint.file.JsonHelper;
import areahint.vizedit.VizEditChangeService;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ApiStructuredEditTest {
    private static final String DIM = "minecraft:overworld";
    private final JsonArray data = JsonParser.parseString("""
            [{"id":"61f5e4e9-f4f6-4f14-b5fe-976ca30816bb","name":"王都","level":1,"signature":"原主",
              "vertices":[{"x":1,"z":1},{"x":9,"z":1},{"x":9,"z":9},{"x":1,"z":9}]}]
            """).getAsJsonArray();
    private AreaSnapshot snapshot;
    private AreaView area;

    @BeforeEach void setup() {
        ApiRuntime.SERVER.start(DataSource.SERVER, new Host() {
            public Position position(UUID id) { return null; }
            public Iterable<UUID> online() { return List.of(); }
            public void saved(String dimension, boolean sync) { fail("不应同步"); }
            public EditResult edit(UUID actor, AreaEdit edit) { return fail("不应提交"); }
        });
        ApiRuntime.SERVER.publish(DIM, "大陆", data.toString(), null, false, "#112233", "创建者");
        snapshot = ApiRuntime.SERVER.snapshot(DIM).value().orElseThrow();
        area = snapshot.areas().get(0);
    }

    @AfterEach void teardown() { ApiRuntime.SERVER.stop(); }

    @Test void typedEditsCannotInjectProtectedAttributesAndCreationUsesServerAuthor() {
        var create = AreaEdit.create(snapshot, "城门", 2, "王都", area.vertices(), 20.0, 120.0);
        var fields = ApiEdits.fields(create);
        assertEquals(Set.of("name", "base-name", "level", "altitude", "vertices"), fields.keySet());
        var created = VizEditChangeService.prepare(data, data, "create", null, fields,
                DIM, "大陆", "新人", (action, original) -> "easyadd".equals(action));
        JsonObject added = created.after().get(0).getAsJsonObject();
        assertEquals("新人", added.get("signature").getAsString());
        assertEquals("王都", added.get("base-name").getAsString());
        assertTrue(added.has("second-vertices"));
        assertEquals(20, added.getAsJsonObject("altitude").get("min").getAsInt());
        assertEquals(120, added.getAsJsonObject("altitude").get("max").getAsInt());
        assertThrows(VizEditChangeService.EditException.class, () -> VizEditChangeService.prepare(
                data, data, "create", null, fields, DIM, "大陆", "新人", (action, original) -> false));
    }

    @Test void editsCheckEachPermissionAndDeletingDescriptionDoesNotUseAddNode() {
        var stored = JsonHelper.fromJsonSingle(data.get(0).getAsJsonObject());
        List<AreaEdit> edits = List.of(AreaEdit.delete(area), AreaEdit.rename(area, "新都"),
                AreaEdit.surfaceName(area, "联合"), AreaEdit.altitude(area, 0.0, null),
                AreaEdit.boundary(area, area.vertices()), AreaEdit.description(area, "内容"),
                AreaEdit.description(area, ""));
        for (AreaEdit edit : edits) {
            assertFalse(ApiEdits.allowed(edit, stored, (action, original) -> false));
            assertTrue(ApiEdits.allowed(edit, stored, (action, original) -> true));
        }
        assertFalse(ApiEdits.allowed(AreaEdit.description(area, ""), stored,
                (action, original) -> "adddescription".equals(action)));
        assertTrue(ApiEdits.allowed(AreaEdit.description(area, ""), stored,
                (action, original) -> "deletedescription".equals(action)));
        assertTrue(ApiEdits.fields(AreaEdit.surfaceName(area, "")).get("surfacename").isJsonNull());
        assertEquals(0, ApiEdits.fields(AreaEdit.delete(area)).size());
    }

    @Test void dimensionEditsPreserveSignatureUnknownKeysAndDetectManualChanges() {
        JsonArray live = JsonParser.parseString("""
                [{"dimensionId":"minecraft:overworld","displayName":"大陆","signature":"创建者","color":"#112233","other":42},
                 {"dimensionId":"custom:other","displayName":"其他"}]
                """).getAsJsonArray();
        JsonArray changed = ApiEdits.dimensionPatch(live, AreaEdit.dimensionName(snapshot, "新大陆"), "编辑者");
        assertEquals("新大陆", changed.get(0).getAsJsonObject().get("displayName").getAsString());
        assertEquals("创建者", changed.get(0).getAsJsonObject().get("signature").getAsString());
        assertEquals(42, changed.get(0).getAsJsonObject().get("other").getAsInt());
        assertEquals(live.get(1), changed.get(1));
        var color = AreaEdit.dimensionColor(snapshot, "aabbcc");
        assertEquals("#AABBCC", ApiEdits.dimensionPatch(live, color, "编辑者")
                .get(0).getAsJsonObject().get("color").getAsString());
        assertThrows(VizEditChangeService.EditException.class, () -> ApiEdits.dimensionPatch(changed, color, "编辑者"));
        assertThrows(VizEditChangeService.EditException.class, () ->
                ApiEdits.dimensionPatch(live, AreaEdit.dimensionName(snapshot, "王都"), "编辑者"));
    }
}
