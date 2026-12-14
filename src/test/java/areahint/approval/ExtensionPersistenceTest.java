package areahint.approval;

import areahint.api.internal.Extensions;
import areahint.data.AreaData;
import areahint.file.JsonHelper;
import areahint.util.AreaDataConverter;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExtensionPersistenceTest {
    private static JsonObject area() {
        return JsonParser.parseString("""
            {"name":"王宫","level":1,"extensions":{
              "inactive_music":{"enabled":false,"track":"旧曲","extra":{"values":[null,0],"unknown":null}},
              "inactive_quest":{"enabled":true,"rank":3}}}
            """).getAsJsonObject();
    }

    private static JsonArray list(JsonObject area) {
        JsonArray rows = new JsonArray();
        rows.add(area);
        return rows;
    }

    @Test void unloadedOwnersSurviveRecolorAndConversionWithoutMutableAliases() {
        JsonObject row = area();
        JsonObject expected = row.getAsJsonObject("extensions").deepCopy();
        AreaData stored = JsonHelper.fromJsonSingle(row);
        row.getAsJsonObject("extensions").remove("inactive_music");
        stored.getExtensions().remove("inactive_quest");
        stored.setColor("#ABCDEF");
        Gson gson = new Gson();
        AreaData restored = gson.fromJson(JsonHelper.toJsonSingle(stored), AreaData.class);
        assertEquals(expected, restored.getExtensions());
        assertEquals(expected, JsonParser.parseString(gson.toJson(restored)).getAsJsonObject().get("extensions"));
        assertEquals(expected, AreaDataConverter.fromJsonObject(AreaDataConverter.toJsonObject(restored)).getExtensions());
        restored.setExtensions(null);
        assertFalse(JsonParser.parseString(JsonHelper.toJsonSingle(restored)).getAsJsonObject().has("extensions"));
    }

    @Test void ordinaryApprovalCannotOverwriteLaterFieldChange() throws Exception {
        JsonArray live = list(area());
        ApprovalRequest.Change change = new ApprovalRequest.Change();
        change.before = ApprovalManager.canonicalAreas(live);
        change.after = change.before.deepCopy();
        change.after.getAsJsonArray().get(0).getAsJsonObject().addProperty("color", "#ABCDEF");
        live.get(0).getAsJsonObject().getAsJsonObject("extensions").remove("inactive_music");
        assertEquals("approval.error.conflict", assertThrows(ApprovalManager.ApprovalException.class,
            () -> ApprovalManager.mergeAreas(change, live, "recolor")).getMessage());
        assertFalse(live.get(0).getAsJsonObject().getAsJsonObject("extensions").has("inactive_music"));
    }

    @Test void renamePreservesOriginalButSplitAndRecreationIgnoreSubmittedFields() throws Exception {
        JsonArray live = list(area());
        ApprovalRequest.Change change = new ApprovalRequest.Change();
        change.before = ApprovalManager.canonicalAreas(live);
        JsonObject uploaded = area();
        uploaded.addProperty("name", "内殿");
        uploaded.getAsJsonObject("extensions").addProperty("forged", true);
        change.after = ApprovalManager.canonicalAreas(list(uploaded));
        JsonObject renamed = ApprovalManager.mergeAreas(change, live, "rename").get(0).getAsJsonObject();
        assertEquals(area().get("extensions"), renamed.get("extensions"));
        JsonObject second = uploaded.deepCopy();
        second.addProperty("name", "外殿");
        change.after.getAsJsonArray().add(second);
        JsonArray split = ApprovalManager.mergeAreas(change, live, "dividearea");
        assertEquals(2, split.size());
        split.forEach(item -> assertFalse(item.getAsJsonObject().has("extensions")));
        change.before = new JsonArray();
        change.after = list(area());
        assertFalse(ApprovalManager.mergeAreas(change, new JsonArray(), "add")
            .get(0).getAsJsonObject().has("extensions"));
    }

    @Test void clientDraftCannotDeleteOrInjectPrivateFields() throws Exception {
        ApprovalRequest request = new ApprovalRequest();
        request.operation = "recolor";
        request.previewAreas.add(JsonHelper.fromJsonSingle(area()));
        ApprovalRequest.Change change = new ApprovalRequest.Change();
        change.kind = "areas";
        change.after = ApprovalManager.canonicalAreas(list(area()));
        request.changes.add(change);
        JsonArray incoming = Extensions.forEditor(change.after).getAsJsonArray();
        ApprovalManager.applyDraft(null, request, incoming);
        assertEquals(area().get("extensions"), request.previewAreas.get(0).getExtensions());
        JsonObject forged = new JsonObject();
        forged.addProperty("override", true);
        incoming.get(0).getAsJsonObject().add("extensions", forged);
        ApprovalManager.applyDraft(null, request, incoming);
        assertEquals(area().get("extensions"), change.after.getAsJsonArray().get(0).getAsJsonObject().get("extensions"));
    }

    @Test void vertexEditsOnlyChangeGeometryWhileExpansionAlsoMergesHeight() {
        AreaData live = JsonHelper.fromJsonSingle(area());
        live.setLevel(2);
        live.setBaseName("王城");
        live.setSignature("建造者");
        live.setColor("#ABCDEF");
        live.setSubtitle("联动副字幕");
        live.setSubtitleColor("#112233");
        live.setAltitude(new AreaData.AltitudeData(80d, 20d));
        AreaData draft = JsonHelper.fromJsonSingle("""
            {"name":"王宫","level":1,"signature":"过期署名","color":"#FFFFFF",
             "vertices":[[0,0],[1,0],[1,1]],"second-vertices":[[0,0],[1,0],[1,1],[0,1]],
             "altitude":{"max":120,"min":10},"extensions":{"forged":{"key":true}}}
            """);
        live.applyGeometryFrom(draft, false);
        assertEquals(3, live.getVertices().size());
        assertEquals(4, live.getSecondVertices().size());
        assertEquals(80d, live.getAltitude().getMax().doubleValue());
        live.applyGeometryFrom(draft, true);
        assertEquals(120d, live.getAltitude().getMax().doubleValue());
        assertEquals(2, live.getLevel());
        assertEquals("王城", live.getBaseName());
        assertEquals("建造者", live.getSignature());
        assertEquals("#ABCDEF", live.getColor());
        assertEquals(area().get("extensions"), live.getExtensions());
        draft.copySubtitleFrom(live);
        assertEquals("联动副字幕", draft.getSubtitle());
        assertEquals("#112233", draft.getSubtitleColor());
    }

    @Test void editPacketsFitEvenWhenTwoValidExtensionStringsExceedTheLegacyLimit() {
        JsonObject raw = area();
        JsonObject values = raw.getAsJsonObject("extensions").getAsJsonObject("inactive_music");
        values.addProperty("first", "a".repeat(16384));
        values.addProperty("second", "b".repeat(16384));
        raw.addProperty("subtitle", "欢迎");
        AreaData stored = JsonHelper.fromJsonSingle(raw);
        String listPacket = JsonHelper.toEditJson(stored);
        JsonObject geometryPacket = AreaDataConverter.toEditObject(stored);
        assertTrue(listPacket.length() < 32767);
        assertTrue(geometryPacket.toString().length() < 32767);
        assertFalse(geometryPacket.has("extensions"));
        assertFalse(JsonParser.parseString(listPacket).getAsJsonObject().has("extensions"));
        assertEquals("欢迎", JsonHelper.fromJsonSingle(listPacket).getSubtitle());
        assertEquals(raw.get("extensions"), stored.getExtensions());
        assertTrue(JsonHelper.toJsonSingle(stored).length() > 32767);
    }

    @Test void outgoingPreviewsNeverExposeInactiveFieldsOrChangeTheServerDocument() {
        JsonObject approval = new JsonObject();
        approval.add("previewAreas", list(area()));
        approval.add("before", list(area()));
        approval.add("after", list(area()));
        approval.add("dependencies", list(area()));
        JsonObject original = approval.deepCopy();
        assertFalse(Extensions.outbound(approval).toString().contains("inactive_"));
        assertFalse(Extensions.outbound(list(area()).toString()).contains("inactive_"));
        assertEquals(original, approval);
    }
}
