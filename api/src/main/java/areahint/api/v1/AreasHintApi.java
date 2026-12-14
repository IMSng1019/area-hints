package areahint.api.v1;


// 入口延迟绑定模组本体，编译期 JAR 只包含 JDK 类型。
public abstract class AreasHintApi {
    private static final AreasHintApi INSTANCE = load();

    private static AreasHintApi load() {
        try {
            return Class.forName("areahint.api.internal.Entrypoint").asSubclass(AreasHintApi.class)
                    .getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    public static String version() { return "1.3.0"; }
    public static boolean supports(ApiFeature feature) { return feature != null && INSTANCE.available(feature); }
    public static String diagnostics() { return INSTANCE.report(); }
    protected abstract boolean available(ApiFeature feature);
    protected abstract String report();

    public static ServerAreas server() { return INSTANCE.serverAccess(); }
    public static ClientAreas client() { return INSTANCE.clientAccess(); }

    // 参数为当前加载器提供的模组容器。
    public static FieldRegistry fields(Object owner) { return INSTANCE.registry(owner); }

    protected abstract ServerAreas serverAccess();
    protected abstract ClientAreas clientAccess();
    protected abstract FieldRegistry registry(Object owner);
}
