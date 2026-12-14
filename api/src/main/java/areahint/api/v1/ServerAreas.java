package areahint.api.v1;

import java.util.*;
import java.util.function.Consumer;

public interface ServerAreas extends AreaEvents {
    // 操作上下文仅在同一玩家实体和服务端会话中有效，提交时再次检查权限。
    Optional<EditContext> context(UUID playerId);
    EditResult submit(EditContext actor, AreaEdit edit);
    EditPermission permission(EditContext actor, AreaEdit edit);
    Optional<ApprovalInfo> approval(EditContext actor, String requestId);
    boolean cancel(EditContext actor, String requestId);
    Subscription onApproval(EditContext actor, Consumer<ApprovalInfo> listener);
    Optional<String> description(AreaView area);
    Query<AreaLocation> locate(String dimensionId, double x, double y, double z);
    Query<AreaLocation> locatePlayer(UUID playerId);
    Query<AreaSnapshot> snapshot(String dimensionId);
    Optional<AreaView> findById(UUID id);
    List<UUID> playersIn(AreaView area);
    List<String> dimensions();
    // 重载操作完成时通知一次，包括没有数据变更的重载。
    Subscription onReload(Runnable listener);
    Subscription onPlayerChange(Consumer<PlayerAreaChange> listener);
    Subscription onSnapshotChanged(Consumer<AreaSnapshot> listener);
}
