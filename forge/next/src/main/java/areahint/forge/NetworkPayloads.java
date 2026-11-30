package areahint.forge;

import areahint.Areashint;
import areahint.network.Channel;
import areahint.network.NetworkBuf;
import areahint.network.PacketByteBufHandle;
import areahint.network.ServerReceiver;
import areahint.util.ServerPlayerCompat;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.EventNetworkChannel;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** 每个域名通道各自协商，原始载荷直接沿用 Fabric 1.20.4 的字段编码。 */
public final class NetworkPayloads {
    private static final Map<Channel, EventNetworkChannel> CHANNELS = new HashMap<>();
    private static final Map<Identifier, ServerReceiver> SERVER = new ConcurrentHashMap<>();
    private static final Map<Identifier, Consumer<NetworkBuf>> CLIENT = new ConcurrentHashMap<>();

    private NetworkPayloads() { }

    public static void install() {
        for (Channel channel : Channel.ALL) {
            CHANNELS.put(channel, ChannelBuilder.named(id(channel)).optional().eventNetworkChannel()
                    .addListener(NetworkPayloads::receive));
        }
    }

    private static Identifier id(Channel channel) {
        return Identifier.fromNamespaceAndPath(channel.namespace() == null ? Areashint.MOD_ID : channel.namespace(), channel.path());
    }

    public static void registerServer(Channel channel, ServerReceiver handler) {
        SERVER.put(id(channel), handler);
    }

    public static void registerClient(Channel channel, Consumer<NetworkBuf> handler) {
        CLIENT.put(id(channel), handler);
    }

    public static NetworkBuf newBuffer() {
        return new PacketByteBufHandle(new FriendlyByteBuf(Unpooled.buffer()));
    }

    public static boolean canSend(Channel channel, Connection connection) {
        return CHANNELS.get(channel).isRemotePresent(connection);
    }

    public static void send(Channel channel, Connection connection, NetworkBuf data) {
        if (canSend(channel, connection)) {
            // 独立的读指针允许服务端将同一缓冲区广播给多个玩家。
            FriendlyByteBuf source = ((PacketByteBufHandle) data).unwrap();
            CHANNELS.get(channel).send(new FriendlyByteBuf(source.duplicate()), connection);
        }
    }

    private static void receive(CustomPayloadEvent event) {
        var context = event.getSource();
        context.setPacketHandled(true);
        if (context.getConnection().getProtocol() != ConnectionProtocol.PLAY) {
            return;
        }
        FriendlyByteBuf source = event.getPayload();
        if (source == null || source.readableBytes() > (context.isServerSide() ? 32767 : 1048576)) {
            return;
        }
        // 平台回调返回后仍有业务任务读取载荷，复制有效字节以脱离 Netty 的生命周期。
        byte[] bytes = ByteBufUtil.getBytes(source);
        NetworkBuf reader = new PacketByteBufHandle(new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes)));
        if (context.isServerSide()) {
            var handler = SERVER.get(event.getChannel());
            var player = context.getSender();
            if (handler != null && player != null) {
                context.enqueueWork(() -> handler.handle(ServerPlayerCompat.server(player), player, reader));
            }
        } else {
            var handler = CLIENT.get(event.getChannel());
            if (handler != null) {
                context.enqueueWork(() -> handler.accept(reader));
            }
        }
    }
}
