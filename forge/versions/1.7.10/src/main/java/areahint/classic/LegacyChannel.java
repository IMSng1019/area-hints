package areahint.classic;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.network.FMLEventChannel;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.common.FMLCommonHandler;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetworkManager;

public final class LegacyChannel {
    private static final String NAME = "areas_hint_edit";
    private static FMLEventChannel channel;

    static void init(Side side) {
        channel = NetworkRegistry.INSTANCE.newEventDrivenChannel(NAME);
        LegacyChannel listener = new LegacyChannel();
        channel.register(listener);
        FMLCommonHandler.instance().bus().register(listener);
        if (side == Side.CLIENT) LegacyClientEvents.register();
    }

    @SubscribeEvent
    public void registration(FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
        if (event.registrations.contains(NAME)) {
            LegacyPeers.register(event.manager, "REGISTER".equals(event.operation));
        }
    }

    @SubscribeEvent
    public void server(FMLNetworkEvent.ServerCustomPacketEvent event) {
        LegacyPeers.receive(event.manager, event.packet.payload());
    }

    @SubscribeEvent
    public void client(FMLNetworkEvent.ClientCustomPacketEvent event) {
        LegacyPeers.receive(event.manager, event.packet.payload());
    }

    static NetworkManager connection(EntityPlayerMP player) {
        return player.playerNetServerHandler == null ? null : player.playerNetServerHandler.getNetworkManager();
    }

    static boolean send(EntityPlayerMP player, String message) {
        return LegacyFrames.send(message, frame -> channel.sendTo(packet(frame), player));
    }

    static boolean submit(String message) {
        return LegacyFrames.send(message, frame -> channel.sendToServer(packet(frame)));
    }

    private static FMLProxyPacket packet(ByteBuf frame) {
        return new FMLProxyPacket(frame, NAME);
    }
}
