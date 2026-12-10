package areahint.approval;

import areahint.shrinkarea.ShrinkAreaBoundary;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShrinkAreaApprovalTest {
    @Test void legacyDraftRefitsAndApprovalRechecksEachChildAgainstTheUnfittedBoundary() throws Exception {
        JsonObject parent = rectangle("城", null, 0, 20);
        JsonArray live = new JsonArray();
        live.add(parent);
        live.add(rectangle("码头", "城", 7, 13));
        ApprovalRequest request = new ApprovalRequest();
        request.operation = "shrinkarea";
        ApprovalRequest.Change change = new ApprovalRequest.Change();
        change.kind = "areas";
        JsonArray before = new JsonArray();
        before.add(parent.deepCopy());
        change.before = before;
        JsonArray after = new JsonArray();
        after.add(rectangle("城", null, 0, 10));
        change.after = after;
        request.changes.add(change);

        // 老申请只有原候选边界，先退回更新预览，再按新预览核准。
        assertEquals("approval.error.conflict", assertThrows(ApprovalManager.ApprovalException.class,
            () -> ApprovalManager.fitShrinkChange(request, change, live, true)).getMessage());
        ApprovalManager.fitShrinkChange(request, change, live, false);
        assertEquals(13, request.previewAreas.get(0).getSecondVertices().get(1).getX());
        ApprovalManager.fitShrinkChange(request, change, live, true);
        ApprovalRequest restored = ApprovalManager.GSON.fromJson(ApprovalManager.GSON.toJson(request), ApprovalRequest.class);
        JsonArray shown = restored.changes.get(0).after.getAsJsonArray().deepCopy();

        // 只碰到原候选边界的下级位于已补回的码头内，重启后也应拒绝整份申请。
        live.add(rectangle("城门", "城", 10, 12));
        var failure = assertThrows(ShrinkAreaBoundary.DetachedChildException.class,
            () -> ApprovalManager.fitShrinkChange(restored, restored.changes.get(0), live, true));
        assertEquals("城门", failure.childName());
        assertEquals(shown, restored.changes.get(0).after);
        assertEquals(before.get(0), live.get(0));
    }

    private static JsonObject rectangle(String name, String parent, int left, int right) {
        JsonObject area = new JsonObject();
        area.addProperty("name", name);
        area.addProperty("level", parent == null ? 1 : 2);
        area.addProperty("base-name", parent);
        area.add("vertices", JsonParser.parseString("[[" + left + ",0],[" + right + ",0],[" + right + ",8],[" + left + ",8]]"));
        return area;
    }
}
