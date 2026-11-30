package areahint.neoforge.client;

import com.mojang.authlib.GameProfile;
import java.time.Instant;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class ClientReceiveMessageEvents {
    public interface Chat {
        void receive(Component text, PlayerChatMessage signed, GameProfile sender, ChatType.Bound type, Instant time);
    }

    public static final Registration<Chat> CHAT = callback ->
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.Player event) -> {
            var handler = Minecraft.getInstance().getConnection();
            var entry = handler == null ? null : handler.getPlayerInfo(event.getSender());
            var sender = entry != null ? entry.getProfile() : new GameProfile(event.getSender(), "");
            callback.receive(event.getMessage(), event.getPlayerChatMessage(), sender, event.getBoundChatType(), Instant.now());
        });
}
