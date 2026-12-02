package areahint.classic.xaero;

import areahint.classic.ClassicAreas;
import areahint.classic.ClassicEditor;
import areahint.classic.ClassicClientSettings;
import java.util.logging.Logger;
import java.util.Collections;
import java.util.List;
import java.util.ArrayList;
import com.google.gson.JsonObject;
import static areahint.classic.xaero.XaeroMembers.*;

/** Forge 在地图绘制完成后调用；世界地图和小地图各自独立探测。 */
public final class ClassicXaero {
    private static final Logger LOG = Logger.getLogger("areas_hint/xaero");
    private static boolean skipWorld, skipMini;
    private static Boolean modular;
    private static boolean oldScale;
    private static Object lastMap;
    private static String lastDimension;
    private static long lastRelease;
    private static double lastX,lastY;

    private ClassicXaero() {}

    public interface Text {
        int width(String value);
        String translate(String key);
        void draw(String value, int x, int y, int argb);
    }

    public static boolean isWorldMap(Object screen) {
        for (Class<?> c = screen == null ? null : screen.getClass(); c != null; c = c.getSuperclass()) {
            if ("xaero.map.gui.GuiMap".equals(c.getName())) return true;
        }
        return false;
    }

    public static void world(Object screen, int width, int height, int guiScale) {
        world(screen, width, height, guiScale, -1, -1, null);
    }

    public static void world(Object screen, int width, int height, int guiScale, int mouseX, int mouseY, Text text) {
        if (skipWorld || !ClassicClientSettings.get().isXaeroWorldMapOverlayEnabled()
                || ClassicEditor.CLIENT.areas().isEmpty() || !isWorldMap(screen)) return;
        try {
            if (!sameDimension(screen)) return;
            double screenScale = number(field(screen, "screenScale"));
            if (!(screenScale > 0)) return;
            double centerX = number(field(screen, "cameraX")), centerZ = number(field(screen, "cameraZ"));
            double scale = number(field(screen, "scale")) / screenScale;
            XaeroPolygons.draw(centerX, centerZ, width * 0.5, height * 0.5, scale,
                    0, width * 0.5, height * 0.5, false);
            if (text != null) XaeroPolygons.labels(text, mouseX, mouseY, width, height, centerX, centerZ, scale);
        } catch (ReflectiveOperationException | LinkageError failure) {
            skipWorld = true;
            LOG.warning("Xaero world map API: " + failure);
        }
    }

    private static boolean sameDimension(Object screen) throws ReflectiveOperationException {
        Object processor = field(screen,"mapProcessor");
        Object map = processor == null ? null : call(processor,"getMapWorld");
        Object key = map == null ? null : call(map,"getCurrentDimensionId");
        String dimension = ClassicEditor.CLIENT.dimension();
        if (key instanceof Number) return ClassicAreas.dimension(((Number)key).intValue()).equals(dimension);
        return key != null && key.toString().endsWith(" / " + dimension + "]");
    }

    /** 第一击保留地图原有菜单，第二次在同一窗口像素位置松开右键后才打开命中的域名。 */
    public static List<String> release(Object screen,int button,double pixelX,double pixelY) {
        if (button != 1 || !isWorldMap(screen) || !ClassicClientSettings.get().isXaeroWorldMapOverlayEnabled()) {
            lastMap = null;
            return Collections.emptyList();
        }
        long now = System.nanoTime();
        String dimension = ClassicEditor.CLIENT.dimension();
        boolean twice = screen == lastMap && dimension != null && dimension.equals(lastDimension)
                && now - lastRelease <= 400_000_000L && Math.abs(pixelX-lastX) <= 6 && Math.abs(pixelY-lastY) <= 6;
        lastMap = null;
        try {
            if (!sameDimension(screen)) return Collections.emptyList();
            // 使用地图计算完平移、缩放和维度转换的指针位置，菜单覆盖地图时也可查询。
            double x = number(field(screen,"mouseBlockPosX")) + .5;
            double z = number(field(screen,"mouseBlockPosZ")) + .5;
            List<String> hits = new ArrayList<>();
            for (JsonObject area : ClassicEditor.CLIENT.areas()) {
                if (ClassicEditor.hit(area,x,z)) hits.add(area.get("name").getAsString());
            }
            if (hits.isEmpty()) return hits;
            if (twice) {
                call(screen,"closeRightClick");
                return hits;
            }
            lastMap = screen;
            lastDimension = dimension;
            lastX = pixelX;
            lastY = pixelY;
            lastRelease = now;
        } catch (ReflectiveOperationException | LinkageError failure) {
            LOG.fine("Xaero map click: " + failure);
        }
        return Collections.emptyList();
    }

    public static void minimap(int width, int height, int guiScale, double cameraX, double cameraZ,
                               float yaw, float partialTicks) {
        if (skipMini || guiScale < 1 || !ClassicClientSettings.get().isXaeroMinimapOverlayEnabled()
                || ClassicEditor.CLIENT.areas().isEmpty()) return;
        try {
            Object session = call(type("xaero.common.XaeroMinimapSession"), "getCurrentSession");
            if (session == null) return;
            Object processor = call(session, "getMinimapProcessor");
            if (processor == null) return;
            Object mod = field(processor, "modMain");
            Object settings = call(mod, "getSettings");
            if (settings == null) return;
            if (!(Boolean)call(settings, "getMinimap")) return;
            if (modular == null) {
                try {
                    type("xaero.hud.minimap.module.MinimapSession");
                    modular = true;
                } catch (ClassNotFoundException legacy) {
                    modular = false;
                }
                try {
                    settings.getClass().getMethod("getMinimapScale", double.class);
                    oldScale = true;
                } catch (NoSuchMethodException ignored) {
                    oldScale = false;
                }
            }
            double scale = number(oldScale ? call(settings, "getMinimapScale", (double)guiScale)
                    : call(settings, "getMinimapScale")) / guiScale;
            int size = ((Number)(oldScale ? call(processor, "getMinimapSize", (double)guiScale)
                    : call(processor, "getMinimapSize"))).intValue();
            int shape;
            double x, y;
            boolean north, centered;
            if (modular) {
                Object mapSession = call(processor, "getSession");
                if (mapSession == null || !(Boolean)call(mapSession, "isActive")
                        || (Boolean)call(processor, "getNoMinimapMessageReceived")) return;
                x = number(call(mapSession, "getEffectiveX", width, (double)guiScale));
                y = number(call(mapSession, "getEffectiveY", height, (double)guiScale));
                Object config = call(call(mod, "getHudConfigs"), "getClientConfigManager");
                Class<?> options = type("xaero.hud.minimap.common.config.option.MinimapProfiledConfigOptions");
                shape = ((Number)call(config,"getEffective",field(options,"SHAPE"))).intValue();
                centered = (Boolean)call(config,"getEffective",field(options,"CENTERED_ENLARGED"));
                north = (Boolean)call(type("xaero.hud.minimap.config.util.MinimapConfigClientUtils"),
                        "getEffectiveNorthLocked", size / 2, shape);
            } else {
                Object hud = field(processor, "minimapInterface");
                x = number(call(hud, "getX"));
                y = number(call(hud, "getY"));
                shape = ((Number)field(settings, "minimapShape")).intValue();
                centered = (Boolean)field(settings, "centeredEnlarged");
                north = (Boolean)call(settings, "getLockNorth", size / 2, shape);
            }
            double radius = size * scale / 4;
            double cx = x + 9 * scale + radius, cy = y + 9 * scale + radius;
            if (centered && (Boolean)call(processor, "isEnlargedMap")) {
                cx = width * 0.5;
                cy = height * 0.5;
            }
            XaeroPolygons.draw(cameraX, cameraZ, cx, cy,
                    number(call(processor,"getMinimapZoom")) * scale / 2,
                    north ? 0 : Math.toRadians(180 - yaw), radius, radius, shape == 1);
        } catch (ClassNotFoundException absent) {
            skipMini = true;
        } catch (ReflectiveOperationException | LinkageError failure) {
            skipMini = true;
            LOG.warning("Xaero minimap API: " + failure);
        }
    }
}
