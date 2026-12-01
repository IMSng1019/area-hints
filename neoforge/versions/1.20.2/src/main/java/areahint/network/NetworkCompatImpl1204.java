package areahint.network;

import areahint.neoforge.NetworkPayloads;
import net.minecraft.server.network.ServerPlayerEntity;
import net.neoforged.neoforge.network.PlayNetworkDirection;

/** 游玩通道可选，允许关闭强制安装的服务器接纳未安装模组的玩家。 */
public final class NetworkCompatImpl1204 implements NetworkCompat {
    @Override
    public NetworkBuf newBuffer() {
        return NetworkPayloads.newBuffer();
    }

    @Override
    public void sendToPlayer(ServerPlayerEntity player, Channel channel, NetworkBuf buffer) {
        if (NetworkPayloads.canSend(channel, player.networkHandler.connection)) {
            player.networkHandler.sendPacket(NetworkPayloads.packet(channel, buffer, PlayNetworkDirection.PLAY_TO_CLIENT));
        }
    }

    @Override
    public void registerServerReceiver(Channel channel, ServerReceiver receiver) {
        NetworkPayloads.registerServer(channel, receiver);
    }
}
