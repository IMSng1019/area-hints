package areahint.classic;

import areahint.classic.ClassicPenPath.Vertex;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** 把旧版 Gson 的顶点接到共用的贴边算法，预览、个人存档和服务端提交都从同一份录点计算。 */
final class ClassicEasyAddBoundary {
    static final String RECORDED = "easyadd-recorded-vertices";

    private ClassicEasyAddBoundary() {}

    static JsonArray fit(JsonObject draft, JsonArray recorded, Iterable<? extends JsonElement> areas) throws IOException {
        int level = draft.get("level").getAsInt();
        String parentName = ClassicArea.string(draft, "base-name");
        List<Vertex> parent = null;
        List<List<Vertex>> peers = new ArrayList<>();
        for (JsonElement item : areas) {
            JsonObject area = item.getAsJsonObject();
            int otherLevel = area.get("level").getAsInt();
            if (otherLevel == level) {
                peers.add(read(area.getAsJsonArray("vertices")));
            } else if (level > 1 && otherLevel == level - 1 && parentName != null
                    && parentName.equals(ClassicArea.string(area, "name"))) {
                parent = read(area.getAsJsonArray("vertices"));
            }
        }
        if (level > 1 && parent == null) throw ClassicChanges.error("parent");
        try {
            JsonArray fitted = new JsonArray();
            for (Vertex v : VizEditGeometry.fitRecordedBoundary(read(recorded), parent, peers)) {
                JsonObject point = new JsonObject();
                point.addProperty("x", v.x);
                point.addProperty("z", v.z);
                fitted.add(point);
            }
            return fitted;
        } catch (VizEditGeometry.GeometryException invalid) {
            throw new IOException(invalid.errorKey(), invalid);
        }
    }

    static boolean sameBoundary(JsonArray first, JsonArray second) throws IOException {
        // 环的起点、绕序和共线点不影响玩家核对的面积。
        return first.equals(second) || VizEditGeometry.fromVertices(read(first)).equals(VizEditGeometry.fromVertices(read(second)));
    }

    private static List<Vertex> read(JsonArray points) throws IOException {
        if (points == null) throw ClassicChanges.error("geometry_vertices");
        List<Vertex> result = new ArrayList<>(points.size());
        try {
            for (JsonElement point : points) {
                JsonObject coordinates = point.getAsJsonObject();
                result.add(new Vertex(coordinates.get("x").getAsDouble(), coordinates.get("z").getAsDouble()));
            }
        } catch (RuntimeException invalid) {
            throw new IOException("vizedit.error.geometry_coordinates", invalid);
        }
        return result;
    }
}
