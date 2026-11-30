package areahint.mixin.client;

import areahint.util.LegacyChat;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.network.message.MessageType;
import net.minecraft.network.message.MessageSender;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public abstract class LegacyReceiveChatMixin {
    @Inject(method = "onChatMessage", at = @At("TAIL"))
    private void areahint$chat(MessageType type, Text message, MessageSender sender, CallbackInfo info) {
        if (!sender.uuid().equals(new java.util.UUID(0L, 0L))) LegacyChat.received(message, sender.uuid());
    }
}
