package areahint.handshake;

import areahint.config.ServerConfig;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.neoforge.network.NetworkRegistry;

public final class ServerModHandshake {
    private ServerModHandshake() { }

    public static void register() {
        // 加载器在登录阶段执行通道版本协商，强制安装开启时拒绝缺少通道的客户端。
        String version = ModLoadingContext.get().getActiveContainer().getModInfo().getVersion().toString();
        NetworkRegistry.newEventChannel(ModHandshake.CHANNEL, () -> version, server -> true,
                client -> !ServerConfig.isForceUseAreahint() || ModHandshake.isCompatible(client, version));
    }
}
