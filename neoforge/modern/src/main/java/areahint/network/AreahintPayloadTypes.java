package areahint.network;

import areahint.Areashint;
import areahint.util.ServerPlayerCompat;
import io.netty.buffer.Unpooled;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** 通道类型和编解码器与同版本共享源码一致，双端处理器分别在自己的初始化阶段装配。 */
public final class AreahintPayloadTypes {
    static final Map<Channel, ServerReceiver> SERVERS = new HashMap<>();
    static final Map<Channel, Consumer<NetworkReader>> CLIENTS = new HashMap<>();

    private AreahintPayloadTypes() {}

    static CustomPacketPayload.Type<AreahintPayload> idOf(Channel channel) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(
                channel.namespace() == null ? Areashint.MOD_ID : channel.namespace(), channel.path()));
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        for (Channel channel : Channel.ALL) {
            var id = idOf(channel);
            registrar.playBidirectional(id, AreahintPayload.codecFor(id), (payload, context) -> {
                var receiver = SERVERS.get(channel);
                if (receiver != null && context.player() instanceof ServerPlayer player) {
                    receiver.handle(ServerPlayerCompat.server(player), player, reader(payload));
                }
            }, (payload, context) -> {
                var receiver = CLIENTS.get(channel);
                if (receiver != null) receiver.accept(reader(payload));
            });
        }
    }

    private static PacketByteBufHandle reader(AreahintPayload payload) {
        return new PacketByteBufHandle(new FriendlyByteBuf(Unpooled.wrappedBuffer(payload.data())));
    }

    static NetworkBuf buffer() {
        return new PacketByteBufHandle(new FriendlyByteBuf(Unpooled.buffer()));
    }

    static AreahintPayload payload(Channel channel, NetworkBuf buffer) {
        var bytes = ((PacketByteBufHandle) buffer).unwrap();
        byte[] data = new byte[bytes.readableBytes()];
        bytes.readBytes(data);
        return new AreahintPayload(idOf(channel), data);
    }
}
