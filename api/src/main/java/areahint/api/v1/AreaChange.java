package areahint.api.v1;

import java.util.*;

/** 一条域名记录或维度属性的变化。首次加载仅发布快照，后续按 UUID 比较记录。 */
public interface AreaChange {
    /** 同一事件可以同时表示改名、更新、边界等变化。 */
    enum Kind { CREATED, DELETED, RENAMED, UPDATED, BOUNDARY, HIERARCHY, SPLIT, FIELD, DIMENSION }
    /** 通知的来源。客户端收到服务器副本时只知道 {@code SYNC}。 */
    enum Origin { STORAGE, SYNC, RELOAD, API_EDIT, FIELD_WRITE, APPROVAL, SPLIT }
    /** 此次变化匹配的全部类别。 */
    Set<Kind> kinds();
    /** 读取或写入快照时记录的来源。 */
    Origin origin();
    /** 可确认操作者时返回其玩家 UUID。 */
    Optional<UUID> actor();
    /** 变更前的普通域名。新增或维度变更时为空。 */
    Optional<AreaView> before();
    /** 变更后的普通域名。删除或维度变更时为空。 */
    Optional<AreaView> after();
    /** 变更前的维度快照，包含旧层级。 */
    AreaSnapshot previous();
    /** 变更后的维度快照，包含新层级。 */
    AreaSnapshot current();
    /** 更新时有差异的顶层键名。新增和删除时使用前后视图读取数据。 */
    Set<String> changedKeys();
    /** 按模组 ID 分组的扩展字段名。字段名中的点按字面处理。 */
    Map<String, Set<String>> changedFields();
    /** 服务端分割事件中生成的新域名，其他事件返回空列表。 */
    List<AreaView> splitResults();
}
