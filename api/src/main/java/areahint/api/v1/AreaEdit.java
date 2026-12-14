package areahint.api.v1;

import java.util.*;

// 编辑请求绑定一个真实快照或其中的域名，发起人、权限、签名由服务端决定。
public final class AreaEdit {
    public enum Kind {
        RECOLOR, SUBTITLE, CREATE, DELETE, RENAME, BOUNDARY, ALTITUDE,
        SURFACE_NAME, DESCRIPTION, DIMENSION_NAME, DIMENSION_COLOR
    }

    private final Kind kind;
    private final AreaView target;
    private final AreaSnapshot snapshot;
    private final String value, baseName;
    private final List<Vertex> vertices;
    private final Double minY, maxY;
    private final int level;

    private AreaEdit(Kind kind, AreaView target, AreaSnapshot snapshot, String value,
                     List<Vertex> vertices, Double minY, Double maxY, int level, String baseName) {
        this.kind = kind;
        this.target = target;
        this.snapshot = target == null ? Objects.requireNonNull(snapshot) : null;
        this.value = Objects.requireNonNull(value);
        this.vertices = Collections.unmodifiableList(new ArrayList<>(vertices));
        this.minY = minY;
        this.maxY = maxY;
        this.level = level;
        this.baseName = baseName;
    }

    private static AreaEdit property(Kind kind, AreaView target, String value) {
        return new AreaEdit(kind, target, null, value, Collections.emptyList(), null, null, 0, null);
    }

    public static AreaEdit recolor(AreaView target, String color) { return property(Kind.RECOLOR, target, color); }
    public static AreaEdit subtitle(AreaView target, String text) { return property(Kind.SUBTITLE, target, text); }
    public static AreaEdit rename(AreaView target, String name) { return property(Kind.RENAME, target, name); }
    public static AreaEdit surfaceName(AreaView target, String name) { return property(Kind.SURFACE_NAME, target, name); }
    public static AreaEdit description(AreaView target, String text) { return property(Kind.DESCRIPTION, target, text); }
    public static AreaEdit delete(AreaView target) { return property(Kind.DELETE, target, ""); }
    public static AreaEdit boundary(AreaView target, List<Vertex> vertices) {
        return new AreaEdit(Kind.BOUNDARY, target, null, "", vertices, null, null, 0, null);
    }
    public static AreaEdit altitude(AreaView target, Double minY, Double maxY) {
        return new AreaEdit(Kind.ALTITUDE, target, null, "", Collections.emptyList(), minY, maxY, 0, null);
    }
    public static AreaEdit create(AreaSnapshot snapshot, String name, int level, String baseName,
                                  List<Vertex> vertices, Double minY, Double maxY) {
        return new AreaEdit(Kind.CREATE, null, snapshot, name, vertices, minY, maxY, level, baseName);
    }
    public static AreaEdit dimensionName(AreaSnapshot snapshot, String name) {
        return new AreaEdit(Kind.DIMENSION_NAME, null, snapshot, name, Collections.emptyList(), null, null, 0, null);
    }
    public static AreaEdit dimensionColor(AreaSnapshot snapshot, String color) {
        return new AreaEdit(Kind.DIMENSION_COLOR, null, snapshot, color, Collections.emptyList(), null, null, 0, null);
    }
    public Kind kind() { return kind; }
    public AreaView target() { return target; }
    public AreaSnapshot snapshot() { return snapshot; }
    public String dimensionId() { return target == null ? snapshot.dimension().id() : target.dimensionId(); }
    public String value() { return value; }
    public List<Vertex> vertices() { return vertices; }
    public Double minY() { return minY; }
    public Double maxY() { return maxY; }
    public int level() { return level; }
    public String baseName() { return baseName; }
}
