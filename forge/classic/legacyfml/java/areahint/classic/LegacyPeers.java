package areahint.classic;

import io.netty.buffer.ByteBuf;
import java.util.WeakHashMap;
import net.minecraft.network.NetworkManager;

/** 以单次连接为界保存分片队列，逻辑端只在自己的游戏线程消费。 */
final class LegacyPeers {
    private static final WeakHashMap<NetworkManager, LegacyFrames> peers = new WeakHashMap<>();

    static synchronized void register(NetworkManager connection, boolean available) {
        if (available) peers.putIfAbsent(connection, new LegacyFrames());
        else peers.remove(connection);
    }

    static synchronized boolean connected(NetworkManager connection) {
        return peers.containsKey(connection);
    }

    static synchronized void receive(NetworkManager connection, ByteBuf bytes) {
        LegacyFrames frames = peers.get(connection);
        if (frames != null) frames.receive(bytes);
    }

    static synchronized String poll(NetworkManager connection) {
        LegacyFrames frames = peers.get(connection);
        return frames == null ? null : frames.poll();
    }
}
