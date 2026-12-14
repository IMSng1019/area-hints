package areahint.api.v1;

import java.util.function.Consumer;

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
}
