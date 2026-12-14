package areahint.classic;

import java.io.File;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerRespawnEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.common.MinecraftForge;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingSpawnEvent;
import net.minecraftforge.fml.common.eventhandler.Event.Result;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.play.server.S45PacketTitle;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;

/** 注册 1.8.9 的 FML 生命周期与域名指令。 */
@Mod(modid = "areas_hint", name = "Area Hints", useMetadata = true,
        guiFactory = "areahint.classic.LegacyConfigFactory",
    acceptedMinecraftVersions = "[1.8.9]", acceptableRemoteVersions = "*")
public final class LegacyForge {
    static final EnumCreatureType MONSTERS = EnumCreatureType.MONSTER;
    private final LegacyServer state = new LegacyServer();
    private File configDir;

    @Mod.EventHandler
    public void init(FMLPreInitializationEvent event) {
        configDir = event.getModConfigurationDirectory();
        LegacyChannel.init(event.getSide());
        MinecraftForge.EVENT_BUS.register(this);
    }

    @Mod.EventHandler
    public void start(FMLServerStartingEvent event) {
        MinecraftServer server = event.getServer();
        state.start(server, configDir, server.getEntityWorld().getWorldInfo().getWorldName(), server.getMOTD(),
                server.getEntityWorld().getSaveHandler().getWorldDirectory(), server.getGameType().getName());
        event.registerServerCommand(new CommandBase() {
            @Override
            public String getCommandName() { return "areahint"; }

            @Override
            public String getCommandUsage(ICommandSender sender) { return LegacyServer.USAGE; }

            @Override
            public int getRequiredPermissionLevel() { return 0; }

            @Override
            public java.util.List<String> addTabCompletionOptions(ICommandSender sender, String[] args, net.minecraft.util.BlockPos pos) {
                return state.complete(sender, args);
            }

            @Override
            public void processCommand(ICommandSender sender, String[] args) {
                state.command(sender, args);
            }
        });
    }

    @Mod.EventHandler
    public void stop(FMLServerStoppedEvent event) {
        state.stop();
    }

    @SubscribeEvent
    public void chat(net.minecraftforge.event.ServerChatEvent event) {
        if (state.chat(event.player,event.message)) event.setCanceled(true);
    }

    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            ClassicIntegrations.tick();
            state.api.tick();
        }
    }

    @SubscribeEvent
    public void login(PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP) state.api.join(event.player.getUniqueID(),(EntityPlayerMP)event.player,false);
    }

    @SubscribeEvent
    public void respawn(PlayerRespawnEvent event) {
        if (event.player instanceof EntityPlayerMP) state.api.join(event.player.getUniqueID(),(EntityPlayerMP)event.player,true);
    }

    static String dimension(World world) {
        return ClassicAreas.dimension(world.provider.getDimensionId());
    }

    @SubscribeEvent
    public void checkSpawn(LivingSpawnEvent.CheckSpawn event) {
        if (state.blocksMobSpawn(event.world, event.entityLiving, event.x, event.y, event.z)) {
            event.setResult(Result.DENY);
        }
    }

    @SubscribeEvent
    public void joinWorld(EntityJoinWorldEvent event) {
        if (state.blocksMobJoin(event.world, event.entity)) event.setCanceled(true);
    }

    @SubscribeEvent
    public void finishWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase == TickEvent.Phase.END) state.finishMobMovement(event.world);
    }

    @SubscribeEvent
    public void tick(TickEvent.PlayerTickEvent event) {
        if (event.side == Side.SERVER && event.phase == TickEvent.Phase.END && event.player instanceof EntityPlayerMP) {
            state.tick((EntityPlayerMP) event.player);
        }
    }

    @SubscribeEvent
    public void logout(PlayerLoggedOutEvent event) {
        if (event.player instanceof EntityPlayerMP) state.logout((EntityPlayerMP) event.player);
    }

    static boolean isOperator(ICommandSender sender) {
        return sender.canCommandSenderUseCommand(2, "areahint");
    }

    static boolean hasLevel(ICommandSender sender,int level) {
        return sender.canCommandSenderUseCommand(level,"areahint");
    }

    static void disconnect(EntityPlayerMP player) {
        String msg = "Areas Hint - https://modrinth.com/mod/area-hints";
        if (LegacyChannel.connection(player) != null) player.playerNetServerHandler.kickPlayerFromServer(msg);
    }

    static void reply(ICommandSender sender, String key, String text) {
        if (key.isEmpty() && text.startsWith("/areahint ")) {
            net.minecraft.util.ChatComponentText link = new net.minecraft.util.ChatComponentText(text);
            link.getChatStyle().setChatClickEvent(new net.minecraft.event.ClickEvent(net.minecraft.event.ClickEvent.Action.SUGGEST_COMMAND,text));
            sender.addChatMessage(link);
            return;
        }
        String localized = LegacyMessages.lookup(sender, key);
        sender.addChatMessage(localized != null ? new ChatComponentText(localized + text)
            : new ChatComponentTranslation(key).appendText(text));
    }

    static void show(EntityPlayerMP player, String title, String subtitle) {
        player.playerNetServerHandler.sendPacket(new S45PacketTitle(10, 60, 15));
        player.playerNetServerHandler.sendPacket(new S45PacketTitle(S45PacketTitle.Type.SUBTITLE, new ChatComponentText(subtitle)));
        player.playerNetServerHandler.sendPacket(new S45PacketTitle(S45PacketTitle.Type.TITLE, new ChatComponentText(title)));
    }

    static void clear(EntityPlayerMP player) {
        player.playerNetServerHandler.sendPacket(new S45PacketTitle(S45PacketTitle.Type.CLEAR, new ChatComponentText("")));
    }
}
