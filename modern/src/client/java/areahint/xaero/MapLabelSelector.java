package areahint.xaero;

import areahint.xaero.AreaOverlayRepository.OverlayArea;
import areahint.xaero.AreaOverlayRepository.OverlaySnapshot;
import areahint.xaero.AreaOverlayRepository.Point;
import java.util.function.ToIntFunction;

import java.util.ArrayList;
import java.util.List;

/** 在 Xaero 发布新快照时更新几何，切换世界或维度后重新选择显示等级。 */
public final class MapLabelSelector {
    private final MinimapLevels<OverlayArea> levels = new MinimapLevels<>();
    private OverlaySnapshot previous;
    private List<MinimapLevels.Shape<OverlayArea>> shapes = List.of();

    public List<MinimapLevels.Label<OverlayArea>> labels(OverlaySnapshot snapshot, double x, double y, double z,
            double ps, double pc, double zoom, double halfWidth, double halfHeight, boolean circle,
            ToIntFunction<String> textWidth, int textHeight) {
        if (snapshot != previous) {
            levels.reset();
            shapes = new ArrayList<>(snapshot.areas().size());
            for (OverlayArea area : snapshot.areas()) {
                double[] xs = new double[area.vertices().size()];
                double[] zs = new double[xs.length];
                for (int i = 0; i < xs.length; i++) {
                    Point vertex = area.vertices().get(i);
                    xs[i] = vertex.x();
                    zs[i] = vertex.z();
                }
                shapes.add(new MinimapLevels.Shape<>(area, area.level(), xs, zs,
                        area.minY() == null ? Double.NEGATIVE_INFINITY : area.minY(),
                        area.maxY() == null ? Double.POSITIVE_INFINITY : area.maxY()));
            }
            previous = snapshot;
        }
        return levels.labels(shapes, x, y, z, ps, pc, zoom, halfWidth, halfHeight, circle,
                OverlayArea::displayName, textWidth, textHeight);
    }
}
