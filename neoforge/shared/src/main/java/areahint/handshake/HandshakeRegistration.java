package areahint.handshake;

import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

final class HandshakeRegistration {
    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        PacketCodec<PacketByteBuf, ModHandshake.VersionPayload> queryCodec =
                PacketCodec.of(ModHandshake.VersionPayload::write, ModHandshake.VersionPayload::read);
        PacketCodec<PacketByteBuf, ModHandshake.VersionPayload> replyCodec = PacketCodec.of(
                ModHandshake.VersionPayload::write, buf -> ModHandshake.VersionPayload.read(ModHandshake.VersionPayload.REPLY, buf));
        // 两个单向通道使游玩前的校验在各代 NeoForge 上使用相同的登记签名。
        registrar.configurationToClient(ModHandshake.VersionPayload.TYPE, queryCodec, ClientModHandshake::reply);
        registrar.configurationToServer(ModHandshake.VersionPayload.REPLY, replyCodec, ServerModHandshake::verify);
    }
}
