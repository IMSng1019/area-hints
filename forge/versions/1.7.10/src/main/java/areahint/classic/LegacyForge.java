package areahint.classic;

import java.io.File;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.common.FMLCommonHandler;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommand;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;

/** 注册 1.7.10 的 FML 生命周期与域名指令。 */
@Mod(modid = "areas_hint", name = "Area Hints", useMetadata = true,
    acceptedMinecraftVersions = "[1.7.10]", acceptableRemoteVersions = "*")
public final class LegacyForge {
    private final LegacyServer state = new LegacyServer();
    private File configDir;

    @Mod.EventHandler
    public void init(FMLPreInitializationEvent event) {
        configDir = event.getModConfigurationDirectory();
        LegacyChannel.init(event.getSide());
        FMLCommonHandler.instance().bus().register(this);
        LegacyTitles.register(event.getSide());
    }

    @Mod.EventHandler
    public void start(FMLServerStartingEvent event) {
        MinecraftServer server = event.getServer();
        state.start(configDir, server.getEntityWorld().getWorldInfo().getWorldName(), server.getMOTD());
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

    static void reply(ICommandSender sender, String key, String text) {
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
