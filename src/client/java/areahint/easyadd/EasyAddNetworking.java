package areahint.easyadd;

import areahint.debug.ClientDebugManager;
import areahint.i18n.I18nManager;
import areahint.network.Channel;
import areahint.network.ClientNetworkCompat;
import areahint.network.NetworkBuf;
import areahint.vizedit.geometry.VizEditGeometry;
import com.google.gson.JsonObject;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.text.Text;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * EasyAdd网络通信处理
 * 负责客户端与服务端的数据传输
 */
public class EasyAddNetworking {
    // 同一连接按发送顺序收到旧协议回执，取消或重试后迟到的回执只对应原提交。
    private static final Map<ClientPlayNetworkHandler, Deque<Long>> pendingSaves = new WeakHashMap<>();
    
    /**
     * 发送域名数据到服务端
     * @param submission 已核对的域名及原始录点
     * @param dimension 维度标识
     * @return 数据包是否已成功提交发送；服务端是否保存成功仍由响应消息确认
     */
    public static boolean sendAreaDataToServer(JsonObject submission, String dimension, long attempt) {
        try {
            ClientPlayNetworkHandler connection = MinecraftClient.getInstance().getNetworkHandler();
            if (connection == null) return false;

            ClientNetworkCompat network = ClientNetworkCompat.get();
            List<String> parts = EasyAddSubmission.packets(submission, dimension, network.canSend(Channel.C2S_EASYADD_CHUNK));
            if (parts.size() == 1) {
                NetworkBuf buf = network.newBuffer();
                buf.writeString(parts.get(0));
                buf.writeString(dimension);
                network.sendToServer(Channel.C2S_EASYADD_AREA_DATA, buf);
            } else {
                // 大轮廓拆包使用同一编号，只有收齐全部分片后服务端才会校验或保存。
                String id = UUID.randomUUID().toString();
                for (int index = 0; index < parts.size(); index++) {
                    NetworkBuf buf = network.newBuffer();
                    buf.writeString(dimension);
                    buf.writeString(id);
                    buf.writeInt(index);
                    buf.writeInt(parts.size());
                    buf.writeString(parts.get(index));
                    network.sendToServer(Channel.C2S_EASYADD_CHUNK, buf);
                }
            }
            pendingSaves.computeIfAbsent(connection, ignored -> new ArrayDeque<>()).addLast(attempt);
            
            ClientDebugManager.sendDebugInfo(ClientDebugManager.DebugCategory.EASY_ADD,
                "向服务端发送域名数据: " + submission.get("name").getAsString() + " (维度: " + dimension + ")");
            return true;

        } catch (VizEditGeometry.GeometryException failure) {
            MinecraftClient.getInstance().player.sendMessage(Text.literal(I18nManager.translate(failure.errorKey())), false);
            return false;
        } catch (Exception e) {
            MinecraftClient.getInstance().player.sendMessage(
                Text.literal(I18nManager.translate("easyadd.error.area") + e.getMessage()), false);
            
            ClientDebugManager.sendDebugInfo(ClientDebugManager.DebugCategory.EASY_ADD,
                "发送域名数据失败: " + e.getMessage());
            return false;
        }
    }
    
    /**
     * 注册客户端网络接收器
     */
    public static void registerClientReceivers() {
        // 注册服务端响应接收器
        ClientNetworkCompat.get().registerClientReceiver(Channel.S2C_EASYADD_RESPONSE, 
            (client, buf) -> {
                try {
                    boolean success = buf.readBoolean();
                    String message = buf.readString();
                    int argCount = buf.readInt();
                    String[] args = new String[argCount];
                    for (int i = 0; i < argCount; i++) {
                        args[i] = buf.readString();
                    }

                    ClientPlayNetworkHandler connection = client.getNetworkHandler();
                    client.execute(() -> {
                        if (connection == null || connection != client.getNetworkHandler()) return;
                        if (client.player != null) {
                            String translated = I18nManager.translate(message, (Object[]) args);
                            String color = success ? "§a" : "§c";
                            client.player.sendMessage(
                                Text.literal(color + translated), false);
                        }
                        Deque<Long> attempts = pendingSaves.get(connection);
                        if (attempts != null) {
                            long attempt = attempts.removeFirst();
                            if (attempts.isEmpty()) pendingSaves.remove(connection);
                            EasyAddManager.getInstance().handleSaveResponse(attempt, success, message);
                        }
                    });
                    
                    ClientDebugManager.sendDebugInfo(ClientDebugManager.DebugCategory.EASY_ADD,
                        "收到服务端响应: " + (success ? "成功" : "失败") + " - " + message);
                    
                } catch (Exception e) {
                    ClientDebugManager.sendDebugInfo(ClientDebugManager.DebugCategory.EASY_ADD,
                        "处理服务端响应时发生错误: " + e.getMessage());
                }
            });
    }
}
