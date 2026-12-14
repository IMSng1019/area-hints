package areahint.easyadd;

import areahint.Areashint;
import areahint.data.AreaData;
import areahint.approval.ApprovalManager;
import areahint.file.JsonHelper;
import areahint.network.AreaDataChunkAssembler;
import areahint.network.Channel;
import areahint.network.NetworkBuf;
import areahint.network.NetworkCompat;
import areahint.network.ServerNetworking;
import areahint.permission.PermissionNodes;
import areahint.permission.PermissionService;
import areahint.util.ServerPlayerCompat;
import areahint.vizedit.VizEditChangeService;
import areahint.vizedit.VizEditServerService;
import areahint.vizedit.geometry.VizEditGeometry;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.network.ServerPlayerEntity;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * EasyAdd服务端网络处理器
 * 处理客户端发送的域名数据
 */
public class EasyAddServerNetworking {
    private static final Map<ServerPlayerEntity, AreaDataChunkAssembler> incoming = new HashMap<>();

    /**
     * 注册服务端网络接收器
     */
    public static void registerServerReceivers() {
        // 注册EasyAdd域名数据接收器
        NetworkCompat.get().registerServerReceiver(Channel.C2S_EASYADD_AREA_DATA,
            (server, player, buf) -> {
                try {
                    String jsonData = buf.readString();
                    String dimension = buf.readString();

                    server.execute(() -> {
                        if (server.getPlayerManager().getPlayer(player.getUuid()) == player) handleEasyAddAreaData(player, jsonData, dimension);
                    });

                } catch (Exception e) {
                    Areashint.LOGGER.error("处理EasyAdd域名数据时发生错误", e);
                    sendResponseToClient(player, false, "服务端处理域名数据时发生错误: " + e.getMessage());
                }
            });
        NetworkCompat.get().registerServerReceiver(Channel.C2S_EASYADD_CHUNK, (server, player, reader) -> {
            try {
                String dimension = reader.readString(64);
                String id = reader.readString(128);
                int index = reader.readInt();
                int count = reader.readInt();
                String part = reader.readString(EasyAddSubmission.CHUNK_SIZE);
                server.execute(() -> {
                    if (server.getPlayerManager().getPlayer(player.getUuid()) == player) receiveChunk(player, dimension, id, index, count, part);
                });
            } catch (RuntimeException failure) {
                server.execute(() -> {
                    incoming.remove(player);
                    sendResponseToClient(player, false, "vizedit.error.invalid");
                });
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> incoming.remove(handler.player));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> incoming.clear());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            long now = System.currentTimeMillis();
            incoming.values().removeIf(parts -> {
                parts.expire(now);
                return parts.isEmpty();
            });
        });
    }

    private static void receiveChunk(ServerPlayerEntity player, String dimension, String id, int index, int count, String part) {
        String failure = submissionError(player, dimension);
        if (failure != null) {
            incoming.remove(player);
            if (index == count - 1) sendResponseToClient(player, false, failure);
            return;
        }
        AreaDataChunkAssembler parts = incoming.computeIfAbsent(player, ignored -> new AreaDataChunkAssembler());
        // 同一连接顺序发片，收齐后才使用与普通提交相同的权限、裁剪和审批流程。
        String document = parts.accept(dimension.substring("minecraft:".length()), id, index, count, part, System.currentTimeMillis());
        if (document != null) {
            incoming.remove(player);
            handleEasyAddAreaData(player, document, dimension);
        } else if (index == count - 1) {
            incoming.remove(player);
            sendResponseToClient(player, false, "vizedit.error.invalid");
        }
    }

    private static String submissionError(ServerPlayerEntity player, String dimension) {
        if (!PermissionService.hasNodeOr(player, PermissionNodes.EASYADD, () -> true)) return "message.error.permission";
        // 切换世界后到达的提交不能占用另一份域名文件。
        if (!dimension.equals(ServerPlayerCompat.world(player).getRegistryKey().getValue().toString())) return "vizedit.error.session";
        if (!dimension.startsWith("minecraft:")) return "vizedit.error.dimension";
        return null;
    }

    /**
     * 处理EasyAdd域名数据
     */
    private static void handleEasyAddAreaData(ServerPlayerEntity player, String jsonData, String dimension) {
        try {
            String failure = submissionError(player, dimension);
            if (failure != null) {
                sendResponseToClient(player, false, failure);
                return;
            }

            // 反序列化域名数据
            JsonObject payload = JsonParser.parseString(jsonData).getAsJsonObject();
            AreaData areaData = JsonHelper.fromJsonSingle(payload);

            // 验证域名数据
            if (!validateAreaData(areaData)) {
                sendResponseToClient(player, false, "域名数据验证失败");
                return;
            }

            // 快捷创建只负责新增域名，客户端不能借普通创建权限夹带管理员专属的游戏模式。
            areaData.setGamemode(null);
            areaData.setId(java.util.UUID.randomUUID().toString());
            areaData.setExtensions(null);
            // 快捷新增统一从 rural 开始，城市化必须通过专门命令及审批入口。
            areaData.setType(null);

            Path areaFile = VizEditServerService.file(dimension);

            // 读取现有域名数据
            JsonArray document = VizEditServerService.readAreas(areaFile);
            List<AreaData> existingAreas = JsonHelper.fromJson(document);

            // 检查域名名称（name字段）是否已存在
            for (AreaData existing : existingAreas) {
                if (existing.getName().equals(areaData.getName())) {
                    sendResponseToClient(player, false, "域名 \"" + areaData.getName() + "\" 已存在");
                    return;
                }
            }

            // 从原录点和当前正式数据重算，玩家核对后若有其他建域占用了这里则返回具体原因。
            List<AreaData.Vertex> recorded = EasyAddSubmission.apply(payload, areaData, existingAreas);

            // 新域名完成原有校验后提交审批，管理员和关闭审批时继续直接保存。
            if (ApprovalManager.submitEasyAddIfRequired(player, dimension, areaFile, areaData, recorded)) {
                sendResponseToClient(player, true, "approval.message.submitted");
                return;
            }

            // 只添加新域名，邻接域名原有的高精度坐标和扩展字段沿用磁盘中的原始 JSON。
            document.add(JsonParser.parseString(JsonHelper.toJsonSingle(areaData)));
            ApprovalManager.writeDocument(areaFile, document);
            sendResponseToClient(player, true, "easyadd.success.created", areaData.getName());
            ServerNetworking.sendAllAreaDataToAll();
            Areashint.LOGGER.info("玩家 " + player.getName().getString() + " 通过EasyAdd创建了域名: " + areaData.getName());
        } catch (VizEditGeometry.GeometryException | VizEditChangeService.EditException failure) {
            sendResponseToClient(player, false, failure.getMessage());
        } catch (Exception e) {
            Areashint.LOGGER.error("处理EasyAdd域名数据时发生错误", e);
            sendResponseToClient(player, false, "处理域名数据时发生错误: " + e.getMessage());
        }
    }

    /**
     * 验证域名数据的基本有效性
     */
    private static boolean validateAreaData(AreaData areaData) {
        if (areaData == null) {
            return false;
        }

        if (areaData.getName() == null || areaData.getName().trim().isEmpty()) {
            return false;
        }

        if (areaData.getVertices() == null || areaData.getVertices().size() < 3) {
            return false;
        }

        if (areaData.getLevel() < 1 || areaData.getLevel() > 3) {
            return false;
        }

        return true;
    }

    /**
     * 向客户端发送响应
     */
    private static void sendResponseToClient(ServerPlayerEntity player, boolean success, String message, String... args) {
        try {
            NetworkBuf buf = NetworkCompat.get().newBuffer();
            buf.writeBoolean(success);
            buf.writeString(message);
            buf.writeInt(args.length);
            for (String arg : args) {
                buf.writeString(arg);
            }

            NetworkCompat.get().sendToPlayer(player, Channel.S2C_EASYADD_RESPONSE, buf);

        } catch (Exception e) {
            Areashint.LOGGER.error("发送EasyAdd响应到客户端时发生错误", e);
        }
    }
}
