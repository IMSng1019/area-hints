package areahint.classic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/** 客户端主线程持有当前维度的地图快照；编辑草稿与刷新后的快照互相独立。 */
public final class ClassicEditor {
    public static final ClassicEditor CLIENT = new ClassicEditor();
    static final List<String> EDITABLE = Collections.unmodifiableList(Arrays.asList(
            "name", "vertices", "level", "base-name", "altitude", "color", "surfacename", "subtitle", "subtitlecolor"));
    private String dimension;
    private List<JsonObject> areas = Collections.emptyList();
    private JsonObject original;
    private JsonObject draft = blank();
    private String revision;
    private String selectedRevision;

    public String dimension() { return dimension; }
    public List<JsonObject> areas() { return areas; }
    public JsonObject draft() { return draft; }

    public void load(String dimension, String json) {
        JsonArray array = new JsonParser().parse(json).getAsJsonArray();
        List<JsonObject> next = new ArrayList<>();
        for (JsonElement entry : array) next.add(entry.getAsJsonObject());
        if (!Objects.equals(this.dimension, dimension)) reset();
        this.dimension = dimension;
        areas = Collections.unmodifiableList(next);
        revision = ClassicChanges.revision(array);
    }

    public void reset() {
        dimension = null;
        revision = null;
        areas = Collections.emptyList();
        select(null);
    }

    public void select(String name) {
        original = null;
        draft = blank();
        selectedRevision = revision;
        if (name == null) return;
        for (JsonObject area : areas) {
            if (name.equals(ClassicArea.string(area, "name"))) {
                original = area;
                // Gson 2.2.4 的 deepCopy 尚未公开，借 JSON 复制以保留未知字段。
                draft = new JsonParser().parse(area.toString()).getAsJsonObject();
                return;
            }
        }
    }

    private static JsonObject blank() {
        JsonObject data = new JsonObject();
        data.addProperty("name", "");
        data.addProperty("level", 1);
        data.addProperty("color", "#FFFFFF");
        data.add("vertices", new JsonArray());
        return data;
    }

    public void record(double x, double z) { appendVertex(draft.getAsJsonArray("vertices"), x, z); }

    static void appendVertex(JsonArray vertices, double x, double z) {
        JsonObject point = new JsonObject();
        point.addProperty("x", Math.rint(x * 10) / 10);
        point.addProperty("z", Math.rint(z * 10) / 10);
        vertices.add(point);
    }

    public void undo() {
        Iterator<JsonElement> iterator = draft.getAsJsonArray("vertices").iterator();
        while (iterator.hasNext()) {
            iterator.next();
            if (!iterator.hasNext()) iterator.remove();
        }
    }

    public String request() {
        JsonObject action = new JsonObject();
        action.add("target", original == null ? JsonNull.INSTANCE : original.get("name"));
        action.add("before", original == null ? JsonNull.INSTANCE : original);
        action.addProperty("revision", selectedRevision);
        JsonObject fields = new JsonObject();
        for (String key : EDITABLE) {
            if (original != null && Objects.equals(original.get(key), draft.get(key))) continue;
            if (draft.has(key) || original != null && original.has(key)) fields.add(key, draft.get(key));
        }
        action.add("fields", fields);
        return action.toString();
    }

    public static boolean hit(JsonObject area, double x, double z) {
        JsonArray vertices = area.getAsJsonArray("vertices");
        boolean inside = false;
        for (int i = 0, j = vertices.size() - 1; i < vertices.size(); j = i++) {
            JsonObject a = vertices.get(i).getAsJsonObject(), b = vertices.get(j).getAsJsonObject();
            double az = a.get("z").getAsDouble(), bz = b.get("z").getAsDouble();
            if ((az > z) == (bz > z)) continue;
            double ax = a.get("x").getAsDouble(), bx = b.get("x").getAsDouble();
            if (x < ax + (z - az) * (bx - ax) / (bz - az)) inside = !inside;
        }
        return inside;
    }
}
