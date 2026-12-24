package areahint.classic.fml;

import areahint.easyadd.CrosshairRay;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.util.math.BlockRayTraceResult;
import net.minecraft.util.math.RayTraceContext;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.client.MainWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.util.math.vector.Vector3d;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import org.lwjgl.opengl.GL11;

/** 当前版本的玩家坐标、窗口缩放与相机变换。 */
final class ClientPlatform {
    static boolean peer(Minecraft mc) {
        return mc.getConnection()!=null && (mc.isIntegratedServerRunning() || EditorChannel.CHANNEL.isRemotePresent(mc.getConnection().getNetworkManager()));
    }
    static void hudText(net.minecraftforge.client.event.RenderGameOverlayEvent.Post event,String value,float x,float y,float scale,int color) {
        hudText(event,value,x,y,scale,color,true);
    }
    static void hudText(net.minecraftforge.client.event.RenderGameOverlayEvent.Post event,String value,float x,float y,float scale,int color,boolean shadow) {
        com.mojang.blaze3d.matrix.MatrixStack stack=event.getMatrixStack();
        stack.push();
        try {
            stack.translate(x,y,0);
            stack.scale(scale,scale,1);
            if (shadow) Minecraft.getInstance().fontRenderer.drawStringWithShadow(stack,value,0,0,color);
            else Minecraft.getInstance().fontRenderer.drawString(stack,value,0,0,color);
        } finally { stack.pop(); }
    }
    static void hudBox(net.minecraftforge.client.event.RenderGameOverlayEvent.Post event,float x,float y,float w,float h,int color) {
        net.minecraft.client.gui.AbstractGui.fill(event.getMatrixStack(),Math.round(x),Math.round(y),Math.round(x+w),Math.round(y+h),color);
    }
    static void mapText(net.minecraftforge.client.event.GuiScreenEvent.DrawScreenEvent.Post event,String text,int x,int y,int color) {
        Minecraft.getInstance().fontRenderer.drawStringWithShadow(event.getMatrixStack(),text,x,y,color);
    }
    static net.minecraft.client.gui.widget.button.Button menuButton(int x,int y,int w,String title,Runnable action) {
        return new net.minecraft.client.gui.widget.button.Button(x,y,w,20,new net.minecraft.util.text.StringTextComponent(title),b -> action.run());
    }
    static net.minecraft.nbt.StringNBT page(String text) { return net.minecraft.nbt.StringNBT.valueOf(text); }
    static void hud(Minecraft mc,net.minecraftforge.client.event.RenderGameOverlayEvent.Post event,
                    String text,int x,int y,float scale,int color) {
        com.mojang.blaze3d.matrix.MatrixStack stack = event.getMatrixStack();
        stack.push();
        try {
            stack.translate(x,y,0); stack.scale(scale,scale,1);
            mc.fontRenderer.drawStringWithShadow(stack,text,-mc.fontRenderer.getStringWidth(text)/2f,0,color);
        } finally { stack.pop(); }
    }
    static String recordName() { return net.minecraft.client.settings.KeyBinding.getDisplayString(ClientEditor.RECORD.getKeyDescription()).get().getString(); }
    // 相机位置和朝向与当前画面一致，方块轮廓和流体表面均可选中。
    static int[] crosshair(Minecraft mc) {
        ActiveRenderInfo camera = mc.gameRenderer.getActiveRenderInfo();
        Vector3d eye = camera.getProjectedView();
        return CrosshairRay.cast(eye.x, eye.y, eye.z, camera.getPitch(), camera.getYaw(), 0, 256,
                (cx, cz) -> mc.world.getChunkProvider().getChunk(cx, cz, ChunkStatus.FULL, false) != null,
                (x, y, z, ex, ey, ez) -> {
                    BlockRayTraceResult hit = mc.world.rayTraceBlocks(new RayTraceContext(
                            new Vector3d(x, y, z), new Vector3d(ex, ey, ez),
                            RayTraceContext.BlockMode.OUTLINE, RayTraceContext.FluidMode.ANY, mc.player));
                    if (hit.getType() != RayTraceResult.Type.BLOCK) return null;
                    return new int[]{hit.getPos().getX(), hit.getPos().getY(), hit.getPos().getZ()};
                });
    }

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
