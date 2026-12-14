package areahint.api.v1;

/** XZ 平面的轴对齐包围盒。要精确判断点是否位于域内，请使用 {@link AreaGeometry#contains}。 */
public final class Bounds {
    private final double minX, minZ, maxX, maxZ;

    /** 按最小 X、最小 Z、最大 X、最大 Z 的顺序传入边界。 */
    public Bounds(double minX, double minZ, double maxX, double maxZ) {
        this.minX = minX;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxZ = maxZ;
    }

    /** 最小 X 坐标。 */
    public double minX() { return minX; }
    /** 最小 Z 坐标。 */
    public double minZ() { return minZ; }
    /** 最大 X 坐标。 */
    public double maxX() { return maxX; }
    /** 最大 Z 坐标。 */
    public double maxZ() { return maxZ; }
}
