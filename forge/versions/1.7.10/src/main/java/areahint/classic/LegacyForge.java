package areahint.classic;

import java.io.File;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerRespawnEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.common.FMLCommonHandler;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommand;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingSpawnEvent;
import cpw.mods.fml.common.eventhandler.Event.Result;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;

/** 注册 1.7.10 的 FML 生命周期与域名指令。 */
@Mod(modid = "areas_hint", name = "Area Hints", useMetadata = true,
        guiFactory = "areahint.classic.LegacyConfigFactory",
    acceptedMinecraftVersions = "[1.7.10]", acceptableRemoteVersions = "*")
public final class LegacyForge {
    static final EnumCreatureType MONSTERS = EnumCreatureType.monster;
    private final LegacyServer state = new LegacyServer(false);
    private File configDir;

    @Mod.EventHandler
    public void init(FMLPreInitializationEvent event) {
        configDir = event.getModConfigurationDirectory();
        LegacyChannel.init(event.getSide());
        FMLCommonHandler.instance().bus().register(this);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(this);
        LegacyTitles.register(event.getSide());
    }

    @Mod.EventHandler
    public void start(FMLServerStartingEvent event) {
        MinecraftServer server = event.getServer();
        state.start(server, configDir, server.getEntityWorld().getWorldInfo().getWorldName(), server.getMOTD(),
                server.getEntityWorld().getSaveHandler().getWorldDirectory(), server.getGameType().getName());
        event.registerServerCommand(new CommandBase() {
            // 1.7.10 的 ICommand 实现原始 Comparable，重映射后须显式提供桥方法。
            @Override
            public int compareTo(Object other) { return getCommandName().compareTo(((ICommand) other).getCommandName()); }

            @Override
            public String getCommandName() { return "areahint"; }

            @Override
            public String getCommandUsage(ICommandSender sender) { return LegacyServer.USAGE; }

            @Override
            public int getRequiredPermissionLevel() { return 0; }

            @Override
            public java.util.List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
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
        return ClassicAreas.dimension(world.provider.dimensionId);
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
        LegacyTitles.send(player, title, subtitle);
    }

    static void clear(EntityPlayerMP player) {
        LegacyTitles.send(player, "", "");
    }
}
