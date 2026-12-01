package areahint.classic;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.network.FMLEventChannel;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.network.NetworkManager;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;

@SideOnly(Side.CLIENT)
public final class ClientTitleOverlay {
    private static final long DURATION = 4_250_000_000L;
    private volatile Title current;

    static void register(FMLEventChannel channel) {
        ClientTitleOverlay overlay = new ClientTitleOverlay();
        channel.register(overlay);
        FMLCommonHandler.instance().bus().register(overlay);
        MinecraftForge.EVENT_BUS.register(overlay);
    }

    @SubscribeEvent
    public void receive(FMLNetworkEvent.ClientCustomPacketEvent event) {
        // 网络线程仅发布不可变快照，不在这里访问游戏或绘制接口。
        ByteBuf payload = event.packet.payload();
        if (payload.readableBytes() < 4 || payload.readableBytes() > 4 + 2 * LegacyTitles.MAX_TEXT_BYTES) return;
        String title = readText(payload);
        String subtitle = readText(payload);
        if (title == null || subtitle == null || payload.isReadable()) return;
        current = title.isEmpty() ? null : new Title(event.manager, title, subtitle);
    }

    private static String readText(ByteBuf payload) {
        if (payload.readableBytes() < 2) return null;
        int size = payload.readUnsignedShort();
        if (size > LegacyTitles.MAX_TEXT_BYTES || size > payload.readableBytes()) return null;
        String text = payload.toString(payload.readerIndex(), size, StandardCharsets.UTF_8);
        payload.skipBytes(size);
        return text;
    }

    @SubscribeEvent
    public void disconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        current = null;
    }

    @SubscribeEvent
    public void draw(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) return;
        Title title = current;
        Minecraft mc = Minecraft.getMinecraft();
        if (title == null || mc.thePlayer == null || mc.gameSettings.hideGUI || mc.getNetHandler() == null
                || mc.getNetHandler().getNetworkManager() != title.connection) return;
        long elapsed = System.nanoTime() - title.start;
        if (elapsed >= DURATION) return;
        int alpha = (int) Math.min(255, Math.min(elapsed / 2_000_000L, (DURATION - elapsed) / 3_000_000L));
        if (alpha < 4) return;
        FontRenderer font = mc.fontRendererObj;
        int center = event.resolution.getScaledWidth() / 2;
        int y = event.resolution.getScaledHeight() / 2 - 12;
        int color = (alpha << 24) | 0xFFFFFF;
        font.drawStringWithShadow(title.text, center - font.getStringWidth(title.text) / 2, y, color);
        if (!title.subtitle.isEmpty()) {
            font.drawStringWithShadow(title.subtitle, center - font.getStringWidth(title.subtitle) / 2, y + 13, color);
        }
    }

    private static final class Title {
        final NetworkManager connection;
        final String text;
        final String subtitle;
        final long start = System.nanoTime();

        Title(NetworkManager connection, String text, String subtitle) {
            this.connection = connection;
            this.text = text;
            this.subtitle = subtitle;
        }
    }
}
