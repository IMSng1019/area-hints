package areahint.handshake;

import areahint.config.ServerConfig;
import areahint.i18n.ServerI18nManager;
import java.net.URI;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.configuration.ServerConfigurationPacketListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.configuration.ICustomConfigurationTask;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class ServerModHandshake {
    private static IEventBus modBus;

    public static void install(IEventBus bus) { modBus = bus; }

    public static void register() {
        modBus.addListener(RegisterPayloadHandlersEvent.class, event ->
                event.registrar("1").optional().configurationBidirectional(ModHandshake.VersionPayload.TYPE,
                        ModHandshake.VersionPayload.CODEC, (reply, context) -> {
                            if (reply.protocol() == ModHandshake.PROTOCOL_VERSION
                                    && ModHandshake.isCompatible(reply.version(), ModHandshake.localVersion())) {
                                context.finishCurrentTask(RequireMod.TYPE);
                            } else {
                                context.disconnect(requiredModMessage());
                            }
                        }, (query, context) -> context.reply(localPayload())));
        modBus.addListener(RegisterConfigurationTasksEvent.class, event -> {
            if (ServerConfig.isForceUseAreahint()) event.register(new RequireMod(event.getListener()));
        });
    }

    private static ModHandshake.VersionPayload localPayload() {
        return new ModHandshake.VersionPayload(ModHandshake.PROTOCOL_VERSION, ModHandshake.localVersion());
    }

    private record RequireMod(ServerConfigurationPacketListener listener) implements ICustomConfigurationTask {
        private static final Type TYPE = new Type(ModHandshake.CHANNEL);

        public Type type() { return TYPE; }

        public void run(Consumer<CustomPacketPayload> sender) {
            if (listener.hasChannel(ModHandshake.VersionPayload.TYPE)) sender.accept(localPayload());
            else listener.disconnect(requiredModMessage());
        }
    }

    private static Component requiredModMessage() {
        String message = ServerI18nManager.translate("message.handshake.required", ModHandshake.localVersion());
        var link = Style.EMPTY.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent.OpenUrl(URI.create(ModHandshake.DOWNLOAD_URL)));
        return Component.literal(message).append(Component.literal(ModHandshake.DOWNLOAD_URL).setStyle(link));
    }
}
