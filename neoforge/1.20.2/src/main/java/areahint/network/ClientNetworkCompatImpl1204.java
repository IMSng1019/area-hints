package areahint.network;

import areahint.neoforge.NetworkPayloads;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.neoforged.neoforge.network.PlayNetworkDirection;

/** 客户端接收器与 MinecraftClient 仅在物理客户端初始化时绑定。 */
public final class ClientNetworkCompatImpl1204 implements ClientNetworkCompat {
    @Override
    public NetworkBuf newBuffer() {
        return NetworkPayloads.newBuffer();
    }

    @Override
    public void sendToServer(Channel channel, NetworkBuf buffer) {
        if (canSend(channel)) {
            MinecraftClient.getInstance().getNetworkHandler().sendPacket(NetworkPayloads.packet(channel, buffer, PlayNetworkDirection.PLAY_TO_SERVER));
        }
    }

    @Override
    public void registerClientReceiver(Channel channel, ClientReceiver receiver) {
        NetworkPayloads.registerClient(channel, buffer -> receiver.handle(MinecraftClient.getInstance(), buffer));
    }

    @Override
    public boolean canSend(Channel channel) {
        ClientPlayNetworkHandler handler = MinecraftClient.getInstance().getNetworkHandler();
        return handler != null && NetworkPayloads.canSend(channel, handler.getConnection());
    }
}
