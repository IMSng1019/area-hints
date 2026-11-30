package areahint.network;

import areahint.forge.NetworkPayloads;
import net.minecraft.client.MinecraftClient;

/** 在物理客户端绑定接收器，连接原版服务器时跳过可选通道。 */
public final class ClientNetworkCompatImpl1204 implements ClientNetworkCompat {
    @Override
    public NetworkBuf newBuffer() {
        return NetworkPayloads.newBuffer();
    }

    @Override
    public void sendToServer(Channel channel, NetworkBuf buffer) {
        var handler = MinecraftClient.getInstance().getNetworkHandler();
        if (handler != null) {
            NetworkPayloads.send(channel, handler.getConnection(), buffer);
        }
    }

    @Override
    public void registerClientReceiver(Channel channel, ClientReceiver receiver) {
        NetworkPayloads.registerClient(channel, buffer -> receiver.handle(MinecraftClient.getInstance(), buffer));
    }

    @Override
    public boolean canSend(Channel channel) {
        var handler = MinecraftClient.getInstance().getNetworkHandler();
        return handler != null && NetworkPayloads.canSend(channel, handler.getConnection());
    }
}
