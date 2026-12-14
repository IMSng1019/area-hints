package areahint.api.v1;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

/** 一个普通域名的只读视图。已发布的视图不会随编辑变化，写入前请从最新服务端快照重新取得。 */
public interface AreaView {
    /** 域名 UUID。旧服务器同步的无 ID 数据只能提供临时标识。 */
    java.util.UUID id();
    /** 所属维度的完整 ID，含命名空间。 */
    String dimensionId();
    /** 真实域名，对应 {@code name}。 */
    String name();
    /** 普通域名的整数等级，1 为顶级。 */
    int level();
    /** 上级真实名称引用，对应 {@code base-name}。解析上级请用 {@link AreaSnapshot#parent}。 */
    Optional<String> baseName();
    /** 联合域名，对应 {@code surfacename}。 */
    Optional<String> surfaceName();
    /** 优先显示联合域名，无联合域名时使用真实域名。 */
    String displayName();
    /** 域名颜色，未设置时为 {@code #FFFFFF}。 */
    String color();
    /** 可选的副字幕文本。 */
    Optional<String> subtitle();
    /** 可选的副字幕颜色。 */
    Optional<String> subtitleColor();
    /** 域名类型，未设置时为 {@code rural}。 */
    String type();
    /** 本记录显式设置的游戏模式。 */
    Optional<String> gamemode();
    /** 按记录顺序收集的非空签名，兼容旧版单个签名。 */
    List<String> signatures();
    /** 构成水平多边形的一级顶点，按轮廓顺序排列。 */
    List<Vertex> vertices();
    /** 根据一级顶点计算的 XZ 轴对齐包围盒。 */
    Bounds bounds();
    /** 最低高度，未限制时为空。 */
    OptionalDouble minY();
    /** 最高高度，未限制时为空。 */
    OptionalDouble maxY();
}
