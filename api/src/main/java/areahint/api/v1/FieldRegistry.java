package areahint.api.v1;

import java.util.List;
import java.util.Map;

public interface FieldRegistry {
    // 普通字段支持 String、Boolean、Integer、Long、Double 和 UUID。
    default <T> AreaField<T> register(String key, Class<T> type) {
        return register(key, type, FieldVisibility.SERVER_ONLY);
    }
    default <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility) {
        return register(key, type, visibility, false);
    }
    default <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility, boolean copyOnSplit) {
        return register(key, type, visibility, copyOnSplit, false);
    }
    <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility, boolean copyOnSplit, boolean inherit);

    default <T> AreaField<List<T>> registerList(String key, Class<T> elementType) {
        return registerList(key, elementType, FieldVisibility.SERVER_ONLY, false, false);
    }
    default <T> AreaField<List<T>> registerList(String key, Class<T> elementType, FieldVisibility visibility) {
        return registerList(key, elementType, visibility, false, false);
    }
    <T> AreaField<List<T>> registerList(String key, Class<T> elementType, FieldVisibility visibility,
                                       boolean copyOnSplit, boolean inherit);

    // 以对象为根的 JSON 字段，嵌套值规则与 FieldCodec 一致。
    default AreaField<Map<String, Object>> registerJson(String key) {
        return registerJson(key, FieldVisibility.SERVER_ONLY, false, false);
    }
    default AreaField<Map<String, Object>> registerJson(String key, FieldVisibility visibility) {
        return registerJson(key, visibility, false, false);
    }
    AreaField<Map<String, Object>> registerJson(String key, FieldVisibility visibility, boolean copyOnSplit, boolean inherit);

    default <T> AreaField<T> registerCodec(String key, Class<T> type, FieldCodec<T> codec) {
        return registerCodec(key, type, codec, FieldVisibility.SERVER_ONLY, false, false);
    }
    default <T> AreaField<T> registerCodec(String key, Class<T> type, FieldCodec<T> codec, FieldVisibility visibility) {
        return registerCodec(key, type, codec, visibility, false, false);
    }
    <T> AreaField<T> registerCodec(String key, Class<T> type, FieldCodec<T> codec,
                              FieldVisibility visibility, boolean copyOnSplit, boolean inherit);

    FieldTransaction transaction(AreaView area);
    List<AreaField<?>> fields();

    // 在客户端初始化时绑定编辑入口，关闭订阅即可撤下。
    Subscription registerEditor(AreaField<?> field, FieldEditor editor);
}
