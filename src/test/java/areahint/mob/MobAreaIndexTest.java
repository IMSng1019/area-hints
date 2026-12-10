package areahint.mob;

import areahint.data.AreaData;
import areahint.data.AreaData.AltitudeData;
import areahint.data.AreaData.Vertex;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MobAreaIndexTest {
    private static AreaData square(double left, int level, AltitudeData height) {
        List<Vertex> bounds = List.of(new Vertex(left, -4), new Vertex(left + 4, -4),
                new Vertex(left + 4, 0), new Vertex(left, 0));
        return new AreaData("域名" + level, bounds, bounds, height, level, null, null);
    }

    @Test
    void protectsTheConfiguredLevelAndDeeperLevelsInsideOrOutsideParents() {
        List<AreaData> areas = List.of(square(0, 1, null), square(12, 1, null),
                square(12, 2, null), square(24, 3, null));
        MobAreaIndex index = new MobAreaIndex(areas, 2);
        assertFalse(index.contains(2, 80, -2));
        assertTrue(index.contains(13, 80, -2));
        assertTrue(index.contains(26, 80, -2));
        assertFalse(index.contains(-10, 80, -2));
        assertFalse(new MobAreaIndex(areas, -1).contains(26, 80, -2));
    }

    @Test
    void usesThePolygonAndBothInclusiveAltitudeLimits() {
        AreaData triangle = square(-4, 1, new AltitudeData(70.0, 60.0));
        triangle.setVertices(List.of(new Vertex(-4, -4), new Vertex(0, -4),
                new Vertex(-4, 0), new Vertex(-4, -4)));
        MobAreaIndex index = new MobAreaIndex(List.of(triangle), 1);
        assertTrue(index.contains(-2, 60, -2));
        assertTrue(index.contains(-4, 70, -4));
        assertFalse(index.contains(-1, 65, -1));
        assertFalse(index.contains(-3, 59.99, -3));
        assertFalse(index.contains(-3, 70.01, -3));
    }

    @Test
    void blocksEntryAndCrossingsWithoutTrappingResidentMobs() {
        MobAreaIndex index = new MobAreaIndex(List.of(square(0, 2, new AltitudeData(70.0, 60.0))), 2);
        assertTrue(index.blocksEntry(-1, 65, -2, 1, 65, -2));
        assertTrue(index.blocksEntry(-1, 65, -2, 5, 65, -2));
        assertTrue(index.blocksEntry(2, 72, -2, 2, 58, -2));
        assertFalse(index.blocksEntry(2, 65, -2, -1, 65, -2));
        assertFalse(index.blocksEntry(-1, 65, 1, 5, 65, 1));
        // 斜向位移只在高度范围内检查水平投影，越过顶面后的水平交点放行。
        assertFalse(index.blocksEntry(-4, 69, -2, 1, 74, -2));
        assertTrue(index.blocksEntry(-4, 65, -2, 1, 70, -2));
    }

    @Test
    void leavingOneProtectedAreaCannotBypassTheNextBoundary() {
        MobAreaIndex index = new MobAreaIndex(List.of(square(0, 2, null), square(6, 3, null)), 2);
        assertFalse(index.blocksEntry(2, 65, -2, 5, 65, -2));
        assertTrue(index.blocksEntry(2, 65, -2, 7, 65, -2));
        assertTrue(index.blocksEntry(2, 65, -2, 11, 65, -2));
    }

    @Test
    void indexesStoredPolygonCoordinatesAndIgnoresAnEmptyHeightRange() {
        AreaData large = square(0, 2, null);
        large.setVertices(List.of(new Vertex(-31_000_000, -2), new Vertex(-1, -2),
                new Vertex(-1, 2), new Vertex(-31_000_000, 2)));
        AreaData inverted = square(5, 2, new AltitudeData(60.0, 70.0));
        MobAreaIndex index = new MobAreaIndex(List.of(large, inverted), 2);
        assertTrue(index.contains(-2, 65, 0));
        assertFalse(index.contains(1, 65, -1));
        assertFalse(index.blocksEntry(7, 59, -2, 7, 71, -2));
    }
}
