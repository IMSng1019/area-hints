package areahint.api.internal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class QuickActionLayoutTest {
    @Test void keepsNavigationStillAndShowsEveryActionOnceIncludingShortLastPage() {
        for (int height : new int[] {180, 200, 240, 270, 360, 480}) {
            for (int builtIn : new int[] {5, 6}) {
                QuickActionLayout first = new QuickActionLayout(320, height, builtIn, 17, 0);
                int total = 0;
                for (int page = 0; page < first.pages; page++) {
                    QuickActionLayout layout = new QuickActionLayout(320, height, builtIn, 17, page);
                    assertEquals(total, layout.first);
                    assertEquals(first.actionY, layout.actionY);
                    assertTrue(layout.actionY + (layout.rows - 1) * layout.gap + 20 <= height);
                    assertTrue(layout.gap >= 20);
                    assertTrue(layout.startY >= 22);
                    assertEquals(total, layout.hovered(layout.x, layout.actionY));
                    assertEquals(-1, layout.hovered(layout.x - 1, layout.actionY));
                    assertEquals(-1, layout.hovered(layout.x, layout.actionY + layout.rows * layout.gap));
                    total += layout.rows;
                }
                assertEquals(17, total);
            }
        }
    }

    @Test void clampsPageAfterFiltering() {
        QuickActionLayout empty = new QuickActionLayout(320, 240, 5, 0, 20);
        assertEquals(0, empty.page);
        assertEquals(0, empty.rows);
        assertEquals(-1, empty.hovered(empty.x, empty.actionY));
        assertEquals(0, new QuickActionLayout(320, 240, 5, 1, 10).page);
    }
}
