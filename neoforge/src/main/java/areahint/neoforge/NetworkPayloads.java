package areahint.neoforge;

import areahint.Areashint;
import areahint.network.*;
import areahint.util.ServerPlayerCompat;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** 通道声明在两端一致，载荷编码直接复用对应 Minecraft 版本的实现。 */
public final class NetworkPayloads {
    private static final Map<Channel, ServerReceiver> SERVER = new ConcurrentHashMap<>();
    private static final Map<Channel, Consumer<NetworkBuf>> CLIENT = new ConcurrentHashMap<>();
    private static IEventBus modBus;

    private NetworkPayloads() {}

    public static void install(IEventBus bus) {
        modBus = bus;
        bus.addListener(RegisterPayloadHandlersEvent.class, NetworkPayloads::register);
    }

    public static IEventBus modBus() {
        return modBus;
    }

    public static CustomPayload.Id<AreahintPayload> id(Channel channel) {
        String namespace = channel.namespace() == null ? Areashint.MOD_ID : channel.namespace();
        return new CustomPayload.Id<>(Identifier.tryParse(namespace + ":" + channel.path()));
    }

    public static void registerServer(Channel channel, ServerReceiver receiver) {
        SERVER.put(channel, receiver);
    }

    public static void registerClient(Channel channel, Consumer<NetworkBuf> receiver) {
        CLIENT.put(channel, receiver);
    }

    private static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        for (Channel channel : Channel.ALL) {
            var type = id(channel);
            var codec = AreahintPayload.codecFor(type);
            var server = SERVER.get(channel);
            if (server != null) {
                registrar.playToServer(type, codec, (payload, context) -> {
                    var player = (ServerPlayerEntity) context.player();
                    server.handle(ServerPlayerCompat.server(player), player, reader(payload));
                });
            } else {
                registrar.playToClient(type, codec, (payload, context) -> {
                    // 注册事件与按键初始化时序独立，收到数据时再取得客户端接收器。
                    var client = CLIENT.get(channel);
                    if (client != null) client.accept(reader(payload));
                });
            }
        }
    }

    private static NetworkBuf reader(AreahintPayload payload) {
        return new PacketByteBufHandle(new PacketByteBuf(Unpooled.wrappedBuffer(payload.data())));
    }

    public static NetworkBuf newBuffer() {
        return new PacketByteBufHandle(new PacketByteBuf(Unpooled.buffer()));
    }

    public static AreahintPayload payload(Channel channel, NetworkBuf buffer) {
        PacketByteBuf source = ((PacketByteBufHandle) buffer).unwrap();
        // 广播可以复用同一个缓冲区，快照不能移动源缓冲区的读指针。
        return new AreahintPayload(id(channel), ByteBufUtil.getBytes(source, source.readerIndex(), source.readableBytes(), true));
    }
}
