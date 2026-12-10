package areahint.easyadd;

import areahint.network.AreaDataChunkAssembler;
import areahint.vizedit.geometry.VizEditGeometry;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EasyAddSubmissionTest {
    private static final String DIMENSION = "minecraft:overworld";

    @Test
    void largeReviewedBoundaryReassemblesWithTheOriginalPoints() {
        JsonObject submission = new JsonObject();
        // 把一个代理对恰好放在第一处分片边缘，验证中文和表情也能原样传回。
        submission.addProperty("name", "区".repeat(7990) + "🚧");
        submission.add("vertices", points(2400));
        submission.add(EasyAddSubmission.RECORDED_VERTICES, points(4));
        List<String> parts = EasyAddSubmission.packets(submission, DIMENSION, true);
        assertTrue(parts.size() > 1);
        AreaDataChunkAssembler receiver = new AreaDataChunkAssembler();
        for (int i = 0; i < parts.size(); i++) {
            String part = parts.get(i);
            assertEquals(part, new String(part.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));
            assertTrue(part.getBytes(StandardCharsets.UTF_8).length + 100 < 32767);
            String assembled = receiver.accept("overworld", "request", i, parts.size(), part, 1000 + i);
            if (i + 1 < parts.size()) assertNull(assembled);
            else assertEquals(submission, JsonParser.parseString(assembled));
        }
        assertEquals("vizedit.error.size", assertThrows(VizEditGeometry.GeometryException.class,
            () -> EasyAddSubmission.packets(submission, DIMENSION, false)).errorKey());
    }

    @Test
    void oldServerOnlyReceivesReviewedVerticesWhenTheCombinedRequestIsOversized() {
        JsonObject submission = new JsonObject();
        submission.add("vertices", points(4));
        submission.add(EasyAddSubmission.RECORDED_VERTICES, points(2400));
        List<String> parts = EasyAddSubmission.packets(submission, DIMENSION, false);
        assertEquals(1, parts.size());
        JsonObject legacy = JsonParser.parseString(parts.get(0)).getAsJsonObject();
        assertEquals(submission.get("vertices"), legacy.get("vertices"));
        assertFalse(legacy.has(EasyAddSubmission.RECORDED_VERTICES));
        assertTrue(submission.has(EasyAddSubmission.RECORDED_VERTICES));
    }

    private static JsonArray points(int count) {
        JsonArray result = new JsonArray();
        for (int i = 0; i < count; i++) {
            JsonObject vertex = new JsonObject();
            vertex.addProperty("x", i);
            vertex.addProperty("z", i % 2);
            result.add(vertex);
        }
        return result;
    }
}
