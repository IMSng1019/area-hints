package areahint.api.v1;

/** 水平面一级顶点，使用世界 X 和 Z 坐标。 */
public final class Vertex {
    private final double x, z;

    /** 按 X、Z 顺序创建顶点，传给域名编辑的坐标必须有限。 */
    public Vertex(double x, double z) {
        this.x = x;
        this.z = z;
    }

    /** 世界 X 坐标。 */
    public double x() { return x; }
    /** 世界 Z 坐标。 */
    public double z() { return z; }
}
