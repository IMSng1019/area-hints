package areahint.api.internal;

import areahint.api.v1.*;
import com.google.gson.*;
import java.util.*;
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

    @Override
    public <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility,
                                     boolean copyOnSplit, boolean inherit) {
        if (!FieldValues.supported(type)) throw new IllegalArgumentException(key);
        return define(key, type, null, null, visibility, copyOnSplit, inherit);
    }

    @Override
    public <T> AreaField<List<T>> registerList(String key, Class<T> elementType, FieldVisibility visibility,
                                               boolean copyOnSplit, boolean inherit) {
        if (!FieldValues.supported(elementType)) throw new IllegalArgumentException(key);
        return define(key, List.class, elementType, null, visibility, copyOnSplit, inherit);
    }

    @Override
    public AreaField<Map<String, Object>> registerJson(String key, FieldVisibility visibility,
                                                        boolean copyOnSplit, boolean inherit) {
        return define(key, Map.class, null, null, visibility, copyOnSplit, inherit);
    }

    @Override
    public <T> AreaField<T> registerCodec(String key, Class<T> type, FieldCodec<T> codec,
                                         FieldVisibility visibility, boolean copyOnSplit, boolean inherit) {
        if (type == null || type.isPrimitive() || codec == null) throw new IllegalArgumentException(key);
        return define(key, type, null, codec, visibility, copyOnSplit, inherit);
    }

    // 同一键二次注册必须使用同一份定义，自定义编解码器也要复用同一实例。
    @SuppressWarnings("unchecked")
    private <T> AreaField<T> define(String key, Class<?> type, Class<?> elementType, FieldCodec<T> codec,
                                    FieldVisibility visibility, boolean copyOnSplit, boolean inherit) {
        if (key == null || !key.matches("[a-zA-Z0-9_.-]{1,128}") || visibility == null)
            throw new IllegalArgumentException("Invalid extension field");
        Field<?> field = definitions.computeIfAbsent(key,
                k -> new Field<>(namespace, k, type, elementType, codec, visibility, copyOnSplit, inherit));
        if (field.type != type || field.elementType != elementType || field.codec != codec ||
                field.visibility != visibility || field.copy != copyOnSplit || field.inherit != inherit)
            throw new IllegalStateException("Conflicting field: " + namespace + "/" + key);
        return (AreaField<T>) field;
    }

    @Override
    public List<AreaField<?>> fields() {
        List<AreaField<?>> fields = new ArrayList<>(definitions.values());
        fields.sort(Comparator.comparing(AreaField::key));
        return Collections.unmodifiableList(fields);
    }

    // 诊断命令只列出字段定义，完全不接触某个存档中的具体值。
    static String names() {
        List<String> keys = new ArrayList<>();
        for (Extensions owner : OWNERS.values())
            for (Field<?> field : owner.definitions.values()) keys.add(field.owner + "/" + field.key);
        Collections.sort(keys);
        StringBuilder text = new StringBuilder();
        for (String key : keys) {
            if (text.length() + key.length() > 1024) return text.append(" …").toString();
            if (text.length() > 0) text.append(", ");
            text.append(key);
        }
        return text.toString();
    }

    public static int count() {
        int count = 0;
        for (Extensions owner : OWNERS.values()) count += owner.definitions.size();
        return count;
    }

    private boolean owns(AreaField<?> field) {
        return field instanceof Field && definitions.get(field.key()) == field;
    }

    // 编辑入口仅在客户端注册，不代表任何编辑授权；关闭旧订阅不会撤下新的入口。
    @Override
    public Subscription registerEditor(AreaField<?> field, FieldEditor editor) {
        if (!owns(field)) throw new IllegalArgumentException("Unknown field");
        return ((Field<?>) field).bind(Objects.requireNonNull(editor));
    }

    public static List<FieldEditor> editors() {
        List<FieldEditor> result = new ArrayList<>();
        for (Extensions owner : new TreeMap<>(OWNERS).values()) {
            for (Field<?> field : new TreeMap<>(owner.definitions).values()) {
                FieldEditor editor = field.editor;
                if (editor != null) result.add(editor);
            }
        }
        return Collections.unmodifiableList(result);
    }

    static final class Field<T> implements AreaField<T> {
        final String owner, key;
        final Class<?> type, elementType;
        final FieldCodec<T> codec;
        final FieldVisibility visibility;
        final boolean copy, inherit;
        private volatile FieldEditor editor;

        Field(String owner, String key, Class<?> type, Class<?> elementType, FieldCodec<T> codec,
              FieldVisibility visibility, boolean copy, boolean inherit) {
            this.owner = owner;
            this.key = key;
            this.type = type;
            this.elementType = elementType;
            this.codec = codec;
            this.visibility = visibility;
            this.copy = copy;
            this.inherit = inherit;
        }

        public String owner() { return owner; }
        public String key() { return key; }
        public FieldVisibility visibility() { return visibility; }
        public boolean copyOnSplit() { return copy; }
        public boolean inheritable() { return inherit; }

        synchronized Subscription bind(FieldEditor next) {
            if (editor != null) throw new IllegalStateException("Editor already registered");
            editor = next;
            return new Subscription() {
                private boolean closed;
                public void close() {
                    synchronized (Field.this) {
                        if (!closed) editor = null;
                        closed = true;
                    }
                }
            };
        }

        // 编解码失败仅使本字段不可用，不影响查询其他字段或发布整份快照。
        @SuppressWarnings("unchecked")
        T decode(JsonElement element) {
            if (element == null || element.isJsonNull()) return null;
            try {
                Object value = FieldValues.decode(element, codec == null ? type : null, elementType);
                if (codec != null) value = codec.decode(value);
                return (T) type.cast(value);
            } catch (RuntimeException invalid) {
                return null;
            }
        }

        @SuppressWarnings("unchecked")
        JsonElement encode(Object value) {
            if (!type.isInstance(value)) return null;
            try {
                Object formatted = codec == null ? value : codec.encode((T) value);
                JsonElement json = FieldValues.encode(formatted, elementType);
                // 自定义编码结果也必须能被声明的解码器读回。
                return codec != null && decode(json) == null ? null : json;
            } catch (RuntimeException invalid) {
                return null;
            }
        }

        public Optional<T> get(AreaView area) {
            if (!(area instanceof View)) return Optional.empty();
            JsonObject fields = ((View) area).extensions;
            if (fields == null || !fields.has(owner) || !fields.get(owner).isJsonObject()) return Optional.empty();
            return Optional.ofNullable(decode(fields.getAsJsonObject(owner).get(key)));
        }

        public Optional<T> getInherited(AreaView area) {
            if (!inherit || !(area instanceof View)) return get(area);
            // 只沿所属快照的唯一上级查找，不跨世界回查实时数据。
            for (View current = (View) area; current != null; current = current.parent()) {
                Optional<T> value = get(current);
                if (value.isPresent()) return value;
            }
            return Optional.empty();
        }

        public FieldWriteStatus set(AreaView area, T value) {
            JsonElement encoded = encode(value);
            if (encoded == null) return FieldWriteStatus.INVALID;
            return ApiRuntime.SERVER.write(area, Collections.singletonMap(this, encoded));
        }

        public FieldWriteStatus remove(AreaView area) {
            return ApiRuntime.SERVER.write(area, Collections.singletonMap(this, null));
        }
    }

    @Override
    public FieldTransaction transaction(AreaView area) { return new Transaction(area); }

    // 只在提交时校验会话及版本，非法操作不可被同一事务中的后续有效操作掩盖。
    private final class Transaction implements FieldTransaction {
        private final AreaView area;
        private final Map<Field<?>, JsonElement> changes = new LinkedHashMap<>();
        private FieldWriteStatus failure;
        private boolean committed;

        Transaction(AreaView area) { this.area = area; }

        private boolean accept(AreaField<?> field) {
            if (committed) throw new IllegalStateException("Transaction already committed");
            if (failure != null) return false;
            if (!owns(field)) failure = FieldWriteStatus.DENIED;
            else if (changes.size() == 256 && !changes.containsKey(field)) failure = FieldWriteStatus.INVALID;
            return failure == null;
        }

        public <T> FieldTransaction set(AreaField<T> field, T value) {
            if (accept(field)) {
                Field<?> actual = (Field<?>) field;
                JsonElement encoded = actual.encode(value);
                if (encoded == null) failure = FieldWriteStatus.INVALID;
                else changes.put(actual, encoded);
            }
            return this;
        }

        public FieldTransaction remove(AreaField<?> field) {
            if (accept(field)) changes.put((Field<?>) field, null);
            return this;
        }

        public FieldWriteStatus commit() {
            if (committed) throw new IllegalStateException("Transaction already committed");
            committed = true;
            if (failure != null) return failure;
            if (changes.isEmpty()) return FieldWriteStatus.UNCHANGED;
            return ApiRuntime.SERVER.write(area, changes);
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
                if (f == null || !(splitting ? f.copy : f.visibility == FieldVisibility.SYNCED)) continue;
                JsonElement value = field.getValue();
                // 复制可变容器，兼容没有公开 deepCopy 的旧版 Gson。
                if (f.decode(value) != null)
                    visible.add(field.getKey(), value.isJsonPrimitive() ? value : new JsonParser().parse(value.toString()));
            }
            if (!visible.entrySet().isEmpty()) result.add(entry.getKey(), visible);
        }
        return result.entrySet().isEmpty() ? null : result;
    }

    // 正式同步只传公开字段，审批与编辑包不携带任何扩展数据。
    public static JsonElement outbound(JsonElement input) { return filter(input, true); }
    public static JsonElement forEditor(JsonElement input) { return filter(input, false); }

    private static JsonElement filter(JsonElement input, boolean includeSynced) {
        if (input == null || input.isJsonNull() || input.isJsonPrimitive()) return input;
        if (input.isJsonArray()) {
            JsonArray result = new JsonArray();
            for (JsonElement child : input.getAsJsonArray()) result.add(filter(child, includeSynced));
            return result;
        }
        JsonObject result = new JsonObject();
        for (Map.Entry<String, JsonElement> e : input.getAsJsonObject().entrySet()) {
            if ("extensions".equals(e.getKey())) {
                if (!includeSynced || !e.getValue().isJsonObject()) continue;
                JsonObject visible = synced(e.getValue().getAsJsonObject());
                if (visible != null) result.add("extensions", visible);
            } else result.add(e.getKey(), filter(e.getValue(), includeSynced));
        }
        return result;
    }

    public static String outbound(String json) {
        if (json == null || (!json.contains("extensions") && json.indexOf('\\') < 0)) return json;
        return outbound(new JsonParser().parse(json)).toString();
    }
}
