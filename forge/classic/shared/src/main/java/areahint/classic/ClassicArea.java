package areahint.classic;

import areahint.classic.ClassicPenPath.Vertex;
import areahint.util.ColorUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** 兼容旧版 Gson 的只读几何数据，加载时缓存边界和顶点平均中心。 */
final class ClassicArea {
    final String name;
    final String displayName;
    final String coloredName;
    final String subtitle;
    final String parent;
    final int level;
    private final List<Vertex> vertices;
    private final double bottom;
    private final double top;
    private double west = Double.POSITIVE_INFINITY, east = Double.NEGATIVE_INFINITY;
    private double north = Double.POSITIVE_INFINITY, south = Double.NEGATIVE_INFINITY;
    private double centerX, centerZ;

    static List<Vertex> readVertices(JsonArray points) throws IOException {
        if (points == null) throw ClassicChanges.error("geometry_vertices");
        List<Vertex> result = new ArrayList<>(points.size());
        try {
            for (JsonElement point : points) {
                if (point.isJsonArray()) {
                    JsonArray pair = point.getAsJsonArray();
                    result.add(new Vertex(pair.get(0).getAsDouble(), pair.get(1).getAsDouble()));
                } else {
                    JsonObject coord = point.getAsJsonObject();
                    result.add(new Vertex(coord.get("x").getAsDouble(), coord.get("z").getAsDouble()));
                }
            }
        } catch (RuntimeException invalid) {
            throw new IOException("vizedit.error.geometry_coordinates", invalid);
        }
        return result;
    }

    ClassicArea(JsonObject data) {
        name = string(data, "name");
        if (name == null) throw new IllegalArgumentException("name");
        String surface = string(data, "surfacename");
        displayName = surface == null ? name : surface;
        coloredName = colored(displayName, string(data, "color"));
        subtitle = colored(string(data, "subtitle"), string(data, "subtitlecolor"));
        parent = string(data, "base-name");
        level = data.get("level").getAsBigDecimal().intValueExact();
        if (level < 1) throw new IllegalArgumentException("level");
        JsonObject altitude = data.has("altitude") && !data.get("altitude").isJsonNull()
                ? data.getAsJsonObject("altitude") : new JsonObject();
        bottom = limit(altitude, "min", Double.NEGATIVE_INFINITY);
        top = limit(altitude, "max", Double.POSITIVE_INFINITY);
        if (bottom > top) throw new IllegalArgumentException("altitude");

        JsonArray polygon = data.getAsJsonArray("vertices");
        if (polygon.size() < 3) throw new IllegalArgumentException("vertices");
        vertices = new ArrayList<>(polygon.size());
        for (int i = 0; i < polygon.size(); i++) {
            JsonObject vertex = polygon.get(i).getAsJsonObject();
            double x = number(vertex, "x");
            double z = number(vertex, "z");
            vertices.add(new Vertex(x, z));
            centerX += x;
            centerZ += z;
            west = Math.min(west, x);
            east = Math.max(east, x);
            north = Math.min(north, z);
            south = Math.max(south, z);
        }
        centerX /= polygon.size();
        centerZ /= polygon.size();
    }

    private static double number(JsonObject object, String key) {
        double n = object.get(key).getAsDouble();
        if (!Double.isFinite(n)) throw new IllegalArgumentException(key);
        return n;
    }

    private static double limit(JsonObject altitude, String key, double fallback) {
        return altitude.has(key) && !altitude.get(key).isJsonNull() ? number(altitude, key) : fallback;
    }

    static String string(JsonObject data, String key) {
        JsonElement value = data.get(key);
        if (value == null || value.isJsonNull()) return null;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException(key);
        String text = value.getAsString();
        return text.trim().isEmpty() ? null : text;
    }

    // 按原版 §0～§f 排列，保留自定义色与多个色号距离相同时的旧版选择顺序。
    private static final int[] PALETTE = new int[16];
    static {
        for (ColorUtil.Preset preset : ColorUtil.PRESETS) {
            if (preset.rgb() >= 0) PALETTE[Character.digit(preset.code().charAt(1),16)] = preset.rgb();
        }
    }

    static String colored(String text, String color) {
        if (text == null || color == null || !color.matches("#[0-9a-fA-F]{6}")) return text;
        int rgb = Integer.parseInt(color.substring(1), 16);
        int closest = 0;
        int minimum = Integer.MAX_VALUE;
        for (int i = 0; i < PALETTE.length; i++) {
            int r = (rgb >> 16) - (PALETTE[i] >> 16);
            int g = ((rgb >> 8) & 255) - ((PALETTE[i] >> 8) & 255);
            int b = (rgb & 255) - (PALETTE[i] & 255);
            int distance = r * r + g * g + b * b;
            if (distance < minimum) {
                closest = i;
                minimum = distance;
            }
        }
        return "§" + Character.forDigit(closest, 16) + text + "§r";
    }

    boolean contains(double x, double y, double z) {
        if (y < bottom || y > top || x < west || x > east || z < north || z > south) return false;
        // 与客户端 RayCasting 相同，水平射线只计算右侧交点，水平边跳过。
        boolean inside = false;
        for (int i = 0, j = vertices.size() - 1; i < vertices.size(); j = i++) {
            Vertex a = vertices.get(j);
            Vertex b = vertices.get(i);
            if ((b.z > z) != (a.z > z)
                    && x < a.x + (z - a.z) * (b.x - a.x) / (b.z - a.z)) inside = !inside;
        }
        return inside;
    }

    boolean coversSpawn(double x, double y, double z) {
        return overlapsBounds(x, z, x, z)
                && PolygonPrism.contains(vertices, bottom, top, x, y, z);
    }

    boolean intersectsMovement(double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
        return overlapsBounds(Math.min(fromX, toX), Math.min(fromZ, toZ), Math.max(fromX, toX), Math.max(fromZ, toZ))
                && PolygonPrism.intersects(vertices, bottom, top, fromX, fromY, fromZ, toX, toY, toZ);
    }

    boolean overlapsBounds(double minX, double minZ, double maxX, double maxZ) {
        return maxX >= west && minX <= east && maxZ >= north && minZ <= south;
    }

    double distanceSquared(double x, double z) {
        double dx = x - centerX;
        double dz = z - centerZ;
        return dx * dx + dz * dz;
    }

    JsonArray bounds() {
        JsonArray bounds = new JsonArray();
        bounds.add(vertex(west, south));
        bounds.add(vertex(east, south));
        bounds.add(vertex(east, north));
        bounds.add(vertex(west, north));
        return bounds;
    }

    private static JsonObject vertex(double x, double z) {
        JsonObject vertex = new JsonObject();
        vertex.addProperty("x", x);
        // 旧域名文件把二级顶点的纵向坐标记作 y，主版的 Vertex 反序列化器读取 z。
        vertex.addProperty("y", z);
        vertex.addProperty("z", z);
        return vertex;
    }
}
