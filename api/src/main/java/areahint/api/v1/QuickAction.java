package areahint.api.v1;

/** 客户端高级快捷操作。界面打开期间会周期性读取展示属性，请使用快速、无副作用的本地查询。 */
public interface QuickAction {
    /** 已本地化的标题，空白或 null 隐藏按钮。 */
    String label();
    /** 是否显示，隐藏时不再读取其余展示属性。 */
    default boolean visible() { return true; }
    /** 是否允许点击，禁用时仍显示标题和提示。 */
    default boolean enabled() { return true; }
    /** 已本地化的悬停说明，空字符串表示不显示。 */
    default String tooltip() { return ""; }
    /** 值越大越靠前，同优先级保持注册顺序。 */
    default int priority() { return 0; }
    /** 已本地化的组名。同名组集中显示，空字符串表示独立排列。 */
    default String group() { return ""; }
    /** 默认先关闭主面板，切换开关等原地操作可以返回 false。 */
    default boolean closeOnClick() { return true; }
    /** 在客户端线程执行。涉及服务端修改时仍需在服务端重新验证身份和权限。 */
    void execute(QuickActionContext context);
}
