package areahint.classic;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.World;
import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** 旧版 FML 的服务端状态只由逻辑服务端线程访问。 */
final class LegacyServer {
    static final String USAGE = "/areahint <easyadd|crosshairadd|editviz|boundviz|check|on|off|reload|add JSON>";
    private static final Logger LOG = LogManager.getLogger("areas_hint");
    private final Map<UUID, String> lastTitles = new HashMap<>();
    private final Map<UUID, String> lastModes = new HashMap<>();
    private final Map<UUID, Integer> lastDimensions = new HashMap<>();
    private File worldRoot;
    private String defaultMode;
    private final LegacyEditing editing = new LegacyEditing();
    final ClassicApiServer<EntityPlayerMP> api = new ClassicApiServer<>(
            p -> new areahint.api.internal.Position(p,ClassicAreas.dimension(p.dimension),p.posX,p.posY,p.posZ),
            p -> p.getGameProfile().getName(),LegacyForge::isOperator,LegacyFrames.AREA_LIMIT);
    private ClassicAreas areas;
    private ClassicAreaLog activity;
    private File configDir;
    private String worldName;
    private net.minecraft.server.MinecraftServer server;
    private final boolean supportsSpectator;

    LegacyServer() { this(true); }

    LegacyServer(boolean supportsSpectator) { this.supportsSpectator = supportsSpectator; }

    void start(net.minecraft.server.MinecraftServer server, File configDir, String levelName, String motd, File worldRoot, String defaultMode) {
        api.start();
        this.server = server;
        this.configDir = configDir;
        this.worldRoot = worldRoot;
        this.defaultMode = defaultMode;
        worldName = levelName;
        if ((levelName == null || levelName.trim().isEmpty() || "world".equals(levelName)) && motd != null && !motd.trim().isEmpty()) {
            worldName = motd;
        }
        try {
            reload();
        } catch (IOException e) {
            api.failed(e);
            // 保留目录上下文，服主可修复 JSON 后执行 reload 恢复检测。
            LOG.error("无法读取域名文件", e);
        }
    }

    private void reload() throws IOException {
        ClassicServerSettings.load(configDir, defaultMode);
        if (areas == null) {
            // 1.7–1.12 的局域网标记只存在于物理客户端的集成服务端类。
            boolean integrated = !server.isDedicatedServer();
            areas = ClassicAreas.open(configDir, worldName, () -> integrated && LegacyPersonal.isPrivateServer(server), integrated);
            api.bind(areas);
        } else {
            areas.reloadCommand();
        }
        areas.setSpectatorFallback(supportsSpectator ? null : defaultMode);
        if (activity == null) activity = new ClassicAreaLog(configDir.toPath().toAbsolutePath().getParent().resolve("areas-hint"),true);
        lastTitles.clear();
        lastModes.clear();
        lastDimensions.clear();
        ClassicIntegrations.start(areas, worldRoot);
    }

    void stop() {
        api.stop();
        if (activity != null) activity.close();
        activity = null;
        ClassicIntegrations.stop();
        lastModes.clear();
        lastDimensions.clear();
        editing.clear();
        areas = null;
        server = null;
        lastTitles.clear();
    }

    boolean blocksMobSpawn(World world, Entity mob, double x, double y, double z) {
        double minLevel = ClassicServerSettings.getPreventMobSpawning();
        return minLevel >= 0.5 && !world.isRemote && areas != null && mob instanceof EntityLivingBase
                && mob.isCreatureType(LegacyForge.MONSTERS, false)
                && areas.blocksMobSpawn(LegacyForge.dimension(world), minLevel, x, y, z);
    }

    boolean blocksMobJoin(World world, Entity mob) {
        // 读档先把实体加入所属区块；新生成的实体通过加入世界事件后才会设置此标志。
        if (mob.addedToChunk || !blocksMobSpawn(world, mob, mob.posX, mob.posY, mob.posZ)) return false;
        // 旧 FML 会忽略强制生成实体的取消结果，须让这类新怪物也失效。
        if (mob.forceSpawn) mob.setDead();
        return true;
    }

    void finishMobMovement(World world) {
        double minLevel = ClassicServerSettings.getPreventMobSpawning();
        if (world.isRemote || minLevel < 1 || areas == null) return;
        String dimension = LegacyForge.dimension(world);
        if (!areas.hasMobBoundaries(dimension, minLevel)) return;
        // 原版在实体更新前记录本刻坐标；在区块跟踪同步前复核其实际位移。
        for (Object item : world.loadedEntityList) {
            Entity mob = (Entity) item;
            if (mob.ticksExisted > 0 && !mob.isDead && mob instanceof EntityLivingBase
                    && mob.isCreatureType(LegacyForge.MONSTERS, false)
                    && areas.blocksMobEntry(dimension, minLevel, mob.lastTickPosX, mob.lastTickPosY, mob.lastTickPosZ,
                            mob.posX, mob.posY, mob.posZ)) {
                mob.setPosition(mob.lastTickPosX, mob.lastTickPosY, mob.lastTickPosZ);
                mob.motionX = mob.motionY = mob.motionZ = 0;
                mob.velocityChanged = true;
                // 只修正跨区块登记，false 会跳过实体本身的更新。
                world.updateEntityWithOptionalForce(mob, false);
            }
        }
    }

    void logout(EntityPlayerMP player) {
        api.leave(player.getUniqueID());
        if (activity != null) activity.leave(player.getUniqueID());
        if (areas != null) ClassicCommands.logout(areas,player.getUniqueID());
        lastModes.remove(player.getUniqueID());
        lastDimensions.remove(player.getUniqueID());
        editing.logout(player);
        lastTitles.remove(player.getUniqueID());
    }

    void tick(EntityPlayerMP player) {
        // 玩家每五刻检测一次，跨维度时即使域名相同也重新显示。
        UUID id = player.getUniqueID();
        if (areas == null || player.ticksExisted % 5 != 0) return;
        String dimension = ClassicAreas.dimension(player.dimension);
        if (activity != null) activity.sample(areas,id,player.getGameProfile().getName(),dimension,player.posX,player.posY,player.posZ);
        if (!Integer.valueOf(player.dimension).equals(lastDimensions.put(id,player.dimension))) {
            try {
                if (areas.registerDimension(dimension)) LegacyForge.reply(player,"","/areahint firstdimname <name>");
            } catch (IOException e) { LOG.warn(ClassicLanguage.server("message.error.general_60"),e); }
        }
        editing.tick(areas, player);
        String reviewed=areas.pollReview(id);
        if (reviewed!=null) LegacyForge.reply(player,"","/areahint approval show "+reviewed);
        if (ClassicServerSettings.isForceUseAreahint()) {
            if (player.ticksExisted >= 100 && !LegacyPeers.connected(LegacyChannel.connection(player))) {
                LegacyForge.disconnect(player);
                return;
            }
            String desired = areas.gamemodeAt(dimension, player.posX, player.posY, player.posZ);
            if (desired == null) desired = ClassicServerSettings.getDefaultGamemode();
            desired = areas.nativeGamemode(desired);
            String previous = lastModes.put(id, dimension + "/" + desired);
            if (!(dimension + "/" + desired).equals(previous)) LegacyTerrain.mode(player, desired);
        }
        if (LegacyPreferences.isDisabled(player) || LegacyPeers.connected(LegacyChannel.connection(player))) return;
        ClassicAreas.Hint hint = areas.hint(dimension, player.posX, player.posY, player.posZ);
        if (hint.title == null || hint.title.isEmpty()) {
            clear(player);
            return;
        }
        String key = dimension + '\0' + hint.title + '\0' + hint.subtitle;
        if (!key.equals(lastTitles.put(id, key))) {
            // 旧版网络包有字符串长度上限；保存的域名和副标题不作截断。
            LegacyForge.show(player, displayText(hint.title), displayText(hint.subtitle));
        }
    }

    private void clear(EntityPlayerMP player) {
        if (lastTitles.remove(player.getUniqueID()) != null) {
            if (LegacyPeers.connected(LegacyChannel.connection(player)))
                LegacyChannel.send(player,"clear\n" + ClassicAreas.dimension(player.dimension) + "\n\n");
            else LegacyForge.clear(player);
        }
    }

    private static String displayText(String text) {
        if (text == null) return "";
        if (text.length() <= 1024) return text;
        int end = Character.isHighSurrogate(text.charAt(1023)) ? 1023 : 1024;
        return text.substring(0, end);
    }

    private boolean permitted(ICommandSender sender,String command) {
        int permission = ClassicCompletions.level(command);
        String node = ClassicCompletions.node(command);
        boolean allowed = permission==0 || LegacyForge.hasLevel(sender,permission);
        return sender instanceof EntityPlayerMP ? ClassicIntegrations.permission(((EntityPlayerMP)sender).getUniqueID(),node,allowed) : allowed;
    }

    java.util.List<String> complete(ICommandSender sender,String[] args) {
        String dim = sender instanceof EntityPlayerMP ? ClassicAreas.dimension(((EntityPlayerMP)sender).dimension) : ClassicAreas.dimension(0);
        return ClassicCompletions.suggest(areas,dim,args,command -> permitted(sender,command));
    }

    boolean chat(EntityPlayerMP player,String message) {
        try {
            String[] args = ClassicCommands.chatInput(areas,ClassicAreas.dimension(player.dimension),player.getUniqueID(),message);
            if (args == null) return false;
            if (args.length == 0) LegacyForge.reply(player,"command.prompt.altitude_2","");
            else {
                command(player,args);
                if ("sethigh".equals(args[0]) && "custom".equals(args[1])) command(player,new String[]{"sethigh","confirm"});
            }
        } catch (IOException invalid) { LegacyMessages.error(player,invalid); }
        return true;
    }

    void command(ICommandSender sender, String[] args) {
        String command = args.length == 0 ? "help" : args[0];
        if (!permitted(sender,command)) {
            LegacyForge.reply(sender, "vizedit.error.denied", "");
            return;
        }
        try {
            if ("api".equals(command)) {
                LegacyForge.reply(sender,"",areahint.api.v1.AreasHintApi.diagnostics());
            } else if ("serverlanguage".equals(command)) {
                if (args.length != 2) { LegacyForge.reply(sender,"","/areahint serverlanguage <locale>"); return; }
                ClassicLanguage.setServer(args[1]);
                LegacyForge.reply(sender,"",ClassicLanguage.server("command.success.serverlanguage",args[1]));
            } else if ("reload".equals(command) && args.length == 1) {
                reload();
                areahint.api.internal.ApiRuntime.SERVER.reloaded();
                LegacyForge.reply(sender, "command.message.area.dimension", "");
            } else if ("help".equals(command) || args.length == 0) {
                if (args.length == 0 && sender instanceof EntityPlayerMP && LegacyPeers.connected(LegacyChannel.connection((EntityPlayerMP)sender))) {
                    EntityPlayerMP player = (EntityPlayerMP)sender;
                    LegacyChannel.send(player,"menu\n"+ClassicAreas.dimension(player.dimension)+"\n\n");
                } else {
                    for (String entry : ClassicMenu.commands("")) {
                        if (permitted(sender,entry)) LegacyForge.reply(sender,ClassicMenu.label(entry),"");
                    }
                }
            } else if ("add".equals(command) && args.length > 1 && !(sender instanceof EntityPlayerMP) && areas != null) {
                String json = String.join(" ",Arrays.copyOfRange(args,1,args.length));
                String name = areas.submitAdd(ClassicAreas.dimension(0),json,null,"Server",true);
                LegacyForge.reply(sender,"command.success.area.add"," " + name);
            } else if (!(sender instanceof EntityPlayerMP)) {
                LegacyForge.reply(sender, "command.error.general_10", "");
            } else {
                playerCommand((EntityPlayerMP) sender, args);
            }
        } catch (IOException e) {
            LOG.warn("域名命令执行失败", e);
            LegacyMessages.error(sender,e);
        }
    }

    private void playerCommand(EntityPlayerMP player, String[] args) throws IOException {
        UUID id = player.getUniqueID();
        String command = args[0];
        if (args.length == 1 && ("on".equals(command) || "off".equals(command))) {
            if ("on".equals(command)) {
                LegacyPreferences.setDisabled(player, false);
                lastTitles.remove(id);
                LegacyForge.reply(player, "command.message.general_26", "");
            } else {
                LegacyPreferences.setDisabled(player, true);
                clear(player);
                LegacyForge.reply(player, "command.message.general_27", "");
            }
            if (areas != null && LegacyPeers.connected(LegacyChannel.connection(player))) {
                LegacyChannel.send(player,"enabled\n"+ClassicAreas.dimension(player.dimension)+"\n\n"+"on".equals(command));
                LegacyEditing.policy(player,areas);
            }
            return;
        }
        if (areas == null) {
            LegacyForge.reply(player, "message.error.general_60", "");
            return;
        }
        String dimension = ClassicAreas.dimension(player.dimension);
        String review=ClassicMenuServer.reviewPage(args);
        if (review!=null && LegacyPeers.connected(LegacyChannel.connection(player))) {
            LegacyChannel.send(player,"menu_text\n"+dimension+"\n\n"+review);
            return;
        }
        if (ClassicCommands.execute(areas, dimension, id, player.getGameProfile().getName(), LegacyForge.isOperator(player),
                args, message -> LegacyForge.reply(player,"",message))) {
            if (LegacyPeers.connected(LegacyChannel.connection(player))) {
                JsonObject form=ClassicMenuServer.descriptionForm(areas,dimension,id,args);
                if (form!=null) LegacyChannel.send(player,"menu_text\n"+dimension+"\n\n"+form);
            }
            return;
        }
        if ("tcp".equals(command) || "udp".equals(command)) {
            if (args.length == 1) {
                for (JsonElement area : new JsonParser().parse(areas.snapshot(dimension)).getAsJsonArray())
                    LegacyForge.reply(player, "", area.getAsJsonObject().get("name").getAsString());
                return;
            }
            String name = String.join(" ",Arrays.copyOfRange(args,1,args.length));
            if (name.length() > 1 && name.startsWith("\"") && name.endsWith("\"")) name = name.substring(1,name.length()-1);
            int targetDimension = player.dimension;
            JsonObject area;
            if ("tcp".equals(command) && args.length >= 3 && "approval".equals(args[1])) {
                int index;
                try { index = args.length > 3 ? Integer.parseInt(args[3]) : 0; }
                catch (NumberFormatException invalid) { throw new IOException("approval.error.preview_unavailable"); }
                String target = areas.previewDimension(args[2],id,LegacyForge.isOperator(player));
                area = areas.preview(target,args[2],index,id,LegacyForge.isOperator(player));
                if (area == null) throw new IOException("approval.error.preview_unavailable");
                if ("minecraft:overworld".equals(target)) targetDimension=0;
                else if ("minecraft:the_nether".equals(target)) targetDimension=-1;
                else if ("minecraft:the_end".equals(target)) targetDimension=1;
                else if (target.startsWith("forge:dimension_")) targetDimension=Integer.parseInt(target.substring("forge:dimension_".length()));
                else throw new IOException("approval.error.preview_unavailable");
                name = area.get("name").getAsString();
            } else area = areas.area(dimension,name);
            if (area == null) { LegacyForge.reply(player, "teleport.server.error.area_not_found", " " + name); return; }
            if (!net.minecraftforge.common.DimensionManager.isDimensionRegistered(targetDimension)) throw new IOException("approval.error.preview_unavailable");
            if (net.minecraftforge.common.DimensionManager.getWorld(targetDimension)==null) net.minecraftforge.common.DimensionManager.initDimension(targetDimension);
            net.minecraft.world.WorldServer targetWorld = net.minecraftforge.common.DimensionManager.getWorld(targetDimension);
            if (targetWorld==null) throw new IOException("approval.error.preview_unavailable");
            double[] landing = ClassicLanding.find(area, "udp".equals(command), new LegacyTerrain(targetWorld));
            if (landing == null) { LegacyForge.reply(player,"teleport.server.error.no_landing"," " + name); return; }
            LegacyTerrain.place(player,targetDimension,landing);
            LegacyForge.reply(player, "", name + " (" + landing[0] + ", " + landing[1] + ", " + landing[2] + ")");
        } else if ("description".equals(command)) {
            description(areas,dimension,player);
        } else if (ClassicClientSettings.supports(command) || "replacebutton".equals(command) || "debug".equals(command)) {
            if (!LegacyPeers.connected(LegacyChannel.connection(player))) { LegacyForge.reply(player,"vizedit.client.unavailable",""); return; }
            JsonArray params = new JsonArray();
            for (String arg : args) params.add(new com.google.gson.JsonPrimitive(arg));
            LegacyChannel.send(player,"setting\n"+dimension+"\n\n"+params);
        } else if ("check".equals(command) && args.length == 1) {
            LegacyForge.reply(player, "command.title.area.surface.list", "");
            for (String name : areas.names(dimension)) LegacyForge.reply(player, "", name);
        } else if ("add".equals(command) && args.length > 1) {
            String json = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
            String name = areas.submitAdd(dimension,json,id,player.getGameProfile().getName(),LegacyForge.isOperator(player));
            boolean approval = areas.approvalEnabled(false) && !LegacyForge.isOperator(player);
            LegacyForge.reply(player, approval ? "approval.message.submitted" : "command.success.area.add", " " + name);
        } else if (!editing.command(areas, player, args)) {
            LegacyForge.reply(player, "", USAGE);
        }
    }

    static void description(ClassicAreas areas,String dimension,EntityPlayerMP player) {
        String area = areas.areaNameAt(dimension,player.posX,player.posY,player.posZ);
        String target = areas.bookTitle(dimension,area);
        try {
            String body = areas.description(dimension,area,area == null);
            JsonObject book = new JsonObject();
            book.addProperty("title",target);
            book.addProperty("body",body == null ? "" : body);
            if (LegacyPeers.connected(LegacyChannel.connection(player))) LegacyChannel.send(player,"book\n"+dimension+"\n\n"+book);
            else LegacyForge.reply(player,"",target + " " + (body == null ? "" : body));
        } catch (IOException e) { LegacyForge.reply(player,"command.error.general_2"," " + e.getMessage()); }
    }
}
