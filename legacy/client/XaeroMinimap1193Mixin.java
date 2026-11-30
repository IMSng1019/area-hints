package areahint.mixin.client;

import areahint.xaero.minimap.XaeroMinimapBridge;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "xaero.common.minimap.element.render.over.MinimapElementOverMapRendererHandler", remap = false)
public abstract class XaeroMinimap1193Mixin {
    // 23.x 的方向和缩放只存在于当前调用参数，读取同帧数据以支持旋转地图。
    @Inject(method = "render", at = @At("HEAD"), require = 0, remap = false)
    private void areahint$capture(MatrixStack stack, Entity entity, PlayerEntity player, double x, double y, double z,
                                 double dimScale, double ps, double pc, double zoom, boolean cave, float ticks,
                                 Framebuffer framebuffer, @Coerce Object minimap, @Coerce Object helper,
                                 VertexConsumerProvider.Immediate buffers, TextRenderer font, @Coerce Object textures,
                                 int specW, int specH, int halfW, int halfH, boolean circle, float scale, CallbackInfo ci) {
        XaeroMinimapBridge.setTransform(ps, pc, zoom, halfW, halfH, circle);
    }
}
