package areahint.handshake;

import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class ClientModHandshake {
    private ClientModHandshake() {}

    public static void register() {
        // 配置握手与客户端界面无关，由公共入口在两端协商同一通道。
    }

    static void reply(ModHandshake.VersionPayload query, IPayloadContext context) {
        context.reply(new ModHandshake.VersionPayload(ModHandshake.VersionPayload.REPLY, ModHandshake.PROTOCOL_VERSION, ModHandshake.localVersion()));
    }
}
