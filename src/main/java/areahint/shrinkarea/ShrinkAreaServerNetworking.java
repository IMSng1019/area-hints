package areahint.shrinkarea;

import areahint.data.AreaData;
import areahint.approval.ApprovalManager;
import areahint.file.JsonHelper;
import areahint.management.AreaManagementCapabilityService;
import areahint.network.Channel;
import areahint.network.NetworkBuf;
import areahint.network.NetworkCompat;
import areahint.vizedit.VizEditChangeService;
import areahint.vizedit.VizEditServerService;
import areahint.vizedit.geometry.VizEditGeometry;
import areahint.network.ServerNetworking;
import areahint.network.TranslatableMessage;
import areahint.network.TranslatableMessage.Part;
import com.google.gson.JsonArray;
import areahint.util.AreaPermissionUtil;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.List;

import static areahint.network.TranslatableMessage.key;
import static areahint.network.TranslatableMessage.lit;

/**
 * 收缩域名服务端网络处理
 * 处理客户端发送的收缩域名请求
 */
public class ShrinkAreaServerNetworking {

    /**
     * 注册服务端网络处理器
     */
    public static void registerServerNetworking() {
        // 注册接收客户端收缩域名请求的处理器
        NetworkCompat.get().registerServerReceiver(
            Channel.SHRINK_AREA_CHANNEL,
            (server, player, buf) -> {
                try {
                    String areaJsonString = buf.readString(32767);
                    String dimension = buf.readString(32767);  // 接收维度信息
                    server.execute(() -> handleShrinkAreaRequest(player, areaJsonString, dimension));
                } catch (Exception e) {
                    System.err.println("处理收缩域名请求时发生错误: " + e.getMessage());
                    e.printStackTrace();
                    sendResponse(player, false, key("shrinkarea.server.error.internal"));
                }
            }
        );
    }

    /**
     * 处理收缩域名请求
     */
    private static void handleShrinkAreaRequest(ServerPlayerEntity player, String areaJsonString, String dimension) {
        try {
            if (!AreaManagementCapabilityService.isCurrentDimension(player, dimension)) {
                sendResponse(player, false, key("dividearea.error.dimension"));
                return;
            }

            JsonObject payload = JsonParser.parseString(areaJsonString).getAsJsonObject();
            String name = payload.get("name").getAsString();
            java.nio.file.Path areaPath = VizEditServerService.file(dimension);
            JsonArray document = VizEditServerService.readAreas(areaPath);
            List<AreaData> existingAreas = JsonHelper.fromJson(document);
            AreaData existingArea = AreaPermissionUtil.findByName(existingAreas, name);
            if (existingArea == null) {
                sendResponse(player, false, key("shrinkarea.server.error.save"));
                return;
            }

            // 验证权限
            if (!validatePermission(player, existingArea, existingAreas)) {
                sendResponse(player, false, key("shrinkarea.server.error.permission"));
                return;
            }

            JsonArray retained = payload.getAsJsonArray("vertices");
            if (retained == null || retained.size() < 3 || existingArea.getAllSignatures().isEmpty()) {
                sendResponse(player, false, key("shrinkarea.server.error.validation"));
                return;
            }

            // 只替换正式记录的两组顶点，保留签名、扩展字段和同一维度的其他域名。
            JsonObject target = VizEditChangeService.index(document).get(name);
            JsonObject before = target.deepCopy();
            ShrinkAreaBoundary.fit(target, retained, document, false);
            if (ApprovalManager.submitShrinkIfRequired(player, dimension, areaPath, before, target, retained)) {
                sendResponse(player, true, key("approval.message.submitted"));
                return;
            }
            ApprovalManager.writeDocument(areaPath, document);
            ServerNetworking.sendAllAreaDataToAll();

            // 发送成功响应
            sendResponse(player, true, key("shrinkarea.success.area.shrink_2"), lit(name));
        } catch (ShrinkAreaBoundary.DetachedChildException failure) {
            sendResponse(player, false, key(ShrinkAreaBoundary.CHILD_OUTSIDE), lit(failure.childName()));
        } catch (VizEditGeometry.GeometryException failure) {
            sendResponse(player, false, key(failure.errorKey()));
        } catch (Exception e) {
            System.err.println("处理收缩域名请求失败: " + e.getMessage());
            e.printStackTrace();
            sendResponse(player, false, key("shrinkarea.server.error.process"));
        }
    }

    /**
     * 基于服务端已存域名验证玩家权限
     * @param player 玩家
     * @param existingArea 服务端已存域名数据
     * @param existingAreas 目标维度的已存域名列表
     */
    private static boolean validatePermission(ServerPlayerEntity player, AreaData existingArea, List<AreaData> existingAreas) {
        return AreaManagementCapabilityService.canPerform(
            player, AreaManagementCapabilityService.SHRINK_AREA, existingArea, existingAreas);
    }

    private static void sendResponse(ServerPlayerEntity player, boolean success, Part... parts) {
        try {
            NetworkBuf buf = NetworkCompat.get().newBuffer();
            buf.writeBoolean(success);
            TranslatableMessage.write(buf, parts);
            NetworkCompat.get().sendToPlayer(player, Channel.SHRINK_AREA_RESPONSE_CHANNEL, buf);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
