package areahint.handshake;

import areahint.config.ServerConfig;
import areahint.i18n.ServerI18nManager;
import io.netty.buffer.Unpooled;
import io.netty.util.AttributeKey;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkState;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.Packet;
import net.minecraft.server.network.ServerConfigurationNetworkHandler;
import net.minecraft.server.network.ServerPlayerConfigurationTask;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.event.network.GatherLoginConfigurationTasksEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.EventNetworkChannel;
import net.minecraftforge.network.NetworkContext;

import java.util.function.Consumer;

/** 开启强制安装时，在进入世界前检查客户端实际应答的协议和模组版本。 */
public final class ServerModHandshake {
    private static final ServerPlayerConfigurationTask.Key TASK = new ServerPlayerConfigurationTask.Key(ModHandshake.CHANNEL.toString());
    private static final AttributeKey<Boolean> AWAITING = AttributeKey.valueOf(ModHandshake.CHANNEL.toString());
    static final EventNetworkChannel CHANNEL = ChannelBuilder.named(ModHandshake.CHANNEL).optional().eventNetworkChannel();

    private ServerModHandshake() { }

    public static void register() {
        CHANNEL.addListener(ServerModHandshake::receive);
        // 等 Forge 默认的通道列表交换任务入队后再追加校验，原版连接也会执行此任务。
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, ServerModHandshake::gather);
    }

    private static void gather(GatherLoginConfigurationTasksEvent event) {
        if (ServerConfig.isForceUseAreahint()) {
            event.addTask(new RequireMod(event.getConnection()));
        }
    }

    private record RequireMod(ClientConnection connection) implements ServerPlayerConfigurationTask {
        @Override
        public void sendPacket(Consumer<Packet<?>> sender) {
            if (!CHANNEL.isRemotePresent(connection)) {
                reject(connection);
                return;
            }
            connection.channel().attr(AWAITING).set(true);
            CHANNEL.send(localVersionPacket(), connection);
        }

        @Override
        public Key getKey() {
            return TASK;
        }
    }

    static PacketByteBuf localVersionPacket() {
        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        new ModHandshake.VersionPayload(ModHandshake.PROTOCOL_VERSION, ModHandshake.localVersion()).write(buf);
        return buf;
    }

    private static void receive(CustomPayloadEvent event) {
        var context = event.getSource();
        if (!context.isServerSide()) {
            return;
        }
        context.setPacketHandled(true);
        ClientConnection connection = context.getConnection();
        if (connection.getProtocol() != NetworkState.CONFIGURATION || !Boolean.TRUE.equals(context.attr(AWAITING).getAndSet(false))) {
            return;
        }
        boolean accepted;
        try {
            accepted = ModHandshake.VersionPayload.read(event.getPayload()).acceptedBy(ModHandshake.localVersion());
        } catch (RuntimeException malformed) {
            accepted = false;
        }
        if (accepted) {
            context.enqueueWork(() -> NetworkContext.get(connection).finishTask(TASK));
        } else {
            context.enqueueWork(() -> reject(connection));
        }
    }

    private static void reject(ClientConnection connection) {
        String message = ServerI18nManager.translate("message.handshake.required", ModHandshake.localVersion());
        Style style = Style.EMPTY.withColor(Formatting.AQUA).withUnderline(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, ModHandshake.DOWNLOAD_URL));
        if (connection.getPacketListener() instanceof ServerConfigurationNetworkHandler handler) {
            handler.disconnect(Text.literal(message).append(Text.literal(ModHandshake.DOWNLOAD_URL).setStyle(style)));
        }
    }
}
