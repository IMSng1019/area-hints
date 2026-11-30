package areahint.handshake;

import areahint.config.ServerConfig;
import areahint.i18n.ServerI18nManager;
import areahint.neoforge.NetworkPayloads;
import net.minecraft.network.listener.ServerConfigurationPacketListener;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerConfigurationTask;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.neoforged.neoforge.network.configuration.ICustomConfigurationTask;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.function.Consumer;

public final class ServerModHandshake {
    private static final ServerPlayerConfigurationTask.Key TASK = new ServerPlayerConfigurationTask.Key(ModHandshake.CHANNEL.toString());

    private ServerModHandshake() {}

    public static void register() {
        NetworkPayloads.modBus().addListener(RegisterPayloadHandlersEvent.class, HandshakeRegistration::register);
        NetworkPayloads.modBus().addListener(RegisterConfigurationTasksEvent.class, event -> {
            if (ServerConfig.isForceUseAreahint()) {
                event.register(new RequireMod(event.getListener()));
            }
        });
    }

    private record RequireMod(ServerConfigurationPacketListener connection) implements ICustomConfigurationTask {
        @Override
        public void run(Consumer<CustomPayload> sender) {
            // 只有完成配置任务的玩家才能进世界，缺少应答通道的客户端直接显示下载链接。
            if (connection.hasChannel(ModHandshake.VersionPayload.TYPE) && connection.hasChannel(ModHandshake.VersionPayload.REPLY)) {
                sender.accept(new ModHandshake.VersionPayload(ModHandshake.PROTOCOL_VERSION, ModHandshake.localVersion()));
            } else {
                connection.disconnect(requiredModMessage());
            }
        }

        @Override
        public ServerPlayerConfigurationTask.Key getKey() {
            return TASK;
        }
    }

    static void verify(ModHandshake.VersionPayload response, IPayloadContext context) {
        if (response.acceptedBy(ModHandshake.localVersion())) {
            context.finishCurrentTask(TASK);
        } else {
            context.disconnect(requiredModMessage());
        }
    }

    private static Text requiredModMessage() {
        String message = ServerI18nManager.translate("message.handshake.required", ModHandshake.localVersion());
        Style style = Style.EMPTY.withColor(Formatting.AQUA).withUnderline(true)
                .withClickEvent(HandshakeDownloadLink.clickEvent());
        return Text.literal(message).append(Text.literal(ModHandshake.DOWNLOAD_URL).setStyle(style));
    }
}
