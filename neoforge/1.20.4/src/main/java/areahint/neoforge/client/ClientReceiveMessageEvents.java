package areahint.neoforge.client;

import com.mojang.authlib.GameProfile;
import java.time.Instant;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.message.MessageType;
import net.minecraft.network.message.SignedMessage;
import net.minecraft.text.Text;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class ClientReceiveMessageEvents {
    public interface Chat {
        void receive(Text text, SignedMessage signed, GameProfile sender, MessageType.Parameters type, Instant time);
    }

    public static final Registration<Chat> CHAT = callback ->
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.Player event) -> {
            var handler = MinecraftClient.getInstance().getNetworkHandler();
            var entry = handler == null ? null : handler.getPlayerListEntry(event.getSender());
            var sender = entry != null ? entry.getProfile() : new GameProfile(event.getSender(), "");
            callback.receive(event.getMessage(), event.getPlayerChatMessage(), sender, event.getBoundChatType(), Instant.now());
        });
}
