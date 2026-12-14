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
import net.minecraft.network.play.server.SPacketTitle;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;

/** 注册 1.12.2 的 FML 生命周期与域名指令。 */
@Mod(modid = "areas_hint", name = "Area Hints", useMetadata = true,
        guiFactory = "areahint.classic.LegacyConfigFactory",
    acceptedMinecraftVersions = "[1.12.2]", acceptableRemoteVersions = "*")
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
            public String getName() { return "areahint"; }

            @Override
            public String getUsage(ICommandSender sender) { return LegacyServer.USAGE; }

            @Override
            public int getRequiredPermissionLevel() { return 0; }

            @Override
            public java.util.List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, net.minecraft.util.math.BlockPos pos) {
                return state.complete(sender, args);
            }

            @Override
            public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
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
        if (state.chat(event.getPlayer(),event.getMessage())) event.setCanceled(true);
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
        return ClassicAreas.dimension(world.provider.getDimension());
    }

    @SubscribeEvent
    public void checkSpawn(LivingSpawnEvent.CheckSpawn event) {
        if (state.blocksMobSpawn(event.getWorld(), event.getEntityLiving(), event.getX(), event.getY(), event.getZ())) {
            event.setResult(Result.DENY);
        }
    }

    @SubscribeEvent
    public void joinWorld(EntityJoinWorldEvent event) {
        if (state.blocksMobJoin(event.getWorld(), event.getEntity())) event.setCanceled(true);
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
        return sender.canUseCommand(2, "areahint");
    }

    static boolean hasLevel(ICommandSender sender,int level) {
        return sender.canUseCommand(level,"areahint");
    }

    static void disconnect(EntityPlayerMP player) {
        String msg = "Areas Hint - https://modrinth.com/mod/area-hints";
        if (LegacyChannel.connection(player) != null) player.connection.disconnect(new net.minecraft.util.text.TextComponentString(msg));
    }

    static void reply(ICommandSender sender, String key, String text) {
        if (key.isEmpty() && text.startsWith("/areahint ")) {
            net.minecraft.util.text.TextComponentString link = new net.minecraft.util.text.TextComponentString(text);
            link.getStyle().setClickEvent(new net.minecraft.util.text.event.ClickEvent(net.minecraft.util.text.event.ClickEvent.Action.SUGGEST_COMMAND,text));
            sender.sendMessage(link);
            return;
        }
        String localized = LegacyMessages.lookup(sender, key);
        sender.sendMessage(localized != null ? new TextComponentString(localized + text)
            : new TextComponentTranslation(key).appendText(text));
    }

    static void show(EntityPlayerMP player, String title, String subtitle) {
        player.connection.sendPacket(new SPacketTitle(10, 60, 15));
        player.connection.sendPacket(new SPacketTitle(SPacketTitle.Type.SUBTITLE, new TextComponentString(subtitle)));
        player.connection.sendPacket(new SPacketTitle(SPacketTitle.Type.TITLE, new TextComponentString(title)));
    }

    static void clear(EntityPlayerMP player) {
        player.connection.sendPacket(new SPacketTitle(SPacketTitle.Type.CLEAR, new TextComponentString("")));
    }
}
