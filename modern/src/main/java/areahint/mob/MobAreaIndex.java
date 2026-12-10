package areahint.mob;

import areahint.data.AreaData;
import areahint.data.AreaData.AltitudeData;
import areahint.data.AreaData.Vertex;
import areahint.geometry.AreaSpatialIndex;
import areahint.geometry.PolygonPrism;

import java.util.ArrayList;
import java.util.List;

// 每个维度在加载或编辑后建立只读索引，怪物生成和移动时只查询符合等级的域名。
final class MobAreaIndex {
    private final AreaSpatialIndex spatial;

    MobAreaIndex(List<AreaData> areas, int minimumLevel) {
        List<AreaData> protectedAreas = new ArrayList<>();
        for (AreaData area : areas) {
            if (minimumLevel < 1 || area == null || area.getLevel() < minimumLevel) continue;
            List<Vertex> vertices = area.getVertices();
            if (vertices == null || vertices.size() < 3 || vertices.stream().anyMatch(vertex ->
                    vertex == null || !Double.isFinite(vertex.getX()) || !Double.isFinite(vertex.getZ()))) continue;
            // 区域数据由本次读盘独立创建，按其实际轮廓建立保护索引。
            area.computePolygonCache();
            protectedAreas.add(area);
        }
        spatial = new AreaSpatialIndex(protectedAreas);
    }

    boolean contains(double x, double y, double z) {
        return spatial.anyInBounds(x, z, x, z, area -> PolygonPrism.contains(area.getVertices(),
                bottom(area.getAltitude()), top(area.getAltitude()), x, y, z));
    }

    boolean blocksEntry(double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
        // 允许怪物离开原来的域名，同时检查同一步位移是否进入另一个受保护域名。
        return spatial.anyInBounds(Math.min(fromX, toX), Math.min(fromZ, toZ),
                Math.max(fromX, toX), Math.max(fromZ, toZ), area -> {
                    double bottom = bottom(area.getAltitude());
                    double top = top(area.getAltitude());
                    List<Vertex> polygon = area.getVertices();
                    return PolygonPrism.intersects(polygon, bottom, top, fromX, fromY, fromZ, toX, toY, toZ)
                            && !PolygonPrism.contains(polygon, bottom, top, fromX, fromY, fromZ);
                });
    }

    private static double bottom(AltitudeData altitude) {
        return altitude == null || altitude.getMin() == null ? Double.NEGATIVE_INFINITY : altitude.getMin();
    }

    private static double top(AltitudeData altitude) {
        return altitude == null || altitude.getMax() == null ? Double.POSITIVE_INFINITY : altitude.getMax();
    }
}
