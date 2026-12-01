package areahint.handshake;

import areahint.config.ServerConfig;
import areahint.i18n.ServerI18nManager;
import io.netty.buffer.Unpooled;
import io.netty.util.AttributeKey;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.event.network.GatherLoginConfigurationTasksEvent;
import net.minecraftforge.eventbus.api.listener.Priority;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.EventNetworkChannel;
import net.minecraftforge.network.NetworkContext;

import java.util.function.Consumer;

/** 开启强制安装时，在进入世界前检查客户端实际应答的协议和模组版本。 */
public final class ServerModHandshake {
    private static final ConfigurationTask.Type TASK = new ConfigurationTask.Type(ModHandshake.CHANNEL.toString());
    private static final AttributeKey<Boolean> AWAITING = AttributeKey.valueOf(ModHandshake.CHANNEL.toString());
    static final EventNetworkChannel CHANNEL = ChannelBuilder.named(ModHandshake.CHANNEL).optional().eventNetworkChannel();

    private ServerModHandshake() { }

    public static void register() {
        CHANNEL.addListener(ServerModHandshake::receive);
        // 等 Forge 默认的通道列表交换任务入队后再追加校验，原版连接也会执行此任务。
        GatherLoginConfigurationTasksEvent.BUS.addListener(Priority.LOWEST, ServerModHandshake::gather);
    }

    private static void gather(GatherLoginConfigurationTasksEvent event) {
        if (ServerConfig.isForceUseAreahint()) {
            event.addTask(new RequireMod(event.getConnection()));
        }
    }

    private record RequireMod(Connection connection) implements ConfigurationTask {
        @Override
        public void start(Consumer<Packet<?>> sender) {
            if (!CHANNEL.isRemotePresent(connection)) {
                reject(connection);
                return;
            }
            connection.channel().attr(AWAITING).set(true);
            CHANNEL.send(localVersionPacket(), connection);
        }

        @Override
        public Type type() {
            return TASK;
        }
    }

    static FriendlyByteBuf localVersionPacket() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        ModHandshake.VersionPayload.CODEC.encode(buf, new ModHandshake.VersionPayload(ModHandshake.PROTOCOL_VERSION, ModHandshake.localVersion()));
        return buf;
    }

    private static void receive(CustomPayloadEvent event) {
        var context = event.getSource();
        if (!context.isServerSide()) {
            return;
        }
        context.setPacketHandled(true);
        Connection connection = context.getConnection();
        if (connection.getProtocol() != ConnectionProtocol.CONFIGURATION || !Boolean.TRUE.equals(context.attr(AWAITING).getAndSet(false))) {
            return;
        }
        boolean accepted;
        try {
            var reply = ModHandshake.VersionPayload.CODEC.decode(event.getPayload());
            accepted = reply.protocol() == ModHandshake.PROTOCOL_VERSION && ModHandshake.isCompatible(reply.version(), ModHandshake.localVersion());
        } catch (RuntimeException malformed) {
            accepted = false;
        }
        if (accepted) {
            context.enqueueWork(() -> NetworkContext.get(connection).finishTask(TASK));
        } else {
            context.enqueueWork(() -> reject(connection));
        }
    }

    private static void reject(Connection connection) {
        String message = ServerI18nManager.translate("message.handshake.required", ModHandshake.localVersion());
        Style style = Style.EMPTY.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent.OpenUrl(java.net.URI.create(ModHandshake.DOWNLOAD_URL)));
        if (connection.getPacketListener() instanceof ServerConfigurationPacketListenerImpl handler) {
            handler.disconnect(Component.literal(message).append(Component.literal(ModHandshake.DOWNLOAD_URL).setStyle(style)));
        }
    }
}
