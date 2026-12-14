package areahint.api.v1;

import java.util.Optional;

/** 独立于普通多边形的维度域名信息。 */
public interface DimensionView {
    /** 完整的维度 ID，例如 {@code minecraft:overworld}。 */
    String id();
    /** 维度域名的显示名称，未设置时回退到维度 ID。 */
    String displayName();
    /** 是否有普通域名数据源，允许数据源中没有记录。 */
    boolean supportsPolygons();
    /** 维度域名的等级为 0.5。 */
    default double level() { return 0.5; }
    /** 可选的维度域名颜色。 */
    default Optional<String> color() { return Optional.empty(); }
    /** 可选的维度域名签名。 */
    default Optional<String> signature() { return Optional.empty(); }
}
