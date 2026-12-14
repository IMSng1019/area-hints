package areahint.api.v1;

import java.util.*;

/** 不可变的域名编辑请求。服务端根据发起人身份重新核对权限和审批规则。 */
public final class AreaEdit {
    /** 编辑操作的种类，决定使用哪些请求参数。 */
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

    /** 修改域名颜色，例如 {@code #12ABEF}。 */
    public static AreaEdit recolor(AreaView target, String color) { return property(Kind.RECOLOR, target, color); }
    /** 替换副字幕，传空字符串可清除。 */
    public static AreaEdit subtitle(AreaView target, String text) { return property(Kind.SUBTITLE, target, text); }
    /** 修改真实域名，保留普通域名 UUID。 */
    public static AreaEdit rename(AreaView target, String name) { return property(Kind.RENAME, target, name); }
    /** 设置联合域名，传空字符串可取消。 */
    public static AreaEdit surfaceName(AreaView target, String name) { return property(Kind.SURFACE_NAME, target, name); }
    /** 修改描述，传空字符串可删除。 */
    public static AreaEdit description(AreaView target, String text) { return property(Kind.DESCRIPTION, target, text); }
    /** 删除当前快照中的目标域名。 */
    public static AreaEdit delete(AreaView target) { return property(Kind.DELETE, target, ""); }
    /** 按给定顺序整体替换水平轮廓，至少提供三个有限坐标的顶点。 */
    public static AreaEdit boundary(AreaView target, List<Vertex> vertices) {
        return new AreaEdit(Kind.BOUNDARY, target, null, "", vertices, null, null, 0, null);
    }
    /** 替换高度范围，任一端传 {@code null} 表示该侧无限制。 */
    public static AreaEdit altitude(AreaView target, Double minY, Double maxY) {
        return new AreaEdit(Kind.ALTITUDE, target, null, "", Collections.emptyList(), minY, maxY, 0, null);
    }
    /** 在快照对应维度创建普通域名。顶级域名用等级 1 和空上级，下级填直接上级的真实名称。 */
    public static AreaEdit create(AreaSnapshot snapshot, String name, int level, String baseName,
                                  List<Vertex> vertices, Double minY, Double maxY) {
        return new AreaEdit(Kind.CREATE, null, snapshot, name, vertices, minY, maxY, level, baseName);
    }
    /** 修改快照所属维度的显示名称。 */
    public static AreaEdit dimensionName(AreaSnapshot snapshot, String name) {
        return new AreaEdit(Kind.DIMENSION_NAME, null, snapshot, name, Collections.emptyList(), null, null, 0, null);
    }
    /** 修改快照所属维度的域名颜色。 */
    public static AreaEdit dimensionColor(AreaSnapshot snapshot, String color) {
        return new AreaEdit(Kind.DIMENSION_COLOR, null, snapshot, color, Collections.emptyList(), null, null, 0, null);
    }
    /** 返回操作种类。 */
    public Kind kind() { return kind; }
    /** 待修改的普通域名。创建和维度编辑返回 {@code null}。 */
    public AreaView target() { return target; }
    /** 创建或维度编辑绑定的快照。操作已有普通域名时返回 {@code null}。 */
    public AreaSnapshot snapshot() { return snapshot; }
    /** 目标所属维度的完整 ID。 */
    public String dimensionId() { return target == null ? snapshot.dimension().id() : target.dimensionId(); }
    /** 请求的文本参数，含创建时的真实名称。无文本时为空字符串。 */
    public String value() { return value; }
    /** 创建或边界编辑的只读顶点列表，其余操作返回空列表。 */
    public List<Vertex> vertices() { return vertices; }
    /** 创建或高度编辑的高度下限，未指定时为 {@code null}。 */
    public Double minY() { return minY; }
    /** 创建或高度编辑的高度上限，未指定时为 {@code null}。 */
    public Double maxY() { return maxY; }
    /** 创建时的普通域名等级，其余操作返回 0。 */
    public int level() { return level; }
    /** 创建下级域名时使用的上级真实名称，无上级时为 {@code null}。 */
    public String baseName() { return baseName; }
}
