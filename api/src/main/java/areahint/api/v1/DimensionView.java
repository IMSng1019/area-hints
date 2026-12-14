package areahint.api.v1;

import java.util.Optional;

public interface DimensionView {
    String id();
    String displayName();
    boolean supportsPolygons();
    default double level() { return 0.5; }
    default Optional<String> color() { return Optional.empty(); }
    default Optional<String> signature() { return Optional.empty(); }
}
