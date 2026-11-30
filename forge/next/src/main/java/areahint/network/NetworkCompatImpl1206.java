package areahint.network;

import areahint.forge.NetworkPayloads;
import net.minecraft.server.level.ServerPlayer;

/** 服务端只向已登记该域名通道的连接发送数据。 */
public final class NetworkCompatImpl1206 implements NetworkCompat {
    @Override
    public NetworkBuf newBuffer() {
        return NetworkPayloads.newBuffer();
    }

    @Override
    public void sendToPlayer(ServerPlayer player, Channel channel, NetworkBuf buffer) {
        NetworkPayloads.send(channel, player.connection.getConnection(), buffer);
    }

    @Override
    public void registerServerReceiver(Channel channel, ServerReceiver receiver) {
        NetworkPayloads.registerServer(channel, receiver);
    }
}
