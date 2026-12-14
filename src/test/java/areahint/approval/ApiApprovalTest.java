package areahint.approval;

import areahint.api.v1.ApprovalStatus;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ApiApprovalTest {
    @Test void approvingColorMergesOnlyReviewedAttributes() throws Exception {
        JsonArray live = JsonParser.parseString("""
            [{"name":"王都","level":1,"legacy":123,"color":"#000000",
              "id":"52602f96-bfc7-44f3-9eed-b183079841dc",
              "vertices":[{"x":0.123456,"z":2,"marker":"门"},{"x":2,"z":3},{"x":4,"z":1}],
              "second-vertices":[{"x":1,"y":2}],"extensions":{"mod":{"track":"曲"}}}]
            """).getAsJsonArray();
        ApprovalRequest.Change change = new ApprovalRequest.Change();
        change.before = ApprovalManager.canonicalAreas(live);
        change.after = change.before.deepCopy();
        change.after.getAsJsonArray().get(0).getAsJsonObject().addProperty("color", "#123456");
        JsonArray expected = live.deepCopy();
        expected.get(0).getAsJsonObject().addProperty("color", "#123456");
        assertEquals(expected, ApprovalManager.mergeAreas(change, live, "recolor"));
        // 同名重建仍需重新提交，不能把旧申请套到新域名上。
        live.get(0).getAsJsonObject().addProperty("id", UUID.randomUUID().toString());
        assertThrows(ApprovalManager.ApprovalException.class, () -> ApprovalManager.mergeAreas(change, live, "recolor"));
    }

    @Test void migratedIdsAndLatestExtensionValuesSurviveApproval() throws Exception {
        JsonArray live = JsonParser.parseString("""
            [{"name":"王城","level":1,"color":"#112233","extensions":{"test":{"key":1}}}]
            """).getAsJsonArray();
        ApprovalRequest.Change change = new ApprovalRequest.Change();
        change.before = ApprovalManager.canonicalAreas(live);
        change.after = change.before.deepCopy();
        change.after.getAsJsonArray().get(0).getAsJsonObject().addProperty("color", "#334455");
        areahint.api.internal.AreaIds.ensure(live);
        JsonArray migrated = ApprovalManager.mergeAreas(change, live, "recolor");
        assertEquals(live.get(0).getAsJsonObject().get("id"), migrated.get(0).getAsJsonObject().get("id"));
        change.before = ApprovalManager.canonicalAreas(live);
        change.after = ApprovalManager.canonicalAreas(migrated);
        live.get(0).getAsJsonObject().getAsJsonObject("extensions").getAsJsonObject("test").addProperty("key", 2);
        JsonArray result = ApprovalManager.mergeAreas(change, live, "recolor");
        assertEquals(live.get(0).getAsJsonObject().get("extensions"), result.get(0).getAsJsonObject().get("extensions"));
        assertEquals("#334455", result.get(0).getAsJsonObject().get("color").getAsString());
    }

    @Test void approvalInfoBelongsOnlyToApplicantAndConflictsRemainActionable() {
        UUID owner = UUID.randomUUID();
        ApprovalRequest request = new ApprovalRequest();
        request.id = UUID.randomUUID().toString();
        request.applicantId = owner.toString();
        request.operation = "recolor";
        assertTrue(ApprovalManager.info(UUID.randomUUID(), request).isEmpty());
        assertEquals(ApprovalStatus.PENDING, ApprovalManager.info(owner, request).orElseThrow().status());
        request.conflict = true;
        assertEquals(ApprovalStatus.CONFLICT, ApprovalManager.info(owner, request).orElseThrow().status());
        for (String state : new String[] {"approved","rejected","returned","cancelled"}) {
            request.status = state;
            assertEquals(ApprovalStatus.valueOf(state.toUpperCase(java.util.Locale.ROOT)),
                    ApprovalManager.info(owner, request).orElseThrow().status());
        }
    }
}
