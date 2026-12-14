package areahint.api.v1;


public interface DimensionView {
    String id();
    String displayName();
    boolean supportsPolygons();
    default double level() { return 0.5; }
}
