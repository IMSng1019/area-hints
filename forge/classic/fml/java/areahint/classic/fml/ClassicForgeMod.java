package areahint.classic.fml;

import areahint.classic.ClassicAreas;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.command.CommandSource;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.play.server.STitlePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.server.FMLServerStartingEvent;
import net.minecraftforge.fml.event.server.FMLServerStoppedEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static net.minecraft.command.Commands.argument;
import static net.minecraft.command.Commands.literal;

/** Forge 28 和 36 共用的域名提示与服务端命令。 */
@Mod("areas_hint")
public final class ClassicForgeMod {
    private static final Logger LOGGER = LogManager.getLogger("areas_hint");
    private static final String DISABLED_TAG = "areas_hint.disabled";
    private final Map<UUID, String> lastTitle = new HashMap<>();
    private ClassicAreas areas;
    private final EditorChannel editor = new EditorChannel(this);
    private final Map<UUID, String> subscribers = new HashMap<>();

    public ClassicForgeMod() {
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new ClassicPlatform(this));
    }

    @SubscribeEvent
    public void starting(FMLServerStartingEvent event) {
        try {
            loadAreas(event.getServer());
        } catch (IOException failure) {
            LOGGER.error("无法读取域名配置，可在修正文件后执行 /areahint reload", failure);
        }
    }

    @SubscribeEvent
    public void stopped(FMLServerStoppedEvent event) {
        areas = null;
        lastTitle.clear();
        editor.reset();
        subscribers.clear();
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getPlayer() instanceof ServerPlayerEntity) {
            lastTitle.remove(event.getPlayer().getUniqueID());
            subscribers.remove(event.getPlayer().getUniqueID());
            editor.logout(event.getPlayer().getUniqueID());
        }
    }

    @SubscribeEvent
    public void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayerEntity)
                || areas == null || event.player.ticksExisted % 5 != 0) return;
        ServerPlayerEntity player = (ServerPlayerEntity) event.player;
        if (player.getTags().contains(DISABLED_TAG)) return;
        String dimension = ClassicPlatform.dimension(player);
        ClassicAreas.Hint hint = ClassicPlatform.hint(areas, dimension, player);
        if (hint.title == null || hint.title.isEmpty()) {
            clearTitle(player);
            return;
        }
        // 切换到显示名相同的其他维度时也要提示，停留在同一个域名时只发送一次。
        String title = displayText(hint.title);
        String subtitle = displayText(hint.subtitle);
        String key = dimension + '\0' + title + '\0' + subtitle;
        if (!key.equals(lastTitle.put(player.getUniqueID(), key))) {
            player.connection.sendPacket(new STitlePacket(10, 50, 10));
            // 原版客户端保留上一条副标题，无副标题时也发送空文本覆盖。
            player.connection.sendPacket(new STitlePacket(STitlePacket.Type.SUBTITLE,
                    new StringTextComponent(subtitle)));
            player.connection.sendPacket(new STitlePacket(STitlePacket.Type.TITLE, new StringTextComponent(title)));
        }
    }

    private static String displayText(String value) {
        // 给原版数据包的 JSON 转义留足空间，截断文本时保留完整的 Unicode 字符。
        if (value == null) return "";
        if (value.length() <= 1024) return value;
        int end = Character.isHighSurrogate(value.charAt(1023)) ? 1023 : 1024;
        return value.substring(0, end);
    }

    void registerCommands(CommandDispatcher<CommandSource> dispatcher) {
        dispatcher.register(literal("areahint")
                .executes(ctx -> help(ctx.getSource()))
                .then(literal("help").executes(ctx -> help(ctx.getSource())))
                .then(literal("easyadd").executes(ctx -> open(ctx.getSource(), "easyadd")))
                .then(literal("addarea").executes(ctx -> open(ctx.getSource(), "easyadd")))
                .then(literal("editviz").executes(ctx -> open(ctx.getSource(), "vizedit")))
                .then(literal("vizedit").executes(ctx -> open(ctx.getSource(), "vizedit")))
                .then(literal("boundviz").executes(ctx -> open(ctx.getSource(), "boundviz")))
                .then(literal("on").executes(ctx -> toggle(ctx.getSource(), true)))
                .then(literal("off").executes(ctx -> toggle(ctx.getSource(), false)))
                .then(literal("check").executes(ctx -> check(ctx.getSource())))
                .then(literal("reload").requires(source -> source.hasPermissionLevel(2))
                        .executes(ctx -> reload(ctx.getSource())))
                .then(literal("add").requires(source -> source.hasPermissionLevel(2))
                        .then(argument("json", StringArgumentType.greedyString())
                                .executes(ctx -> add(ctx.getSource(), StringArgumentType.getString(ctx, "json"))))));
    }

    private int help(CommandSource source) {
        source.sendFeedback(new StringTextComponent("/areahint on | off | check | easyadd | editviz | boundviz | help"), false);
        if (source.hasPermissionLevel(2)) {
            source.sendFeedback(new TranslationTextComponent("help.command.reload"), false);
            source.sendFeedback(new TranslationTextComponent("help.command.add"), false);
        }
        return 1;
    }

    private int toggle(CommandSource source, boolean enabled) throws CommandSyntaxException {
        ServerPlayerEntity player = source.asPlayer();
        if (enabled) {
            player.removeTag(DISABLED_TAG);
        } else if (!player.getTags().contains(DISABLED_TAG) && !player.addTag(DISABLED_TAG)) {
            // 原版玩家标签有数量上限，存储失败时不能报告已关闭。
            source.sendErrorMessage(new TranslationTextComponent("commands.tag.add.failed"));
            return 0;
        }
        clearTitle(player);
        source.sendFeedback(new TranslationTextComponent(enabled ? "command.button.area" : "command.error.area"), false);
        return 1;
    }

    private void clearTitle(ServerPlayerEntity player) {
        if (lastTitle.remove(player.getUniqueID()) != null) {
            player.connection.sendPacket(new STitlePacket(STitlePacket.Type.CLEAR, new StringTextComponent("")));
        }
    }

    private int check(CommandSource source) throws CommandSyntaxException {
        ServerPlayerEntity player = source.asPlayer();
        if (areas == null) return reportUnavailable(source);
        List<String> names = areas.names(ClassicPlatform.dimension(player));
        if (names.isEmpty()) {
            source.sendFeedback(new TranslationTextComponent("commandui.common.no_areas"), false);
        } else {
            for (String name : names) {
                source.sendFeedback(new StringTextComponent(displayText(name)), false);
            }
        }
        return names.size();
    }

    private void loadAreas(MinecraftServer server) throws IOException {
        if (areas == null) {
            String name = ClassicPlatform.worldName(server);
            if (name == null || name.trim().isEmpty() || "world".equals(name)) name = server.getMOTD();
            if (name == null || name.trim().isEmpty()) name = "Server";
            areas = ClassicAreas.open(FMLPaths.CONFIGDIR.get().toFile(), name);
        } else {
            areas.reload();
        }
    }

    private int reload(CommandSource source) {
        try {
            loadAreas(source.getServer());
            broadcast(source.getServer(), null);
            source.sendFeedback(new TranslationTextComponent("message.message.general_51"), false);
            return 1;
        } catch (IOException failure) {
            LOGGER.error("无法重新加载域名配置", failure);
            return reportUnavailable(source);
        }
    }

    private int add(CommandSource source, String json) throws CommandSyntaxException {
        ServerPlayerEntity player = source.asPlayer();
        if (areas == null) return reportUnavailable(source);
        try {
            String name = areas.add(ClassicPlatform.dimension(player), json);
            broadcast(source.getServer(), ClassicPlatform.dimension(player));
            source.sendFeedback(new TranslationTextComponent("command.success.area.add")
                    .appendSibling(new StringTextComponent(" " + displayText(name))), false);
            return 1;
        } catch (IOException failure) {
            LOGGER.warn("无法添加域名", failure);
            source.sendErrorMessage(new TranslationTextComponent("command.error.area.add"));
            return 0;
        }
    }

    private int reportUnavailable(CommandSource source) {
        source.sendErrorMessage(new TranslationTextComponent("message.error.general_60"));
        return 0;
    }

    private int open(CommandSource source, String action) throws CommandSyntaxException {
        ServerPlayerEntity player = source.asPlayer();
        if (areas == null) return reportUnavailable(source);
        initialSync(player);
        EditorChannel.toClient(player, action, "");
        return 1;
    }

    void initialSync(ServerPlayerEntity player) {
        if (areas == null) return;
        String dimension = ClassicPlatform.dimension(player);
        if (!dimension.equals(subscribers.put(player.getUniqueID(), dimension))) sendSnapshot(player);
    }

    private void sendSnapshot(ServerPlayerEntity player) {
        if (!EditorChannel.toClient(player, EditorChannel.SYNC, areas.snapshot(ClassicPlatform.dimension(player)))) {
            EditorChannel.toClient(player, EditorChannel.ERROR, "vizedit.error.size");
        }
    }

    private void broadcast(MinecraftServer server, String dimension) {
        for (ServerPlayerEntity player : server.getPlayerList().getPlayers()) {
            String current = ClassicPlatform.dimension(player);
            if (current.equals(subscribers.get(player.getUniqueID())) && (dimension == null || current.equals(dimension))) {
                sendSnapshot(player);
            }
        }
    }

    void save(ServerPlayerEntity player, String dimension, String request) {
        if (areas == null || !dimension.equals(ClassicPlatform.dimension(player))) return;
        try {
            String name = areas.edit(dimension, request, player.getGameProfile().getName(), player.hasPermissionLevel(2));
            broadcast(player.getServer(), dimension);
            EditorChannel.toClient(player, EditorChannel.SAVED, name);
        } catch (IOException failure) {
            LOGGER.warn("域名草稿保存失败：{}", failure.getMessage());
            EditorChannel.toClient(player, EditorChannel.ERROR, failure.getMessage());
        }
    }
}
