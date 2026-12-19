package areahint.api.v1;


/** 联动入口。SDK 仅用于编译，运行时需加载匹配的 Areas Hint 模组。 */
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

    /** 返回接口版本号，与模组发行版本独立。 */
    public static String version() { return "1.6.0"; }
    /** 判断当前实现是否提供某项能力。 */
    public static boolean supports(ApiFeature feature) { return feature != null && INSTANCE.available(feature); }
    /** 1.6.0 起按枚举名精确探测，未知能力返回 false。兼容更老运行时请使用独立的探测示例。 */
    public static boolean supports(String name) {
        if (name == null) return false;
        for (ApiFeature feature : ApiFeature.values()) {
            if (feature.name().equals(name)) return supports(feature);
        }
        return false;
    }
    /** 返回接口版本、注册字段、快捷操作标识和各端监听器数量，不调用客户端回调。 */
    public static String diagnostics() { return INSTANCE.report(); }
    /** 检查运行时支持的能力。 */
    protected abstract boolean available(ApiFeature feature);
    /** 构造运行时诊断摘要。 */
    protected abstract String report();

    /** 取得服务端接口，实时调用在服务端主线程执行。 */
    public static ServerAreas server() { return INSTANCE.serverAccess(); }
    /** 取得客户端接口，实时调用在客户端主线程执行。 */
    public static ClientAreas client() { return INSTANCE.clientAccess(); }

    /** 用加载器提供的联动模组自身容器取得扩展字段注册表。 */
    public static FieldRegistry fields(Object owner) { return INSTANCE.registry(owner); }

    /** 提供服务端实现。 */
    protected abstract ServerAreas serverAccess();
    /** 提供客户端实现。 */
    protected abstract ClientAreas clientAccess();
    /** 核对模组容器并提供对应注册表。 */
    protected abstract FieldRegistry registry(Object owner);
}
