package areahint.easyadd;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CrosshairRayTest {
    @Test
    void reachesDistantBlockAndStopsOnFirstHit() {
        String target = CrosshairRay.cast(0.5, 64, 0.5, 0, 0, -64, 384,
                (cx, cz) -> cx == 0 && cz < 100,
                (x, y, z, ex, ey, ez) -> {
                    assertTrue(z < 1050);
                    return ez >= 1050 ? "water" : null;
                });
        assertEquals("water", target);
    }

    @Test
    void stopsAtGapEvenIfFurtherChunksAreLoaded() {
        List<Integer> chunks = new ArrayList<>();
        assertNull(CrosshairRay.cast(-16, 65, -1, 0, 90, 0, 256,
                (cx, cz) -> {
                    chunks.add(cx);
                    assertEquals(-1, cz);
                    return cx != -4;
                }, (x, y, z, ex, ey, ez) -> ex < -48 ? "unloaded" : null));
        assertEquals(List.of(-1, -2, -3, -4), chunks);
    }

    @Test
    void verticalRayEntersBuildHeightAndReachesBottomWithoutDrift() {
        Double target = CrosshairRay.cast(0, 2000, -16, 90, 135, -64, 384,
                (cx, cz) -> cx == 0 && cz == -1,
                (x, y, z, ex, ey, ez) -> {
                    assertEquals(0, ex);
                    assertEquals(-16, ez);
                    assertTrue(y <= 321 && y - ey <= 96);
                    return ey <= -64 ? ey : null;
                });
        assertEquals(-64, target);
    }

    @Test
    void skyAndUnloadedOriginsNeverProduceAPoint() {
        assertNull(CrosshairRay.cast(1, 300, 1, -90, 0, 0, 256,
                (cx, cz) -> true, (x, y, z, ex, ey, ez) -> "unexpected"));
        assertNull(CrosshairRay.cast(1, 60, 1, 0, 0, 0, 256,
                (cx, cz) -> false, (x, y, z, ex, ey, ez) -> "unexpected"));
    }
}
