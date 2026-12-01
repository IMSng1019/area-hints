package areahint.classic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.geom.Line2D;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;

/** 可视化编辑保存前检查单个简单多边形，拒绝退化、自交或越出世界坐标范围的草稿。 */
final class ClassicPolygon {
    private static final class Edge {
        final int index;
        final double x, z, endX, endZ, minX, maxX, minZ, maxZ;

        Edge(int index, double x, double z, double endX, double endZ) {
            this.index = index;
            this.x = x; this.z = z;
            this.endX = endX; this.endZ = endZ;
            minX = Math.min(x,endX); maxX = Math.max(x,endX);
            minZ = Math.min(z,endZ); maxZ = Math.max(z,endZ);
        }
    }

    static void validate(JsonArray vertices) throws IOException {
        if (vertices == null || vertices.size() < 3) throw ClassicChanges.error("geometry_vertices");
        int size = vertices.size();
        Edge[] edges = new Edge[size];
        for (int i = 0; i < size; i++) {
            JsonObject a = vertices.get(i).getAsJsonObject();
            JsonObject b = vertices.get((i+1)%size).getAsJsonObject();
            edges[i] = new Edge(i,coord(a,"x"),coord(a,"z"),coord(b,"x"),coord(b,"z"));
        }
        for (int i = 0; i < size; i++) {
            Edge a = edges[i], b = edges[(i+1)%size];
            double dx = a.endX-a.x, dz = a.endZ-a.z;
            double dx2 = b.endX-b.x, dz2 = b.endZ-b.z;
            if (dx == 0 && dz == 0 || dx*dz2 == dz*dx2 && dx*dx2+dz*dz2 < 0)
                throw ClassicChanges.error("geometry_self_intersection");
        }
        Arrays.sort(edges, Comparator.comparingDouble(e -> e.minX));
        for (int i = 0; i < size; i++) {
            Edge a = edges[i];
            for (int j = i+1; j < size && edges[j].minX <= a.maxX; j++) {
                Edge b = edges[j];
                int gap = Math.abs(a.index-b.index);
                if (gap == 1 || gap == size-1 || b.maxZ < a.minZ || b.minZ > a.maxZ) continue;
                if (Line2D.linesIntersect(a.x,a.z,a.endX,a.endZ,b.x,b.z,b.endX,b.endZ))
                    throw ClassicChanges.error("geometry_self_intersection");
            }
        }
    }

    private static double coord(JsonObject vertex, String key) throws IOException {
        JsonElement value = vertex.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw ClassicChanges.error("geometry_coordinates");
        double n = value.getAsDouble();
        if (!Double.isFinite(n) || Math.abs(n) > 30000000) throw ClassicChanges.error("geometry_coordinates");
        return n;
    }
}
