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
            case "addarea": case "easyadd": case "crosshairadd":
                mode = args.length == 1 ? "new" : args[1];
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
            session.createOnly = ClassicEasyAdd.isCommand(args[0]);
            session.token = UUID.randomUUID().toString();
            session.started = System.nanoTime();
        }
        if ("cancel".equals(mode)) session.token = "";
        if (ClassicEasyAdd.isCommand(args[0]) && args.length > 1) {
            if (session.token.isEmpty() && !"cancel".equals(mode)) {
                LegacyForge.reply(player,"vizedit.client.invalid_session","");
                return true;
            }
            com.google.gson.JsonArray parameters = new com.google.gson.JsonArray();
            for (int i=1; i<args.length; i++) parameters.add(new com.google.gson.JsonPrimitive(args[i]));
            LegacyChannel.send(player,"easy\n"+dimension+"\n"+session.token+"\n"+parameters);
            return true;
        }
        send(player, areas, session, "new".equals(mode) && "crosshairadd".equals(args[0]) ? "crosshairadd" : mode);
        return true;
    }

    void tick(ClassicAreas areas, EntityPlayerMP player) {
        NetworkManager connection = LegacyChannel.connection(player);
        if (!LegacyPeers.connected(connection)) return;
        String dimension = ClassicAreas.dimension(player.dimension);
        Session session = session(player, dimension);
        String incoming = LegacyPeers.poll(connection);
        if (incoming != null && incoming.startsWith("menu\n")) {
            String[] parts=incoming.split("\n",3);
            if (parts.length==3 && dimension.equals(parts[1])) {
                String result=ClassicMenuServer.handle(areas,dimension,player.getUniqueID(),
                        player.getGameProfile().getName(),LegacyForge.isOperator(player),parts[2]);
                LegacyChannel.send(player,"menu_reply\n"+dimension+"\n\n"+result);
            }
        } else if (("record:" + dimension).equals(incoming)) {
            if (ClassicCommands.record(areas,dimension,player.getUniqueID(),player.posX,player.posZ))
                LegacyForge.reply(player,"easyadd.message.coordinate.record"," " + player.posX + ", " + player.posZ);
            else LegacyServer.description(areas,dimension,player);
        } else if (("sync:" + dimension).equals(incoming)) {
            send(player, areas, session, "sync");
        } else if (incoming != null) {
            String[] message = incoming.split("\n", 3);
            if (message.length == 3 && dimension.equals(message[0]) && !session.token.isEmpty()
                    && session.token.equals(message[1]) && System.nanoTime() - session.started <= 1_800_000_000_000L) {
                try {
                    String receipt = areas.submitEdit(dimension,message[2],player.getUniqueID(),player.getGameProfile().getName(),
                            LegacyForge.isOperator(player),session.createOnly);
                    session.token = "";
                    send(player, areas, session, "saved");
                    if (areas.approvalEnabled(false) && !LegacyForge.isOperator(player)) {
                        LegacyForge.reply(player,"approval.message.submitted","");
                        LegacyForge.reply(player,"","/areahint approval show "+receipt);
                    } else LegacyForge.reply(player,"vizedit.message.saved"," "+receipt);
                } catch (IOException | IllegalArgumentException e) {
                    // 编辑失败继续保留客户端草稿，包括并发修改和权限拒绝。
                    String key = e.getMessage();
                    LegacyForge.reply(player, key != null && (key.startsWith("vizedit.") || key.startsWith("easyadd.record."))
                            ? key : "vizedit.error.invalid", "");
                    LegacyChannel.send(player, "retry\n" + dimension + "\n" + session.token + "\n" +
                            (session.createOnly && ClassicEasyAdd.needsAdjustment(key) ? key : ""));
                }
            } else {
                LegacyForge.reply(player, "vizedit.client.invalid_session", "");
                LegacyChannel.send(player, "retry\n" + dimension + "\n" + session.token + "\n");
            }
        }
        if (session.dataVersion != areas.dataVersion()) send(player,areas,session,"sync");
    }

    private void send(EntityPlayerMP player, ClassicAreas areas, Session session, String action) {
        String snapshot = areas.snapshot(session.dimension);
        if ("sync".equals(action) || session.snapshot==null) policy(player,areas);
        boolean sent = LegacyChannel.send(player, action + "\n" + session.dimension + "\n" + session.token + "\n" + snapshot);
        if (sent && ("sync".equals(action) || "new".equals(action) || "crosshairadd".equals(action) || "editor".equals(action))) descriptions(player,areas,session);
        if (!sent) LegacyForge.reply(player, "vizedit.error.size", "");
        session.snapshot = snapshot;
        if ("sync".equals(action)) session.dataVersion = areas.dataVersion();
    }

    private void descriptions(EntityPlayerMP player,ClassicAreas areas,Session session) {
        String snapshot = areas.descriptionSnapshot(session.dimension);
        if (snapshot.equals(session.descriptions)) return;
        if (!LegacyChannel.send(player,"descriptions\n"+session.dimension+"\n"+session.token+"\n"+snapshot))
            LegacyForge.reply(player,"vizedit.error.size","");
        session.descriptions = snapshot;
    }

    static void policy(EntityPlayerMP player, ClassicAreas areas) {
        String dim = ClassicAreas.dimension(player.dimension);
        com.google.gson.JsonObject policy=areas.clientPolicy(dim,!LegacyPreferences.isDisabled(player));
        LegacyChannel.send(player,"policy\n"+dim+"\n\n"+policy);
    }

    private static final class Session {
        final String dimension;
        String token = "";
        long started;
        boolean createOnly;
        String snapshot;
        String descriptions;
        long dataVersion = -1;
        Session(String dimension) { this.dimension = dimension; }
    }
}
