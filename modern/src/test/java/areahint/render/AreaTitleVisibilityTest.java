package areahint.render;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AreaTitleVisibilityTest {
    private final Map<String, String> parents = Map.of("街", "城", "巷", "街", "桥", "街", "塔", "山");
    private final AreaTitleVisibility titles = new AreaTitleVisibility();

    @Test void teleportToParentsSiblingShowsTheDestination() {
        Map<String, String> city = Map.of("车站", "东区", "东区", "城", "西区", "城");
        assertTrue(titles.update("车站", true, city::get));
        assertTrue(titles.update("西区", true, city::get));
        assertFalse(titles.update("城", true, city::get));
        assertTrue(titles.update("车站", true, city::get));
        assertFalse(titles.update("东区", true, city::get));
    }

    @Test void onlyReturnsAlongTheSameBranchAreHidden() {
        assertTrue(visible("巷"));
        assertTrue(visible("桥"));
        assertTrue(visible("山"));
        assertTrue(visible("塔"));
        assertFalse(visible("山"));
        assertFalse(visible("山"));
        assertTrue(visible("巷"));
        assertFalse(visible("城"));
        assertFalse(visible(null));
        assertTrue(visible("城"));
    }

    @Test void firstDetectionInEachWorldOrDimensionIsVisible() {
        assertTrue(visible(null));
        assertTrue(visible("巷"));
        titles.reset();
        assertFalse(titles.hasDetection());
        assertTrue(visible("街"));
        titles.reset();
        assertTrue(visible(null));
    }

    @Test void disabledOptionShowsDirectIndirectAndDimensionReturns() {
        for (String area : new String[]{"城", "街", "巷", "街", "巷", "城", null}) {
            assertTrue(titles.update(area, false, parents::get));
        }
    }

    private boolean visible(String area) {
        return titles.update(area, true, parents::get);
    }
}
