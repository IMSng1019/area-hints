package areahint.forge.mixin;

import areahint.render.WorldRenderBridge;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class WorldExtractionMixin {
    @Shadow @Final private LevelRenderState levelRenderState;

    @Inject(method = "extractLevel", at = @At("RETURN"))
    private void areasHintExtract(CallbackInfo ci) {
        WorldRenderBridge.extract(levelRenderState);
    }
}
