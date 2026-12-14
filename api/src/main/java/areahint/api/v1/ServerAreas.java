package areahint.api.v1;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

public interface ServerAreas {
    // 根据在线玩家实体创建上下文，断线、重生或切换世界后须重新取得。
    Optional<EditContext> context(UUID playerId);
    EditResult submit(EditContext actor, AreaEdit edit);
    Query<AreaLocation> locate(String dimensionId, double x, double y, double z);
    Query<AreaLocation> locatePlayer(UUID playerId);
    Query<AreaSnapshot> snapshot(String dimensionId);
    // 重载操作完成时通知一次，包括没有数据变更的重载。
    Subscription onReload(Runnable listener);
    Subscription onPlayerChange(Consumer<PlayerAreaChange> listener);
    Subscription onSnapshotChanged(Consumer<AreaSnapshot> listener);
}
