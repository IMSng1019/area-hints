package areahint.easyadd;

import areahint.data.AreaData;
import areahint.data.AreaData.Vertex;
import areahint.vizedit.geometry.VizEditGeometry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EasyAddBoundaryTest {
    @Test
    void clipsConcaveParentAndPeersFromEitherParentInTheSameDimension() {
        var parent = area("上级", 1, null, List.of(new Vertex(0, 0), new Vertex(14, 0),
            new Vertex(14, 8), new Vertex(9, 8), new Vertex(9, 4), new Vertex(5, 4),
            new Vertex(5, 8), new Vertex(0, 8)));
        var west = area("西", 2, "另一上级", rectangle(-4, -1, 2.25, 10));
        west.setAltitude(new AreaData.AltitudeData(240.0, 200.0));
        var east = area("东", 2, "上级", rectangle(12.75, -1, 18, 10));
        var otherLevel = area("三级", 3, "西", rectangle(0, 0, 20, 20));
        var draft = area("新域名", 2, "上级", rectangle(-5, 2, 19, 7));
        draft.setAltitude(new AreaData.AltitudeData(100.0, 50.0));
        draft.computeCache();

        EasyAddSubmission.fit(draft, draft.getVertices(), List.of(west, otherLevel, east, parent), false);

        var result = VizEditGeometry.fromVertices(draft.getVertices());
        assertEquals((12.75 - 2.25) * 5 - 4 * 3, VizEditGeometry.measure(result), 1e-10);
        assertTrue(result.contains(3, 6));
        assertFalse(result.contains(7, 6));
        assertFalse(result.contains(1, 3));
        assertFalse(result.contains(13, 3));
        assertEquals(2.25, draft.getCachedMinX());
        assertEquals(12.75, draft.getCachedMaxX());
        assertTrue(VizEditGeometry.fromVertices(draft.getSecondVertices()).equals(
            VizEditGeometry.fromVertices(rectangle(2.25, 2, 12.75, 7))));
        assertEquals(50.0, draft.getAltitude().getMin());
        assertEquals(-4.0, west.getVertices().get(0).getX());
    }

    @Test
    void keepsFractionalIntersectionsAlongAnExistingSlopingEdge() {
        var peer = area("斜边", 1, null, List.of(new Vertex(2.1234, -2), new Vertex(8.1234, 10),
            new Vertex(16, 10), new Vertex(16, -2)));
        var points = EasyAddBoundary.fit(rectangle(0, 0, 12, 8), 1, null, List.of(peer));

        assertEquals(4, points.size());
        assertTrue(containsPoint(points, 3.1234, 0));
        assertTrue(containsPoint(points, 7.1234, 8));
        var repeated = EasyAddBoundary.fit(points, 1, null, List.of(peer));
        assertTrue(containsPoint(repeated, 3.1234, 0));
        assertTrue(containsPoint(repeated, 7.1234, 8));
    }

    @Test
    void keepsAThinWedgeBetweenASlopingParentAndAPeer() {
        var parent = area("上级", 1, null, List.of(new Vertex(0, 0), new Vertex(10, 0), new Vertex(0, 10)));
        var peer = area("邻域", 2, "上级", rectangle(-2, -2, 9.963, 8));
        var current = List.of(parent, peer);
        var result = EasyAddBoundary.fit(rectangle(8, -1, 12, 3), 2, "上级", current);

        assertEquals(3, result.size());
        assertTrue(containsPoint(result, 9.963, 0.037));
        assertEquals(0.037 * 0.037 / 2, VizEditGeometry.measure(VizEditGeometry.fromVertices(result)), 1e-12);

        var outside = assertThrows(VizEditGeometry.GeometryException.class,
            () -> EasyAddBoundary.fit(rectangle(10, -1, 12, 2), 2, "上级", current));
        assertEquals("easyadd.record.empty", outside.errorKey());
    }

    @Test
    void touchingOnlyAtAnEdgeOrACornerPreservesTheWholeRecording() {
        var points = rectangle(0, 0, 5, 5);
        var touchesEdge = area("共边", 1, null, rectangle(5, 0, 12, 5));
        var touchesPoint = area("共点", 1, null, rectangle(-2, -2, 0, 0));
        var result = EasyAddBoundary.fit(points, 1, null, List.of(touchesEdge, touchesPoint));
        for (int i = 0; i < points.size(); i++) {
            assertEquals(points.get(i).getX(), result.get(i).getX());
            assertEquals(points.get(i).getZ(), result.get(i).getZ());
        }
    }

    @Test
    void reportsAHoleASplitOrAnEmptyResultAndPreservesAllOriginalPoints() {
        assertRejected("holes", rectangle(2, 2, 3, 3));
        assertRejected("disconnected", rectangle(2, -1, 3, 12));
        assertRejected("empty", rectangle(-1, -1, 12, 12));
    }

    @Test
    void requiresTheSelectedParentForAChildAndRejectsSelfCrossingRecordings() {
        var child = rectangle(0, 0, 10, 10);
        var wrongLevel = area("上级", 3, null, child);
        var missing = assertThrows(VizEditGeometry.GeometryException.class,
            () -> EasyAddBoundary.fit(child, 2, "上级", List.of(wrongLevel)));
        assertEquals("vizedit.error.parent", missing.errorKey());
        var crossed = List.of(new Vertex(0, 0), new Vertex(4, 4), new Vertex(0, 4), new Vertex(4, 0));
        var invalid = assertThrows(VizEditGeometry.GeometryException.class,
            () -> EasyAddBoundary.fit(crossed, 1, null, List.of()));
        assertEquals("vizedit.error.geometry_self_intersection", invalid.errorKey());
    }

    private static void assertRejected(String reason, List<Vertex> blocker) {
        var recording = rectangle(0, 0, 10, 10);
        var draft = area("新域名", 1, null, recording);
        var previousBounds = draft.getSecondVertices();
        var peer = area("旧域名", 1, null, blocker);
        var failure = assertThrows(VizEditGeometry.GeometryException.class,
            () -> EasyAddSubmission.fit(draft, recording, List.of(peer), false));
        assertEquals("easyadd.record." + reason, failure.errorKey());
        assertSame(recording, draft.getVertices());
        assertSame(previousBounds, draft.getSecondVertices());
    }

    private static boolean containsPoint(List<Vertex> points, double x, double z) {
        return points.stream().anyMatch(v -> Math.abs(v.getX() - x) < 1e-10 && Math.abs(v.getZ() - z) < 1e-10);
    }

    private static AreaData area(String name, int level, String parent, List<Vertex> vertices) {
        return new AreaData(name, vertices, VizEditGeometry.bounds(vertices), null, level, parent, null);
    }

    private static List<Vertex> rectangle(double x1, double z1, double x2, double z2) {
        return List.of(new Vertex(x1, z1), new Vertex(x2, z1), new Vertex(x2, z2), new Vertex(x1, z2));
    }
}
