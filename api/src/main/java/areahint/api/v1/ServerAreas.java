package areahint.api.v1;

import java.util.*;
import java.util.function.Consumer;

/** 服务端入口。实时操作应在当前服务器游戏线程执行。 */
public interface ServerAreas extends AreaEvents {
    /** 取得绑定当前玩家实体和存档会话的操作上下文。 */
    Optional<EditContext> context(UUID playerId);
    /** 提交修改，重新检查身份、目标和权限。 */
    EditResult submit(EditContext actor, AreaEdit edit);
    /** 预检操作是否需要审批。 */
    EditPermission permission(EditContext actor, AreaEdit edit);
    /** 详细预检。APPLIED 表示允许直接提交，预检本身不会保存或创建申请。 */
    default EditResult preflight(EditContext actor, AreaEdit edit) {
        return EditResult.preview(permission(actor, edit));
    }
    /** 查询当前操作者可见的申请。 */
    Optional<ApprovalInfo> approval(EditContext actor, String requestId);
    /** 取得可见申请的摘要，读取成功与申请获批是两个独立结果。 */
    default Query<ApprovalInfo> queryApproval(EditContext actor, String requestId) {
        return approval(actor, requestId).map(Query::ready)
                .orElseGet(() -> Query.of(QueryStatus.NOT_FOUND, ErrorCode.APPROVAL_UNAVAILABLE, null));
    }
    /** 尝试撤回申请。 */
    boolean cancel(EditContext actor, String requestId);
    /** 撤回申请并返回具体原因。 */
    default ApiResult<Boolean> cancelDetailed(EditContext actor, String requestId) {
        boolean cancelled = cancel(actor, requestId);
        return ApiResult.of(cancelled, cancelled ? ErrorCode.OK : ErrorCode.CANCEL_FAILED);
    }
    /** 监听当前会话内可见的申请变化。 */
    Subscription onApproval(EditContext actor, Consumer<ApprovalInfo> listener);
    /** 将来源模组的一项待审业务接入管理员面板。仅在服务端主线程调用，owner 为加载器模组容器。 */
    default ExternalApproval.Ticket registerApproval(Object owner, ExternalApproval request, ExternalApproval.Handler handler) {
        throw new UnsupportedOperationException("EXTERNAL_APPROVALS");
    }
    /** 读取最新域名的共享描述。 */
    Optional<String> description(AreaView area);
    /** 按完整维度标识和有限坐标查询。 */
    Query<AreaLocation> locate(String dimensionId, double x, double y, double z);
    /** 按在线玩家的实时坐标查询。 */
    Query<AreaLocation> locatePlayer(UUID playerId);
    /** 取得指定维度的只读快照。 */
    Query<AreaSnapshot> snapshot(String dimensionId);
    /** 按域名 UUID 跨维度查询，未命中或重号时为空。 */
    Optional<AreaView> findById(UUID id);
    /** 区分无结果、重号以及数据不可用。 */
    default Query<AreaView> queryById(UUID id) {
        return findById(id).map(Query::ready)
                .orElseGet(() -> Query.of(QueryStatus.NOT_FOUND, ErrorCode.AREA_NOT_FOUND, null));
    }
    /** 返回路径命中当前域名的在线玩家。 */
    List<UUID> playersIn(AreaView area);
    /** 列举已有快照的维度标识。 */
    List<String> dimensions();
    /** 重载完成时通知一次，包括内容不变的重载。 */
    Subscription onReload(Runnable listener);
    /** 监听所有在线玩家的位置路径变化。 */
    Subscription onPlayerChange(Consumer<PlayerAreaChange> listener);
    /** 监听维度的首次载入与快照更新。 */
    Subscription onSnapshotChanged(Consumer<AreaSnapshot> listener);
}
