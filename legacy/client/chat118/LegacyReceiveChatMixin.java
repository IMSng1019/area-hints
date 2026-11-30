package areahint.mixin.client;

import areahint.util.LegacyChat;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.network.MessageType;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Mixin(InGameHud.class)
public abstract class LegacyReceiveChatMixin {
    @Inject(method = "addChatMessage", at = @At("TAIL"))
    private void areahint$chat(MessageType type, Text message, UUID sender, CallbackInfo info) {
        if (type == MessageType.CHAT) LegacyChat.received(message, sender);
    }
}
