package areahint.classic.fml;

import net.minecraft.client.MainWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.util.math.vector.Vector3d;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import org.lwjgl.opengl.GL11;

/** 当前版本的玩家坐标、窗口缩放与相机变换。 */
final class ClientPlatform {
    static String recordName() { return net.minecraft.client.settings.KeyBinding.getDisplayString(ClientEditor.RECORD.getKeyDescription()).get().getString(); }
    static double x(Minecraft mc) { return mc.player.getPosX(); }
    static double y(Minecraft mc) { return mc.player.getPosY(); }
    static double z(Minecraft mc) { return mc.player.getPosZ(); }
    static MainWindow window(Minecraft mc) { return mc.getMainWindow(); }
    static String dimension(Minecraft mc) {
        return mc.world.getDimensionKey().getLocation().toString();
    }

    static void worldMatrix(Minecraft mc, RenderWorldLastEvent event) {
        RenderSystem.multMatrix(event.getMatrixStack().getLast().getMatrix());
        Vector3d camera = mc.gameRenderer.getActiveRenderInfo().getProjectedView();
        GL11.glTranslated(-camera.x, -camera.y, -camera.z);
    }
}
