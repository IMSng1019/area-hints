package areahint.classic.fml;

import net.minecraft.client.MainWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.dimension.DimensionType;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import org.lwjgl.opengl.GL11;

/** 当前版本的玩家坐标、窗口缩放与相机变换。 */
final class ClientPlatform {
    static String recordName() { return ClientEditor.RECORD.getLocalizedName(); }
    static double x(Minecraft mc) { return mc.player.posX; }
    static double y(Minecraft mc) { return mc.player.posY; }
    static double z(Minecraft mc) { return mc.player.posZ; }
    static MainWindow window(Minecraft mc) { return mc.mainWindow; }
    static String dimension(Minecraft mc) {
        return DimensionType.getKey(mc.player.dimension).toString();
    }

    static void worldMatrix(Minecraft mc, RenderWorldLastEvent event) {
        Vec3d camera = mc.gameRenderer.getActiveRenderInfo().getProjectedView();
        GL11.glTranslated(-camera.x, -camera.y, -camera.z);
    }
}
