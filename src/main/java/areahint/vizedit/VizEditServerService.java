package areahint.vizedit;

import areahint.approval.ApprovalManager;
import areahint.approval.ApprovalRequest;
import areahint.data.AreaData;
import areahint.dimensional.DimensionalNameManager;
import areahint.management.AreaManagementCapabilityService;
import areahint.network.Packets;
import areahint.network.ServerNetworking;
import areahint.permission.PermissionNodes;
import areahint.permission.PermissionService;
import areahint.world.WorldFolderManager;
import com.google.gson.*;
import net.minecraft.server.network.ServerPlayerEntity;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

// 会话只存在于服务端主线程，客户端只持有随机令牌，不能自行上传或替换比较基线。
public final class VizEditServerService {
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final long SESSION_TIMEOUT = 30 * 60_000L;
    private static final Gson GSON = VizEditChangeService.GSON;

    private VizEditServerService() { }

    private record Session(String id, String dimension, String world, JsonArray baseline,
                           String approvalId, int approvalRevision, long started, JsonObject descriptions) { }

    public static void clear(UUID player) { SESSIONS.remove(player); }
    public static void clearAll() { SESSIONS.clear(); }

    public static void close(UUID player, String sessionId) {
        Session session = SESSIONS.get(player);
        if (session != null && Objects.equals(session.id, sessionId)) SESSIONS.remove(player);
    }

    public static boolean canOpen(ServerPlayerEntity player) {
        return PermissionService.hasCommandPermission(player, PermissionNodes.VIZEDIT, 0);
    }

    public static boolean canCreate(ServerPlayerEntity player) {
        return PermissionService.hasNodeOr(player, PermissionNodes.EASYADD, () -> true);
    }

    public static VizEditChangeService.PermissionCheck permissions(ServerPlayerEntity player, JsonArray current) {
        List<AreaData> areas = toAreas(current);
        return (operation, original) -> "easyadd".equals(operation) ? canCreate(player)
            : AreaManagementCapabilityService.canPerform(player, operation, original, areas);
    }

    public static JsonObject open(ServerPlayerEntity player, JsonObject action) throws IOException, ApprovalManager.ApprovalException {
        if (!canOpen(player)) throw VizEditChangeService.error("denied");
        String dimension = dimension(player);
        JsonArray current = readAreas(file(dimension));
        String approvalId = VizEditChangeService.text(action, "approvalId", true);
        ApprovalRequest approval = approvalId == null ? null : ApprovalManager.editableVizEdit(player, approvalId);
        if (approval != null && !dimension.equals(approval.dimensionId)) throw VizEditChangeService.error("dimension");
        Session session = new Session(UUID.randomUUID().toString(), dimension, world(), current.deepCopy(),
            approvalId, approval == null ? 0 : approval.revision, System.currentTimeMillis(), readDescriptions(dimension));
        JsonObject response = new JsonObject();
        response.addProperty("kind", "session");
        response.addProperty("requestId", VizEditChangeService.text(action, "requestId", false));
        response.addProperty("sessionId", session.id);
        response.addProperty("dimensionId", dimension);
        response.addProperty("dimensionalName", DimensionalNameManager.getDimensionalName(dimension));
        response.addProperty("canCreate", canCreate(player));
        // 会话基线保留服务端原文，只有发给编辑器的副本参与字段过滤。
        response.add("areas", areahint.api.internal.Extensions.forEditor(current));
        response.add("descriptions", session.descriptions.deepCopy());
        AreaData creation = new AreaData();
        creation.setName("");
        creation.setSignature(areahint.util.ProfileCompat.name(player.getGameProfile()));
        creation.setSubtitle("preview");
        response.add("creationCapabilities", GSON.toJsonTree(AreaManagementCapabilityService.getAllowedOperations(player, creation, toAreas(current))));
        List<AreaData> areas = toAreas(current);
        JsonObject capabilities = new JsonObject();
        for (AreaData area : areas) {
            capabilities.add(area.getName(), GSON.toJsonTree(AreaManagementCapabilityService.getAllowedOperations(player, area, areas)));
        }
        response.add("capabilities", capabilities);
        if (approval != null) {
            response.addProperty("approvalId", approvalId);
            response.addProperty("approvalRevision", approval.revision);
            response.addProperty("approvalStatus", approval.status);
            response.addProperty("canResubmit", "returned".equals(approval.status) && player.getUuidAsString().equals(approval.applicantId));
            response.addProperty("operation", approval.vizEdit.operation);
            response.addProperty("target", approval.vizEdit.targetName);
            response.add("fields", approval.vizEdit.fields.deepCopy());
        }
        // 超大列表拒绝打开，避免把不能完整传给客户端的基线登记成可提交会话。
        if (response.toString().length() > VizEditNetworking.MAX_MESSAGE_LENGTH) throw VizEditChangeService.error("size");
        SESSIONS.put(player.getUuid(), session);
        return response;
    }

    public static JsonObject submit(ServerPlayerEntity player, JsonObject action) throws IOException, ApprovalManager.ApprovalException {
        if (!canOpen(player)) throw VizEditChangeService.error("denied");
        Session session = SESSIONS.get(player.getUuid());
        String sessionId = VizEditChangeService.text(action, "sessionId", false);
        if (session == null || !session.id.equals(sessionId) || !session.world.equals(world())
                || !session.dimension.equals(dimension(player)) || System.currentTimeMillis() - session.started > SESSION_TIMEOUT) {
            throw VizEditChangeService.error("session");
        }
        String operation = VizEditChangeService.text(action, "operation", false);
        String target = VizEditChangeService.text(action, "target", true);
        JsonElement incoming = action.get("fields");
        if (incoming == null || !incoming.isJsonObject()) throw VizEditChangeService.error("invalid");
        String author = areahint.util.ProfileCompat.name(player.getGameProfile());
        if (session.approvalId != null) {
            ApprovalRequest request = ApprovalManager.editableVizEdit(player, session.approvalId);
            if (request.revision != session.approvalRevision) throw VizEditChangeService.error("conflict");
            // 打回后仍只能修改同一目标和原操作，不能把修改申请偷偷改成删除或新建。
            if (!Objects.equals(operation, request.vizEdit.operation) || !Objects.equals(target, request.vizEdit.targetName)) {
                throw VizEditChangeService.error("invalid");
            }
            author = request.applicantName;
        }
        Path file = file(session.dimension);
        JsonArray current = readAreas(file);
        VizEditChangeService.Prepared prepared = VizEditChangeService.prepare(session.baseline, current, operation, target,
            incoming.getAsJsonObject(), session.dimension, DimensionalNameManager.getDimensionalName(session.dimension),
            author, permissions(player, current), new VizEditChangeService.DescriptionContext(descriptionFolder(session.dimension),
                session.descriptions, readDescriptions(session.dimension), System.currentTimeMillis()));
        validateDocumentSize(prepared);
        JsonObject result = new JsonObject();
        result.addProperty("requestId", VizEditChangeService.text(action, "requestId", false));
        result.addProperty("sessionId", session.id);
        result.addProperty("success", true);
        String outcome;
        String approvalId = session.approvalId;
        if (approvalId != null) {
            String mode = VizEditChangeService.text(action, "approvalMode", true);
            boolean resubmit = mode == null || "resubmit".equals(mode);
            if (mode != null && !Set.of("draft", "resubmit").contains(mode)) throw VizEditChangeService.error("invalid");
            ApprovalManager.saveVizEdit(player, approvalId, session.approvalRevision, prepared, resubmit);
            outcome = resubmit ? "resubmitted" : "draft";
        } else if (ApprovalManager.requiresApproval(player, "vizedit")) {
            approvalId = ApprovalManager.submitVizEdit(player, file, prepared);
            outcome = "submitted";
        } else {
            // 目标、后代与描述交给统一事务保存，异常或重启时恢复整笔修改。
            ApprovalManager.writePrepared(file, prepared);
            outcome = "saved";
            try {
                ServerNetworking.sendAllAreaDataToAll();
            } catch (RuntimeException exception) {
                // 同步失败不能把已经落盘的操作报告为保存失败，客户端仍能主动 reload 读取结果。
                areahint.Areashint.LOGGER.warn("可视化编辑已保存，广播同步失败", exception);
            }
        }
        result.addProperty("outcome", outcome);
        result.addProperty("messageKey", "vizedit.message." + outcome);
        if (approvalId != null) result.addProperty("approvalId", approvalId);
        SESSIONS.remove(player.getUuid());
        return result;
    }

    // 审批通过前从依赖快照再次重建结果，不信任持久化 after 中出现的非开放属性。
    public static VizEditChangeService.Prepared validateApproval(ApprovalRequest request, JsonArray current) throws IOException {
        VizEditMetadata metadata = request.vizEdit;
        if (metadata == null || metadata.dependencies == null || metadata.fields == null) throw VizEditChangeService.error("invalid");
        alignServerFields(request, current);
        // 旧申请没有描述快照，批准时沿用原语义；重新编辑或重提后才启用描述迁移。
        VizEditChangeService.DescriptionContext descriptions = metadata.descriptionDependencies == null && !metadata.fields.has("description")
            ? null : new VizEditChangeService.DescriptionContext(descriptionFolder(request.dimensionId),
                metadata.descriptionDependencies == null ? new JsonObject() : metadata.descriptionDependencies,
                readDescriptions(request.dimensionId), metadata.descriptionUpdatedAt);
        var prepared = VizEditChangeService.prepare(metadata.dependencies, current, metadata.operation, metadata.targetName,
            metadata.fields, request.dimensionId, DimensionalNameManager.getDimensionalName(request.dimensionId),
            request.applicantName, (operation, area) -> true, descriptions);
        // 旧申请若仍含高精度顶点，必须重新预览提交，不能在批准时悄悄改成另一条量化后的边界。
        if (!"delete".equals(metadata.operation) && !Objects.equals(metadata.fields.get("vertices"), prepared.fields().get("vertices")))
            throw VizEditChangeService.error("precision");
        validateDocumentSize(prepared);
        return prepared;
    }

    // 仅修补编辑器无权修改的服务端字段，依赖中的签名、边界等仍由 prepare 逐项比对。
    static void alignServerFields(ApprovalRequest request, JsonArray current) {
        var metadata = request.vizEdit;
        if ("create".equals(metadata.operation)) return;
        Map<String, JsonObject> records = VizEditChangeService.index(current);
        var change = request.changes.get(0);
        for (JsonArray rows : List.of(metadata.dependencies, change.before.getAsJsonArray(), change.after.getAsJsonArray())) {
            for (JsonElement item : rows) {
                JsonObject submitted = item.getAsJsonObject();
                String name = submitted.get("name").getAsString();
                if (rows == change.after && Objects.equals(metadata.resultName, name)) name = metadata.targetName;
                JsonObject live = records.get(name);
                if (live == null) throw VizEditChangeService.error("conflict");
                JsonElement id = submitted.get("id");
                if (id != null && !id.isJsonNull() && !id.equals(live.get("id"))) throw VizEditChangeService.error("conflict");
                if (live.has("id")) submitted.add("id", live.get("id"));
                // 删除申请必须明确确认后续新增的数据，普通编辑则保留当前扩展字段。
                if ("delete".equals(metadata.operation)) continue;
                if (live.has("extensions")) submitted.add("extensions", live.get("extensions").deepCopy());
                else submitted.remove("extensions");
            }
        }
    }

    // 旧审批界面的重新申请也需重取描述基线并重新核验修改权限。
    public static VizEditChangeService.Prepared prepareResubmission(ServerPlayerEntity player, ApprovalRequest request, JsonArray current) throws IOException {
        alignServerFields(request, current);
        JsonObject descriptions = readDescriptions(request.dimensionId);
        return VizEditChangeService.prepare(current, current, request.vizEdit.operation, request.vizEdit.targetName,
            request.vizEdit.fields, request.dimensionId, DimensionalNameManager.getDimensionalName(request.dimensionId),
            request.applicantName, permissions(player, current),
            new VizEditChangeService.DescriptionContext(descriptionFolder(request.dimensionId), descriptions, descriptions, System.currentTimeMillis()));
    }

    public static Path descriptionFolder(String dimension) {
        return WorldFolderManager.getWorldDimensionDatabaseFolder(VizEditFiles.dimensionType(dimension));
    }

    // 会话记录现有描述文件快照，用户改名或更换联合域名后仍可检查目标路径是否被并发占用。
    public static JsonObject readDescriptions(String dimension) throws IOException {
        return VizEditFiles.readDescriptions(descriptionFolder(dimension));
    }

    private static void validateDocumentSize(VizEditChangeService.Prepared prepared) {
        // 按真正落盘的缩进格式计数，避免提交紧凑 JSON 能通过而正式文件超出客户端分片上限。
        if (!ApprovalManager.fitsSync(prepared.document())) {
            throw VizEditChangeService.error("size");
        }
    }

    public static Path file(String dimension) {
        return WorldFolderManager.getWorldDimensionFile(Packets.getFileNameForDimension(VizEditFiles.dimensionType(dimension)));
    }

    public static JsonArray readAreas(Path file) throws IOException {
        return VizEditFiles.readAreas(file);
    }

    public static List<AreaData> toAreas(JsonArray array) {
        List<AreaData> areas = new ArrayList<>();
        array.forEach(item -> areas.add(areahint.file.JsonHelper.fromJsonSingle(item.getAsJsonObject())));
        return areas;
    }

    private static String dimension(ServerPlayerEntity player) {
        return areahint.util.ServerPlayerCompat.world(player).getRegistryKey().getValue().toString();
    }

    private static String world() {
        return WorldFolderManager.getCurrentWorldFolder().toAbsolutePath().normalize().toString();
    }
}
