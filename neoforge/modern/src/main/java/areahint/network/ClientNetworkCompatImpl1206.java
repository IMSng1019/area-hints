package areahint.network;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

public final class ClientNetworkCompatImpl1206 implements ClientNetworkCompat {
    public NetworkBuf newBuffer() { return AreahintPayloadTypes.buffer(); }

    public boolean canSend(Channel channel) {
        var listener = Minecraft.getInstance().getConnection();
        return listener != null && listener.hasChannel(AreahintPayloadTypes.idOf(channel));
    }

    public void sendToServer(Channel channel, NetworkBuf buf) {
        if (canSend(channel)) ClientPacketDistributor.sendToServer(AreahintPayloadTypes.payload(channel, buf));
    }

    public void registerClientReceiver(Channel channel, ClientReceiver receiver) {
        AreahintPayloadTypes.CLIENTS.put(channel, reader -> receiver.handle(Minecraft.getInstance(), reader));
    }
}
