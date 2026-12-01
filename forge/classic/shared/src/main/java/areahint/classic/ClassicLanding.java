package areahint.classic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.concurrent.ThreadLocalRandom;

/** 先按多边形排除柱，再检查顶面、脚部与头部；两个加载器代际只需提供方块查询。 */
public final class ClassicLanding {
    public interface Column {
        int top(int x, int z);
        boolean safe(int x, int y, int z);
    }

    public static double[] find(JsonObject area, boolean random, Column world) {
        if (area == null) return null;
        JsonArray vertices = area.getAsJsonArray("vertices");
        if (vertices == null || vertices.size() < 3) return null;
        int west = 30_000_000, east = -30_000_000, north = west, south = east;
        double sx = 0, sz = 0;
        for (JsonElement vertex : vertices) {
            JsonObject point = vertex.getAsJsonObject();
            double x = point.get("x").getAsDouble(), z = point.get("z").getAsDouble();
            if (!Double.isFinite(x) || !Double.isFinite(z) || Math.abs(x) > 30_000_000 || Math.abs(z) > 30_000_000) return null;
            west = Math.min(west, (int)Math.floor(x));
            east = Math.max(east, (int)Math.floor(x));
            north = Math.min(north, (int)Math.floor(z));
            south = Math.max(south, (int)Math.floor(z));
            sx += x;
            sz += z;
        }
        int floor = 1, ceiling = 254;
        JsonElement range = area.get("altitude");
        if (range != null && range.isJsonObject()) {
            JsonObject altitude = range.getAsJsonObject();
            if (altitude.has("min") && !altitude.get("min").isJsonNull())
                floor = Math.max(floor, (int)Math.ceil(altitude.get("min").getAsDouble()));
            if (altitude.has("max") && !altitude.get("max").isJsonNull())
                ceiling = Math.min(ceiling, (int)Math.floor(altitude.get("max").getAsDouble()));
        }
        if (floor > ceiling) return null;
        int cx = (int)Math.floor(sx / vertices.size()), cz = (int)Math.floor(sz / vertices.size());
        if (!random) {
            int radius = Math.max(Math.max(cx-west, east-cx), Math.max(cz-north, south-cz));
            // 方形螺旋从平均中心向外查找，限制单次服务端指令占用的区块查询量。
            for (int r = 0; r <= Math.min(radius, 32); r++) {
                for (int z = Math.max(north, cz-r); z <= Math.min(south, cz+r); z++) {
                    for (int x = Math.max(west, cx-r); x <= Math.min(east, cx+r); x++) {
                        if (Math.abs(cx-x) != r && Math.abs(cz-z) != r) continue;
                        double[] landing = scan(area, world, x, z, floor, ceiling);
                        if (landing != null) return landing;
                    }
                }
            }
            if (radius <= 32) return null;
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < 2048; i++) {
            double[] landing = scan(area, world, rng.nextInt(west, east+1), rng.nextInt(north, south+1), floor, ceiling);
            if (landing != null) return landing;
        }
        return null;
    }

    private static double[] scan(JsonObject area, Column column, int x, int z, int floor, int ceiling) {
        if (!ClassicEditor.hit(area, x + 0.5, z + 0.5)) return null;
        for (int y = Math.min(ceiling, column.top(x, z)); y >= floor; y--) {
            if (column.safe(x, y, z)) return new double[]{x + 0.5, y, z + 0.5};
        }
        return null;
    }
}
