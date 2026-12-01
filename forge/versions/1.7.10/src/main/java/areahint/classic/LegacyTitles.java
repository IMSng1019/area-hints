package areahint.classic;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.network.FMLEventChannel;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.Unpooled;
import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetworkManager;

/** 1.7.10 没有原版标题包，按对端通告的 FML 通道选择显示方式。 */
public final class LegacyTitles {
    private static final String NAME = "areas_hint_title";
    static final int MAX_TEXT_BYTES = 3072;
    private static final Set<NetworkManager> recipients = Collections.synchronizedSet(
        Collections.newSetFromMap(new WeakHashMap<NetworkManager, Boolean>()));
    private static FMLEventChannel channel;

    static void register(Side side) {
        channel = NetworkRegistry.INSTANCE.newEventDrivenChannel(NAME);
        FMLCommonHandler.instance().bus().register(new LegacyTitles());
        if (side == Side.CLIENT) ClientTitleOverlay.register(channel);
    }

    @SubscribeEvent
    public void registration(FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
        if (event.side != Side.SERVER || !event.registrations.contains(NAME)) return;
        if ("REGISTER".equals(event.operation)) recipients.add(event.manager);
        else if ("UNREGISTER".equals(event.operation)) recipients.remove(event.manager);
    }

    static void send(EntityPlayerMP player, String title, String subtitle) {
        if (!recipients.contains(player.playerNetServerHandler.getNetworkManager())) {
            if (!title.isEmpty()) LegacyForge.reply(player, "", title);
            if (!subtitle.isEmpty()) LegacyForge.reply(player, "", subtitle);
            return;
        }
        byte[] first = title.getBytes(StandardCharsets.UTF_8);
        byte[] second = subtitle.getBytes(StandardCharsets.UTF_8);
        // 每段最多 1024 个 UTF-16 单元，整个载荷包含两个无符号短整数长度。
        if (first.length > MAX_TEXT_BYTES || second.length > MAX_TEXT_BYTES) return;
        ByteBuf payload = Unpooled.buffer(4 + first.length + second.length);
        payload.writeShort(first.length).writeBytes(first);
        payload.writeShort(second.length).writeBytes(second);
        channel.sendTo(new FMLProxyPacket(payload, NAME), player);
    }
}
