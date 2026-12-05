package areahint.xaero;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinimapLevelsTest {
    private final MinimapLevels<String> selector = new MinimapLevels<>();

    @Test
    void sevenNestedLevelsAndFastZoomSelectOneLevel() {
        List<MinimapLevels.Shape<String>> shapes = new ArrayList<>();
        for (int level = 1; level <= 7; level++) {
            int side = 4096 >> level;
            shapes.add(square(level, -side / 2, -side / 2, side));
        }
        for (int level = 1; level <= 7; level++) {
            assertEquals(List.of("L" + level), atZoom(shapes, 42.0 / (4096 >> level)));
        }
        assertEquals(List.of("L1"), atZoom(shapes, 0.001));
        assertEquals(List.of("L7"), atZoom(shapes, 100));
    }

    @Test
    void equalFootprintsAndMissingIntermediateLevelsCanBeSkipped() {
        List<MinimapLevels.Shape<String>> shapes = List.of(square(0, -150, -150, 300),
                square(1, -50, -50, 100), square(3, -20, -20, 40), square(111, -20, -20, 40));
        assertEquals(List.of("L111"), atZoom(shapes, 2));
        assertEquals(List.of("L1"), atZoom(shapes, 0.2));
        assertTrue(atZoom(shapes.subList(0, 1), 20).isEmpty());
    }

    @Test
    void hysteresisSurvivesSmallZoomChangesAndResetsOnWorldChange() {
        List<MinimapLevels.Shape<String>> shapes = List.of(square(1, -150, -150, 300), square(2, -10, -10, 20));
        assertEquals(List.of("L2"), atZoom(shapes, 2.1));
        assertEquals(List.of("L2"), atZoom(shapes, 1.5));
        selector.reset();
        assertEquals(List.of("L1"), atZoom(shapes, 1.5));
        assertEquals(List.of("L2"), atZoom(shapes, 2.1));
        assertEquals(List.of("L1"), atZoom(shapes, 1.1));
    }

    @Test
    void actualFontWidthsAndAncestorCollisionsAffectTheTransition() {
        List<MinimapLevels.Shape<String>> shapes = List.of(square(1, -140, -140, 280), square(2, -22, -22, 44));
        assertEquals("L1", selector.labels(shapes, 0, 64, 0, 1, 0, 1, 100, 100, false,
                name -> name, name -> 54, 9).get(0).text);
        assertEquals("L2", selector.labels(shapes, 0, 64, 0, 1, 0, 1, 100, 100, false,
                name -> name, name -> 15, 9).get(0).text);
    }

    @Test
    void closeNamesShiftInsideTheirAreasOrYieldToStablePriority() {
        List<MinimapLevels.Shape<String>> shapes = List.of(square(2, -14, -14, 28),
                square(2, -14, -14, 28), square(2, -14, -14, 28), square(2, -14, -14, 28));
        var placed = selector.labels(shapes, 0, 64, 0, 1, 0, 1, 100, 100, false, n -> n, n -> 28, 8);
        assertEquals(3, placed.size());
        assertEquals(3, placed.stream().map(label -> label.y).distinct().count());
        var repeated = selector.labels(shapes, 0, 64, 0, 1, 0, 1, 100, 100, false, n -> n, n -> 28, 8);
        assertEquals(placed.stream().map(label -> label.y).toList(), repeated.stream().map(label -> label.y).toList());
    }

    @Test
    void concaveAndPartiallyVisibleAreasGetAnInteriorLabelWithAllCornersInTheCircle() {
        var horseshoe = new MinimapLevels.Shape<>("湾区", 1,
                new double[]{-120,80,80,40,40,-65,-65,-120},
                new double[]{-70,-70,85,85,-40,-40,85,85}, 15, 25);
        var labels = selector.labels(List.of(horseshoe), 0, Double.NaN, 0, 1, 0, 1, 100, 100, true,
                n -> n, n -> 40, 9);
        assertEquals(1, labels.size());
        var label = labels.get(0);
        int cx = label.x + label.width / 2;
        assertTrue(cx <= -65 || cx >= 40 || label.y + 4 <= -40);
        for (int x : new int[]{label.x - 1, label.x + label.width + 1}) {
            for (int y : new int[]{label.y - 1, label.y + label.height + 1}) {
                assertTrue(x * x + y * y <= 100 * 100);
            }
        }
        assertTrue(selector.labels(List.of(horseshoe), 0, 64, 0, 1, 0, 1, 100, 100, true,
                n -> n, n -> 40, 9).isEmpty());
        assertTrue(selector.labels(List.of(horseshoe), 0, Double.NaN, 0, 1, 0, 1, 100, 100, true,
                n -> n, n -> 204, 9).isEmpty());
        var distantCenter = square(2, 30, -400, 800);
        assertEquals("L2", atZoom(List.of(distantCenter), 1).get(0));
    }

    @Test
    void slenderDiagonalDoesNotQualifyJustBecauseItsBoundingBoxIsLarge() {
        MinimapLevels.Shape<String> river = new MinimapLevels.Shape<>("river", 2,
                new double[]{-200, 200, 202, -198}, new double[]{-200, 200, 198, -202}, -100, 100);
        assertEquals(List.of("L1"), atZoom(List.of(square(1, -500, -500, 1000), river), 1));
    }

    @Test
    void exactViewportRejectsOutsidePolygonsAndFindsCrossingEdges() {
        List<MinimapLevels.Shape<String>> corner = List.of(square(1, 75, 75, 10));
        assertTrue(names(corner, 0, 64, 0, 1, 0, 1, 100, 100, true).isEmpty());
        double rotation = Math.sqrt(0.5);
        assertTrue(names(corner, 0, 64, 0, rotation, rotation, 1, 100, 100, false).isEmpty());
        MinimapLevels.Shape<String> crossing = new MinimapLevels.Shape<>("crossing", 2,
                new double[]{-200, 200, 200, -200}, new double[]{40, 40, 43, 43}, -100, 100);
        assertEquals(List.of("crossing"), names(List.of(crossing), 0, 64, 0, 1, 0, 1, 100, 100, true));
        assertTrue(names(List.of(crossing), 0, 101, 0, 1, 0, 1, 100, 100, true).isEmpty());
    }

    @Test
    void nearbyLargeAreaOutweighsPeripheralSliversAndFallsBackAfterTravel() {
        List<MinimapLevels.Shape<String>> shapes = new ArrayList<>();
        shapes.add(square(1, -1000, -1000, 2000));
        shapes.add(square(4, -40, -40, 80));
        for (int i = -90; i < 90; i += 5) {
            shapes.add(square(4, i, 96, 4));
        }
        assertTrue(atZoom(shapes, 1).stream().allMatch("L4"::equals));
        assertEquals(List.of("L1"), names(shapes, 500, 64, 500, 1, 0, 1, 100, 100, false));
    }

    private List<String> atZoom(List<MinimapLevels.Shape<String>> shapes, double zoom) {
        return names(shapes, 0, 64, 0, 1, 0, zoom, 100, 100, false);
    }

    private List<String> names(List<MinimapLevels.Shape<String>> shapes, double x, double y, double z,
            double ps, double pc, double zoom, double halfWidth, double halfHeight, boolean circle) {
        return selector.labels(shapes, x, y, z, ps, pc, zoom, halfWidth, halfHeight, circle,
                n -> n, n -> 6, 6).stream().map(label -> label.text).toList();
    }

    private static MinimapLevels.Shape<String> square(int level, double x, double z, double side) {
        return new MinimapLevels.Shape<>("L" + level, level, new double[]{x, x + side, x + side, x},
                new double[]{z, z, z + side, z + side}, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
    }
}
