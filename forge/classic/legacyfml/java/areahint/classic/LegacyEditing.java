package areahint.classic;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetworkManager;

/** 每个玩家的编辑会话绑定当前维度，读写域名一律在服务端主线程执行。 */
final class LegacyEditing {
    private final Map<UUID, Session> sessions = new HashMap<>();

    void clear() { sessions.clear(); }
    void logout(EntityPlayerMP player) { sessions.remove(player.getUniqueID()); }

    private Session session(EntityPlayerMP player, String dimension) {
        Session current = sessions.get(player.getUniqueID());
        if (current == null || !current.dimension.equals(dimension)) {
            current = new Session(dimension);
            sessions.put(player.getUniqueID(), current);
        }
        return current;
    }

    boolean command(ClassicAreas areas, EntityPlayerMP player, String[] args) {
        String mode;
        switch (args[0]) {
            case "editviz": case "vizedit": mode = "editor"; break;
            case "boundviz": mode = "bounds"; break;
            case "addarea": case "easyadd":
                mode = args.length == 1 ? "new" : args[1];
                if (!("new".equals(mode) || "finish".equals(mode) || "continue".equals(mode) || "cancel".equals(mode))) return false;
                break;
            default: return false;
        }
        if (!LegacyPeers.connected(LegacyChannel.connection(player))) {
            LegacyForge.reply(player, "vizedit.client.unavailable", "");
            return true;
        }
        String dimension = ClassicAreas.dimension(player.dimension);
        Session session = session(player, dimension);
        if ("new".equals(mode) || "editor".equals(mode)) {
            session.token = UUID.randomUUID().toString();
            session.started = System.nanoTime();
        }
        if ("cancel".equals(mode)) session.token = "";
        send(player, areas, session, mode);
        return true;
    }

    void tick(ClassicAreas areas, EntityPlayerMP player) {
        NetworkManager connection = LegacyChannel.connection(player);
        if (!LegacyPeers.connected(connection)) return;
        String dimension = ClassicAreas.dimension(player.dimension);
        Session session = session(player, dimension);
        String incoming = LegacyPeers.poll(connection);
        if (("sync:" + dimension).equals(incoming)) {
            send(player, areas, session, "sync");
        } else if (incoming != null) {
            String[] message = incoming.split("\n", 3);
            if (message.length == 3 && dimension.equals(message[0]) && !session.token.isEmpty()
                    && session.token.equals(message[1]) && System.nanoTime() - session.started <= 1_800_000_000_000L) {
                try {
                    areas.edit(dimension, message[2], player.getGameProfile().getName(), LegacyForge.isOperator(player));
                    session.token = "";
                    send(player, areas, session, "saved");
                    LegacyForge.reply(player, "vizedit.message.saved", "");
                } catch (IOException | IllegalArgumentException e) {
                    // 编辑失败继续保留客户端草稿，包括并发修改和权限拒绝。
                    String key = e.getMessage();
                    LegacyForge.reply(player, key != null && key.startsWith("vizedit.") ? key : "vizedit.error.invalid", "");
                    LegacyChannel.send(player, "retry\n" + dimension + "\n" + session.token + "\n");
                }
            } else {
                LegacyForge.reply(player, "vizedit.client.invalid_session", "");
                LegacyChannel.send(player, "retry\n" + dimension + "\n" + session.token + "\n");
            }
        }
        String snapshot = areas.snapshot(dimension);
        if (!snapshot.equals(session.snapshot)) send(player, areas, session, "sync");
    }

    private void send(EntityPlayerMP player, ClassicAreas areas, Session session, String action) {
        String snapshot = areas.snapshot(session.dimension);
        boolean sent = LegacyChannel.send(player, action + "\n" + session.dimension + "\n" + session.token + "\n" + snapshot);
        if (!sent) LegacyForge.reply(player, "vizedit.error.size", "");
        session.snapshot = snapshot;
    }

    private static final class Session {
        final String dimension;
        String token = "";
        long started;
        String snapshot;
        Session(String dimension) { this.dimension = dimension; }
    }
}
