package areahint.neoforge.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.ClientConnection;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.util.function.BiConsumer;

public final class ClientPlayConnectionEvents {
    public interface Join {
        void ready(ClientPlayNetworkHandler handler, ClientConnection connection, MinecraftClient client);
    }

    public static final Registration<Join> JOIN = callback ->
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) ->
            callback.ready(event.getPlayer().networkHandler, event.getConnection(), MinecraftClient.getInstance()));

    public static final Registration<BiConsumer<ClientPlayNetworkHandler, MinecraftClient>> DISCONNECT = callback ->
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            // 创建单人世界时也可能触发没有旧玩家的退出事件。
            var player = event.getPlayer();
            if (player != null) callback.accept(player.networkHandler, MinecraftClient.getInstance());
        });
}
