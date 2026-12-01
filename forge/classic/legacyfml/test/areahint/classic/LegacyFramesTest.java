package areahint.classic;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;

/** 核对跨分片 UTF-8、包边界和断帧后重传，不依赖 Minecraft 客户端。 */
public final class LegacyFramesTest {
    public static void main(String[] args) {
        StringBuilder text = new StringBuilder("edit\nforge:dimension_7\n");
        for (int i = 0; i < 20000; i++) text.append("域名");
        List<ByteBuf> frames = new ArrayList<>();
        LegacyFrames receiver = new LegacyFrames();
        if (!LegacyFrames.send(text.toString(), frames::add) || frames.size() < 2) throw new AssertionError("分片");
        try {
            receiver.receive(frames.get(1).duplicate());
            if (receiver.poll() != null) throw new AssertionError("缺少首片");
            for (ByteBuf frame : frames) receiver.receive(frame.duplicate());
            if (!text.toString().equals(receiver.poll())) throw new AssertionError("UTF-8 往返");
            receiver.receive(frames.get(0).duplicate());
            if (receiver.poll() != null) throw new AssertionError("提前完成");
            LegacyFrames.send("sync:minecraft:overworld", frame -> {
                try { receiver.receive(frame); } finally { frame.release(); }
            });
            if (!"sync:minecraft:overworld".equals(receiver.poll())) throw new AssertionError("重新传输");
            ByteBuf invalid = Unpooled.buffer(9).writeInt(Integer.MAX_VALUE).writeInt(0).writeByte(0);
            try { receiver.receive(invalid); } finally { invalid.release(); }
            if (receiver.poll() != null) throw new AssertionError("非法长度");
        } finally {
            for (ByteBuf frame : frames) frame.release();
        }
    }
}
