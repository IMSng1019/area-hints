package areahint.forge.mixin;

import areahint.forge.client.WorldRenderEvents;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.WorldRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
abstract class ForgeWorldMixin {
    // 各版本原版 render 参数由源集的精确签名展开，剔除矩阵和相机位置均取当前帧。
    @Inject(method = "render", at = @At("RETURN"))
    private void areasHintWorld(WORLD_RENDER_ARGS, CallbackInfo ci) {
        WorldRenderEvents.draw(view, projection);
    }
}
