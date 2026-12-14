package areahint.api.v1;

import java.util.*;

/** 单一维度的只读快照，可在后台查询。层级参数必须来自本快照，写入前请回到服务端主线程重新查询。 */
public interface AreaSnapshot {
    /** 当前端的会话 UUID，重启服务端或客户端切换连接后改变。 */
    UUID sessionId();
    /** 同一会话内的快照版本号，缓存时应同时保留会话和维度 ID。 */
    long revision();
    /** 快照来自服务端、同步副本或个人目录。 */
    DataSource source();
    /** 维度元数据，即使没有普通域名也可以读取。 */
    DimensionView dimension();
    /** 按文件顺序返回全部普通域名。 */
    List<AreaView> areas();
    /** 按真实名称精确查找，保留所有同名记录。 */
    List<AreaView> findByName(String name);
    /** 仅在本快照中按域名 UUID 查询。 */
    Optional<AreaView> findById(UUID id);
    /** 仅在上级名称唯一且等级恰好减一时返回直接上级。 */
    Optional<AreaView> parent(AreaView area);
    /** 返回有效的直接下级。 */
    List<AreaView> children(AreaView area);
    /** 按从近到远的顺序沿上级链遍历，遇到无效引用即停止。 */
    List<AreaView> ancestors(AreaView area);
    /** 按层从近到远返回全部下级。 */
    List<AreaView> descendants(AreaView area);
    /** 返回相同上级的其他域名。一级域名返回其余一级域名。 */
    List<AreaView> siblings(AreaView area);
    /** 返回所在分支的一级域名。无法追溯到一级时为空。 */
    Optional<AreaView> root(AreaView area);
    /** 按有效显示名分组，包含真实名称相同且未设置联合域名的记录。 */
    List<AreaView> members(String surfaceName);
    /** 按有限的世界坐标查询实际命中路径，不受后续重载影响。 */
    AreaLocation locate(double x, double y, double z);
    /** 返回最深的命中域名，域外通过 {@link AreaGeometry#nearestArea} 查找最近域名。 */
    default Optional<AreaView> nearestArea(double x, double y, double z) {
        return AreaGeometry.nearestArea(this, x, y, z);
    }
}
