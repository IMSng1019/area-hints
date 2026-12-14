package areahint.classic;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

/** 所有旧版均按 24 KiB 顺序分片，兼容 C17 的载荷上限。 */
final class LegacyFrames {
    private static final int CHUNK = 24 * 1024;
    private static final int MAX = 4 * 1024 * 1024;
    // 旧版把动作、维度和令牌拼入同一个 UTF-8 数据帧，预留最长的普通域名编辑前缀。
    static final int AREA_LIMIT = MAX - ("editor\nminecraft:the_nether\n" + new java.util.UUID(0,0) + "\n")
            .getBytes(StandardCharsets.UTF_8).length;
    private final Deque<String> complete = new ArrayDeque<>();
    private ByteArrayOutputStream bytes;
    private int total;

    static boolean send(String message, Consumer<ByteBuf> sink) {
        byte[] data = message.getBytes(StandardCharsets.UTF_8);
        if (data.length == 0 || data.length > MAX) return false;
        for (int offset = 0; offset < data.length; offset += CHUNK) {
            int length = Math.min(CHUNK, data.length - offset);
            ByteBuf frame = Unpooled.buffer(8 + length);
            frame.writeInt(data.length).writeInt(offset).writeBytes(data, offset, length);
            sink.accept(frame);
        }
        return true;
    }

    synchronized void receive(ByteBuf frame) {
        if (frame.readableBytes() <= 8 || frame.readableBytes() > 8 + CHUNK || complete.size() >= 4) return;
        int size = frame.readInt();
        int offset = frame.readInt();
        int count = frame.readableBytes();
        if (size <= 0 || size > MAX || offset < 0 || count != Math.min(CHUNK, size - offset)) return;
        if (offset == 0) {
            bytes = new ByteArrayOutputStream(count);
            total = size;
        }
        if (bytes == null || total != size || bytes.size() != offset) return;
        byte[] part = new byte[count];
        frame.readBytes(part);
        bytes.write(part, 0, count);
        if (bytes.size() == total) {
            complete.addLast(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            bytes = null;
        }
    }

    synchronized String poll() {
        return complete.pollFirst();
    }
}
