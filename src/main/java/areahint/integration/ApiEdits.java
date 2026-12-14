package areahint.integration;

import areahint.Areashint;
import areahint.api.internal.EditErrors;
import areahint.api.v1.*;
import areahint.approval.ApprovalManager;
import areahint.data.AreaData;
import areahint.description.DescriptionFileManager;
import areahint.dimensional.DimensionalNameManager;
import areahint.file.JsonHelper;
import areahint.management.AreaManagementCapabilityService;
import areahint.network.DimensionalNameNetworking;
import areahint.network.ServerNetworking;
import areahint.permission.PermissionNodes;
import areahint.permission.PermissionService;
import areahint.subtitle.SubtitleCommand;
import areahint.util.ColorUtil;
import areahint.util.ProfileCompat;
import areahint.util.ServerPlayerCompat;
import areahint.vizedit.VizEditChangeService;
import areahint.vizedit.VizEditServerService;
import areahint.world.WorldFolderManager;
import com.google.gson.*;
import net.minecraft.server.network.ServerPlayerEntity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;

// 内置字段只能由服务端按当前玩家身份申请，调用方无法指定权限等级与审批策略。
public final class ApiEdits {
    private ApiEdits() { }

    static Optional<String> description(AreaView area) {
        if (ServerAreaApi.fileName(area.dimensionId()) == null) return Optional.empty();
        String type = area.dimensionId().substring("minecraft:".length());
        var data = DescriptionFileManager.readDescription(
                DescriptionFileManager.getAreaDescriptionFile(type, area.displayName()));
        // 不同名称清理后可能映射到同一个文件，避免返回其他域名的描述。
        if (data == null || data.getSurfaceName() != null && !data.getSurfaceName().equals(area.displayName())) {
            return Optional.empty();
        }
        return Optional.ofNullable(data.getDescription());
    }

    static EditPermission permission(UUID actor, AreaEdit edit) {
        return switch (preflight(actor, edit).status()) {
            case APPLIED -> EditPermission.DIRECT;
            case PENDING_APPROVAL -> EditPermission.REQUIRES_APPROVAL;
            default -> EditPermission.DENIED;
        };
    }

    static EditResult preflight(UUID actor, AreaEdit edit) {
        return evaluate(actor, edit, true);
    }

    public static EditResult submit(UUID actor, AreaEdit edit) {
        return evaluate(actor, edit, false);
    }

    // 预检完整走一遍本次操作的权限、边界和冲突校验，正式提交重新校验且仅在此时保存。
    private static EditResult evaluate(UUID actor, AreaEdit edit, boolean preview) {
        var server = Areashint.getServer();
        if (server == null) return EditResult.of(EditStatus.DENIED, ErrorCode.NO_SESSION);
        if (!server.isOnThread()) return EditResult.of(EditStatus.DENIED, ErrorCode.WRONG_THREAD);
        var player = server.getPlayerManager().getPlayer(actor);
        if (player == null) return EditResult.of(EditStatus.DENIED, ErrorCode.PLAYER_OFFLINE);
        String dimension = ServerPlayerCompat.world(player).getRegistryKey().getValue().toString();
        if (!dimension.equals(edit.dimensionId())) return EditResult.of(EditStatus.DENIED, ErrorCode.DIMENSION_MISMATCH);
        try {
            if (edit.kind() == AreaEdit.Kind.DIMENSION_NAME || edit.kind() == AreaEdit.Kind.DIMENSION_COLOR) {
                return dimension(player, edit, preview);
            }
            String name = ServerAreaApi.fileName(dimension);
            if (name == null) return EditResult.of(EditStatus.INVALID, ErrorCode.UNKNOWN_DIMENSION);
            Path file = WorldFolderManager.getWorldDimensionFile(name);
            String type = dimension.substring("minecraft:".length());
            if (edit.kind() != AreaEdit.Kind.RECOLOR && edit.kind() != AreaEdit.Kind.SUBTITLE) {
                return structured(player, edit, file, type, preview);
            }
            String operation = edit.kind() == AreaEdit.Kind.RECOLOR ? AreaManagementCapabilityService.RECOLOR
                    : edit.value().isEmpty() ? AreaManagementCapabilityService.DELETE_SUBTITLE
                    : AreaManagementCapabilityService.ADD_SUBTITLE;
            return apply(file, edit.target().name(), edit.kind(), edit.value(),
                    (area, all) -> AreaManagementCapabilityService.canPerform(player, operation, area, all),
                    (before, after) -> ApprovalManager.submitPresentationIfRequired(player, operation, file, before, after),
                    () -> ServerNetworking.sendAreaDataToAll(type), preview ? strategy(player, operation) : null);
        } catch (VizEditChangeService.EditException failure) {
            String key = failure.getMessage();
            return switch (key) {
                case "vizedit.error.denied" -> EditResult.of(EditStatus.DENIED);
                case "vizedit.error.no_changes" -> EditResult.of(EditStatus.APPLIED);
                case "vizedit.error.conflict", "vizedit.error.duplicate", "vizedit.error.description_conflict" ->
                        EditResult.of(EditStatus.CONFLICT, EditErrors.code(key, edit.kind()));
                default -> EditResult.of(EditStatus.INVALID, EditErrors.code(key, edit.kind()));
            };
        } catch (IOException | RuntimeException failure) {
            Areashint.LOGGER.warn("提交域名修改失败: {} / {}", dimension, edit.kind(), failure);
            if (failure instanceof IOException || failure instanceof JsonParseException) {
                return EditResult.of(EditStatus.IO_ERROR, preview || failure instanceof JsonParseException
                        ? ErrorCode.FILE_READ_FAILED : ErrorCode.IO_ERROR);
            }
            return EditResult.of(EditStatus.IO_ERROR, ErrorCode.INTERNAL_ERROR);
        }
    }

    private static EditStatus strategy(ServerPlayerEntity player, String operation) {
        return ApprovalManager.requiresApproval(player, operation) ? EditStatus.PENDING_APPROVAL : EditStatus.APPLIED;
    }

    // 结构编辑复用可视化编辑的祖先校验、几何增减权限、描述迁移和多文件事务。
    private static EditResult structured(ServerPlayerEntity player, AreaEdit edit, Path file, String type, boolean preview)
            throws IOException {
        String dimension = edit.dimensionId();
        String operation = switch (edit.kind()) {
            case CREATE -> "create";
            case DELETE -> "delete";
            default -> "update";
        };
        String target = edit.target() == null ? null : edit.target().name();
        JsonArray current = VizEditServerService.readAreas(file);
        JsonObject fields = fields(edit);
        var permissions = VizEditServerService.permissions(player, current);
        if (target != null) {
            JsonObject row = VizEditChangeService.index(current).get(target);
            if (row == null) return EditResult.of(EditStatus.CONFLICT, ErrorCode.AREA_NOT_FOUND);
            if (!allowed(edit, JsonHelper.fromJsonSingle(row), permissions)) return EditResult.of(EditStatus.DENIED);
        }
        VizEditChangeService.DescriptionContext descriptions = null;
        if (edit.kind() == AreaEdit.Kind.DESCRIPTION || edit.kind() == AreaEdit.Kind.SURFACE_NAME
                || edit.kind() == AreaEdit.Kind.RENAME) {
            JsonObject documents = VizEditServerService.readDescriptions(dimension);
            descriptions = new VizEditChangeService.DescriptionContext(VizEditServerService.descriptionFolder(dimension),
                    documents, documents, System.currentTimeMillis());
        }
        var prepared = VizEditChangeService.prepare(current, current, operation, target, fields, dimension,
                DimensionalNameManager.getDimensionalName(dimension), ProfileCompat.name(player.getGameProfile()),
                permissions, descriptions);
        areahint.api.internal.AreaIds.ensure(prepared.document());
        if (!ApprovalManager.fitsSync(prepared.document())) return EditResult.of(EditStatus.INVALID, ErrorCode.SYNC_TOO_LARGE);
        EditStatus status = strategy(player, "vizedit");
        if (preview) return EditResult.of(status);
        if (status == EditStatus.PENDING_APPROVAL) return EditResult.pending(ApprovalManager.submitVizEdit(player, file, prepared));
        ApprovalManager.writePrepared(file, prepared);
        return afterCommit(file, () -> ServerNetworking.sendAreaDataToAll(type));
    }

    // 完全相同的值也要先鉴权。增减范围的具体权限仍由几何服务按最终多边形核对。
    static boolean allowed(AreaEdit edit, AreaData area, VizEditChangeService.PermissionCheck permissions) {
        if (area == null) return false;
        return switch (edit.kind()) {
            case RENAME, SURFACE_NAME -> permissions.allowed("rename", area);
            case DELETE -> permissions.allowed("delete", area);
            case ALTITUDE -> permissions.allowed("sethigh", area);
            case BOUNDARY -> permissions.allowed("expandarea", area) || permissions.allowed("shrinkarea", area);
            case DESCRIPTION -> permissions.allowed(edit.value().isBlank() ? "deletedescription" : "adddescription", area);
            default -> false;
        };
    }

    // 白名单只由强类型编辑生成，调用方不能传入签名、永久 ID 或其他模组字段。
    static JsonObject fields(AreaEdit edit) {
        JsonObject result = new JsonObject();
        switch (edit.kind()) {
            case CREATE -> {
                result.addProperty("name", edit.value());
                result.addProperty("level", edit.level());
                result.addProperty("base-name", edit.baseName());
            }
            case RENAME -> result.addProperty("name", edit.value());
            case SURFACE_NAME -> result.addProperty("surfacename", edit.value().isBlank() ? null : edit.value());
            case DESCRIPTION -> result.addProperty("description", edit.value());
            case BOUNDARY, ALTITUDE, DELETE -> { }
            default -> throw VizEditChangeService.error("invalid");
        }
        if (edit.kind() == AreaEdit.Kind.CREATE || edit.kind() == AreaEdit.Kind.BOUNDARY) {
            JsonArray points = new JsonArray();
            for (Vertex vertex : edit.vertices()) {
                if (vertex == null) throw VizEditChangeService.error("geometry_coordinates");
                JsonObject point = new JsonObject();
                point.addProperty("x", vertex.x());
                point.addProperty("z", vertex.z());
                points.add(point);
            }
            result.add("vertices", points);
        }
        if (edit.kind() == AreaEdit.Kind.CREATE || edit.kind() == AreaEdit.Kind.ALTITUDE) {
            JsonObject altitude = new JsonObject();
            altitude.addProperty("min", edit.minY());
            altitude.addProperty("max", edit.maxY());
            result.add("altitude", altitude);
        }
        return result;
    }

    private static EditResult dimension(ServerPlayerEntity player, AreaEdit edit, boolean preview) throws IOException {
        boolean rename = edit.kind() == AreaEdit.Kind.DIMENSION_NAME;
        String node = rename ? PermissionNodes.DIMENSIONALITY_NAME : PermissionNodes.DIMENSIONALITY_COLOR;
        if (!PermissionService.hasCommandPermission(player, node, 2)) return EditResult.of(EditStatus.DENIED);
        String operation = rename ? "dimensionalityname" : "dimensionalitycolor";
        Path file = WorldFolderManager.getWorldDimensionalNamesFile();
        JsonArray current = JsonParser.parseString(Files.readString(file)).getAsJsonArray();
        JsonArray next = dimensionPatch(current, edit, ProfileCompat.name(player.getGameProfile()));
        if (current.equals(next)) return EditResult.of(EditStatus.APPLIED);
        if (!ApprovalManager.fitsDimensionSync(next)) return EditResult.of(EditStatus.INVALID, ErrorCode.SYNC_TOO_LARGE);
        if (preview) return EditResult.of(strategy(player, operation));
        String request = ApprovalManager.submitDocument(player, operation, file, next, edit.dimensionId(), List.of());
        if (request != null) return EditResult.pending(request);
        ApprovalManager.writeDocument(file, next);
        return afterCommit(file, () -> {
            DimensionalNameManager.loadDimensionalNames();
            ServerAreaApi.refreshAll(Areashint.getServer());
            DimensionalNameNetworking.sendDimensionalNamesToAllClients(Areashint.getServer());
        });
    }

    static JsonArray dimensionPatch(JsonArray current, AreaEdit edit, String author) {
        JsonArray next = current.deepCopy();
        DimensionView dimension = edit.snapshot().dimension();
        JsonObject record = null;
        for (JsonElement element : next) {
            JsonObject item = element.getAsJsonObject();
            if (dimension.id().equals(item.get("dimensionId").getAsString())) {
                if (record != null) throw VizEditChangeService.error("conflict");
                record = item;
            }
        }
        if (record == null) {
            if (DimensionalNameManager.hasDimensionalName(dimension.id())) throw VizEditChangeService.error("conflict");
            record = new JsonObject();
            record.addProperty("dimensionId", dimension.id());
            record.addProperty("displayName", dimension.displayName());
            next.add(record);
        }
        // 外部修改尚未重载时不能用内存中的名称、颜色或署名覆盖磁盘。
        String signature = VizEditChangeService.text(record, "signature", true);
        if (!dimension.displayName().equals(record.get("displayName").getAsString())
                || !Objects.equals(dimension.color().orElse(null), VizEditChangeService.text(record, "color", true))
                || !Objects.equals(dimension.signature().orElse(null), signature)) {
            throw VizEditChangeService.error("conflict");
        }
        if (edit.kind() == AreaEdit.Kind.DIMENSION_NAME) {
            record.addProperty("displayName", edit.value());
            String name = VizEditChangeService.text(record, "displayName", false);
            if (!edit.snapshot().findByName(name).isEmpty()) throw VizEditChangeService.error("duplicate");
            record.addProperty("displayName", name);
            if (signature == null) record.addProperty("signature", author);
        } else {
            String color = normalizeColor(edit.value());
            if (color == null) throw VizEditChangeService.error("color");
            record.addProperty("color", color);
        }
        return next;
    }

    private static String normalizeColor(String value) {
        String color = value.trim();
        String named = ColorUtil.getColorHex(color);
        if (named != null) color = named;
        if (color.length() == 6) color = "#" + color;
        return ColorUtil.isValidColor(color) ? ColorUtil.normalizeColor(color) : null;
    }

    @FunctionalInterface
    interface Approval {
        String submit(JsonObject before, JsonObject after) throws IOException;
    }

    // 修改原始记录中的目标属性，保留历史字段、顶点精度及未加载模组的扩展值。
    static EditResult apply(Path file, String name, AreaEdit.Kind kind, String value,
                            BiPredicate<AreaData, List<AreaData>> permission, Approval approval, Runnable sync,
                            EditStatus preview) throws IOException {
        JsonArray document = JsonParser.parseString(Files.readString(file)).getAsJsonArray();
        List<AreaData> areas = JsonHelper.fromJson(document);
        int index = -1;
        for (int i = 0; i < areas.size(); i++) {
            if (name.equals(areas.get(i).getName())) {
                if (index >= 0) return EditResult.of(EditStatus.CONFLICT, ErrorCode.AREA_NAME_CONFLICT);
                index = i;
            }
        }
        if (index < 0) return EditResult.of(EditStatus.CONFLICT, ErrorCode.AREA_NOT_FOUND);
        AreaData target = areas.get(index);
        if (!permission.test(target, areas)) return EditResult.of(EditStatus.DENIED);

        JsonObject before = document.get(index).getAsJsonObject();
        JsonObject after = before.deepCopy();
        if (kind == AreaEdit.Kind.RECOLOR) {
            String color = normalizeColor(value);
            if (color == null) return EditResult.of(EditStatus.INVALID, ErrorCode.INVALID_COLOR);
            after.addProperty("color", color);
        } else if (value.isEmpty()) {
            after.remove("subtitle");
            after.remove("subtitlecolor");
        } else {
            String subtitle = SubtitleCommand.normalizeSubtitle(value);
            if (subtitle == null || subtitle.length() > 32767)
                return EditResult.of(EditStatus.INVALID, ErrorCode.INVALID_SUBTITLE);
            after.addProperty("subtitle", subtitle);
            after.addProperty("subtitlecolor", target.getSubtitleColor());
        }
        if (before.equals(after)) return EditResult.of(EditStatus.APPLIED);
        document.set(index, after);
        if (!ApprovalManager.fitsSync(document)) return EditResult.of(EditStatus.INVALID, ErrorCode.SYNC_TOO_LARGE);
        if (preview != null) return EditResult.of(preview);
        String requestId = approval.submit(before, after);
        if (requestId != null) return EditResult.pending(requestId);
        ApprovalManager.writeDocument(file, document);
        return afterCommit(file, sync);
    }

    private static EditResult afterCommit(Path file, Runnable sync) {
        try {
            sync.run();
        } catch (RuntimeException failure) {
            // 广播失败不改变已落盘状态，避免调用方误判并重复提交。
            Areashint.LOGGER.warn("域名修改已生效，广播失败: {}", file, failure);
        }
        return EditResult.of(EditStatus.APPLIED);
    }
}
