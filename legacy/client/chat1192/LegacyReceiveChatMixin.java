package areahint.mixin.client;

import areahint.util.LegacyChat;
import net.minecraft.client.network.message.MessageHandler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.network.message.MessageType;
import net.minecraft.network.message.SignedMessage;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.time.Instant;

@Mixin(MessageHandler.class)
public abstract class LegacyReceiveChatMixin {
    @Inject(method = "processChatMessageInternal", at = @At("RETURN"))
    private void areahint$chat(MessageType.Parameters parameters, SignedMessage signed, Text message,
                               PlayerListEntry sender, boolean secureOnly, Instant time,
                               CallbackInfoReturnable<Boolean> info) {
        if (info.getReturnValueZ() && sender != null) LegacyChat.received(message, sender.getProfile());
    }
}
