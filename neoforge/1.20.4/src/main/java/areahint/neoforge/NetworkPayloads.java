package areahint.neoforge;

import areahint.Areashint;
import areahint.network.Channel;
import areahint.network.NetworkBuf;
import areahint.network.PacketByteBufHandle;
import areahint.network.ServerReceiver;
import areahint.util.ServerPlayerCompat;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlerEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** NeoForge 负责协商通道，域名数据和命令仍使用 Fabric 1.20.4 基线的字段编码。 */
public final class NetworkPayloads {
    private static final Map<Channel, ServerReceiver> SERVER = new ConcurrentHashMap<>();
    private static final Map<Channel, Consumer<NetworkBuf>> CLIENT = new ConcurrentHashMap<>();
    private static IEventBus modBus;

    private NetworkPayloads() {}

    public static void install(IEventBus modEventBus) {
        modBus = modEventBus;
        modBus.addListener(RegisterPayloadHandlerEvent.class, NetworkPayloads::register);
    }

    public static IEventBus modBus() {
        return modBus;
    }

    public static Identifier id(Channel channel) {
        return new Identifier(channel.namespace() == null ? Areashint.MOD_ID : channel.namespace(), channel.path());
    }

    public static void registerServer(Channel channel, ServerReceiver handler) {
        SERVER.put(channel, handler);
    }

    public static void registerClient(Channel channel, Consumer<NetworkBuf> handler) {
        CLIENT.put(channel, handler);
    }

    private static void register(RegisterPayloadHandlerEvent event) {
        for (Channel channel : Channel.ALL) {
            Identifier id = id(channel);
            ServerReceiver server = SERVER.get(channel);
            // 公共初始化已登记所有服务端接收器，据此在两端协商一致的单向通道。
            event.registrar(id.getNamespace()).optional().play(id, buf -> Payload.read(id, buf, server != null),
                    direction -> {
                        if (server != null) {
                            direction.server((packet, context) -> {
                                if (context.player().orElse(null) instanceof ServerPlayerEntity player) {
                                    server.handle(ServerPlayerCompat.server(player), player, packet.reader());
                                }
                            });
                        } else {
                            direction.client((packet, context) -> {
                                Consumer<NetworkBuf> client = CLIENT.get(channel);
                                if (client != null) {
                                    client.accept(packet.reader());
                                }
                            });
                        }
                    });
        }
    }

    public static NetworkBuf newBuffer() {
        // 非池化堆缓冲区可以被同一次广播复用，快照不移动其读指针。
        return new PacketByteBufHandle(new PacketByteBuf(Unpooled.buffer()));
    }

    public static CustomPayload payload(Channel channel, NetworkBuf buffer) {
        PacketByteBuf source = ((PacketByteBufHandle) buffer).unwrap();
        return new Payload(id(channel), ByteBufUtil.getBytes(source, source.readerIndex(), source.readableBytes(), true));
    }

    private record Payload(Identifier id, byte[] bytes) implements CustomPayload {
        static Payload read(Identifier id, PacketByteBuf source, boolean serverbound) {
            // 读取网络帧时沿用 1.20.4 的单包限制，再将独立字节交给可异步处理的业务接收器。
            int size = source.readableBytes();
            if (size > (serverbound ? 32767 : 1048576)) {
                throw new IllegalArgumentException("域名数据包超过大小限制: " + id);
            }
            byte[] bytes = new byte[size];
            source.readBytes(bytes);
            return new Payload(id, bytes);
        }

        private NetworkBuf reader() {
            return new PacketByteBufHandle(new PacketByteBuf(Unpooled.wrappedBuffer(bytes)));
        }

        @Override
        public void write(PacketByteBuf target) {
            target.writeBytes(bytes);
        }
    }
}
