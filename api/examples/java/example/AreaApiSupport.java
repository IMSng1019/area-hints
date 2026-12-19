package example;

/** 复制到联动模组自己的包中。此类没有 SDK 类型引用，未安装本体时也能安全加载。 */
public final class AreaApiSupport {
    private AreaApiSupport() {}

    /** 按枚举名检测，适用于同时兼容没有 supports(String) 的旧运行时。 */
    public static boolean supports(String name) {
        if (name == null || name.isEmpty()) return false;
        try {
            Class<?> feature = Class.forName("areahint.api.v1.ApiFeature");
            Object value = feature.getField(name).get(null);
            Class<?> api = Class.forName("areahint.api.v1.AreasHintApi");
            return Boolean.TRUE.equals(api.getMethod("supports", feature).invoke(null, value));
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return false;
        }
    }
}
