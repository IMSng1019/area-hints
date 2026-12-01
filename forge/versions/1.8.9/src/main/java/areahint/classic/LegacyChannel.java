package areahint.classic;

import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLEventChannel;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.internal.FMLProxyPacket;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.common.MinecraftForge;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.PacketBuffer;

public final class LegacyChannel {
    private static final String NAME = "areas_hint_edit";
    private static FMLEventChannel channel;

    static void init(Side side) {
        channel = NetworkRegistry.INSTANCE.newEventDrivenChannel(NAME);
        LegacyChannel listener = new LegacyChannel();
        channel.register(listener);
        MinecraftForge.EVENT_BUS.register(listener);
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
        return new FMLProxyPacket(new PacketBuffer(frame), NAME);
    }
}
