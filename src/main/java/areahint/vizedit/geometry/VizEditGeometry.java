package areahint.vizedit.geometry;

import areahint.data.AreaData.Vertex;

import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// 形状布尔运算与工具参考 Province（MIT，Copyright (c) 2026 Shuuki_），许可证随模组放在 META-INF/Province-LICENSE。
public final class VizEditGeometry {
    public static final double MAX_COORDINATE = 30_000_000;
    public static final int MAX_BRUSH_WIDTH = 256;

    private VizEditGeometry() { }

    // 验证结果仅返回新顶点副本；失败时调用方保留原草稿，不能用空列表替换正在编辑的形状。
    public record Validation(boolean valid, String errorKey, List<Vertex> vertices) { }

    // 权限判断直接使用差集是否为空，极小但真实的面积变化也不能被浮点容差掩盖。
    public record Delta(boolean added, boolean removed, double addedArea, double removedArea) { }

    public static final class GeometryException extends IllegalArgumentException {
        private final String errorKey;
        public GeometryException(String errorKey) {
            super(errorKey);
            this.errorKey = errorKey;
        }
        public String errorKey() { return errorKey; }
    }

    // 原域名只做矢量转换，绝不对已有小数顶点、斜边或整个布尔运算结果重新方块化。
    public static Area fromVertices(List<Vertex> vertices) {
        return new Area(vertexPath(vertices));
    }

    private static Path2D.Double vertexPath(List<Vertex> vertices) {
        Path2D.Double path = new Path2D.Double(Path2D.WIND_NON_ZERO);
        if (vertices == null || vertices.isEmpty()) return path;
        for (int i = 0; i < vertices.size(); i++) {
            Vertex v = vertices.get(i);
            checkCoordinate(v);
            if (i == 0) path.moveTo(v.getX(), v.getZ());
            else path.lineTo(v.getX(), v.getZ());
        }
        path.closePath();
        return path;
    }

    /** EasyAdd 对整圈录点裁剪一次，保留小数斜边与交点，完成全部布尔运算后才校验单环。 */
    public static List<Vertex> fitRecordedBoundary(List<Vertex> recorded, List<Vertex> parent, List<List<Vertex>> peers) {
        Validation input = validate(recorded);
        if (!input.valid()) throw new GeometryException(input.errorKey());
        Area original = fromVertices(input.vertices());
        Area fitted = new Area(original);
        if (parent != null) fitted.intersect(fromVertices(parent));
        Rectangle2D bounds = fitted.getBounds2D();
        for (List<Vertex> peer : peers) {
            if (fitted.isEmpty()) break;
            // 包围盒只用于跳过远处域名，实际裁剪始终按一级顶点形成的精确轮廓进行。
            Path2D.Double path = vertexPath(peer);
            if (bounds.intersects(path.getBounds2D())) fitted.subtract(new Area(path));
        }
        // 仅共点或共边时保留原来的顶点顺序，方便玩家核对录点。
        if (fitted.equals(original)) return input.vertices();
        Validation result = validate(fitted);
        if (result.valid()) return result.vertices();
        // 录点纠错提示说明是裁剪造成的，玩家可撤回或补点绕开同级域名。
        switch (result.errorKey()) {
            case "vizedit.error.geometry_empty": throw new GeometryException("easyadd.record.empty");
            case "vizedit.error.geometry_holes": throw new GeometryException("easyadd.record.holes");
            case "vizedit.error.geometry_disconnected": throw new GeometryException("easyadd.record.disconnected");
            default: throw new GeometryException(result.errorKey());
        }
    }

    public static Area union(Area first, Area second) {
        Area result = copy(first);
        if (second != null) result.add(second);
        return result;
    }

    public static Area subtract(Area first, Area second) {
        Area result = copy(first);
        if (second != null) result.subtract(second);
        return result;
    }

    public static Area copy(Area area) { return area == null ? new Area() : new Area(area); }

    // 仅填充本次加笔新围出的空洞，之前用橡皮擦留下的洞和仍有缺口的开放笔迹保持原样。
    public static Area fillNewlyEnclosed(Area before, Area painted) {
        List<List<Vertex>> rings = contours(painted);
        if (rings.stream().noneMatch(ring -> signedArea(ring) > 0)) return copy(painted);
        Area remaining = enclosedVoids(before);
        if (!remaining.isEmpty()) remaining.intersect(enclosedVoids(painted));
        // 新洞直接从重建路径中移除，避免填充面积与同一条小数斜边再次相交而留下浮点伪洞。
        Path2D.Double path = new Path2D.Double(Path2D.WIND_NON_ZERO);
        for (List<Vertex> ring : rings) if (signedArea(ring) < 0) appendRing(path, ring, false);
        Area exterior = new Area(path);
        Set<List<Long>> seen = new HashSet<>();
        while (true) {
            List<List<Vertex>> exteriorRings = contours(exterior);
            if (exteriorRings.stream().noneMatch(ring -> signedArea(ring) > 0)) break;
            // 重建会把斜边与格栅角的近接触继续分成内环，必须填完这些新洞后才恢复旧洞。
            // 按路径类型及坐标的精确位模式检测循环；无进展时保留整笔原稿，由保存校验报告真实问题。
            if (!seen.add(pathState(exterior))) return copy(painted);
            path.reset();
            for (List<Vertex> ring : exteriorRings) if (signedArea(ring) < 0) appendRing(path, ring, false);
            exterior = new Area(path);
        }
        if (remaining.isEmpty()) return exterior;
        // 先规范化外环的绕数，再反向写入仍未涂掉的旧洞，防止嵌套岛的内洞被重复绕数填满。
        path.reset();
        path.append(exterior.getPathIterator(null), false);
        for (List<Vertex> ring : contours(remaining)) appendRing(path, ring, true);
        return new Area(path);
    }

    private static List<Long> pathState(Area shape) {
        List<Long> state = new ArrayList<>();
        PathIterator iterator = shape.getPathIterator(null);
        double[] coordinates = new double[6];
        while (!iterator.isDone()) {
            int kind = iterator.currentSegment(coordinates);
            state.add((long) kind);
            // 轮廓提取已拒绝曲线，此处只记录直线端点和闭合标记，不使用布尔差集判断路径相同。
            if (kind != PathIterator.SEG_CLOSE) {
                state.add(Double.doubleToLongBits(coordinates[0]));
                state.add(Double.doubleToLongBits(coordinates[1]));
            }
            iterator.next();
        }
        return state;
    }

    private static void appendRing(Path2D.Double path, List<Vertex> ring, boolean reverse) {
        for (int i = 0; i < ring.size(); i++) {
            Vertex point = ring.get(reverse ? ring.size() - 1 - i : i);
            if (i == 0) path.moveTo(point.getX(), point.getZ());
            else path.lineTo(point.getX(), point.getZ());
        }
        path.closePath();
    }

    private static Area enclosedVoids(Area shape) {
        Path2D.Double path = new Path2D.Double(Path2D.WIND_NON_ZERO);
        for (List<Vertex> ring : contours(shape)) {
            if (signedArea(ring) <= 0) continue;
            path.moveTo(ring.get(0).getX(), ring.get(0).getZ());
            for (int i = 1; i < ring.size(); i++) path.lineTo(ring.get(i).getX(), ring.get(i).getZ());
            path.closePath();
        }
        Area holes = new Area(path);
        if (shape != null) holes.subtract(shape);
        return holes;
    }

    // 绘制中的简化可保留旧边，普通布尔运算仍保留原始精度；提交前另走整体量化的保存入口。
    public static Area optimize(Area shape, Area preserved) { return BoundaryOptimizer.optimize(shape, preserved); }

    // 边界笔沿用相同误差预算与旧边保护，仅让越过禁区的候选简化段继续细分。
    public static Area optimize(Area shape, Area preserved, Area forbidden) { return BoundaryOptimizer.optimize(shape, preserved, forbidden); }

    // 保存入口整体简化并强制所有顶点为0.1格精度，返回的确切顶点应与预览一起缓存并直接用于提交。
    public static List<Vertex> prepareForSave(Area shape) { return BoundaryOptimizer.prepareForSave(shape); }

    public static List<Vertex> prepareForSave(Area shape, Area forbidden) { return BoundaryOptimizer.prepareForSave(shape, forbidden); }

    public static Delta difference(List<Vertex> before, List<Vertex> after) {
        Area previous = fromVertices(before);
        Area current = fromVertices(after);
        Area added = subtract(current, previous);
        Area removed = subtract(previous, current);
        return new Delta(!added.isEmpty(), !removed.isEmpty(), measure(added), measure(removed));
    }

    public static Area stroke(List<Vertex> points, double width) {
        if (!Double.isFinite(width) || width < 1 || width > MAX_BRUSH_WIDTH) throw error("geometry_limit");
        if (points == null || points.isEmpty()) return new Area();
        for (Vertex point : points) checkCoordinate(point);
        Area result = BlockSnap.brushStroke(points, width);
        checkBounds(result);
        return result;
    }

    public static Area rectangle(double x0, double z0, double x1, double z1, boolean constrain) {
        double[] box = shapeBounds(x0, z0, x1, z1, constrain);
        return new Area(new Rectangle2D.Double(box[0], box[1], box[2], box[3]));
    }

    public static Area ellipse(double x0, double z0, double x1, double z1, boolean constrain) {
        double[] box = shapeBounds(x0, z0, x1, z1, constrain);
        return BlockSnap.snap(new Area(new Ellipse2D.Double(box[0], box[1], box[2], box[3])));
    }

    // Shift 直线沿较长轴吸为水平或垂直，保持 Province 原有约束手感。
    public static Vertex constrainLine(Vertex start, Vertex end) {
        checkCoordinate(start); checkCoordinate(end);
        return Math.abs(end.getX() - start.getX()) >= Math.abs(end.getZ() - start.getZ())
            ? new Vertex(end.getX(), start.getZ()) : new Vertex(start.getX(), end.getZ());
    }

    private static double[] shapeBounds(double x0, double z0, double x1, double z1, boolean constrain) {
        checkCoordinate(new Vertex(x0, z0)); checkCoordinate(new Vertex(x1, z1));
        x0 = Math.floor(x0); z0 = Math.floor(z0); x1 = Math.floor(x1); z1 = Math.floor(z1);
        double dx = x1 - x0, dz = z1 - z0;
        if (constrain) {
            double side = Math.max(Math.abs(dx), Math.abs(dz));
            x1 = x0 + Math.copySign(side, dx); z1 = z0 + Math.copySign(side, dz);
        }
        checkCoordinate(new Vertex(x1, z1));
        return new double[]{Math.min(x0, x1), Math.min(z0, z1), Math.abs(x1 - x0), Math.abs(z1 - z0)};
    }

    // 魔棒只从实际闭合平面图取面；不添加外包围框、不补缺口，也不按上级或同级自动裁剪。
    public static Area magicWand(List<double[]> segments, double x, double z) {
        checkCoordinate(new Vertex(x, z));
        Area face = FenceFaces.faceAt(segments, Math.floor(x) + 0.5, Math.floor(z) + 0.5);
        return face == null ? new Area() : BlockSnap.snap(face);
    }

    // 原始顶点必须在创建 Area 之前校验，否则 Area 会把自交路径悄悄分割为看似正常的多个环。
    public static Validation validate(List<Vertex> input) {
        if (input == null || input.size() < 3) return invalid("geometry_empty");
        for (Vertex v : input) if (!validCoordinate(v)) return invalid("geometry_coordinates");
        List<Vertex> points = simplify(input);
        int n = points.size();
        if (n < 3) return invalid("geometry_empty");
        // 顶点数量不决定是否合法，空间索引只排除不相交的边对，仍完整核验自交和折返。
        if (!BoundaryOptimizer.isSimple(points)) return invalid("geometry_self_intersection");
        if (signedArea(points) == 0) return invalid("geometry_empty");
        return new Validation(true, null, List.copyOf(points));
    }

    public static Validation validate(Area shape) {
        if (shape == null || shape.isEmpty()) return invalid("geometry_empty");
        List<List<Vertex>> rings;
        try { rings = contours(shape); }
        catch (GeometryException failure) { return new Validation(false, failure.errorKey(), List.of()); }
        if (rings.size() != 1) {
            // Area 规范化后的外环顺时针、洞逆时针，正面积的附加环表示无法写入单环域名格式的洞。
            for (List<Vertex> ring : rings) if (signedArea(ring) > 0) return invalid("geometry_holes");
            return invalid("geometry_disconnected");
        }
        return validate(rings.get(0));
    }

    public static List<Vertex> toVertices(Area shape) {
        Validation result = validate(shape);
        if (!result.valid()) throw new GeometryException(result.errorKey());
        return result.vertices();
    }

    // 原有边界的路径遍历使用原始直线端点；仅新椭圆在 BlockSnap 内按扫描线离散。
    public static List<List<Vertex>> contours(Area shape) {
        return AreaContours.read(shape);
    }

    public static List<double[]> segments(Area shape) {
        List<double[]> edges = new ArrayList<>();
        for (List<Vertex> ring : contours(shape)) {
            for (int i = 0; i < ring.size(); i++) {
                Vertex a = ring.get(i), b = ring.get((i + 1) % ring.size());
                if (!same(a, b)) edges.add(new double[]{a.getX(), a.getZ(), b.getX(), b.getZ()});
            }
        }
        return edges;
    }

    public static double measure(Area shape) {
        double sum = 0;
        for (List<Vertex> ring : contours(shape)) sum += signedArea(ring);
        return Math.abs(sum);
    }

    public static List<Vertex> bounds(List<Vertex> vertices) {
        if (vertices == null || vertices.isEmpty()) return List.of();
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (Vertex v : vertices) {
            checkCoordinate(v);
            minX = Math.min(minX, v.getX()); maxX = Math.max(maxX, v.getX());
            minZ = Math.min(minZ, v.getZ()); maxZ = Math.max(maxZ, v.getZ());
        }
        return List.of(new Vertex(minX, maxZ), new Vertex(maxX, maxZ), new Vertex(maxX, minZ), new Vertex(minX, minZ));
    }

    // 只移除重复点和严格共线且位于前后点之间的中间点，绝不按误差阈值简化旧斜边。
    static List<Vertex> simplify(List<Vertex> input) {
        List<Vertex> points = new ArrayList<>();
        for (Vertex source : input) {
            Vertex point = new Vertex(source.getX(), source.getZ());
            if (!points.isEmpty() && same(points.get(points.size() - 1), point)) continue;
            while (points.size() > 1 && removable(points.get(points.size() - 2), points.get(points.size() - 1), point)) points.remove(points.size() - 1);
            points.add(point);
        }
        if (points.size() > 1 && same(points.get(0), points.get(points.size() - 1))) points.remove(points.size() - 1);
        boolean changed = true;
        while (changed && points.size() > 2) {
            changed = false;
            int last = points.size() - 1;
            if (removable(points.get(last - 1), points.get(last), points.get(0))) {
                points.remove(last); changed = true;
            }
            if (points.size() > 2 && removable(points.get(points.size() - 1), points.get(0), points.get(1))) {
                points.remove(0); changed = true;
            }
        }
        return points;
    }

    private static boolean removable(Vertex a, Vertex b, Vertex c) {
        return orientation(a, b, c) == 0 && between(b.getX(), a.getX(), c.getX()) && between(b.getZ(), a.getZ(), c.getZ());
    }

    private static boolean between(double value, double first, double second) { return value >= Math.min(first, second) && value <= Math.max(first, second); }
    private static boolean same(Vertex a, Vertex b) { return a.getX() == b.getX() && a.getZ() == b.getZ(); }

    static boolean intersects(Vertex a, Vertex b, Vertex c, Vertex d) {
        if (Math.max(a.getX(), b.getX()) < Math.min(c.getX(), d.getX()) || Math.max(c.getX(), d.getX()) < Math.min(a.getX(), b.getX())
            || Math.max(a.getZ(), b.getZ()) < Math.min(c.getZ(), d.getZ()) || Math.max(c.getZ(), d.getZ()) < Math.min(a.getZ(), b.getZ())) return false;
        int abC = orientation(a, b, c), abD = orientation(a, b, d), cdA = orientation(c, d, a), cdB = orientation(c, d, b);
        return abC * abD <= 0 && cdA * cdB <= 0;
    }

    // 大坐标附近的叉积相消时采用精确十进制判号，避免把非常短的真实斜边当作共线点删除。
    static int orientation(Vertex a, Vertex b, Vertex c) {
        double left = (b.getX() - a.getX()) * (c.getZ() - a.getZ());
        double right = (b.getZ() - a.getZ()) * (c.getX() - a.getX());
        double determinant = left - right;
        if (Math.abs(determinant) > (Math.abs(left) + Math.abs(right)) * 1e-14) return determinant > 0 ? 1 : -1;
        BigDecimal ax = BigDecimal.valueOf(a.getX()), az = BigDecimal.valueOf(a.getZ());
        return BigDecimal.valueOf(b.getX()).subtract(ax).multiply(BigDecimal.valueOf(c.getZ()).subtract(az))
            .subtract(BigDecimal.valueOf(b.getZ()).subtract(az).multiply(BigDecimal.valueOf(c.getX()).subtract(ax))).signum();
    }

    static double signedArea(List<Vertex> ring) {
        if (ring.size() < 3) return 0;
        double x0 = ring.get(0).getX(), z0 = ring.get(0).getZ(), total = 0;
        for (int i = 1; i + 1 < ring.size(); i++) {
            Vertex a = ring.get(i), b = ring.get(i + 1);
            total += (a.getX() - x0) * (b.getZ() - z0) - (b.getX() - x0) * (a.getZ() - z0);
        }
        return total / 2;
    }

    static void checkBounds(Area shape) {
        Rectangle2D bounds = shape.getBounds2D();
        checkCoordinate(new Vertex(bounds.getMinX(), bounds.getMinY()));
        checkCoordinate(new Vertex(bounds.getMaxX(), bounds.getMaxY()));
    }

    static void checkCoordinate(Vertex vertex) { if (!validCoordinate(vertex)) throw error("geometry_coordinates"); }
    static boolean validCoordinate(Vertex vertex) {
        return vertex != null && Double.isFinite(vertex.getX()) && Double.isFinite(vertex.getZ())
            && Math.abs(vertex.getX()) <= MAX_COORDINATE && Math.abs(vertex.getZ()) <= MAX_COORDINATE;
    }
    static GeometryException error(String suffix) { return new GeometryException("vizedit.error." + suffix); }
    private static Validation invalid(String suffix) { return new Validation(false, "vizedit.error." + suffix, List.of()); }
}
