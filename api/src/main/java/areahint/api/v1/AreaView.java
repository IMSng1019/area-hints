package areahint.api.v1;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

// 只读域名，字段写入和编辑必须使用最新服务端快照的对象。
public interface AreaView {
    java.util.UUID id();
    String dimensionId();
    String name();
    int level();
    Optional<String> baseName();
    Optional<String> surfaceName();
    String displayName();
    String color();
    Optional<String> subtitle();
    Optional<String> subtitleColor();
    String type();
    Optional<String> gamemode();
    List<String> signatures();
    List<Vertex> vertices();
    Bounds bounds();
    OptionalDouble minY();
    OptionalDouble maxY();
}
