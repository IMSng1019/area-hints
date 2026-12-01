package areahint.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** 通道记录的访问器须与 Mojang 命名下的 CustomPayload.type() 区分。 */
public record AreahintPayload(CustomPayload.Id<AreahintPayload> payloadId, byte[] data) implements CustomPayload {
    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return payloadId;
    }

    /** 每通道一个 codec：解码时必须知道自己是哪个 Id，否则 getId() 对不上注册表 */
    public static PacketCodec<RegistryByteBuf, AreahintPayload> codecFor(CustomPayload.Id<AreahintPayload> id) {
        return PacketCodec.ofStatic(
                (buf, value) -> buf.writeByteArray(value.data()),
                buf -> new AreahintPayload(id, buf.readByteArray()));
    }
}
