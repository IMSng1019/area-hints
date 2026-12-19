package areahint.api.v1;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 客户端主线程上的本地查询与监听。可通过位置或快照的数据来源区分个人目录和服务端副本。 */
public interface ClientAreas extends AreaEvents {
    /** 查询本地玩家当前位置，读取结果前检查查询状态。 */
    Query<AreaLocation> current();
    /** 查询本地玩家当前维度的快照。 */
    Query<AreaSnapshot> snapshot();
    /** 监听本地玩家的命中路径和连接状态变化。 */
    Subscription onLocalChange(Consumer<PlayerAreaChange> listener);
    /** 监听客户端首次取得维度快照及后续数据变化。 */
    Subscription onSnapshotChanged(Consumer<AreaSnapshot> listener);

    /** 在客户端初始化时向长按主面板注册快捷操作，跨存档保留，关闭订阅即撤销。
     * @param owner 加载器提供的本模组容器
     * @param key 模组内唯一标识，允许 1 至 128 位英文字母、数字、点、下划线或连字符
     * @param label 提供本地化按钮文字，面板打开时定期读取并在点击前复核，空字符串可临时隐藏入口
     * @param action 玩家点击后先关闭主面板，再在客户端线程调用此操作
     */
    Subscription registerQuickAction(Object owner, String key, Supplier<String> label, Runnable action);

    /** 注册支持分组、动态状态与点击上下文的操作，和简单入口共用模组内唯一键。 */
    Subscription registerQuickAction(Object owner, String key, QuickAction action);

    /** 在客户端线程读取当前注册的“模组 ID:操作名”与状态，返回只读快照。展示方法内禁止递归查询。 */
    Map<String, QuickActionStatus> quickActions();
}
