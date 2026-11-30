package areahint.neoforge;

import areahint.Areashint;
import areahint.network.Channel;
import areahint.network.NetworkBuf;
import areahint.network.PacketByteBufHandle;
import areahint.network.ServerReceiver;
import areahint.util.ServerPlayerCompat;
import io.netty.buffer.Unpooled;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.Packet;
import net.minecraft.util.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.INetworkDirection;
import net.neoforged.neoforge.network.PlayNetworkDirection;
import net.neoforged.neoforge.network.NetworkEvent;
import net.neoforged.neoforge.network.NetworkRegistry;
import net.neoforged.neoforge.network.event.EventNetworkChannel;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** 早期加载器通过 EventNetworkChannel 协商每个可选游玩通道。 */
public final class NetworkPayloads {
    private static final Map<Channel, EventNetworkChannel> CHANNELS = new ConcurrentHashMap<>();
    private static final Map<Channel, ServerReceiver> SERVER = new ConcurrentHashMap<>();
    private static final Map<Channel, Consumer<NetworkBuf>> CLIENT = new ConcurrentHashMap<>();

    public static void install(IEventBus modBus) {
        for (Channel channel : Channel.ALL) {
            EventNetworkChannel transport = NetworkRegistry.newEventChannel(id(channel), () -> "1",
                    NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));
            CHANNELS.put(channel, transport);
            transport.addListener((NetworkEvent event) -> receive(channel, event));
        }
    }

    private static void receive(Channel channel, NetworkEvent event) {
        var context = event.getSource();
        var direction = context.getDirection();
        PacketByteBuf source = event.getPayload();
        if (source == null || (direction != PlayNetworkDirection.PLAY_TO_SERVER && direction != PlayNetworkDirection.PLAY_TO_CLIENT)) return;
        boolean toServer = direction == PlayNetworkDirection.PLAY_TO_SERVER;
        int length = source.readableBytes();
        if (length > (toServer ? 32767 : 1048576)) throw new IllegalArgumentException("域名数据包超过大小限制");
        byte[] bytes = new byte[length];
        source.readBytes(bytes);
        // 回调会读取世界和客户端界面，先复制网络缓冲区再排入游戏线程。
        context.enqueueWork(() -> {
            NetworkBuf reader = new PacketByteBufHandle(new PacketByteBuf(Unpooled.wrappedBuffer(bytes)));
            if (toServer) {
                var receiver = SERVER.get(channel);
                var player = context.getSender();
                if (receiver != null && player != null) receiver.handle(ServerPlayerCompat.server(player), player, reader);
            } else {
                var receiver = CLIENT.get(channel);
                if (receiver != null) receiver.accept(reader);
            }
        });
        context.setPacketHandled(true);
    }

    private static Identifier id(Channel channel) {
        return new Identifier(channel.namespace() == null ? Areashint.MOD_ID : channel.namespace(), channel.path());
    }

    public static boolean canSend(Channel channel, ClientConnection connection) {
        return CHANNELS.get(channel).isRemotePresent(connection);
    }

    public static Packet<?> packet(Channel channel, NetworkBuf data, PlayNetworkDirection direction) {
        PacketByteBuf buf = ((PacketByteBufHandle) data).unwrap();
        return direction.buildPacket(new INetworkDirection.PacketData(buf, 0), id(channel));
    }

    public static NetworkBuf newBuffer() {
        return new PacketByteBufHandle(new PacketByteBuf(Unpooled.buffer()));
    }

    public static void registerClient(Channel channel, Consumer<NetworkBuf> receiver) {
        CLIENT.put(channel, receiver);
    }

    public static void registerServer(Channel channel, ServerReceiver receiver) {
        SERVER.put(channel, receiver);
    }
}
