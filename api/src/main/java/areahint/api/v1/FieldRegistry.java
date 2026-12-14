package areahint.api.v1;

import java.util.List;
import java.util.Map;

/** 按加载器模组 ID 隔离的扩展字段注册表。初始化时注册，重复注册同名字段应复用相同定义。 */
public interface FieldRegistry {
    /** 注册默认仅服务端可见的标量，支持 String、Boolean、Integer、Long、Double 和 UUID。 */
    default <T> AreaField<T> register(String key, Class<T> type) {
        return register(key, type, FieldVisibility.SERVER_ONLY);
    }
    /** 按指定可见性注册标量，默认关闭分割复制和继承。 */
    default <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility) {
        return register(key, type, visibility, false);
    }
    /** 指定分割后是否复制本地标量，默认关闭继承。 */
    default <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility, boolean copyOnSplit) {
        return register(key, type, visibility, copyOnSplit, false);
    }
    /** 注册标量并分别控制可见性、分割复制和沿上级链继承。 */
    <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility, boolean copyOnSplit, boolean inherit);

    /** 注册默认仅服务端可见的标量列表，元素不能为 null。 */
    default <T> AreaField<List<T>> registerList(String key, Class<T> elementType) {
        return registerList(key, elementType, FieldVisibility.SERVER_ONLY, false, false);
    }
    /** 按指定可见性注册标量列表，默认关闭分割复制和继承。 */
    default <T> AreaField<List<T>> registerList(String key, Class<T> elementType, FieldVisibility visibility) {
        return registerList(key, elementType, visibility, false, false);
    }
    /** 注册标量列表并分别控制可见性、分割复制和继承。 */
    <T> AreaField<List<T>> registerList(String key, Class<T> elementType, FieldVisibility visibility,
                                       boolean copyOnSplit, boolean inherit);

    /** 注册默认仅服务端可见的 JSON 对象，嵌套规则见 {@link FieldCodec}。 */
    default AreaField<Map<String, Object>> registerJson(String key) {
        return registerJson(key, FieldVisibility.SERVER_ONLY, false, false);
    }
    /** 按指定可见性注册 JSON 对象，默认关闭分割复制和继承。 */
    default AreaField<Map<String, Object>> registerJson(String key, FieldVisibility visibility) {
        return registerJson(key, visibility, false, false);
    }
    /** 注册 JSON 对象并分别控制可见性、分割复制和继承。 */
    AreaField<Map<String, Object>> registerJson(String key, FieldVisibility visibility, boolean copyOnSplit, boolean inherit);

    /** 用业务类型和转换器注册默认仅服务端可见的字段。 */
    default <T> AreaField<T> registerCodec(String key, Class<T> type, FieldCodec<T> codec) {
        return registerCodec(key, type, codec, FieldVisibility.SERVER_ONLY, false, false);
    }
    /** 按指定可见性注册自定义类型，默认关闭分割复制和继承。 */
    default <T> AreaField<T> registerCodec(String key, Class<T> type, FieldCodec<T> codec, FieldVisibility visibility) {
        return registerCodec(key, type, codec, visibility, false, false);
    }
    /** 注册自定义类型并分别控制可见性、分割复制和继承。 */
    <T> AreaField<T> registerCodec(String key, Class<T> type, FieldCodec<T> codec,
                              FieldVisibility visibility, boolean copyOnSplit, boolean inherit);

    /** 创建仅针对一个普通域名和当前模组的事务。 */
    FieldTransaction transaction(AreaView area);
    /** 当前模组已注册字段的只读列表。 */
    List<AreaField<?>> fields();

    /** 在客户端为本模组的一个字段注册编辑入口，关闭订阅即可撤下。 */
    Subscription registerEditor(AreaField<?> field, FieldEditor editor);
}
