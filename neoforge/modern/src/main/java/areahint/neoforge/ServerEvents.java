package areahint.neoforge;

import areahint.util.ServerPlayerCompat;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** 将域名模组使用的服务器回调绑定到 NeoForge 游戏事件总线。 */
public final class ServerEvents {
    private ServerEvents() {}

    public interface Registration<T> {
        void register(T listener);
    }

    public interface Callback<A, B, C> {
        void accept(A first, B second, C third);
    }

    public static final class ServerLifecycleEvents {
        public static final Registration<Consumer<MinecraftServer>> SERVER_STARTING = listener ->
                NeoForge.EVENT_BUS.addListener(ServerStartingEvent.class, e -> listener.accept(e.getServer()));
        public static final Registration<Consumer<MinecraftServer>> SERVER_STARTED = listener ->
                NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, e -> listener.accept(e.getServer()));
        public static final Registration<Consumer<MinecraftServer>> SERVER_STOPPED = listener ->
                NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, e -> listener.accept(e.getServer()));
    }

    public static final class ServerTickEvents {
        public static final Registration<Consumer<MinecraftServer>> END_SERVER_TICK = listener ->
                NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> listener.accept(event.getServer()));
    }

    public static final class CommandRegistrationCallback {
        public static final Registration<Callback<CommandDispatcher<CommandSourceStack>, CommandBuildContext,
                Commands.CommandSelection>> EVENT = listener ->
                NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, e ->
                        listener.accept(e.getDispatcher(), e.getBuildContext(), e.getCommandSelection()));
    }

    public static final class ServerPlayConnectionEvents {
        public static final Registration<Callback<ServerGamePacketListenerImpl, PlayerEvent.PlayerLoggedInEvent, MinecraftServer>> JOIN =
                listener -> NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
                    if (event.getEntity() instanceof ServerPlayer player) {
                        listener.accept(player.connection, event, ServerPlayerCompat.server(player));
                    }
                });

        public static final Registration<BiConsumer<ServerGamePacketListenerImpl, MinecraftServer>> DISCONNECT =
                listener -> NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
                    if (event.getEntity() instanceof ServerPlayer player) {
                        listener.accept(player.connection, ServerPlayerCompat.server(player));
                    }
                });
    }

    public static final class ServerEntityLevelChangeEvents {
        public static final Registration<Callback<ServerPlayer, ServerLevel, ServerLevel>> AFTER_PLAYER_CHANGE_LEVEL =
                listener -> NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, event -> {
                    if (event.getEntity() instanceof ServerPlayer player) {
                        MinecraftServer server = ServerPlayerCompat.server(player);
                        listener.accept(player, server.getLevel(event.getFrom()), server.getLevel(event.getTo()));
                    }
                });
    }

    public static final class ServerPlayerEvents {
        // 等网络连接和重生坐标就绪后，才重新计算新玩家实体所在域名的游戏模式。
        public static final Registration<Callback<PlayerEvent.PlayerRespawnEvent, ServerPlayer, Boolean>> AFTER_RESPAWN =
                listener -> NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerRespawnEvent.class, event -> {
                    if (event.getEntity() instanceof ServerPlayer player) {
                        listener.accept(event, player, event.isEndConquered());
                    }
                });
    }
}
