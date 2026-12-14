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
    private ClassicAreas.Dimension detector;
    private boolean invalidSnapshot;
    private List<JsonObject> areas = Collections.emptyList();
    private JsonObject original;
    private JsonObject draft = blank();
    private String revision;
    private String selectedRevision;
    private String easyAddRevision;
    private JsonObject descriptions = new JsonObject(), originalDescriptions = new JsonObject();
    private String editedDescription;
    private boolean loadedDescriptions;

    public boolean changed() { return editedDescription != null || !draft.equals(original == null ? blank() : original); }
    public boolean existing() { return original != null; }
    public boolean geometryChanged() { return original==null || !Objects.equals(original.get("vertices"),draft.get("vertices")); }
    public String targetName() { return original == null ? null : original.get("name").getAsString(); }
    public final ClassicAreaTree tree = new ClassicAreaTree();
    public List<String> review() {
        List<String> lines = new ArrayList<>();
        for (String key : EDITABLE) {
            JsonElement before = original == null ? null : original.get(key), after = draft.get(key);
            if (Objects.equals(before,after)) continue;
            lines.add(key + "  " + preview(before) + " → " + preview(after));
        }
        if (editedDescription != null) lines.add("description  " + editedDescription);
        return lines;
    }
    private static String preview(JsonElement value) {
        return value == null || value.isJsonNull() ? "∅" : value.isJsonArray() ? "["+value.getAsJsonArray().size()+"]" :
                value.isJsonPrimitive() ? value.getAsString() : value.toString();
    }

    public String dimension() { return dimension; }
    String snapshot() { return detector.snapshot; }
    boolean invalidSnapshot() { return invalidSnapshot; }
    public List<JsonObject> areas() { return areas; }
    public JsonObject draft() { return draft; }

    public void loadDescriptions(String json) {
        descriptions = new JsonParser().parse(json).getAsJsonObject();
        if (!loadedDescriptions) originalDescriptions = descriptions;
        loadedDescriptions = true;
    }
    private static String surface(JsonObject record) {
        if (record == null) return "";
        String surface = ClassicArea.string(record,"surfacename");
        return surface == null ? ClassicArea.string(record,"name") : surface;
    }
    public String description() {
        if (editedDescription != null) return editedDescription;
        String source = surface(original);
        JsonElement doc = source == null ? null : originalDescriptions.get(source);
        String value = doc != null && doc.isJsonObject() ? ClassicArea.string(doc.getAsJsonObject(),"description") : null;
        return value == null ? "" : value;
    }
    public String mapDescription(String name) {
        if (name == null) return "";
        String key = name;
        if (detector != null && detector.byName.containsKey(name)) key = detector.byName.get(name).displayName;
        JsonElement doc = descriptions.get(key);
        String value = doc != null && doc.isJsonObject() ? ClassicArea.string(doc.getAsJsonObject(),"description") : null;
        return value == null ? "" : value;
    }
    public void setDescription(String text) {
        if (!Objects.equals(description(),text)) editedDescription = text == null ? "" : text;
    }
    public String requestDelete() {
        JsonObject action = new JsonParser().parse(request()).getAsJsonObject();
        action.addProperty("delete",true);
        return action.toString();
    }

    public ClassicAreas.Hint hintAt(double x, double y, double z) {
        return detector == null ? null : detector.hint(x,y,z);
    }

    public String areaNameAt(double x,double y,double z) {
        ClassicArea area = detector == null ? null : detector.find(x,y,z);
        return area == null ? null : area.name;
    }

    /** 按真实域名回溯当前快照中的直属上级，严格递减的等级可截断错误引用。 */
    String getParentAreaName(String name) {
        ClassicArea area = detector == null ? null : detector.byName.get(name);
        if (area == null || area.level <= 1) return null;
        ClassicArea parent = detector.byName.get(area.parent);
        return parent != null && parent.level == area.level - 1 ? parent.name : null;
    }

    public void load(String dimension, String json) {
        try {
            loadSnapshot(dimension,json);
            invalidSnapshot = false;
        } catch (RuntimeException failure) {
            invalidSnapshot = true;
            throw failure;
        }
    }

    private void loadSnapshot(String dimension, String json) {
        JsonArray array = new JsonParser().parse(json).getAsJsonArray();
        List<JsonObject> next = new ArrayList<>();
        for (JsonElement entry : array) next.add(entry.getAsJsonObject());
        if (!Objects.equals(this.dimension, dimension)) reset();
        try {
            detector = new ClassicAreas.Dimension(java.nio.file.Paths.get("snapshot"),array);
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("vizedit.error.invalid",e);
        }
        this.dimension = dimension;
        areas = Collections.unmodifiableList(next);
        tree.load(areas);
        revision = ClassicChanges.revision(array);
    }

    public void reset() {
        dimension = null;
        detector = null;
        invalidSnapshot = false;
        descriptions = new JsonObject();
        loadedDescriptions = false;
        revision = null;
        areas = Collections.emptyList();
        tree.load(areas);
        select(null);
    }

    public void select(String name) {
        editedDescription = null;
        easyAddRevision = null;
        originalDescriptions = descriptions;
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

    public String request() { return request(null); }

    void restoreEasyAddRevision(String requestId) { easyAddRevision = requestId; }

    String request(JsonArray recordedVertices) {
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
        if (easyAddRevision != null) action.addProperty("easyadd-revision", easyAddRevision);
        // 附带原始录点用于当前世界复核，旧版服务端仍按 fields 中玩家看过的边界保存。
        if (recordedVertices != null) action.add(ClassicEasyAddBoundary.RECORDED, recordedVertices);
        if (editedDescription != null || original != null && !Objects.equals(surface(original),surface(draft))) {
            if (editedDescription != null) action.addProperty("description",editedDescription);
            String target = surface(draft), source = surface(original);
            if (target != null) action.add("descriptionBefore",originalDescriptions.get(target));
            if (source != null) action.add("sourceBefore",originalDescriptions.get(source));
        }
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
