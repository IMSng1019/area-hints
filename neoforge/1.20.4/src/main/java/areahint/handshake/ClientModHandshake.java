package areahint.handshake;

/** 客户端回复自己的版本，服务端独立决定是否允许进入世界。 */
public final class ClientModHandshake {
    private ClientModHandshake() {}

    public static void register() {
        ServerModHandshake.clientHandler = (query, context) -> context.replyHandler().send(
                new ModHandshake.VersionPayload(ModHandshake.PROTOCOL_VERSION, ModHandshake.localVersion()));
    }
}
