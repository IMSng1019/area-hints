package areahint.neoforge.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.util.function.BiConsumer;

public final class ClientPlayConnectionEvents {
    public interface Join {
        void ready(ClientPacketListener handler, Connection connection, Minecraft client);
    }

    public static final Registration<Join> JOIN = callback ->
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) ->
            callback.ready(event.getPlayer().connection, event.getConnection(), Minecraft.getInstance()));

    public static final Registration<BiConsumer<ClientPacketListener, Minecraft>> DISCONNECT = callback ->
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            // 创建单人世界时也可能触发没有旧玩家的退出事件。
            var player = event.getPlayer();
            if (player != null) callback.accept(player.connection, Minecraft.getInstance());
        });
}
