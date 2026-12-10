package areahint.approval;

import areahint.data.AreaData;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EasyAddApprovalTest {
    @Test void changedPeerRequiresNewPreviewAndReplaysOriginalPointsAfterReturn() throws Exception {
        AreaData submitted = rectangle("新区", 0, 5.789);
        var request = request(submitted);
        request.easyAddRecordedVertices = rectangle("原始", 0, 10).getVertices();
        var change = request.changes.get(0);
        var before = change.after.deepCopy();
        JsonArray current = new JsonArray();
        var peer = ApprovalManager.GSON.toJsonTree(rectangle("邻区", 4.12345, 12)).getAsJsonObject();
        peer.add("vertices", JsonParser.parseString("[[4.12345,0],[12,0],[12,10],[4.12345,10]]"));
        peer.add("second-vertices", JsonParser.parseString("[{\"x\":4.12345,\"y\":10}]"));
        current.add(peer);
        JsonArray original = current.deepCopy();

        var conflict = assertThrows(ApprovalManager.ApprovalException.class,
            () -> ApprovalManager.fitEasyAddChange(request, change, current, true));
        assertEquals("vizedit.error.conflict", conflict.getMessage());
        assertEquals(before, change.after);
        assertEquals(original, current);
        ApprovalManager.fitEasyAddChange(request, change, current, false);
        assertEquals(4.12345, rightEdge(request.previewAreas.get(0)));
        assertEquals(10, request.easyAddRecordedVertices.get(1).getX());
        ApprovalManager.fitEasyAddChange(request, change, current, true);

        // 审批期间相邻地块缩小时重新提交可以用原始录点恢复这一段，而非沿用上一轮裁后轮廓。
        current.set(0, ApprovalManager.GSON.toJsonTree(rectangle("邻区", 6.4321, 12)));
        ApprovalManager.fitEasyAddChange(request, change, current, false);
        assertEquals(6.4321, rightEdge(request.previewAreas.get(0)));
        ApprovalManager.fitEasyAddChange(request, change, current, true);
    }

    @Test void legacyRequestCoveredByCurrentPeerRetainsItsDraft() {
        var request = request(rectangle("旧申请", 0, 4));
        var change = request.changes.get(0);
        var before = change.after.deepCopy();
        JsonArray current = new JsonArray();
        current.add(ApprovalManager.GSON.toJsonTree(rectangle("邻区", -1, 8)));
        var empty = assertThrows(ApprovalManager.ApprovalException.class,
            () -> ApprovalManager.fitEasyAddChange(request, change, current, true));
        assertEquals("easyadd.record.empty", empty.getMessage());
        assertEquals(before, change.after);
        assertEquals(4, rightEdge(request.previewAreas.get(0)));
    }

    @Test void retryRecognizesOnlyTheSamePendingProposalAndOriginalPoints() {
        var original = request(rectangle("新区", 0, 6));
        original.applicantId = "player";
        original.dimensionId = "minecraft:overworld";
        original.easyAddRecordedVertices = rectangle("录点", 0, 8).getVertices();
        var retry = ApprovalManager.GSON.fromJson(ApprovalManager.GSON.toJsonTree(original), ApprovalRequest.class);
        assertTrue(ApprovalManager.samePendingEasyAdd(original, retry));
        retry.applicantId = "another";
        assertFalse(ApprovalManager.samePendingEasyAdd(original, retry));
        retry.applicantId = original.applicantId;
        retry.dimensionId = "minecraft:the_end";
        assertFalse(ApprovalManager.samePendingEasyAdd(original, retry));
        retry.dimensionId = original.dimensionId;
        retry.easyAddRecordedVertices = rectangle("录点", 0, 9).getVertices();
        assertFalse(ApprovalManager.samePendingEasyAdd(original, retry));
        retry.easyAddRecordedVertices = original.easyAddRecordedVertices;
        original.status = "returned";
        assertFalse(ApprovalManager.samePendingEasyAdd(original, retry));
    }

    private static ApprovalRequest request(AreaData area) {
        var request = new ApprovalRequest();
        request.operation = "easyadd";
        request.previewAreas.add(area);
        var change = new ApprovalRequest.Change();
        change.kind = "areas";
        change.before = new JsonArray();
        JsonArray after = new JsonArray();
        after.add(ApprovalManager.GSON.toJsonTree(area));
        change.after = after;
        request.changes.add(change);
        return request;
    }

    private static double rightEdge(AreaData area) {
        return area.getVertices().stream().mapToDouble(AreaData.Vertex::getX).max().orElseThrow();
    }

    private static AreaData rectangle(String name, double left, double right) {
        var area = new AreaData();
        area.setName(name);
        area.setLevel(1);
        area.setVertices(List.of(new AreaData.Vertex(left, 0), new AreaData.Vertex(right, 0),
            new AreaData.Vertex(right, 10), new AreaData.Vertex(left, 10)));
        return area;
    }
}
