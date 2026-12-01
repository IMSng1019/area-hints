package areahint.classic;

import com.flowpowered.math.vector.Vector2d;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.bluecolored.bluemap.api.BlueMapAPI;
import de.bluecolored.bluemap.api.BlueMapMap;
import de.bluecolored.bluemap.api.BlueMapWorld;
import de.bluecolored.bluemap.api.markers.ExtrudeMarker;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import de.bluecolored.bluemap.api.math.Color;
import de.bluecolored.bluemap.api.math.Shape;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** 1.14/1.16 的 BlueMap API 2.x；所有地图修改均在 Forge 服务端 tick 上完成。 */
public final class ClassicBlueMap implements ClassicIntegrations.MapBridge {
    private static final String SET = "areas-hint-domains";
    // BlueMap 3 每次枚举都创建新的地图包装器，底层 marker 注册表在同一张地图的生命周期内保持稳定。
    private final Map<Map<String, MarkerSet>, MarkerSet> installed = new IdentityHashMap<>();
    private final List<Animated> animated = new ArrayList<>();
    private BlueMapAPI active;
    private long nextPoll, nextColor;
    private boolean dirty = true;

    @Override
    public void tick(ClassicAreas areas, File root, boolean changed) {
        dirty |= changed;
        long now = System.currentTimeMillis();
        if (dirty || now >= nextPoll) {
            BlueMapAPI api = BlueMapAPI.getInstance().orElse(null);
            if (active != api) {
                close();
                active = api;
                dirty = true;
            }
            nextPoll = now + 1000;
            if (api != null && (dirty || mapsChanged(api, root.toPath()))) sync(api, areas, root.toPath());
            dirty = false;
        }
        if (now >= nextColor) {
            for (Animated marker : animated) marker.update(now);
            nextColor = now + 150;
        }
    }

    private boolean mapsChanged(BlueMapAPI api, Path root) {
        int count = 0;
        for (BlueMapWorld world : api.getWorlds()) {
            if (dimension(root, world.getSaveFolder()) == null) continue;
            for (BlueMapMap map : world.getMaps()) {
                count++;
                Map<String, MarkerSet> sets = map.getMarkerSets();
                if (!installed.containsKey(sets) || sets.get(SET) != installed.get(sets)) return true;
            }
        }
        return count != installed.size();
    }

    private void sync(BlueMapAPI api, ClassicAreas areas, Path root) {
        Map<Map<String, MarkerSet>, MarkerSet> next = new IdentityHashMap<>();
        Map<String, MarkerSet> dimensions = new HashMap<>();
        animated.clear();
        for (BlueMapWorld world : api.getWorlds()) {
            String id = dimension(root, world.getSaveFolder());
            if (id == null) continue;
            MarkerSet markers = dimensions.get(id);
            if (markers == null) {
                markers = markers(areas.snapshot(id), id);
                dimensions.put(id, markers);
            }
            for (BlueMapMap map : world.getMaps()) {
                Map<String, MarkerSet> sets = map.getMarkerSets();
                next.put(sets, markers);
                sets.put(SET, markers);
            }
        }
        for (Map.Entry<Map<String, MarkerSet>, MarkerSet> old : installed.entrySet()) {
            if (!next.containsKey(old.getKey())) old.getKey().remove(SET, old.getValue());
        }
        installed.clear();
        installed.putAll(next);
    }

    static String dimension(Path rootPath, Path folder) {
        Path root = rootPath.toAbsolutePath().normalize();
        Path dir = folder.toAbsolutePath().normalize();
        if (!dir.startsWith(root)) return null;
        if (root.equals(dir)) return "minecraft:overworld";
        String relative = root.relativize(dir).toString().replace(File.separatorChar, '/');
        if ("DIM-1".equals(relative)) return "minecraft:the_nether";
        if ("DIM1".equals(relative)) return "minecraft:the_end";
        if (relative.startsWith("dimensions/")) {
            String[] parts = relative.split("/", 3);
            if (parts.length == 3) return parts[1] + ":" + parts[2];
        }
        return null;
    }

    MarkerSet markers(String json, String dimension) {
        MarkerSet set = new MarkerSet("Areas Hint - " + dimension, true, false);
        for (JsonElement element : new JsonParser().parse(json).getAsJsonArray()) {
            try {
                JsonObject data = element.getAsJsonObject();
                String name = data.get("name").getAsString();
                String surface = ClassicArea.string(data, "surfacename");
                String label = escape(surface == null ? name : surface);
                JsonArray vertices = data.getAsJsonArray("vertices");
                List<Vector2d> points = new ArrayList<>(vertices.size());
                for (JsonElement vertex : vertices) {
                    JsonObject point = vertex.getAsJsonObject();
                    points.add(new Vector2d(point.get("x").getAsDouble(), point.get("z").getAsDouble()));
                }
                if (points.size() > 1 && points.get(0).equals(points.get(points.size()-1))) points.remove(points.size()-1);
                if (points.size() < 3) continue;
                JsonObject limits = data.has("altitude") && data.get("altitude").isJsonObject()
                        ? data.getAsJsonObject("altitude") : new JsonObject();
                float min = height(limits, "min", 0), max = height(limits, "max", 256);
                if (max <= min) {
                    min = Math.min(min, 255);
                    max = min + 1;
                }
                ExtrudeMarker marker = new ExtrudeMarker(label, new Shape(points), min, max);
                int level = data.get("level").getAsInt();
                marker.setLineWidth(level <= 1 ? 3 : 2);
                float alpha = level <= 1 ? 0.10f : level == 2 ? 0.15f : 0.20f;
                String color = ClassicArea.string(data, "color");
                if (color != null && color.matches("FLASH_(BW|RAINBOW)_(ALL|CHAR)")) {
                    Animated state = new Animated(marker, color, name, alpha);
                    state.update(System.currentTimeMillis());
                    animated.add(state);
                } else {
                    int rgb = color != null && color.matches("#?[a-fA-F0-9]{6}")
                            ? Integer.parseInt(color.replace("#", ""), 16) : 0xffffff;
                    marker.setColors(new Color(rgb), new Color(rgb, alpha));
                }
                marker.setDetail("<strong>" + escape(name) + "</strong><br>" + escape(dimension) + " · Y " + min + " – " + max);
                set.getMarkers().put(name, marker);
            } catch (RuntimeException badArea) {
                ClassicIntegrations.LOG.warning("BlueMap marker (" + dimension + "): " + badArea.getMessage());
            }
        }
        return set;
    }

    private static float height(JsonObject limits, String key, float fallback) {
        JsonElement value = limits.get(key);
        return value == null || value.isJsonNull() ? fallback : Math.max(0, Math.min(256, value.getAsFloat()));
    }

    private static String escape(String text) {
        return text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;");
    }

    @Override
    public void close() {
        installed.forEach((sets, markers) -> sets.remove(SET, markers));
        installed.clear();
        animated.clear();
        active = null;
    }

    /** 与主线的来回渐变周期一致；单字模式用域名作为稳定相位。 */
    private static final class Animated {
        private static final int[] BW = {0, 0x555555, 0xaaaaaa, 0xffffff};
        private static final int[] RAINBOW = {0xff5555,0xffaa00,0xffff55,0x55ff55,0x55ffff,0x5555ff,0xaa00aa,0xff55ff};
        final ExtrudeMarker marker;
        final int[] palette;
        final long cycle, offset;
        final float alpha;
        Animated(ExtrudeMarker marker, String mode, String key, float alpha) {
            this.marker = marker;
            this.alpha = alpha;
            palette = mode.startsWith("FLASH_BW") ? BW : RAINBOW;
            cycle = palette == BW ? 2000 : 3000;
            offset = mode.endsWith("_CHAR") ? Math.floorMod((long)key.hashCode(), 2 * cycle) : 0;
        }
        void update(long now) {
            long phase = Math.floorMod(now + offset, 2 * cycle);
            double t = (double)Math.min(phase, 2 * cycle - phase) / cycle * (palette.length - 1);
            int index = Math.min((int)t, palette.length - 2);
            int a = palette[index], b = palette[index+1], rgb = 0;
            for (int shift = 0; shift <= 16; shift += 8) {
                int start = a >> shift & 255;
                rgb |= (int)(start + ((b >> shift & 255) - start) * (t - index)) << shift;
            }
            marker.setColors(new Color(rgb), new Color(rgb, alpha));
        }
    }
}
