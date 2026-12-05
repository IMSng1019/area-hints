package areahint.xaero;

import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/** 两种地图共用的名称布局，每张地图独立保存上次显示的等级。 */
public final class MinimapLevels<T> {
    private static final double ENTER_WIDTH = 0.20;
    private static final double EXIT_WIDTH = 0.12;
    private static final double CROWD_FACTOR = 1.25;
    private int previousLevel;

    /** 快照建立时固定顶点、面积、周长和包围盒，避免随每帧缩放重复计算。 */
    public static final class Shape<T> {
        private final T value;
        private final int level;
        private final double[] x, z;
        private final double minY, maxY;
        private final double minX, maxX, minZ, maxZ;
        private final double area, thickness;

        public Shape(T value, int level, double[] worldX, double[] worldZ, double minY, double maxY) {
            if (worldX.length != worldZ.length) {
                throw new IllegalArgumentException("域名顶点坐标数量不一致");
            }
            this.value = value;
            this.level = level;
            this.minY = minY;
            this.maxY = maxY;
            this.x = worldX.clone();
            this.z = worldZ.clone();
            double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
            double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
            double twiceArea = 0, perimeter = 0;
            for (int i = 0, j = x.length - 1; i < x.length; j = i++) {
                left = Math.min(left, x[i]);
                right = Math.max(right, x[i]);
                top = Math.min(top, z[i]);
                bottom = Math.max(bottom, z[i]);
                // 相对首顶点求面积，远离世界原点的小地块也保有精度。
                twiceArea += (x[j] - x[0]) * (z[i] - z[0]) - (x[i] - x[0]) * (z[j] - z[0]);
                perimeter += Math.hypot(x[j] - x[i], z[j] - z[i]);
            }
            minX = left;
            maxX = right;
            minZ = top;
            maxZ = bottom;
            area = Math.abs(twiceArea) * 0.5;
            // 4A/P 在正方形上等于边长，也能识别旋转、弯折后的狭长域名。
            thickness = perimeter > 0 ? Math.min(Math.min(right - left, bottom - top), 4 * area / perimeter) : 0;
        }
    }

    public void reset() {
        previousLevel = 0;
    }

    /** 名称原点相对于视口中心；碰撞计算在文字周围留出阴影与间距。 */
    public static final class Label<T> {
        public final T value;
        public final String text;
        public final int x, y, width, height;

        private Label(T value, String text, int x, int y, int width, int height) {
            this.value = value;
            this.text = text;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        private boolean overlaps(List<Label<T>> others) {
            for (Label<T> other : others) {
                if (x < other.x + other.width + 2 && other.x < x + width + 2
                        && y < other.y + other.height + 2 && other.y < y + height + 2) return true;
            }
            return false;
        }
    }

    /** 世界地图传 NaN 跳过高度过滤；小地图传摄像机实际高度。 */
    public List<Label<T>> labels(List<Shape<T>> shapes, double x, double y, double z, double ps, double pc,
            double zoom, double halfWidth, double halfHeight, boolean circle, Function<T, String> displayName,
            ToIntFunction<String> textWidth, int textHeight) {
        if (!Double.isFinite(zoom) || zoom == 0 || halfWidth <= 0 || halfHeight <= 0
                || shapes.isEmpty() || textHeight < 1) {
            reset();
            return Collections.emptyList();
        }
        View view = new View(x, z, ps * zoom, pc * zoom, Math.abs(zoom), halfWidth, halfHeight, circle);
        Map<Integer, Level<T>> levels = new TreeMap<>();
        for (Shape<T> shape : shapes) {
            if (shape.level > 0 && (Double.isNaN(y) || y >= shape.minY && y <= shape.maxY) && shape.thickness > 0
                    && shape.maxX >= x - view.radius && shape.minX <= x + view.radius
                    && shape.maxZ >= z - view.radius && shape.minZ <= z + view.radius) {
                view.measure(shape, levels);
            }
        }

        List<Label<T>> selected = Collections.emptyList();
        int chosen = 0;
        for (Map.Entry<Integer, Level<T>> entry : levels.entrySet()) {
            Level<T> level = entry.getValue();
            double threshold = entry.getKey() <= previousLevel ? EXIT_WIDTH : ENTER_WIDTH;
            double width = level.weightedWidth / level.weight;
            if (!selected.isEmpty() && width < threshold) continue;
            List<Label<T>> placed = new ArrayList<>();
            // 同级优先照顾玩家附近的大片可见区域，权重相等时保留快照顺序。
            level.visible.sort((a, b) -> Double.compare(b.weight, a.weight));
            boolean siblingCollision = false, parentCollision = false;
            for (Candidate<T> candidate : level.visible) {
                String name = displayName.apply(candidate.shape.value);
                if (name == null || name.isEmpty()) continue;
                int measured = textWidth.applyAsInt(name);
                if (measured <= 0 || measured + 2.0 > 2 * halfWidth) continue;
                Label<T> label = view.anchor(candidate, name, measured, textHeight, 0);
                if (label == null) continue;
                if (label.overlaps(selected) && candidate.shape.thickness * view.zoom < measured + 4) {
                    parentCollision = true;
                }
                if (label.overlaps(placed)) {
                    siblingCollision = true;
                    // 名称挤在一起时先在本域内上下避让，再按稳定顺序取舍。
                    label = view.anchor(candidate, name, measured, textHeight, textHeight + 2);
                    if (label == null || label.overlaps(placed)) {
                        label = view.anchor(candidate, name, measured, textHeight, -textHeight - 2);
                    }
                }
                if (label != null && !label.overlaps(placed)) placed.add(label);
            }
            boolean crowded = parentCollision || level.complete >= 3 && siblingCollision;
            if (!placed.isEmpty() && (selected.isEmpty() || width >= threshold * CROWD_FACTOR || !crowded)) {
                selected = placed;
                chosen = entry.getKey();
            }
        }
        previousLevel = chosen;
        return selected;
    }

    private static final class Level<T> {
        final List<Candidate<T>> visible = new ArrayList<>();
        int complete;
        double weightedWidth, weight;
    }

    private static final class Candidate<T> {
        final Shape<T> shape;
        final double top, bottom, weight;

        Candidate(Shape<T> shape, double top, double bottom, double weight) {
            this.shape = shape;
            this.top = top;
            this.bottom = bottom;
            this.weight = weight;
        }
    }

    private static final class View {
        final double x, z, ps, pc, zoom, halfW, halfH, shortSide, radius;
        final boolean circle;
        final Rectangle2D.Double rectangle;

        View(double x, double z, double ps, double pc, double zoom, double halfW, double halfH, boolean circle) {
            this.x = x;
            this.z = z;
            this.ps = ps;
            this.pc = pc;
            this.zoom = zoom;
            this.halfW = halfW;
            this.halfH = circle ? halfW : halfH;
            this.circle = circle;
            this.shortSide = 2 * Math.min(halfW, this.halfH);
            this.radius = (circle ? halfW : Math.hypot(halfW, halfH)) / zoom;
            this.rectangle = new Rectangle2D.Double(-halfW, -this.halfH, 2 * halfW, 2 * this.halfH);
        }

        double screenX(double worldX, double worldZ) {
            return (worldX - x) * ps - (worldZ - z) * pc;
        }

        double screenY(double worldX, double worldZ) {
            return (worldX - x) * pc + (worldZ - z) * ps;
        }

        <T> void measure(Shape<T> shape, Map<Integer, Level<T>> levels) {
            int last = shape.x.length - 1;
            double ax = screenX(shape.x[last], shape.z[last]);
            double ay = screenY(shape.x[last], shape.z[last]);
            double left = ax, right = ax, top = ay, bottom = ay;
            double nearestSq = Double.POSITIVE_INFINITY;
            boolean complete = true, intersects = false, containsCenter = false;
            for (int i = 0; i <= last; i++) {
                double bx = screenX(shape.x[i], shape.z[i]);
                double by = screenY(shape.x[i], shape.z[i]);
                boolean inside = circle ? bx * bx + by * by <= halfW * halfW
                        : Math.abs(bx) <= halfW && Math.abs(by) <= halfH;
                complete &= inside;
                double distanceSq = Line2D.ptSegDistSq(ax, ay, bx, by, 0, 0);
                nearestSq = Math.min(nearestSq, distanceSq);
                intersects |= inside || (circle ? distanceSq <= halfW * halfW : rectangle.intersectsLine(ax, ay, bx, by));
                if ((ay > 0) != (by > 0) && ax + (bx - ax) * (-ay) / (by - ay) > 0) {
                    containsCenter = !containsCenter;
                }
                left = Math.min(left, bx);
                right = Math.max(right, bx);
                top = Math.min(top, by);
                bottom = Math.max(bottom, by);
                ax = bx;
                ay = by;
            }
            if (!intersects && !containsCenter) {
                return;
            }
            double spanX = Math.min(right, halfW) - Math.max(left, -halfW);
            double spanY = Math.min(bottom, halfH) - Math.max(top, -halfH);
            double width = Math.max(0, Math.min(shape.thickness * zoom, Math.min(spanX, spanY))) / shortSide;
            double distance = containsCenter ? 0 : Math.sqrt(nearestSq);
            double proximity = 1 / (1 + 4 * distance / shortSide);
            // 权重按可见面积的上界与玩家距离计算，视口边缘的碎片不会压过脚下的大片域名。
            double weight = Math.max(1e-9, Math.min(shape.area * zoom * zoom, spanX * spanY)) * proximity * proximity;
            Level<T> level = levels.computeIfAbsent(shape.level, ignored -> new Level<>());
            level.visible.add(new Candidate<>(shape, Math.max(top, -halfH), Math.min(bottom, halfH), weight));
            if (complete) {
                level.complete++;
            }
            level.weightedWidth += Math.min(1, width) * weight;
            level.weight += weight;
        }

        /** 在多边形可见部分内选取锚点，优先用中线，圆角和凹面可改用两侧扫描线。 */
        <T> Label<T> anchor(Candidate<T> c, String name, int width, int height, int offset) {
            double min = Math.max(c.top, -halfH + height * 0.5 + 2);
            double max = Math.min(c.bottom, halfH - height * 0.5 - 2);
            if (min > max) return null;
            double middle = (min + max) * 0.5;
            double row = Math.max(min, Math.min(max, middle + offset));
            Label<T> label = scan(c.shape, name, width, height, row);
            if (label != null || offset != 0) return label;
            label = scan(c.shape, name, width, height, (min + row) * 0.5);
            return label != null ? label : scan(c.shape, name, width, height, (max + row) * 0.5);
        }

        <T> Label<T> scan(Shape<T> shape, String name, int width, int height, double centerY) {
            int labelY = (int) Math.round(centerY - height * 0.5);
            double row = labelY + height * 0.5;
            double farY = Math.max(Math.abs(labelY - 1), Math.abs(labelY + height + 1));
            if (farY > halfH) return null;
            double limit = circle ? Math.sqrt(Math.max(0, halfW * halfW - farY * farY)) : halfW;
            int minX = (int) Math.ceil(1 - limit), maxX = (int) Math.floor(limit - width - 1);
            if (minX > maxX) return null;
            double[] crossings = new double[shape.x.length];
            int count = 0;
            int last = shape.x.length - 1;
            double ax = screenX(shape.x[last], shape.z[last]), ay = screenY(shape.x[last], shape.z[last]);
            for (int i = 0; i <= last; i++) {
                double bx = screenX(shape.x[i], shape.z[i]), by = screenY(shape.x[i], shape.z[i]);
                if ((ay > row) != (by > row)) crossings[count++] = ax + (bx - ax) * (row - ay) / (by - ay);
                ax = bx;
                ay = by;
            }
            Arrays.sort(crossings, 0, count);
            int bestX = 0;
            double bestSpan = -1;
            for (int i = 1; i < count; i += 2) {
                int left = Math.max(minX, (int) Math.ceil(crossings[i - 1] - width * 0.5));
                int right = Math.min(maxX, (int) Math.floor(crossings[i] - width * 0.5));
                if (left <= right && right - (double) left > bestSpan) {
                    bestSpan = right - (double) left;
                    bestX = left + (right - left) / 2;
                }
            }
            return bestSpan < 0 ? null : new Label<>(shape.value, name, bestX, labelY, width, height);
        }
    }
}
