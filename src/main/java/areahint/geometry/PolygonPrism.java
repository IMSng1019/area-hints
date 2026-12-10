package areahint.geometry;

import areahint.data.AreaData.Vertex;

import java.awt.geom.Line2D;
import java.util.List;

// 把域名视为含边界的多边形柱体；经典 Forge 与主版本使用相同的生成点和移动线段判定。
public final class PolygonPrism {
    private PolygonPrism() { }

    public static boolean contains(List<Vertex> polygon, double bottom, double top, double x, double y, double z) {
        return y >= bottom && y <= top && containsXZ(polygon, x, z);
    }

    private static boolean containsXZ(List<Vertex> polygon, double x, double z) {
        boolean inside = false;
        for (int i = 0, j = polygon.size() - 1; i < polygon.size(); j = i++) {
            Vertex a = polygon.get(j);
            Vertex b = polygon.get(i);
            // 闭合写法可以重复首顶点，零长度边不参与射线或边界计算。
            if (a.getX() == b.getX() && a.getZ() == b.getZ()) continue;
            if (Line2D.relativeCCW(a.getX(), a.getZ(), b.getX(), b.getZ(), x, z) == 0) return true;
            if ((a.getZ() > z) != (b.getZ() > z)
                    && x < a.getX() + (z - a.getZ()) * (b.getX() - a.getX()) / (b.getZ() - a.getZ())) {
                inside = !inside;
            }
        }
        return inside;
    }

    public static boolean intersects(List<Vertex> polygon, double bottom, double top,
                                     double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
        if (!(bottom <= top) || Math.max(fromY, toY) < bottom || Math.min(fromY, toY) > top) return false;

        // 先按高度截取位移，只检查确实处于上下表面之间的水平投影。
        double start = 0, end = 1;
        if (fromY != toY) {
            double atBottom = (bottom - fromY) / (toY - fromY);
            double atTop = (top - fromY) / (toY - fromY);
            start = Math.max(start, Math.min(atBottom, atTop));
            end = Math.min(end, Math.max(atBottom, atTop));
        }
        double x1 = fromX + start * (toX - fromX), z1 = fromZ + start * (toZ - fromZ);
        double x2 = fromX + end * (toX - fromX), z2 = fromZ + end * (toZ - fromZ);
        if (containsXZ(polygon, x1, z1)) return true;
        if (x1 == x2 && z1 == z2) return false;

        // 起点在外时，进入或穿过任意凹多边形都必定与至少一条有效边相交。
        for (int i = 0, j = polygon.size() - 1; i < polygon.size(); j = i++) {
            Vertex a = polygon.get(j);
            Vertex b = polygon.get(i);
            if ((a.getX() != b.getX() || a.getZ() != b.getZ())
                    && Line2D.linesIntersect(x1, z1, x2, z2, a.getX(), a.getZ(), b.getX(), b.getZ())) return true;
        }
        return false;
    }
}
