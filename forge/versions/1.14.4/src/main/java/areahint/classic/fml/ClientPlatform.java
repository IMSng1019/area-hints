package areahint.classic.fml;

import areahint.easyadd.CrosshairRay;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.util.math.BlockRayTraceResult;
import net.minecraft.util.math.RayTraceContext;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.client.MainWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.dimension.DimensionType;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import org.lwjgl.opengl.GL11;

/** 当前版本的玩家坐标、窗口缩放与相机变换。 */
final class ClientPlatform {
    static boolean peer(Minecraft mc) {
        if (mc.getConnection()==null) return false;
        if (mc.isIntegratedServerRunning()) return true;
        // Forge 28 未公开远端通道查询；由当前登录连接实际收到的模组命令树判断。
        com.mojang.brigadier.tree.CommandNode<?> root=mc.getConnection().func_195515_i().getRoot().getChild("areahint");
        return root!=null && root.getChild("boundviz")!=null && root.getChild("titlestyle")!=null
                && net.minecraftforge.fml.network.NetworkHooks.getConnectionType(mc.getConnection()::getNetworkManager)==net.minecraftforge.fml.network.ConnectionType.MODDED;
    }
    static void hudText(net.minecraftforge.client.event.RenderGameOverlayEvent.Post event,String value,float x,float y,float scale,int color) {
        hudText(event,value,x,y,scale,color,true);
    }
    static void hudText(net.minecraftforge.client.event.RenderGameOverlayEvent.Post event,String value,float x,float y,float scale,int color,boolean shadow) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x,y,0);
            GL11.glScalef(scale,scale,1);
            if (shadow) Minecraft.getInstance().fontRenderer.drawStringWithShadow(value,0,0,color);
            else Minecraft.getInstance().fontRenderer.drawString(value,0,0,color);
        } finally { GL11.glPopMatrix(); }
    }
    static void hudBox(net.minecraftforge.client.event.RenderGameOverlayEvent.Post event,float x,float y,float w,float h,int color) {
        net.minecraft.client.gui.AbstractGui.fill(Math.round(x),Math.round(y),Math.round(x+w),Math.round(y+h),color);
    }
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
    // 相机位置和朝向与当前画面一致，方块轮廓和流体表面均可选中。
    static int[] crosshair(Minecraft mc) {
        ActiveRenderInfo camera = mc.gameRenderer.getActiveRenderInfo();
        Vec3d eye = camera.getProjectedView();
        return CrosshairRay.cast(eye.x, eye.y, eye.z, camera.getPitch(), camera.getYaw(), 0, 256,
                (cx, cz) -> mc.world.getChunkProvider().getChunk(cx, cz, ChunkStatus.FULL, false) != null,
                (x, y, z, ex, ey, ez) -> {
                    BlockRayTraceResult hit = mc.world.rayTraceBlocks(new RayTraceContext(
                            new Vec3d(x, y, z), new Vec3d(ex, ey, ez),
                            RayTraceContext.BlockMode.OUTLINE, RayTraceContext.FluidMode.ANY, mc.player));
                    if (hit.getType() != RayTraceResult.Type.BLOCK) return null;
                    return new int[]{hit.getPos().getX(), hit.getPos().getY(), hit.getPos().getZ()};
                });
    }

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
