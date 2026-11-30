package areahint.neoforge.mixin;

import areahint.neoforge.client.ClientSendMessageEvents;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
abstract class ClientCommandMixin {
    // /areahint settp 等待输入命令模板时，先交给本地编辑器，避免模板被发往服务器执行。
    @Inject(method = "sendChatCommand", at = @At("HEAD"), cancellable = true)
    private void areasHintCheckTemplate(String command, CallbackInfo ci) {
        if (!ClientSendMessageEvents.allowCommand(command)) ci.cancel();
    }
}
