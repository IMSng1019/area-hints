package areahint.mixin.client;

import areahint.util.LegacyChat;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class LegacySendChatMixin {
    // 同时处理普通输入与斜杠指令，保留签名和传送流程独占输入的语义。
    @Inject(method = "sendMessage(Ljava/lang/String;Z)V", at = @At("HEAD"), cancellable = true)
    private void areahint$allowInput(String message, boolean history, CallbackInfo info) {
        if (!LegacyChat.allow(message)) info.cancel();
    }
}
