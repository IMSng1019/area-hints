package areahint.handshake;

import net.minecraft.network.ConnectionProtocol;
import net.minecraftforge.event.network.CustomPayloadEvent;

/** 客户端仅在配置阶段收到版本查询时应答。 */
public final class ClientModHandshake {
    private ClientModHandshake() { }

    public static void register() {
        ServerModHandshake.CHANNEL.addListener(ClientModHandshake::receive);
    }

    private static void receive(CustomPayloadEvent event) {
        var context = event.getSource();
        if (!context.isClientSide() || context.getConnection().getProtocol() != ConnectionProtocol.CONFIGURATION) {
            return;
        }
        context.setPacketHandled(true);
        try {
            ModHandshake.VersionPayload.CODEC.decode(event.getPayload());
        } catch (RuntimeException malformed) {
            return;
        }
        // 即使两端协议不同也报告真实的本地版本，由服务端完成拒绝流程并显示下载链接。
        ServerModHandshake.CHANNEL.reply(ServerModHandshake.localVersionPacket(), context);
    }
}
