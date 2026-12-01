package areahint.forge.mixin;

import areahint.forge.client.LegacyScreenClosing;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraftforge.common.MinecraftForge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
abstract class ScreenCloseMixin {
    // Forge 已允许切换界面时才释放旧界面，取消打开操作会保留原有回调。
    @Inject(method = "setScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/Screen;removed()V"))
    private void areasHintCloseScreen(Screen nextScreen, CallbackInfo info) {
        MinecraftForge.EVENT_BUS.post(new LegacyScreenClosing(MinecraftClient.getInstance().currentScreen));
    }
}
