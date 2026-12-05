package areahint.xaero.worldmap;

import areahint.xaero.AreaOverlayFillResolver;
import areahint.xaero.AreaOverlayFillResolver.FillPlan;
import areahint.xaero.AreaOverlayRepository;
import areahint.xaero.AreaOverlayRepository.OverlayArea;
import areahint.xaero.MapLabelSelector;
import areahint.xaero.MinimapLevels.Label;
import areahint.xaero.OverlayRenderHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

final class AreaWorldMapRenderContext {
    final AreaOverlayFillResolver fillResolver = AreaOverlayFillResolver.getInstance();
    String dimensionId;
    List<OverlayArea> areas = List.of();
    FillPlan fillPlan = FillPlan.empty();
    double hoverX;
    double hoverZ;
    double mapScale = 1.0D;
    double coordinateScale = 1.0D;

    private final MapLabelSelector labelSelector = new MapLabelSelector();
    private final Map<OverlayArea, Label<OverlayArea>> labels = new IdentityHashMap<>();
    private double labelCameraX, labelCameraZ, labelZoom;
    private int viewWidth, viewHeight;
    private boolean labelsReady;

    // Xaero 的可见性回调提供地图实际使用的视口和跨维度比例。
    void setLabelView(double cameraX, double cameraZ, int width, int height, double zoom) {
        labelCameraX = cameraX;
        labelCameraZ = cameraZ;
        viewWidth = width;
        viewHeight = height;
        labelZoom = zoom;
    }

    void beginLabels() {
        labelsReady = false;
        labels.clear();
    }

    Label<OverlayArea> labelFor(OverlayArea area, ToIntFunction<String> width, int height) {
        if (!labelsReady) {
            // 在字体像素坐标中排版，绘制时换算到域名的局部坐标。
            double scale = OverlayRenderHelper.AREA_NAME_SCALE;
            for (Label<OverlayArea> label : labelSelector.labels(AreaOverlayRepository.getInstance().getSnapshot(dimensionId),
                    labelCameraX, Double.NaN, labelCameraZ, 1, 0, labelZoom / scale,
                    viewWidth / (2 * scale), viewHeight / (2 * scale), false, width, height)) {
                labels.put(label.value, label);
            }
            labelsReady = true;
        }
        return labels.get(area);
    }

    double labelOffsetX(Label<OverlayArea> label) {
        return (label.x * OverlayRenderHelper.AREA_NAME_SCALE - (label.value.centerX() - labelCameraX) * labelZoom) / mapScale;
    }

    double labelOffsetZ(Label<OverlayArea> label) {
        return (label.y * OverlayRenderHelper.AREA_NAME_SCALE - (label.value.centerZ() - labelCameraZ) * labelZoom) / mapScale;
    }

    // 以下几何缓冲只在渲染线程内使用，每个域名收集前清空输出并归零计数，提交后即可安全复用
    /** 当前域名的填充三角形输出，元素是复用的 6 分量坐标数组。 */
    final List<float[]> triangles = new ArrayList<>();
    /** 当前域名的边界线段输出，元素是复用的 4 分量坐标数组。 */
    final List<float[]> lines = new ArrayList<>();

    private float[][] trianglePool = new float[0][];
    private float[][] linePool = new float[0][];
    private int triangleCount;
    private int lineCount;

    /** 开始收集某个域名的几何，只清空输出，底层数组继续复用。 */
    void resetScratch() {
        triangles.clear();
        triangleCount = 0;
        lines.clear();
        lineCount = 0;
    }

    /** 取出一个可复用的填充三角形数组（长度 6）。 */
    float[] nextTriangle() {
        trianglePool = growPool(trianglePool, triangleCount);
        float[] slot = trianglePool[triangleCount];
        if (slot == null) {
            slot = new float[6];
            trianglePool[triangleCount] = slot;
        }
        triangleCount++;
        return slot;
    }

    /** 取出一个可复用的边界线段数组（长度 4）。 */
    float[] nextLine() {
        linePool = growPool(linePool, lineCount);
        float[] slot = linePool[lineCount];
        if (slot == null) {
            slot = new float[4];
            linePool[lineCount] = slot;
        }
        lineCount++;
        return slot;
    }

    /** 数组池按需扩容，返回的池保证可以访问到 index。 */
    private static float[][] growPool(float[][] pool, int index) {
        if (index < pool.length) {
            return pool;
        }
        return Arrays.copyOf(pool, Math.max(Math.max(16, pool.length * 2), index + 1));
    }
}
