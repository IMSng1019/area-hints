package areahint.forge.mixin;

import areahint.forge.client.HudRenderCallback;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
abstract class ForgeHudMixin {
    @Inject(method = "render", at = @At("RETURN"))
    private void areasHintHud(DrawContext graphics, HUD_TICK_TYPE tick, CallbackInfo ci) {
        for (HudRenderCallback callback : HudRenderCallback.CALLBACKS) callback.render(graphics, tick);
    }
}
