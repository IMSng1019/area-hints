package areahint.classic.fml;

import net.minecraft.client.MainWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.dimension.DimensionType;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import org.lwjgl.opengl.GL11;

/** 当前版本的玩家坐标、窗口缩放与相机变换。 */
final class ClientPlatform {
    static void mapText(net.minecraftforge.client.event.GuiScreenEvent.DrawScreenEvent.Post event,String text,int x,int y,int color) {
        Minecraft.getInstance().fontRenderer.drawStringWithShadow(text,x,y,color);
    }
    static net.minecraft.client.gui.widget.button.Button menuButton(int x,int y,int w,String title,Runnable action) {
        return new net.minecraft.client.gui.widget.button.Button(x,y,w,20,title,b -> action.run());
    }
    static net.minecraft.nbt.StringNBT page(String text) { return new net.minecraft.nbt.StringNBT(text); }
    static void hud(Minecraft mc,net.minecraftforge.client.event.RenderGameOverlayEvent.Post event,
                    String text,int x,int y,float scale,int color) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x,y,0); GL11.glScalef(scale,scale,1);
            mc.fontRenderer.drawStringWithShadow(text,-mc.fontRenderer.getStringWidth(text)/2f,0,color);
        } finally { GL11.glPopMatrix(); }
    }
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
