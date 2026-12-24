package areahint.titleeditor;

import org.junit.jupiter.api.Test;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

class TitleSeparationTest {
    @Test void recurringStoneAndShadowDoNotMergeTwoTitleRowsIntoTheScene() {
        BufferedImage scene = new BufferedImage(640, 360, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 360; y++) for (int x = 0; x < 640; x++) {
            int stone = 77 + 17 * ((x / 15 + y / 7) % 5);
            scene.setRGB(x, y, stone * 0x10101);
        }
        for (int i = 0; i < 2; i++) {
            for (int y = 90 + 24 * i; y < 104 + 24 * i; y++) {
                for (int x = 280; x < 360; x++) {
                    if ((x % 10) > 5) continue;
                    scene.setRGB(x + 1, y + 1, 0x111111);
                    scene.setRGB(x, y, i == 0 ? 0x55ffff : 0xff55ff);
                }
            }
        }
        TitleSeparation shot = new TitleSeparation(scene);
        assertEquals(2, shot.parts.size());
        assertEquals("#55FFFF", shot.parts.get(0).color());
        assertEquals("#FF55FF", shot.parts.get(1).color());
        assertEquals(TitleSeparation.Kind.TEXT, shot.parts.get(1).kind);
        assertEquals(4, shot.parts.get(0).spacing);
        assertEquals(0, shot.parts.get(0).pixels().getRGB(6, 0));
        shot.merge(0);
        assertEquals(1, shot.parts.size());
        shot.split(0, true);
        assertEquals(2, shot.parts.size());
        assertEquals("#55FFFF", shot.parts.get(0).color());
        assertEquals("#FF55FF", shot.parts.get(1).color());
        shot.analyze(new Rectangle(232, 87, 180, 22));
        assertEquals(1, shot.parts.size());
        assertTrue(shot.parts.get(0).box.height <= 15);
        shot.crop(new Rectangle(300, 189, 15, 12));
        assertEquals(scene.getRGB(300, 189), shot.parts.get(1).pixels().getRGB(0, 0));
    }

    @Test void mergingAndSplittingThinWhiteStrokesKeepsTheForeground() {
        BufferedImage scene = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        for (int y = 20; y < 32; y++) for (int x : new int[]{80, 81, 102, 103}) scene.setRGB(x, y, -1);
        TitleSeparation shot = new TitleSeparation(scene);
        assertEquals(2, shot.parts.size());
        shot.merge(0);
        assertEquals("#FFFFFF", shot.parts.get(0).color());
        assertEquals(0, shot.parts.get(0).pixels().getRGB(8, 1));
        shot.split(0, false);
        for (var part : shot.parts) assertEquals("#FFFFFF", part.color());
    }
}
