package areahint.api.v1;

import java.util.*;

/** 以方块为单位的几何运算，可在只读快照上执行。 */
public final class AreaGeometry {
    private AreaGeometry() {}

    /** 按高度范围和 XZ 射线法判断单个域名。坐标必须有限，不检查上级域名。 */
    public static boolean contains(AreaView area, double x, double y, double z) {
        check(x, y, z);
        return y >= area.minY().orElse(Double.NEGATIVE_INFINITY)
            && y <= area.maxY().orElse(Double.POSITIVE_INFINITY) && inside(area.vertices(), x, z);
    }

    private static void check(double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
            throw new ApiArgumentException(ErrorCode.INVALID_COORDINATES, "Coordinates must be finite");
    }

    private static boolean inside(List<Vertex> polygon, double x, double z) {
        boolean hit = false;
        Vertex a = polygon.get(polygon.size() - 1);
        for (Vertex b : polygon) {
            if ((a.z() > z) != (b.z() > z) && x < a.x() + (z - a.z()) * (b.x() - a.x()) / (b.z() - a.z()))
                hit = !hit;
            a = b;
        }
        return hit;
    }

    private static double cross(Vertex a, Vertex b, Vertex c) {
        return (b.x() - a.x()) * (c.z() - a.z()) - (b.z() - a.z()) * (c.x() - a.x());
    }

    /** 计算 XZ 平面多边形面积，单位为平方方块。 */
    public static double area(AreaView area) {
        List<Vertex> p = area.vertices();
        double sum = 0;
        for (int i = 2; i < p.size(); i++) sum += cross(p.get(0), p.get(i - 1), p.get(i));
        return Math.abs(sum) * 0.5;
    }

    /** 计算水平质心。凹多边形的质心可能在域外，面积为零时返回首点。 */
    public static Vertex center(AreaView area) {
        List<Vertex> p = area.vertices();
        // 以首点为原点累计带符号三角形面积，避免远离世界原点时两大数相减丢精度。
        Vertex origin = p.get(0);
        double sum = 0, x = 0, z = 0;
        for (int i = 2; i < p.size(); i++) {
            Vertex a = p.get(i - 1), b = p.get(i);
            double weight = cross(origin, a, b);
            sum += weight;
            x += (a.x() - origin.x() + b.x() - origin.x()) * weight;
            z += (a.z() - origin.z() + b.z() - origin.z()) * weight;
        }
        if (sum == 0) return origin;
        return new Vertex(origin.x() + x / (3 * sum), origin.z() + z / (3 * sum));
    }

    /** 计算到最近水平轮廓线段的距离，域内点同样计算到边界的距离。 */
    public static double distanceToBoundary(AreaView area, double x, double z) {
        check(x, 0, z);
        List<Vertex> p = area.vertices();
        double best = Double.POSITIVE_INFINITY;
        Vertex a = p.get(p.size() - 1);
        for (Vertex b : p) {
            double dx = b.x() - a.x(), dz = b.z() - a.z(), length = dx * dx + dz * dz;
            double t = length == 0 ? 0 : ((x - a.x()) * dx + (z - a.z()) * dz) / length;
            t = Math.max(0, Math.min(1, t));
            best = Math.min(best, Math.hypot(x - a.x() - t * dx, z - a.z() - t * dz));
            a = b;
        }
        return best;
    }

    /** 检查同维度内两个域名的高度和水平范围是否相交，边界接触也算相交。 */
    public static boolean intersects(AreaView first, AreaView second) {
        if (!first.dimensionId().equals(second.dimensionId())
                || first.minY().orElse(Double.NEGATIVE_INFINITY) > second.maxY().orElse(Double.POSITIVE_INFINITY)
                || second.minY().orElse(Double.NEGATIVE_INFINITY) > first.maxY().orElse(Double.POSITIVE_INFINITY)) return false;
        List<Vertex> u = first.vertices(), v = second.vertices();
        if (inside(u, v.get(0).x(), v.get(0).z()) || inside(v, u.get(0).x(), u.get(0).z())) return true;
        Vertex a = u.get(u.size() - 1);
        for (Vertex b : u) {
            Vertex c = v.get(v.size() - 1);
            for (Vertex d : v) {
                if (overlap(a.x(), b.x(), c.x(), d.x()) && overlap(a.z(), b.z(), c.z(), d.z())
                        && cross(a,b,c) * cross(a,b,d) <= 0 && cross(c,d,a) * cross(c,d,b) <= 0) return true;
                c = d;
            }
            a = b;
        }
        return false;
    }

    private static boolean overlap(double a, double b, double c, double d) {
        return Math.min(a, b) <= Math.max(c, d) && Math.min(c, d) <= Math.max(a, b);
    }

    /** 优先返回当前位置最深的命中域名，否则计算到各域名的三维距离，无普通域名时为空。 */
    public static Optional<AreaView> nearestArea(AreaSnapshot snapshot, double x, double y, double z) {
        Optional<AreaView> here = snapshot.locate(x, y, z).leaf();
        if (here.isPresent()) return here;
        AreaView nearest = null;
        double best = Double.POSITIVE_INFINITY;
        for (AreaView area : snapshot.areas()) {
            double dy = Math.max(0, Math.max(area.minY().orElse(y) - y, y - area.maxY().orElse(y)));
            double dxz = inside(area.vertices(), x, z) ? 0 : distanceToBoundary(area, x, z);
            double distance = Math.hypot(dy, dxz);
            if (distance < best) {
                best = distance;
                nearest = area;
            }
        }
        return Optional.ofNullable(nearest);
    }
}
