package areahint.forge.mixin;

import areahint.render.WorldRenderBridge;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.state.WorldRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
abstract class ForgeWorldMixin {
    @Shadow @Final private WorldRenderState worldRenderState;
    @Unique private Runnable areasHintFrame;

    // 每次帧图执行前读取已准备的相机，避免绘制时访问可变玩家和世界数据。
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/FrameGraphBuilder;run(Lnet/minecraft/client/util/ObjectAllocator;Lnet/minecraft/client/render/FrameGraphBuilder$Profiler;)V"))
    private void areasHintExtract(WORLD_RENDER_ARGS, CallbackInfo ci) {
        areasHintFrame = WorldRenderBridge.extract(worldRenderState, view, cullProjection);
    }

    // 在主场景的最后一次顶点提交前绘制，保留同一帧的颜色与深度附件。
    @Inject(method = "method_62214", at = @At(value = "INVOKE:LAST",
            target = "Lnet/minecraft/client/render/VertexConsumerProvider$Immediate;draw()V"))
    private void areasHintDraw(CallbackInfo ci) {
        if (areasHintFrame != null) areasHintFrame.run();
        areasHintFrame = null;
    }
}
