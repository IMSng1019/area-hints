package areahint.shrinkarea;

import areahint.data.AreaData.Vertex;
import areahint.file.JsonHelper;
import areahint.vizedit.geometry.VizEditGeometry;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.awt.geom.Area;
import java.io.IOException;
import java.util.List;

/** 在当前维度按直属下级的真实轮廓修正收缩结果，保存和审批使用同一套规则。 */
public final class ShrinkAreaBoundary {
    private static final Gson GSON = new Gson();
    public static final String CHILD_OUTSIDE = "shrinkarea.error.child_outside";

    private ShrinkAreaBoundary() { }

    public static final class DetachedChildException extends IOException {
        private final String childName;

        private DetachedChildException(String childName) {
            super(CHILD_OUTSIDE);
            this.childName = childName;
        }

        public String childName() { return childName; }
    }

    public static void fit(JsonObject parent, JsonArray retained, JsonArray dimension, boolean requireReviewedShape)
            throws IOException {
        List<Vertex> vertices = JsonHelper.readVertices(retained);
        VizEditGeometry.Validation input = VizEditGeometry.validate(vertices);
        if (!input.valid()) throw new VizEditGeometry.GeometryException(input.errorKey());
        fit(parent, VizEditGeometry.fromVertices(vertices), vertices, dimension, requireReviewedShape);
    }

    /** 经典版直接扣除整块笔画，先贴合下级，再检查最终结果能否存为一个多边形。 */
    static void fit(JsonObject parent, Area candidate, List<Vertex> originalOrder, JsonArray dimension,
                    boolean requireReviewedShape) throws IOException {
        String name = parent.get("name").getAsString();
        int level = parent.get("level").getAsInt();
        Area fitted = new Area(candidate);
        for (JsonElement entry : dimension) {
            JsonObject child = entry.getAsJsonObject();
            JsonElement base = child.get("base-name");
            if (base == null || base.isJsonNull() || !name.equals(base.getAsString())
                    || child.get("level").getAsInt() - 1 != level) continue;
            Area childShape = VizEditGeometry.fromVertices(JsonHelper.readVertices(child.getAsJsonArray("vertices")));
            // 每个下级都与原候选求交，先前补回的地块不能把完全分离的下级接进来。
            Area overlap = new Area(childShape);
            overlap.intersect(candidate);
            if (overlap.isEmpty()) throw new DetachedChildException(child.get("name").getAsString());
            if (!overlap.equals(childShape)) fitted.add(childShape);
        }
        boolean adjusted = !fitted.equals(candidate);
        // 仅在贴合下级时填满外环围住的空隙，保留其余确实可以收缩的部分。
        if (adjusted) fitted = VizEditGeometry.fillNewlyEnclosed(new Area(), fitted);
        List<Vertex> vertices = adjusted || originalOrder == null ? VizEditGeometry.toVertices(fitted) : originalOrder;
        if (requireReviewedShape && !fitted.equals(VizEditGeometry.fromVertices(JsonHelper.readVertices(parent.getAsJsonArray("vertices"))))) {
            throw new VizEditGeometry.GeometryException("approval.error.conflict");
        }
        // 全部下级通过后才同时更新两组顶点，其余原始 JSON 字段原样保存。
        parent.add("vertices", GSON.toJsonTree(vertices));
        parent.add("second-vertices", GSON.toJsonTree(VizEditGeometry.bounds(vertices)));
    }
}
