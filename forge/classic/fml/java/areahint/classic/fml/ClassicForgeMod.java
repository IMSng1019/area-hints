package areahint.classic.fml;

import areahint.classic.ClassicAreas;
import areahint.classic.ClassicAreaLog;
import areahint.classic.ClassicCommands;
import areahint.classic.ClassicCompletions;
import areahint.classic.ClassicEasyAdd;
import areahint.classic.ClassicIntegrations;
import areahint.classic.ClassicLanguage;
import areahint.classic.ClassicServerSettings;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.command.CommandSource;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityClassification;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.play.server.STitlePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraft.world.World;
import net.minecraft.world.server.ServerWorld;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingSpawnEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Event;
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
    private static volatile ClassicAreas areas;
    private ClassicAreaLog activity;
    private final EditorChannel editor = new EditorChannel(this);
    private final GameActions game = new GameActions();
    private final areahint.classic.ClassicApiServer<ServerPlayerEntity> api = new areahint.classic.ClassicApiServer<>(
            p -> new areahint.api.internal.Position(p,ClassicPlatform.dimension(p),ClassicPlatform.x(p),ClassicPlatform.y(p),ClassicPlatform.z(p)),
            p -> p.getGameProfile().getName(),p -> p.hasPermissionLevel(2),EditorChannel.MAX);
    private final java.util.Set<UUID> debug = new java.util.HashSet<>();
    private final Map<UUID,Integer> intervals = new HashMap<>();
    private final Map<UUID, String> subscribers = new HashMap<>();
    private final Map<UUID,Long> synced = new HashMap<>();

    public ClassicForgeMod() {
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new ClassicPlatform(this));
    }

    @SubscribeEvent
    public void starting(FMLServerStartingEvent event) {
        api.start();
        try {
            loadAreas(event.getServer());
        } catch (IOException failure) {
            api.failed(failure);
            LOGGER.error("无法读取域名配置，可在修正文件后执行 /areahint reload", failure);
        }
    }

    @SubscribeEvent
    public void stopped(FMLServerStoppedEvent event) {
        api.stop();
        if (activity != null) activity.close();
        activity = null;
        areas = null;
        lastTitle.clear();
        editor.reset();
        subscribers.clear();
        synced.clear();
        game.reset();
        debug.clear();
        intervals.clear();
        ClassicIntegrations.stop();
    }

    @SubscribeEvent
    public void join(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getPlayer() instanceof ServerPlayerEntity)
            api.join(event.getPlayer().getUniqueID(),(ServerPlayerEntity)event.getPlayer(),false);
        registerDimension(event);
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getPlayer() instanceof ServerPlayerEntity)
            api.join(event.getPlayer().getUniqueID(),(ServerPlayerEntity)event.getPlayer(),true);
    }

    @SubscribeEvent
    public void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) { registerDimension(event); }

    private static boolean blocksMobSpawn(World world, Entity mob, double x, double y, double z) {
        double minLevel = ClassicServerSettings.getPreventMobSpawning();
        ClassicAreas current = areas;
        return minLevel >= 0.5 && current != null && world instanceof ServerWorld && mob instanceof LivingEntity
                && mob.getClassification(false) == EntityClassification.MONSTER
                && current.blocksMobSpawn(ClassicPlatform.dimension((ServerWorld) world), minLevel, x, y, z);
    }

    /** 新区块的结构生物会直接写入原型区块，须在序列化之前检查其实际出生点。 */
    public static boolean blocksWorldGenSpawn(Entity mob) {
        return blocksMobSpawn(mob.getEntityWorld(), mob, ClassicPlatform.x(mob), ClassicPlatform.y(mob), ClassicPlatform.z(mob));
    }

    @SubscribeEvent
    public void checkSpawn(LivingSpawnEvent.CheckSpawn event) {
        LivingEntity mob = event.getEntityLiving();
        if (blocksMobSpawn(mob.getEntityWorld(), mob, event.getX(), event.getY(), event.getZ())) {
            event.setResult(Event.Result.DENY);
        }
    }

    @SubscribeEvent
    public void joinWorld(EntityJoinWorldEvent event) {
        Entity mob = event.getEntity();
        // 区块读档先设置 addedToChunk，新加入世界的实体在事件成功后才进入区块。
        if (!mob.addedToChunk && blocksMobSpawn(event.getWorld(), mob,
                ClassicPlatform.x(mob), ClassicPlatform.y(mob), ClassicPlatform.z(mob))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void finishWorldTick(TickEvent.WorldTickEvent event) {
        double minLevel = ClassicServerSettings.getPreventMobSpawning();
        if (event.phase != TickEvent.Phase.END || minLevel < 1 || areas == null || !(event.world instanceof ServerWorld)) return;
        ServerWorld world = (ServerWorld) event.world;
        String dimension = ClassicPlatform.dimension(world);
        if (!areas.hasMobBoundaries(dimension, minLevel)) return;
        // 检查怪物这一刻的实际位移，碰撞修正后即使一步越过狭窄域名也会回到原位。
        world.getEntities().forEach(mob -> {
            if (mob.ticksExisted > 0 && mob instanceof LivingEntity && mob.isAlive()
                    && mob.getClassification(false) == EntityClassification.MONSTER
                    && areas.blocksMobEntry(dimension, minLevel, mob.lastTickPosX, mob.lastTickPosY, mob.lastTickPosZ,
                            ClassicPlatform.x(mob), ClassicPlatform.y(mob), ClassicPlatform.z(mob))) {
                mob.setPositionAndUpdate(mob.lastTickPosX, mob.lastTickPosY, mob.lastTickPosZ);
                mob.setMotion(0, 0, 0);
                mob.velocityChanged = true;
            }
        });
    }

    private void registerDimension(PlayerEvent event) {
        if (areas == null || !(event.getPlayer() instanceof ServerPlayerEntity)) return;
        ServerPlayerEntity player = (ServerPlayerEntity)event.getPlayer();
        try {
            if (areas.registerDimension(ClassicPlatform.dimension(player))) feedback(player.getCommandSource(),"/areahint firstdimname ");
        } catch (IOException failure) { LOGGER.warn("无法登记维度",failure); }
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getPlayer() instanceof ServerPlayerEntity) {
            api.leave(event.getPlayer().getUniqueID());
            if (activity != null) activity.leave(event.getPlayer().getUniqueID());
            lastTitle.remove(event.getPlayer().getUniqueID());
            subscribers.remove(event.getPlayer().getUniqueID());
            synced.remove(event.getPlayer().getUniqueID());
            editor.logout(event.getPlayer().getUniqueID());
            game.forget(event.getPlayer().getUniqueID());
            debug.remove(event.getPlayer().getUniqueID());
            intervals.remove(event.getPlayer().getUniqueID());
            if (areas != null) ClassicCommands.logout(areas,event.getPlayer().getUniqueID());
        }
    }

    @SubscribeEvent
    public void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayerEntity)
                || areas == null) return;
        ServerPlayerEntity player = (ServerPlayerEntity) event.player;
        if (player.ticksExisted % 20 == 0) {
            if (ClassicPlatform.dimension(player).equals(subscribers.get(player.getUniqueID()))
                    && synced.getOrDefault(player.getUniqueID(),-1L) != areas.dataVersion()) sendSnapshot(player);
            if (activity != null) activity.sample(areas,player.getUniqueID(),player.getGameProfile().getName(),
                    ClassicPlatform.dimension(player),ClassicPlatform.x(player),ClassicPlatform.y(player),ClassicPlatform.z(player));
            game.enforce(areas,player);
            String returned = areas.pollReview(player.getUniqueID());
            if (returned != null) feedback(player.getCommandSource(),"/areahint approval show "+returned);
        }
        if (ClassicServerSettings.isForceUseAreahint() && player.ticksExisted >= 200 && !subscribers.containsKey(player.getUniqueID())) {
            player.connection.disconnect(new TranslationTextComponent("message.handshake.required","4.8.9"));
            return;
        }
        if (player.getTags().contains(DISABLED_TAG)) return;
        if (player.ticksExisted % intervals.getOrDefault(player.getUniqueID(),5) != 0) return;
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
            if (subscribers.containsKey(player.getUniqueID())) {
                JsonObject data = new JsonObject();
                data.addProperty("title",title);
                data.addProperty("subtitle",subtitle);
                String name = areas.areaNameAt(dimension,ClassicPlatform.x(player),ClassicPlatform.y(player),ClassicPlatform.z(player));
                data.addProperty("name",name);
                if (name == null) data.addProperty("color",areas.dimensionColor(dimension));
                else {
                    JsonObject record = areas.area(dimension,name);
                    if (record != null) {
                        data.add("color",record.get("color"));
                        data.add("subtitlecolor",record.get("subtitlecolor"));
                    }
                }
                EditorChannel.toClient(player,"hint",data.toString());
                return;
            }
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
                .executes(ctx -> {
                    CommandSource source = ctx.getSource();
                    if (source.getEntity() instanceof ServerPlayerEntity && subscribers.containsKey(source.getEntity().getUniqueID())) {
                        if (!permitted(source,"help",false)) return denied(source);
                        EditorChannel.toClient((ServerPlayerEntity)source.getEntity(),"menu","");
                        return 1;
                    }
                    return help(source);
                })
                .then(literal("help").executes(ctx -> help(ctx.getSource())))
                .then(literal("editviz").executes(ctx -> open(ctx.getSource(), "vizedit")))
                .then(literal("vizedit").executes(ctx -> open(ctx.getSource(), "vizedit")))
                .then(literal("boundviz").executes(ctx -> open(ctx.getSource(), "boundviz")))
                .then(literal("on").executes(ctx -> toggle(ctx.getSource(), true)))
                .then(literal("off").executes(ctx -> toggle(ctx.getSource(), false)))
                .then(literal("api").requires(source -> permitted(source,"api",true))
                        .executes(ctx -> {
                            ctx.getSource().sendFeedback(new StringTextComponent(areahint.api.v1.AreasHintApi.diagnostics()),false);
                            return 1;
                        }))
                .then(literal("reload").requires(source -> permitted(source,"reload",false))
                        .executes(ctx -> reload(ctx.getSource())))
                .then(literal("serverlanguage").requires(source -> source.getEntity() instanceof ServerPlayerEntity
                        ? ClassicIntegrations.permission(source.getEntity().getUniqueID(),"serverlanguage",source.hasPermissionLevel(4)) : source.hasPermissionLevel(4))
                        .then(argument("language",StringArgumentType.word()).suggests((ctx,builder) -> {
                            String[] words={"serverlanguage",builder.getRemaining()};
                            for (String locale : ClassicCompletions.suggest(areas,ClassicAreas.dimension(0),words,c -> canUse(ctx.getSource(),c)))
                                builder.suggest(locale);
                            return builder.buildFuture();
                        }).executes(ctx -> {
                            String locale = StringArgumentType.getString(ctx,"language");
                            try {
                                ClassicLanguage.setServer(locale);
                                String message = ClassicLanguage.server("command.success.serverlanguage",locale);
                                LOGGER.info(message);
                                feedback(ctx.getSource(),message);
                                return 1;
                            } catch (IOException invalid) { return reportUnavailable(ctx.getSource()); }
                        })))
                .then(literal("add").requires(source -> permitted(source,"add",true))
                        .then(argument("json", StringArgumentType.greedyString())
                                .executes(ctx -> add(ctx.getSource(), StringArgumentType.getString(ctx, "json"))))));
        new ClassicCommandTree<>(dispatcher,new ClassicCommandTree.Handler<CommandSource>() {
            public boolean allowed(CommandSource source,String command) { return canUse(source,command); }
            public int execute(CommandSource source,String[] words) throws CommandSyntaxException { return dispatch(source,words); }
            public List<String> suggest(CommandSource source,String[] words) {
                String dim=source.getEntity() instanceof ServerPlayerEntity
                        ? ClassicPlatform.dimension((ServerPlayerEntity)source.getEntity()) : ClassicAreas.dimension(0);
                return ClassicCompletions.suggest(areas,dim,words,command -> canUse(source,command));
            }
        },net.minecraft.command.arguments.ResourceLocationArgument.resourceLocation()).register();
    }

    private int help(CommandSource source) {
        if (!permitted(source,"help",false)) return denied(source);
        for (String cmd : areahint.classic.ClassicMenu.commands("")) {
            if (canUse(source,cmd)) source.sendFeedback(new TranslationTextComponent(areahint.classic.ClassicMenu.label(cmd)),false);
        }
        return 1;
    }

    private int toggle(CommandSource source, boolean enabled) throws CommandSyntaxException {
        if (!permitted(source,enabled ? "on" : "off",false)) return denied(source);
        ServerPlayerEntity player = source.asPlayer();
        if (enabled) {
            player.removeTag(DISABLED_TAG);
        } else if (!player.getTags().contains(DISABLED_TAG) && !player.addTag(DISABLED_TAG)) {
            // 原版玩家标签有数量上限，存储失败时不能报告已关闭。
            source.sendErrorMessage(new TranslationTextComponent("commands.tag.add.failed"));
            return 0;
        }
        clearTitle(player);
        if (subscribers.containsKey(player.getUniqueID())) {
            EditorChannel.toClient(player,"enabled",String.valueOf(enabled));
            sendPolicy(player);
        }
        source.sendFeedback(new TranslationTextComponent(enabled ? "command.button.area" : "command.error.area"), false);
        return 1;
    }

    private void clearTitle(ServerPlayerEntity player) {
        if (lastTitle.remove(player.getUniqueID()) != null) {
            if (subscribers.containsKey(player.getUniqueID())) EditorChannel.toClient(player,"clear","");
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
        ClassicServerSettings.load(FMLPaths.CONFIGDIR.get().toFile(),server.getGameType().getName());
        if (areas == null) {
            String name = ClassicPlatform.worldName(server);
            if (name == null || name.trim().isEmpty() || "world".equals(name)) name = server.getMOTD();
            if (name == null || name.trim().isEmpty()) name = "Server";
            boolean integrated = !server.isDedicatedServer();
            areas = ClassicAreas.open(FMLPaths.CONFIGDIR.get().toFile(), name, () -> integrated && !server.getPublic(), integrated);
            api.bind(areas);
        } else {
            areas.reloadCommand();
        }
        ClassicIntegrations.start(areas,ClassicPlatform.root(server));
        if (activity == null) activity = new ClassicAreaLog(FMLPaths.GAMEDIR.get().resolve("areas-hint"),true);
        game.reset();
    }

    private int reload(CommandSource source) {
        try {
            loadAreas(source.getServer());
            areahint.api.internal.ApiRuntime.SERVER.reloaded();
            broadcast(source.getServer(), null);
            source.sendFeedback(new TranslationTextComponent("message.message.general_51"), false);
            LOGGER.info(ClassicLanguage.server("message.message.general_51"));
            return 1;
        } catch (IOException failure) {
            LOGGER.error("无法重新加载域名配置", failure);
            return reportUnavailable(source);
        }
    }

    private int add(CommandSource source, String json) throws CommandSyntaxException {
        if (areas == null) return reportUnavailable(source);
        try {
            ServerPlayerEntity player = source.getEntity() instanceof ServerPlayerEntity ? (ServerPlayerEntity)source.getEntity() : null;
            String dim = player == null ? ClassicPlatform.dimension(source.getWorld()) : ClassicPlatform.dimension(player);
            String name = areas.submitAdd(dim,json,player == null ? null : player.getUniqueID(),
                    player == null ? source.getName() : player.getGameProfile().getName(),player == null || player.hasPermissionLevel(2));
            broadcast(source.getServer(), dim);
            boolean submitted = player != null && areas.approvalEnabled(false) && !player.hasPermissionLevel(2);
            source.sendFeedback(new TranslationTextComponent(submitted ? "approval.message.submitted" : "command.success.area.add")
                    .appendSibling(new StringTextComponent(" " + displayText(name))), false);
            if (!submitted) ClassicIntegrations.changed();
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
        if (!permitted(source,action,false)) return denied(source);
        ServerPlayerEntity player = source.asPlayer();
        if (areas == null) return reportUnavailable(source);
        initialSync(player);
        EditorChannel.toClient(player, action, "");
        return 1;
    }

    void initialSync(ServerPlayerEntity player) {
        if (areas == null) return;
        String dimension = ClassicPlatform.dimension(player);
        if (!dimension.equals(subscribers.put(player.getUniqueID(), dimension))) {
            clearTitle(player);
            sendSnapshot(player);
        }
    }

    private void sendPolicy(ServerPlayerEntity player) {
        String dimension=ClassicPlatform.dimension(player);
        JsonObject policy=areas.clientPolicy(dimension,!player.getTags().contains(DISABLED_TAG));
        EditorChannel.toClient(player,"policy",policy.toString());
    }

    private void sendSnapshot(ServerPlayerEntity player) {
        synced.put(player.getUniqueID(),areas.dataVersion());
        sendPolicy(player);
        if (!EditorChannel.toClient(player, EditorChannel.SYNC, areas.snapshot(ClassicPlatform.dimension(player)))) {
            EditorChannel.toClient(player, EditorChannel.ERROR, "vizedit.error.size");
        }
        if (!EditorChannel.toClient(player,"descriptions",areas.descriptionSnapshot(ClassicPlatform.dimension(player))))
            EditorChannel.toClient(player,EditorChannel.ERROR,"vizedit.error.size");
    }

    private void broadcast(MinecraftServer server, String dimension) {
        for (ServerPlayerEntity player : server.getPlayerList().getPlayers()) {
            String current = ClassicPlatform.dimension(player);
            if (current.equals(subscribers.get(player.getUniqueID())) && (dimension == null || current.equals(dimension))) {
                sendSnapshot(player);
            }
        }
    }

    void menu(ServerPlayerEntity player, String dimension, String request) {
        if (areas==null || !dimension.equals(ClassicPlatform.dimension(player))) return;
        String result=areahint.classic.ClassicMenuServer.handle(areas,dimension,player.getUniqueID(),
                player.getGameProfile().getName(),player.hasPermissionLevel(2),request);
        EditorChannel.toClient(player,"menu_reply",result);
        com.google.gson.JsonObject response=new com.google.gson.JsonParser().parse(result).getAsJsonObject();
        if (response.has("refresh") && response.get("refresh").getAsBoolean()) {
            broadcast(player.getServer(),null);
            ClassicIntegrations.changed();
        }
    }

    void save(ServerPlayerEntity player,String dimension,String request,boolean createOnly) {
        if (areas == null || !dimension.equals(ClassicPlatform.dimension(player))) return;
        try {
            String name = areas.submitEdit(dimension,request,player.getUniqueID(),player.getGameProfile().getName(),player.hasPermissionLevel(2),createOnly);
            broadcast(player.getServer(), dimension);
            boolean submitted = areas.approvalEnabled(false) && !player.hasPermissionLevel(2);
            EditorChannel.toClient(player, submitted ? "submitted" : EditorChannel.SAVED, name);
            if (!submitted) ClassicIntegrations.changed();
        } catch (IOException failure) {
            LOGGER.warn("域名草稿保存失败：{}", failure.getMessage());
            EditorChannel.toClient(player, EditorChannel.ERROR, failure.getMessage());
        }
    }

    @SubscribeEvent public void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && areas != null) {
            ClassicIntegrations.tick();
            api.tick();
        }
    }

    private static boolean permitted(CommandSource source,String cmd,boolean restricted) {
        boolean fallback = !restricted || source.hasPermissionLevel(2);
        return source.getEntity() instanceof ServerPlayerEntity
                ? ClassicIntegrations.permission(source.getEntity().getUniqueID(),cmd,fallback) : fallback;
    }

    private static boolean canUse(CommandSource source,String command) {
        boolean fallback = source.hasPermissionLevel(ClassicCompletions.level(command));
        return source.getEntity() instanceof ServerPlayerEntity
                ? ClassicIntegrations.permission(source.getEntity().getUniqueID(),ClassicCompletions.node(command),fallback) : fallback;
    }

    private int denied(CommandSource source) {
        source.sendErrorMessage(new TranslationTextComponent("vizedit.error.denied"));
        return 0;
    }

    private int dispatch(CommandSource source,String[] args) throws CommandSyntaxException {
        String cmd=args[0];
        String raw=String.join(" ",java.util.Arrays.copyOfRange(args,1,args.length));
        ServerPlayerEntity player = source.asPlayer();
        if (areas == null) return reportUnavailable(source);
        String dim = ClassicPlatform.dimension(player);

        String beforeSnapshot = areas.snapshot(dim);
        try {
            String review=areahint.classic.ClassicMenuServer.reviewPage(args);
            if (review!=null && subscribers.containsKey(player.getUniqueID())) {
                if (!permitted(source,"approval",false)) return denied(source);
                EditorChannel.toClient(player,"menu_text",review);
                return 1;
            }
            if (ClassicCommands.execute(areas,dim,player.getUniqueID(),player.getGameProfile().getName(),player.hasPermissionLevel(2),args,
                    line -> feedback(source,line))) {
                if (subscribers.containsKey(player.getUniqueID())) {
                    JsonObject form=areahint.classic.ClassicMenuServer.descriptionForm(areas,dim,player.getUniqueID(),args);
                    if (form!=null) EditorChannel.toClient(player,"menu_text",form.toString());
                }
                if (!beforeSnapshot.equals(areas.snapshot(dim)) || cmd.contains("description") || "approval".equals(cmd)) {
                    broadcast(source.getServer(),dim);
                    ClassicIntegrations.changed();
                }
            } else if ("tcp".equals(cmd) || "udp".equals(cmd)) {
                if (!permitted(source,"teleport",false)) return denied(source);
                if (raw.isEmpty()) {
                    for (com.google.gson.JsonElement e : new com.google.gson.JsonParser().parse(areas.snapshot(dim)).getAsJsonArray())
                        source.sendFeedback(new StringTextComponent(displayText(e.getAsJsonObject().get("name").getAsString())),false);
                } else {
                    String name = raw.replaceFirst("^\"(.*)\"$","$1");
                    JsonObject target;
                    net.minecraft.world.server.ServerWorld world = player.getServerWorld();
                    if ("tcp".equals(cmd) && args.length >= 3 && "approval".equals(args[1])) {
                        int index;
                        try { index = args.length < 4 ? 0 : Integer.parseInt(args[3]); }
                        catch (NumberFormatException invalid) { throw new IOException("approval.error.index"); }
                        boolean operator = player.hasPermissionLevel(2);
                        String targetDimension = areas.previewDimension(args[2],player.getUniqueID(),operator);
                        if (targetDimension == null) throw new IOException("approval.error.preview_unavailable");
                        target = areas.preview(targetDimension,args[2],index,player.getUniqueID(),operator);
                        // 预览的地形、世界边界和最终传送必须使用申请中记录的同一个世界。
                        world = ClassicPlatform.world(source.getServer(),targetDimension);
                        if (world == null) throw new IOException("approval.error.preview_unavailable");
                        name = target.get("name").getAsString();
                    } else target = areas.area(dim,name);
                    if (target == null || !GameActions.teleport(target,player,world,"udp".equals(cmd))) {
                        source.sendErrorMessage(new TranslationTextComponent(target == null ? "teleport.server.error.area_not_found" : "teleport.server.error.no_landing",name));
                        return 0;
                    }
                }
            } else if ("description".equals(cmd)) {
                GameActions.description(areas,player);
            } else if ("debug".equals(cmd)) {
                if (!permitted(source,cmd,true)) return denied(source);
                if ("off".equals(raw) || raw.isEmpty() && debug.contains(player.getUniqueID())) debug.remove(player.getUniqueID());
                else if ("on".equals(raw) || raw.isEmpty()) debug.add(player.getUniqueID());
                if (subscribers.containsKey(player.getUniqueID())) EditorChannel.toClient(player,"config","debug "+(debug.contains(player.getUniqueID()) ? "on" : "off"));
                source.sendFeedback(new TranslationTextComponent(debug.contains(player.getUniqueID()) ? "debug.hint.general" : "debug.hint.general_2"),false);
            } else {
                String action = ClassicEasyAdd.isCommand(cmd) ? "easyadd" : cmd;
                if (!permitted(source,action,false)) return denied(source);
                initialSync(player);
                EditorChannel.toClient(player,"easyadd".equals(action) ? "easyargs" : "config",cmd+" "+raw);
            }
            return 1;
        } catch (IOException failure) {
            source.sendErrorMessage(new TranslationTextComponent(failure.getMessage()));
            return 0;
        }
    }

    @SubscribeEvent
    public void chat(net.minecraftforge.event.ServerChatEvent event) {
        ServerPlayerEntity player = event.getPlayer();
        CommandSource source = player.getCommandSource();
        try {
            String[] args = ClassicCommands.chatInput(areas,ClassicPlatform.dimension(player),player.getUniqueID(),event.getMessage());
            if (args == null) return;
            event.setCanceled(true);
            if (args.length == 0) source.sendFeedback(new TranslationTextComponent("command.prompt.altitude_2"),false);
            else {
                if (dispatch(source,args) == 1 && "sethigh".equals(args[0]) && "custom".equals(args[1]))
                    dispatch(source,new String[]{"sethigh","confirm"});
            }
        } catch (IOException | CommandSyntaxException invalid) {
            event.setCanceled(true);
            source.sendErrorMessage(new TranslationTextComponent(invalid.getMessage()));
        }
    }

    void recordOrDescribe(ServerPlayerEntity player, boolean descriptionOnly) {
        if (areas == null) return;
        String dim = ClassicPlatform.dimension(player);
        if (!descriptionOnly && ClassicCommands.record(areas,dim,player.getUniqueID(),ClassicPlatform.x(player),ClassicPlatform.z(player))) {
            EditorChannel.toClient(player,"notice","easyadd.message.coordinate.record");
        } else try { GameActions.description(areas,player); }
        catch (IOException failure) { EditorChannel.toClient(player,EditorChannel.ERROR,"vizedit.error.storage"); }
    }

    void setFrequency(ServerPlayerEntity player,double frequency) {
        if (Double.isFinite(frequency) && frequency >= 1 && frequency <= 60)
            intervals.put(player.getUniqueID(),Math.max(1,(int)Math.round(20/frequency)));
    }

    private static void feedback(CommandSource source,String line) {
        StringTextComponent text = new StringTextComponent(displayText(line));
        if (line.startsWith("/areahint ") && line.length() <= 256) {
            text.setStyle(text.getStyle().setClickEvent(new net.minecraft.util.text.event.ClickEvent(
                    net.minecraft.util.text.event.ClickEvent.Action.SUGGEST_COMMAND,line)));
        }
        source.sendFeedback(text,false);
    }
}
