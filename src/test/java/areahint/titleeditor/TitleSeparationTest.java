package areahint.titleeditor;

import org.junit.jupiter.api.Test;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

class TitleSeparationTest {
    private static void strokes(BufferedImage scene, int x, int y, int color) {
        for (int dx = 0; dx < 53; dx++) if (dx % 8 < 5)
            for (int dy = 0; dy < 14; dy++) scene.setRGB(x + dx, y + dy, color);
    }

    @Test void everyCornerAndEdgeSupportsDarkOrLightTextWithoutAReferenceColor() {
        for (int background : new int[]{0xfff5eddc, 0xff162b45}) {
            int ink = background == 0xfff5eddc ? 0xff5b2139 : 0xffe6b852;
            for (int x : new int[]{10, 132, 251}) for (int y : new int[]{9, 80, 147}) {
                BufferedImage scene = new BufferedImage(320, 180, BufferedImage.TYPE_INT_RGB);
                for (int j = 0; j < 180; j++) for (int i = 0; i < 320; i++) scene.setRGB(i, j, background);
                strokes(scene, x, y, ink);
                TitleSeparation shot = new TitleSeparation(scene);
                assertEquals(1, shot.parts.size());
                assertEquals(new Rectangle(x, y, 53, 14), shot.parts.get(0).box);
                assertEquals(TitleSeparation.Kind.TEXT, shot.parts.get(0).kind);
                assertEquals(ink, shot.parts.get(0).rgb);
            }
        }
    }

    @Test void uprightRowsAndPlainHudRemainSeparateAndBlankScenesDoNotBecomeFullScreenCrops() {
        BufferedImage scene = new BufferedImage(640, 360, BufferedImage.TYPE_INT_RGB);
        assertTrue(new TitleSeparation(scene).parts.isEmpty());
        // 左下聊天、底部快捷栏、右上小地图和准星都不能取代标题。
        for (Rectangle box : new Rectangle[]{new Rectangle(4, 289, 114, 9), new Rectangle(193, 332, 241, 23),
                new Rectangle(552, 8, 80, 80), new Rectangle(315, 179, 10, 2), new Rectangle(319, 175, 2, 10)}) {
            for (int y = box.y; y < box.y + box.height; y++) for (int x = box.x; x < box.x + box.width; x++) {
                if (box.x == 4 && x % 6 > 3) continue;
                scene.setRGB(x, y, 0xff000000 | ((box.x * 3311 + 0x819182) & 0xffffff));
            }
        }
        TitleSeparation shot = new TitleSeparation(scene);
        assertTrue(shot.parts.isEmpty());
        shot.crop(new Rectangle(315, 175, 10, 10));
        assertTrue(shot.parts.get(0).raw);
        shot.undo();
        assertTrue(shot.parts.isEmpty());
        for (int i = 0; i < 4; i++) for (int x = 0; x < 19; x++) for (int y = 0; y < 19; y++)
            if (x <= 2 || x >= 16 || y % 8 < 3) scene.setRGB(412 + x, 96 + i * 26 + y, 0xffd49974);
        TitleSeparation vertical = new TitleSeparation(scene);
        assertEquals(1, vertical.parts.size());
        TitleSeparation.Part part = vertical.parts.get(0);
        assertEquals(new Rectangle(412, 96, 19, 97), part.box);
        assertTrue(part.vertical);
        assertEquals(19, part.size);
        assertEquals(7, part.spacing);
    }

    @Test void structuralEditsPreserveBindingsOrAllowUndoWithoutExpandingConfirmedImageAreas() {
        BufferedImage scene = new BufferedImage(320, 180, BufferedImage.TYPE_INT_RGB);
        strokes(scene, 170, 110, 0xffe6b852);
        strokes(scene, 170, 132, 0xffb5cee8);
        TitleSeparation shot = new TitleSeparation(scene);
        TitleSeparation.Part first = shot.parts.get(0), second = shot.parts.get(1);
        assertTrue(second.subtitle);
        first.binding = TitleProject.Source.TEXT;
        first.text = "守望台";
        second.binding = TitleProject.Source.SUBTITLE;
        second.target = 1;
        shot.split(0, false);
        assertEquals("守望台", shot.parts.get(0).text);
        assertNull(shot.parts.get(1).binding);
        shot.merge(0);
        assertEquals("守望台", shot.parts.get(0).text);
        shot.merge(0);
        shot.undo();
        assertEquals(second.binding, shot.parts.get(1).binding);
        shot.analyze(new Rectangle(140, 90, 140, 70));
        assertEquals("守望台", shot.parts.get(0).text);
        assertEquals(1, shot.parts.get(1).target);
        shot.parts.get(0).binding = TitleProject.Source.IMAGE;
        shot.merge(0);
        assertNotEquals(TitleProject.Source.IMAGE, shot.parts.get(0).binding);
        shot.undo();
        assertEquals(TitleProject.Source.IMAGE, shot.parts.get(0).binding);
    }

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
