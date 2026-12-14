package areahint.api.internal;

import java.util.Optional;

import areahint.api.v1.*;
import com.google.gson.*;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// 加载器已校验注册方，字段定义跨存档共用，值只保存在各自的域名记录上。
public final class Extensions implements FieldRegistry {
    private static final Map<String, Extensions> OWNERS = new ConcurrentHashMap<>();
    private final Map<String, Field<?>> definitions = new ConcurrentHashMap<>();
    private final String namespace;

    private Extensions(String namespace) {
        this.namespace = namespace;
    }

    static FieldRegistry registry(String id) {
        if (id == null || id.trim().isEmpty()) throw new IllegalArgumentException("Unknown mod container");
        return OWNERS.computeIfAbsent(id, Extensions::new);
    }

    public <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility) {
        return register(key, type, visibility, false);
    }

    @SuppressWarnings("unchecked")
    public <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility, boolean copyOnSplit) {
        if (!key.matches("[a-zA-Z0-9_.-]{1,128}") || visibility == null ||
                !(type == Integer.class || type == Long.class || type == Double.class ||
                  type == String.class || type == Boolean.class)) throw new IllegalArgumentException(key);
        Field<?> f = definitions.computeIfAbsent(key, k -> new Field<>(namespace, k, type, visibility, copyOnSplit));
        if (f.type != type || f.visibility != visibility || f.copy != copyOnSplit)
            throw new IllegalStateException("Conflicting field: " + namespace + "/" + key);
        return (AreaField<T>) f;
    }

    static final class Field<T> implements AreaField<T> {
        final String owner, key;
        final Class<T> type;
        final FieldVisibility visibility;
        final boolean copy;

        Field(String owner, String key, Class<T> type, FieldVisibility visibility, boolean copy) {
            this.owner = owner;
            this.key = key;
            this.type = type;
            this.visibility = visibility;
            this.copy = copy;
        }

        // 严格限制类型，避免字符串被自动转换为布尔值、整数被截断。
        T decode(JsonElement element) {
            if (element == null || !element.isJsonPrimitive()) return null;
            JsonPrimitive p = element.getAsJsonPrimitive();
            if (type == String.class && p.isString() && p.getAsString().getBytes(StandardCharsets.UTF_8).length <= 16384)
                return type.cast(p.getAsString());
            if (type == Boolean.class && p.isBoolean()) return type.cast(p.getAsBoolean());
            if (!p.isNumber()) return null;
            try {
                if (type == Integer.class) return type.cast(p.getAsBigDecimal().intValueExact());
                if (type == Long.class) return type.cast(p.getAsBigDecimal().longValueExact());
                if (type == Double.class && Double.isFinite(p.getAsDouble())) return type.cast(p.getAsDouble());
            } catch (ArithmeticException | NumberFormatException ignored) {
                // 未知或旧类型保留在存档，调用方只能读取符合注册定义的值。
            }
            return null;
        }

        public Optional<T> get(AreaView area) {
            if (!(area instanceof View)) return Optional.empty();
            JsonObject fields = ((View) area).extensions;
            if (fields == null || !fields.has(owner) || !fields.get(owner).isJsonObject()) return Optional.empty();
            return Optional.ofNullable(decode(fields.getAsJsonObject(owner).get(key)));
        }

        public FieldWriteStatus set(AreaView area, T value) {
            if (!type.isInstance(value)) return FieldWriteStatus.INVALID;
            JsonPrimitive json = value instanceof String ? new JsonPrimitive((String) value)
                    : value instanceof Boolean ? new JsonPrimitive((Boolean) value) : new JsonPrimitive((Number) value);
            if (decode(json) == null) return FieldWriteStatus.INVALID;
            return ApiRuntime.SERVER.write(area, this, json);
        }

        public FieldWriteStatus remove(AreaView area) {
            return ApiRuntime.SERVER.write(area, this, null);
        }
    }

    public static JsonObject synced(JsonObject fields) { return project(fields, false); }
    public static JsonObject split(JsonObject fields) { return project(fields, true); }

    private static JsonObject project(JsonObject source, boolean splitting) {
        if (source == null) return null;
        JsonObject result = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : source.entrySet()) {
            Extensions owner = OWNERS.get(entry.getKey());
            if (owner == null || !entry.getValue().isJsonObject()) continue;
            JsonObject visible = new JsonObject();
            for (Map.Entry<String, JsonElement> field : entry.getValue().getAsJsonObject().entrySet()) {
                Field<?> f = owner.definitions.get(field.getKey());
                if (f != null && (splitting ? f.copy : f.visibility == FieldVisibility.SYNCED)
                        && f.decode(field.getValue()) != null) visible.add(field.getKey(), field.getValue());
            }
            if (!visible.entrySet().isEmpty()) result.add(entry.getKey(), visible);
        }
        return result.entrySet().isEmpty() ? null : result;
    }

    // 递归处理审批文档和域名数组，绝不在服务端的原始对象上删字段。
    public static JsonElement outbound(JsonElement input) {
        if (input == null || input.isJsonNull() || input.isJsonPrimitive()) return input;
        if (input.isJsonArray()) {
            JsonArray result = new JsonArray();
            for (JsonElement child : input.getAsJsonArray()) result.add(outbound(child));
            return result;
        }
        JsonObject result = new JsonObject();
        for (Map.Entry<String, JsonElement> e : input.getAsJsonObject().entrySet()) {
            if ("extensions".equals(e.getKey())) {
                if (!e.getValue().isJsonObject()) continue;
                JsonObject visible = synced(e.getValue().getAsJsonObject());
                if (visible != null) result.add("extensions", visible);
            } else result.add(e.getKey(), outbound(e.getValue()));
        }
        return result;
    }

    public static String outbound(String json) {
        if (json == null || (!json.contains("extensions") && json.indexOf('\\') < 0)) return json;
        return outbound(new JsonParser().parse(json)).toString();
    }
}
