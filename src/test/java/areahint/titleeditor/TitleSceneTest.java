package areahint.titleeditor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class TitleSceneTest extends TitleControls {
    private int first;
    @Override public void box(int l, int t, int r, int b, int color) {
        super.box(l, t, r, b, color);
        if (l == 0 && t == 0) first = color;
    }

    @Test void freezeIsExplicitAndUsesGameCoordinatesAndClearsOnReload() {
        AtomicInteger reads = new AtomicInteger();
        panel.sceneSource(true, () -> null);
        click("expand", "scene_menu", "scene_freeze");
        assertEquals(0, reads.get());
        panel.sceneSource(true, () -> TitleScene.read(1, 2, data -> {
            reads.incrementAndGet();
            data.putInt(0x122334ff).putInt(0x987654ff);
        }));
        panel.sceneSource(true, () -> fail("重绘不得重新采集"));
        click("scene_clean");
        point("scene_restore");
        assertEquals(0xff987654, first);
        assertEquals(1, reads.get());
        assertFalse(panel.showsGameScene());
        click("scene_restore", "scene_menu", "scene_live");
        assertTrue(panel.showsGameScene());
        first = 0;
        point("collapse");
        assertEquals(0, first);
        click("collapse");
        assertFalse(panel.showsGameScene());
        click("expand", "scene_menu");
        assertFalse(panel.showsGameScene());
        click("scene_back");
        assertTrue(panel.showsGameScene());
        panel.sceneSource(false, null);
        assertFalse(panel.showsGameScene());
        assertEquals("scene_solid", panel.scene.label());
        click("scene_menu", "scene_freeze");
        assertTrue(panel.scene.visible);
        click("scene_grid");
        assertEquals("scene_grid", panel.scene.label());
        assertNull(TitleScene.read(Integer.MAX_VALUE, 80, data -> fail()));
    }

    @Test void localScreenshotStaysOutOfLibraryAndHistoryAtAllSizes(@TempDir Path dir) throws Exception {
        TitleSound sound = new TitleSound(dir, (ns, name) -> null, (id, gain, pitch) -> null);
        sound.attach(panel);
        panel.projects(dir, () -> {});
        Path shot = dir.resolve("private.png");
        var image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0xff654321);
        ImageIO.write(image, "png", shot.toFile());
        click("expand");
        for (var size : List.of(new int[]{320,180}, new int[]{427,240}, new int[]{720,450})) {
            width = size[0]; height = size[1];
            click("scene_menu");
            panel.importFiles(List.of(shot));
            point("scene_clean");
            assertEquals(0xff654321, first);
            assertEquals("scene_local", panel.scene.label());
            assertTrue(sound.media().files().isEmpty());
            assertFalse(panel.canUndo());
            assertTrue(TitleResources.files(new TitleDocument("A", panel.draft())).isEmpty());
            sound.reload();
            assertEquals("scene_solid", panel.scene.label());
        }
        panel.closeAudio();
    }
}
