package areahint.classic;

import com.google.gson.*;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** 在磁盘当前记录上合并客户端可编辑字段，权限以修改前的服务端记录为准。 */
final class ClassicChanges {
    private final JsonArray records;
    private final Map<String, JsonObject> byName = new LinkedHashMap<>();
    private final String dimension;
    private final JsonObject dimensionInfo;
    private final String author;
    private final boolean operator;
    private final UUID playerId;

    ClassicChanges(JsonArray records, String dimension, JsonObject dimensionInfo, UUID playerId, String author, boolean operator) throws IOException {
        this.records = records;
        this.dimension = dimension;
        this.dimensionInfo = dimensionInfo == null ? new JsonObject() : dimensionInfo;
        this.author = author;
        this.playerId = playerId;
        this.operator = operator;
        if (author == null || author.trim().isEmpty()) throw error("denied");
        for (JsonElement entry : records) {
            JsonObject area = entry.getAsJsonObject();
            if (byName.put(text(area, "name"), area) != null) throw error("duplicate");
        }
    }

    String apply(JsonObject message, boolean easyAdd) throws IOException {
        String target = text(message, "target");
        JsonObject original = target == null ? null : byName.get(target);
        // 客户端持有过滤后的快照，服务端仍从未过滤的原记录复制全部私有字段。
        if (target != null && (original == null || !ClassicDocuments.same(areahint.api.internal.Extensions.outbound(original),message.get("before"))))
            throw error("conflict");
        if (message.has("delete") && message.get("delete").getAsBoolean()) {
            if (original == null) throw error("invalid");
            require("delete",operator || signed(original));
            for (JsonObject possibleChild : byName.values())
                if (target.equals(text(possibleChild,"base-name"))) throw error("children");
            byName.remove(target);
            return target;
        }
        JsonObject fields = message.getAsJsonObject("fields");
        if (fields == null || fields.entrySet().isEmpty() && !message.has("description")) throw error("no_changes");
        JsonObject edited = original == null ? new JsonObject() : new JsonParser().parse(original.toString()).getAsJsonObject();
        if (original == null) {
            edited.addProperty("signature", author);
            edited.addProperty("level", 1);
            edited.addProperty("color", "#FFFFFF");
        }
        for (Map.Entry<String,JsonElement> field : fields.entrySet()) {
            if (!ClassicEditor.EDITABLE.contains(field.getKey())) throw error("invalid");
            edited.add(field.getKey(), field.getValue());
        }
        if (easyAdd) {
            JsonArray preview = edited.getAsJsonArray("vertices");
            boolean reviewed = message.has(ClassicEasyAddBoundary.RECORDED);
            JsonArray recorded = reviewed ? message.getAsJsonArray(ClassicEasyAddBoundary.RECORDED) : preview;
            JsonArray fitted = ClassicEasyAddBoundary.fit(edited, recorded, byName.values());
            // 新客户端确认过的边界已经改变时，让玩家用原录点重算一次；旧客户端直接采用裁剪结果。
            if (reviewed && !ClassicEasyAddBoundary.sameBoundary(fitted, preview)) throw error("conflict");
            edited.add("vertices", fitted);
        } else if (fields.has("vertices")) ClassicPolygon.validate(edited.getAsJsonArray("vertices"));
        ClassicArea result = new ClassicArea(edited);
        String name = result.name;
        if (name.length() > 256 || name.codePoints().anyMatch(Character::isISOControl)) throw error("invalid");
        if (!Objects.equals(name, target) && byName.containsKey(name)) throw error("duplicate");
        if (!Objects.equals(name, target) && (name.equals(dimension) || name.equals(text(dimensionInfo, "displayName")))) throw error("parent");
        for (String key : Arrays.asList("color","subtitlecolor")) {
            String color = text(edited,key);
            if (fields.has(key) && color != null && !color.matches("#[a-fA-F0-9]{6}|FLASH_(BW|RAINBOW)_(ALL|CHAR)")) throw error("color");
        }
        if (original != null) checkPermissions(original, edited, fields);
        else {
            require("easyadd",true);
            if (text(edited,"subtitle") != null) require("addsubtitle",true);
        }
        if (original == null || fields.has("vertices")) edited.add("second-vertices", result.bounds());
        int delta = original == null ? 0 : result.level-original.get("level").getAsInt();
        if (original != null && (!name.equals(target) || delta != 0)) {
            // 改名或调整层级会影响子域名，此时按编辑器打开时的完整维度快照检查冲突。
            if (!revision(areahint.api.internal.Extensions.outbound(records).getAsJsonArray()).equals(text(message,"revision"))) throw error("conflict");
            updateChildren(target, name, delta);
        }
        // 顺序影响重叠区域的命中；替换原位，新增记录排在末尾。
        Map<String,JsonObject> merged = new LinkedHashMap<>();
        for (Map.Entry<String,JsonObject> entry : byName.entrySet()) {
            if (entry.getKey().equals(target)) merged.put(name, edited);
            else merged.put(entry.getKey(), entry.getValue());
        }
        if (original == null) merged.put(name, edited);
        validateParent(edited, merged);
        byName.clear();
        byName.putAll(merged);
        return name;
    }

    private void updateChildren(String target, String renamed, int delta) throws IOException {
        Map<String,List<JsonObject>> children = new HashMap<>();
        for (JsonObject area : byName.values()) children.computeIfAbsent(text(area,"base-name"), k -> new ArrayList<>()).add(area);
        Deque<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(target);
        while (!queue.isEmpty()) {
            String parent = queue.removeFirst();
            if (!visited.add(parent)) throw error("cycle");
            for (JsonObject child : children.getOrDefault(parent, Collections.emptyList())) {
                if (delta != 0) {
                    require("rename",operator || signed(child));
                    long level = (long)child.get("level").getAsInt() + delta;
                    if (level < 1 || level > Integer.MAX_VALUE) throw error("level");
                    child.addProperty("level",level);
                    queue.add(text(child,"name"));
                }
                if (parent.equals(target)) child.addProperty("base-name",renamed);
            }
        }
    }

    private void validateParent(JsonObject area, Map<String,JsonObject> merged) throws IOException {
        Set<String> chain = new HashSet<>();
        while (area != null) {
            String name = text(area,"name"), parent = text(area,"base-name");
            if (!chain.add(name)) throw error("cycle");
            int level = area.get("level").getAsInt();
            if (level == 1) {
                if (parent == null || !merged.containsKey(parent) &&
                        (dimension.equals(parent) || parent.equals(text(dimensionInfo,"displayName")))) return;
                throw error("parent");
            }
            area = merged.get(parent);
            if (area == null || area.get("level").getAsInt() != level-1) throw error("parent");
        }
    }

    private void checkPermissions(JsonObject old, JsonObject edited, JsonObject fields) throws IOException {
        boolean owner = operator || signed(old);
        String name = text(old, "name"), parent = text(old, "base-name");
        boolean parentSigned = signed(byName.get(parent)) || ((dimension.equals(parent) ||
                parent != null && parent.equals(text(dimensionInfo,"displayName"))) && signed(dimensionInfo));
        for (Map.Entry<String,JsonElement> field : fields.entrySet()) {
            String key = field.getKey();
            if (Objects.equals(field.getValue(),old.get(key))) continue;
            if ("vertices".equals(key)) {
                Area removed = shape(old);
                removed.subtract(shape(edited));
                Area added = shape(edited);
                added.subtract(shape(old));
                if (!removed.isEmpty()) require("shrinkarea",owner);
                if (!added.isEmpty()) require("expandarea",owner || parentSigned);
            } else if ("altitude".equals(key)) {
                require("sethigh",owner || byName.values().stream().anyMatch(child -> name.equals(text(child,"base-name")) && signed(child)));
            } else if ("subtitlecolor".equals(key)) require("replacesubtitlecolor",owner || parentSigned);
            else if ("subtitle".equals(key)) {
                boolean deleting = text(edited,"subtitle")==null;
                require(deleting ? "deletesubtitle" : "addsubtitle",owner || !deleting && parentSigned);
            } else if ("color".equals(key)) require("recolor",owner);
            else require("rename",owner);
        }
    }

    private void require(String node,boolean fallback) throws IOException {
        if (!ClassicIntegrations.permission(playerId,node,fallback)) throw error("denied");
    }

    static Area shape(JsonObject data) {
        Path2D.Double path = new Path2D.Double();
        for (JsonElement element : data.getAsJsonArray("vertices")) {
            JsonObject point = element.getAsJsonObject();
            double x = point.get("x").getAsDouble(), z = point.get("z").getAsDouble();
            if (path.getCurrentPoint() == null) path.moveTo(x,z);
            else path.lineTo(x,z);
        }
        path.closePath();
        return new Area(path);
    }

    private boolean signed(JsonObject data) {
        if (data == null) return false;
        if (author.equals(text(data,"signature"))) return true;
        JsonElement extra = data.get("signatures");
        if (extra != null && extra.isJsonArray()) {
            for (JsonElement item : extra.getAsJsonArray()) if (item.isJsonPrimitive() && author.equals(item.getAsString())) return true;
        }
        return false;
    }

    private static String text(JsonObject data,String key) { return ClassicArea.string(data,key); }
    static IOException error(String key) { return new IOException("vizedit.error." + key); }

    JsonArray document() {
        JsonArray result = new JsonArray();
        for (JsonObject area : byName.values()) result.add(area);
        return result;
    }

    static String revision(JsonArray entries) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(entries.toString().getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
