package areahint.classic.fml;

import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.network.NetworkDirection;
import net.minecraftforge.fml.network.NetworkEvent;
import net.minecraftforge.fml.network.NetworkRegistry;
import net.minecraftforge.fml.network.PacketDistributor;
import net.minecraftforge.fml.network.simple.SimpleChannel;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 按原版自定义数据包的容量拆分域名快照和草稿；每个连接仅保留一份未完成消息。 */
final class EditorChannel {
    static final String SYNC = "sync", SAVE = "save", SAVED = "saved", ERROR = "error";
    private static final int CHUNK = 24000;
    private static final int MAX = 8 * 1024 * 1024;
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("areas_hint", "editor"), () -> "1", EditorChannel::compatible, EditorChannel::compatible);
    private final Map<UUID, Assembly> uploads = new HashMap<>();
    private final ClassicForgeMod mod;

    EditorChannel(ClassicForgeMod mod) {
        this.mod = mod;
        CHANNEL.registerMessage(0, Part.class, Part::write, Part::new, this::handle);
    }

    private static boolean compatible(String version) {
        return "1".equals(version) || NetworkRegistry.ABSENT.equals(version) || NetworkRegistry.ACCEPTVANILLA.equals(version);
    }

    private void handle(Part packet, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context ctx = context.get();
        if (ctx.getDirection() == NetworkDirection.PLAY_TO_SERVER) {
            ServerPlayerEntity player = ctx.getSender();
            if (player != null && (SAVE.equals(packet.action) || "easy_save".equals(packet.action) || SYNC.equals(packet.action)
                    || "record".equals(packet.action) || "book".equals(packet.action) || "frequency".equals(packet.action)
                    || "menu".equals(packet.action))) {
                ctx.enqueueWork(() -> receive(player, packet));
            }
        } else if (ctx.getDirection() == NetworkDirection.PLAY_TO_CLIENT) {
            ctx.enqueueWork(() -> ClientEditor.receive(ctx.getNetworkManager(),packet));
        }
        ctx.setPacketHandled(true);
    }

    private void receive(ServerPlayerEntity player, Part part) {
        UUID id = player.getUniqueID();
        if (!ClassicPlatform.dimension(player).equals(part.dimension)) {
            uploads.remove(id);
            return;
        }
        if (SYNC.equals(part.action)) {
            if (part.total == 0) mod.initialSync(player);
            return;
        }
        if ("record".equals(part.action) || "book".equals(part.action)) {
            if (part.total == 0 && part.offset == 0) mod.recordOrDescribe(player,"book".equals(part.action));
            return;
        }
        if ("frequency".equals(part.action)) {
            if (part.offset == 0 && part.total == part.bytes.length && part.bytes.length <= 24) {
                try { mod.setFrequency(player,Double.parseDouble(new String(part.bytes,StandardCharsets.UTF_8))); }
                catch (NumberFormatException invalid) { /* 忽略不合法的个人检测频率。 */ }
            }
            return;
        }
        Assembly assembly = uploads.computeIfAbsent(id, ignored -> new Assembly());
        String request = assembly.read(part);
        if (!assembly.pending()) uploads.remove(id);
        if (request != null) {
            if ("menu".equals(part.action)) mod.menu(player,part.dimension,request);
            else mod.save(player,part.dimension,request,"easy_save".equals(part.action));
        }
    }

    void logout(UUID id) { uploads.remove(id); }
    void reset() { uploads.clear(); }

    static boolean toClient(ServerPlayerEntity player, String action, String data) {
        return send(action, ClassicPlatform.dimension(player), data,
                part -> CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), part));
    }

    static boolean toServer(String action, String dimension, String data) {
        return send(action, dimension, data, CHANNEL::sendToServer);
    }

    private static boolean send(String action, String dimension, String data, Consumer<Part> sink) {
        byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX) return false;
        int offset = 0;
        do {
            int end = Math.min(bytes.length, offset + CHUNK);
            sink.accept(new Part(action, dimension, offset, bytes.length, Arrays.copyOfRange(bytes, offset, end)));
            offset = end;
        } while (offset < bytes.length);
        return true;
    }

    static final class Assembly {
        private Part first;
        private ByteArrayOutputStream output;
        boolean pending() { return output != null; }
        void clear() { output = null; first = null; }
        String read(Part part) {
            if (part.offset == 0) {
                clear();
                first = part;
                output = new ByteArrayOutputStream();
            }
            if (output == null || part.total < 0 || part.total > MAX || part.offset != output.size()
                    || part.total != first.total || !part.action.equals(first.action)
                    || !part.dimension.equals(first.dimension) || part.bytes.length != Math.min(CHUNK, part.total - part.offset)) {
                clear();
                return null;
            }
            output.write(part.bytes, 0, part.bytes.length);
            if (output.size() != part.total) return null;
            String value = new String(output.toByteArray(), StandardCharsets.UTF_8);
            clear();
            return value;
        }
    }

    static final class Part {
        final String action, dimension;
        final int offset, total;
        final byte[] bytes;
        Part(String action, String dimension, int offset, int total, byte[] bytes) {
            this.action = action;
            this.dimension = dimension;
            this.offset = offset;
            this.total = total;
            this.bytes = bytes;
        }
        Part(PacketBuffer buffer) {
            this(buffer.readString(16), buffer.readString(256), buffer.readInt(), buffer.readInt(), buffer.readByteArray(CHUNK));
        }
        void write(PacketBuffer buffer) {
            buffer.writeString(action);
            buffer.writeString(dimension);
            buffer.writeInt(offset);
            buffer.writeInt(total);
            buffer.writeByteArray(bytes);
        }
    }
}
