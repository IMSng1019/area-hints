package areahint.forge;

import areahint.util.ServerPlayerCompat;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** 将域名模组使用的服务器回调绑定到 Forge 游戏事件总线。 */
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
                ServerStartingEvent.BUS.addListener(e -> listener.accept(e.getServer()));
        public static final Registration<Consumer<MinecraftServer>> SERVER_STARTED = listener ->
                ServerStartedEvent.BUS.addListener(e -> listener.accept(e.getServer()));
        public static final Registration<Consumer<MinecraftServer>> SERVER_STOPPED = listener ->
                ServerStoppedEvent.BUS.addListener(e -> listener.accept(e.getServer()));
    }

    public static final class ServerTickEvents {
        public static final Registration<Consumer<MinecraftServer>> END_SERVER_TICK = listener ->
                ServerTickEvent.Post.BUS.addListener(event -> listener.accept(event.server()));
    }

    public static final class CommandRegistrationCallback {
        public static final Registration<Callback<CommandDispatcher<CommandSourceStack>, CommandBuildContext,
                Commands.CommandSelection>> EVENT = listener ->
                RegisterCommandsEvent.BUS.addListener(e ->
                        listener.accept(e.getDispatcher(), e.getBuildContext(), e.getCommandSelection()));
    }

    public static final class ServerPlayConnectionEvents {
        public static final Registration<Callback<ServerGamePacketListenerImpl, PlayerEvent.PlayerLoggedInEvent, MinecraftServer>> JOIN =
                listener -> PlayerEvent.PlayerLoggedInEvent.BUS.addListener(event -> {
                    if (event.getEntity() instanceof ServerPlayer player) {
                        listener.accept(player.connection, event, ServerPlayerCompat.server(player));
                    }
                });

        public static final Registration<BiConsumer<ServerGamePacketListenerImpl, MinecraftServer>> DISCONNECT =
                listener -> PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(event -> {
                    if (event.getEntity() instanceof ServerPlayer player) {
                        listener.accept(player.connection, ServerPlayerCompat.server(player));
                    }
                });
    }

    public static final class ServerEntityLevelChangeEvents {
        public static final Registration<Callback<ServerPlayer, ServerLevel, ServerLevel>> AFTER_PLAYER_CHANGE_LEVEL =
                listener -> PlayerEvent.PlayerChangedDimensionEvent.BUS.addListener(event -> {
                    if (event.getEntity() instanceof ServerPlayer player) {
                        MinecraftServer server = ServerPlayerCompat.server(player);
                        listener.accept(player, server.getLevel(event.getFrom()), server.getLevel(event.getTo()));
                    }
                });
    }

    public static final class ServerPlayerEvents {
        // 等网络连接和重生坐标就绪后，才重新计算新玩家实体所在域名的游戏模式。
        public static final Registration<Callback<PlayerEvent.PlayerRespawnEvent, ServerPlayer, Boolean>> AFTER_RESPAWN =
                listener -> PlayerEvent.PlayerRespawnEvent.BUS.addListener(event -> {
                    if (event.getEntity() instanceof ServerPlayer player) {
                        listener.accept(event, player, event.isEndConquered());
                    }
                });
    }
}
