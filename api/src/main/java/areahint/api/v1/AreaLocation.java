package areahint.api.v1;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 一次坐标查询的不可变结果，即使未命中普通域名也具有维度信息。 */
public interface AreaLocation {
    /** 产生该位置结果的会话标识。 */
    UUID sessionId();
    /** 此次查询所用的快照版本。 */
    long revision();
    /** 本次查询使用的数据来源。 */
    DataSource source();
    /** 所在维度及其 0.5 级维度域名。 */
    DimensionView dimension();
    /** 从顶级到最深命中的普通域名路径，不含维度域名。 */
    List<AreaView> path();
    /** 路径最后一项，位于所有普通域名之外时为空。 */
    Optional<AreaView> leaf();
    /** 最深命中域名的有效显示名，域外回退到维度显示名。 */
    String displayName();
}
