package areahint.api.internal;

import areahint.api.v1.ErrorCode;
import com.google.gson.*;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.*;

// 显式转换 JSON 与纯 JDK 值，避免 Gson 反射任意模组对象或将大整数转换为 double。
final class FieldValues {
    private static final int MAX_STRING = 16384;
    private static final int MAX_BYTES = 65536;
    private static final int MAX_DEPTH = 16;
    private static final int MAX_NODES = 4096;

    private int nodes;
    private int bytes;

    // 只记录类型和容量等元数据，错误详情不携带字段值或编解码器的异常文本。
    static final class Invalid extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        final ErrorCode error;
        final LinkedHashMap<String, Object> details = new LinkedHashMap<>();

        Invalid(ErrorCode error) {
            super(error.name());
            this.error = error;
        }

        Invalid detail(String key, int value) {
            details.put(key, value);
            return this;
        }
    }

    static boolean supported(Class<?> type) {
        return type == String.class || type == Integer.class || type == Long.class ||
                type == Double.class || type == Boolean.class || type == UUID.class;
    }

    // 先排除未成对的 UTF-16 代理项，否则 UTF-8 写盘会静默替换原始字符。
    private String text(String s) {
        // 过长的字符串直接报告已知下界，避免为了诊断分配巨大的 UTF-8 数组。
        if (s.length() > MAX_BYTES) throw oversized("minimumBytes", s.length(), MAX_STRING);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i == s.length() || !Character.isLowSurrogate(s.charAt(i))) throw invalid();
            } else if (Character.isLowSurrogate(c)) throw invalid();
        }
        int size = s.getBytes(StandardCharsets.UTF_8).length;
        if (size > MAX_STRING) throw oversized("actualBytes", size, MAX_STRING);
        if ((bytes += size) > MAX_BYTES) throw oversized("minimumBytes", bytes, MAX_BYTES);
        return s;
    }

    private static Invalid oversized(String metric, int observed, int limit) {
        return new Invalid(ErrorCode.FIELD_TOO_LARGE).detail(metric, observed).detail("maxBytes", limit);
    }

    // 遍历时先限深、限节点、限原始字节，最后再核对转义和标点后的实际大小。
    private void visit(int depth) {
        if (depth > MAX_DEPTH) throw tooDeep();
        if (++nodes > MAX_NODES) throw new Invalid(ErrorCode.FIELD_COMPLEXITY_LIMIT).detail("maxNodes", MAX_NODES);
    }

    private static Invalid tooDeep() {
        return new Invalid(ErrorCode.FIELD_COMPLEXITY_LIMIT).detail("maxDepth", MAX_DEPTH);
    }

    private static void checkSize(JsonElement data) {
        if (data.isJsonPrimitive()) return;
        int size = data.toString().getBytes(StandardCharsets.UTF_8).length;
        if (size > MAX_BYTES) throw oversized("actualBytes", size, MAX_BYTES);
    }

    // 对标量和列表在运行时核对声明类型，即使经由未参数化的 Java 调用也不会混入错误元素。
    static JsonElement encode(Object value, Class<?> elementType) {
        FieldValues limits = new FieldValues();
        JsonElement result;
        if (elementType == null) {
            result = limits.write(value, 0);
        } else {
            limits.visit(0);
            JsonArray array = new JsonArray();
            for (Object item : (List<?>) value) {
                if (!elementType.isInstance(item)) throw new Invalid(ErrorCode.FIELD_TYPE_MISMATCH);
                array.add(limits.write(item, 1));
            }
            result = array;
        }
        checkSize(result);
        return result;
    }

    private JsonElement write(Object value, int depth) {
        visit(depth);
        if (value == null) return JsonNull.INSTANCE;
        if (value instanceof UUID) return new JsonPrimitive(text(value.toString()));
        if (value instanceof String) return new JsonPrimitive(text((String) value));
        if (value instanceof Boolean) return new JsonPrimitive((Boolean) value);
        if (value instanceof Number) {
            if (!(value instanceof Integer || value instanceof Long || value instanceof Byte ||
                    value instanceof Short || value instanceof BigInteger || value instanceof BigDecimal ||
                    value instanceof Double && Double.isFinite((Double) value) ||
                    value instanceof Float && Float.isFinite((Float) value))) throw invalid();
            text(value.toString());
            return new JsonPrimitive((Number) value);
        }
        if (depth == MAX_DEPTH) throw tooDeep();
        if (value instanceof List) {
            JsonArray array = new JsonArray();
            for (Object child : (List<?>) value) array.add(write(child, depth + 1));
            return array;
        }
        if (value instanceof Map) {
            JsonObject object = new JsonObject();
            for (Map.Entry<?, ?> e : ((Map<?, ?>) value).entrySet()) {
                if (!(e.getKey() instanceof String)) throw new Invalid(ErrorCode.FIELD_TYPE_MISMATCH);
                object.add(text((String) e.getKey()), write(e.getValue(), depth + 1));
            }
            return object;
        }
        throw new Invalid(ErrorCode.FIELD_TYPE_MISMATCH);
    }

    static Object decode(JsonElement data, Class<?> type, Class<?> elementType) {
        FieldValues limits = new FieldValues();
        Object result = limits.read(data, 0, type, elementType);
        checkSize(data);
        return result;
    }

    private Object read(JsonElement data, int depth, Class<?> type, Class<?> elementType) {
        visit(depth);
        if (data.isJsonNull() && type == null) return null;
        if (data.isJsonPrimitive()) {
            JsonPrimitive p = data.getAsJsonPrimitive();
            if (p.isString()) {
                String s = text(p.getAsString());
                if (type == String.class || type == null) return s;
                if (type == UUID.class && s.length() == 36) {
                    UUID id = UUID.fromString(s);
                    if (id.toString().equalsIgnoreCase(s)) return id;
                }
            }
            if (p.isBoolean() && (type == Boolean.class || type == null)) return p.getAsBoolean();
            if (p.isNumber()) {
                text(p.getAsString());
                if (type == Integer.class) return p.getAsBigDecimal().intValueExact();
                if (type == Long.class) return p.getAsBigDecimal().longValueExact();
                if (type == Double.class && Double.isFinite(p.getAsDouble())) return p.getAsDouble();
                if (type == null) return p.getAsBigDecimal();
            }
            throw invalid();
        }
        if (depth == MAX_DEPTH) throw tooDeep();
        if (data.isJsonArray() && (type == List.class || type == null)) {
            List<Object> result = new ArrayList<>();
            for (JsonElement child : data.getAsJsonArray()) result.add(read(child, depth + 1, elementType, null));
            return Collections.unmodifiableList(result);
        }
        if (data.isJsonObject() && (type == Map.class || type == null)) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : data.getAsJsonObject().entrySet())
                result.put(text(e.getKey()), read(e.getValue(), depth + 1, null, null));
            return Collections.unmodifiableMap(result);
        }
        throw invalid();
    }

    private static Invalid invalid() {
        return new Invalid(ErrorCode.INVALID_FIELD_VALUE);
    }
}
