package areahint.api.v1;

import java.util.*;

public interface AreaSnapshot {
    UUID sessionId();
    long revision();
    DataSource source();
    DimensionView dimension();
    List<AreaView> areas();
    List<AreaView> findByName(String name);
    Optional<AreaView> findById(UUID id);
    // 所有层级操作都使用当前快照内的对象，遇到缺失或重名的上级时停止。
    Optional<AreaView> parent(AreaView area);
    List<AreaView> children(AreaView area);
    List<AreaView> ancestors(AreaView area);
    List<AreaView> descendants(AreaView area);
    List<AreaView> siblings(AreaView area);
    Optional<AreaView> root(AreaView area);
    List<AreaView> members(String surfaceName);
    AreaLocation locate(double x, double y, double z);
    default Optional<AreaView> nearestArea(double x, double y, double z) {
        return AreaGeometry.nearestArea(this, x, y, z);
    }
}
