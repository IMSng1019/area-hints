package areahint.shrinkarea;

import areahint.file.JsonHelper;
import areahint.vizedit.geometry.VizEditGeometry;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.awt.geom.Area;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ShrinkAreaBoundaryTest {
    @Test void fitsOnlyDirectChildrenAndRebuildsBoundsFromTheirActualOutline() throws Exception {
        JsonObject parent = area("城", 1, null, box(0, 0, 20, 20));
        parent.addProperty("custom-field", "原样保存");
        JsonArray kept = box(0, 0, 10, 10);
        JsonObject dock = area("码头", 2, "城", points(8, 2, 13.375, 2, 12, 4, 9, 4));
        JsonObject park = area("公园", 2, "城", box(2, 9, 4, 14));
        JsonObject inner = area("已包含", 2, "城", box(0, 5, 2, 7));
        JsonObject other = area("异支", 2, "别城", box(16, 0, 17, 2));
        JsonObject descendant = area("站台", 3, "码头", box(11, 2, 12, 3));
        JsonArray current = document(parent.deepCopy(), dock, park, inner, other, descendant);
        JsonArray before = current.deepCopy();
        Area expected = shape(kept);
        expected.add(shape(dock.getAsJsonArray("vertices")));
        expected.add(shape(park.getAsJsonArray("vertices")));

        ShrinkAreaBoundary.fit(parent, kept, current, false);

        assertTrue(expected.equals(shape(parent.getAsJsonArray("vertices"))));
        assertEquals(boxBounds(0, 0, 13.375, 14), parent.get("second-vertices"));
        assertEquals("原样保存", parent.get("custom-field").getAsString());
        assertEquals(before, current);
    }

    @Test void rejectsEdgePointAndDisjointChildrenEvenWhenAnEarlierChildWouldBridgeTheGap() {
        for (JsonArray excluded : List.of(box(10, 1, 12, 3), box(10, 10, 12, 12), box(11, 1, 12, 3))) {
            JsonObject parent = area("城", 1, null, box(0, 0, 20, 20));
            JsonObject before = parent.deepCopy();
            JsonObject bridge = area("横跨边界", 2, "城", box(8, 0, 15, 15));
            JsonObject gate = area("城门", 2, "城", excluded);
            var error = assertThrows(ShrinkAreaBoundary.DetachedChildException.class,
                () -> ShrinkAreaBoundary.fit(parent, box(0, 0, 10, 10), document(bridge, gate), false));
            assertEquals("城门", error.childName());
            assertEquals(before, parent);
        }
    }

    @Test void acceptsThinPositiveOverlapAndFillsAnEnclosedPocketWithoutRounding() throws Exception {
        JsonObject parent = area("城", 1, null, box(0, 0, 20, 20));
        JsonArray kept = box(0, 0, 10, 10);
        JsonObject arch = area("拱廊", 2, "城", points(9.99999, 2, 15, 2, 15, 8, 9.99999, 8,
            9.99999, 7, 14, 7, 14, 3, 9.99999, 3));
        ShrinkAreaBoundary.fit(parent, kept, document(arch), false);
        Area result = shape(parent.getAsJsonArray("vertices"));
        assertTrue(result.contains(12, 5));
        assertFalse(result.contains(12, 1));
        assertEquals(130, VizEditGeometry.measure(result), 1.e-9);
    }

    @Test void unchangedOutlineKeepsItsVertexOrderAndHistoricalCoordinatesAreReadable() throws Exception {
        JsonObject parent = area("城", 1, null, box(0, 0, 20, 20));
        JsonArray kept = points(10, 10, 0, 10, 0, 0, 10, 0);
        JsonObject child = area("园", 2, "城", JsonParser.parseString("[[0,4],[2,4],[2,6],[0,6]]").getAsJsonArray());
        ShrinkAreaBoundary.fit(parent, kept, document(child), false);
        assertEquals(kept, parent.get("vertices"));
    }

    private static Area shape(JsonArray vertices) {
        return VizEditGeometry.fromVertices(JsonHelper.readVertices(vertices));
    }

    private static JsonObject area(String name, int level, String base, JsonArray vertices) {
        JsonObject area = new JsonObject();
        area.addProperty("name", name);
        area.addProperty("level", level);
        area.addProperty("base-name", base);
        area.add("vertices", vertices);
        return area;
    }

    private static JsonArray document(JsonObject... areas) {
        JsonArray result = new JsonArray();
        for (JsonObject area : areas) result.add(area);
        return result;
    }

    private static JsonArray box(double x, double z, double right, double top) {
        return points(x, z, right, z, right, top, x, top);
    }

    private static JsonArray boxBounds(double x, double z, double right, double top) {
        return points(x, top, right, top, right, z, x, z);
    }

    private static JsonArray points(double... coords) {
        JsonArray points = new JsonArray();
        for (int i = 0; i < coords.length; i += 2) {
            JsonObject p = new JsonObject();
            p.addProperty("x", coords[i]);
            p.addProperty("z", coords[i + 1]);
            points.add(p);
        }
        return points;
    }
}
