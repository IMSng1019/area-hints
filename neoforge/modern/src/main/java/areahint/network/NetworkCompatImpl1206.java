package areahint.network;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

public final class NetworkCompatImpl1206 implements NetworkCompat {
    public NetworkBuf newBuffer() { return AreahintPayloadTypes.buffer(); }

    public void sendToPlayer(ServerPlayer player, Channel channel, NetworkBuf buf) {
        if (player.connection.hasChannel(AreahintPayloadTypes.idOf(channel))) {
            PacketDistributor.sendToPlayer(player, AreahintPayloadTypes.payload(channel, buf));
        }
    }

    public void registerServerReceiver(Channel channel, ServerReceiver receiver) {
        AreahintPayloadTypes.SERVERS.put(channel, receiver);
    }
}
