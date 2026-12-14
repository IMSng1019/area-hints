package areahint.integration;

import areahint.Areashint;
import areahint.api.v1.AreaEdit;
import areahint.api.v1.EditResult;
import areahint.api.v1.EditStatus;
import areahint.approval.ApprovalManager;
import areahint.data.AreaData;
import areahint.file.JsonHelper;
import areahint.management.AreaManagementCapabilityService;
import areahint.network.Packets;
import areahint.network.ServerNetworking;
import areahint.subtitle.SubtitleCommand;
import areahint.util.ColorUtil;
import areahint.util.ServerPlayerCompat;
import areahint.world.WorldFolderManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;

// 内置字段只能由服务端按当前玩家身份申请，调用方无法指定权限等级与审批策略。
public final class ApiEdits {
    private ApiEdits() { }

    public static EditResult submit(UUID actor, AreaEdit edit) {
        var server = Areashint.getServer();
        if (server == null || !server.isOnThread()) return EditResult.of(EditStatus.DENIED);
        var player = server.getPlayerManager().getPlayer(actor);
        if (player == null) return EditResult.of(EditStatus.DENIED);
        String dimension = ServerPlayerCompat.world(player).getRegistryKey().getValue().toString();
        if (!dimension.equals(edit.target().dimensionId())) return EditResult.of(EditStatus.DENIED);
        // 只有正式映射的三个维度有多边形文件，自定义命名空间不能借用同路径的原版维度。
        String type = switch (dimension) {
            case "minecraft:overworld" -> Packets.DIMENSION_OVERWORLD;
            case "minecraft:the_nether" -> Packets.DIMENSION_NETHER;
            case "minecraft:the_end" -> Packets.DIMENSION_END;
            default -> null;
        };
        if (type == null) return EditResult.of(EditStatus.INVALID);
        Path file = WorldFolderManager.getWorldDimensionFile(Packets.getFileNameForDimension(type));
        String operation = edit.kind() == AreaEdit.Kind.RECOLOR
                ? AreaManagementCapabilityService.RECOLOR : AreaManagementCapabilityService.ADD_SUBTITLE;
        try {
            return apply(file, edit.target().name(), edit.kind(), edit.value(),
                    (area, all) -> AreaManagementCapabilityService.canPerform(player, operation, area, all),
                    (before, after) -> ApprovalManager.submitPresentationIfRequired(player, operation, file, before, after),
                    () -> ServerNetworking.sendAreaDataToAll(type));
        } catch (IOException | RuntimeException failure) {
            Areashint.LOGGER.warn("提交域名显示属性失败: {}", file, failure);
            return EditResult.of(EditStatus.IO_ERROR);
        }
    }

    @FunctionalInterface
    interface Approval {
        String submit(JsonObject before, JsonObject after) throws IOException;
    }

    // 修改原始记录中的目标属性，保留历史字段、顶点精度及未加载模组的扩展值。
    static EditResult apply(Path file, String name, AreaEdit.Kind kind, String value,
                            BiPredicate<AreaData, List<AreaData>> permission, Approval approval, Runnable sync)
            throws IOException {
        JsonArray document = JsonParser.parseString(Files.readString(file)).getAsJsonArray();
        List<AreaData> areas = JsonHelper.fromJson(document);
        int index = -1;
        for (int i = 0; i < areas.size(); i++) {
            if (name.equals(areas.get(i).getName())) {
                if (index >= 0) return EditResult.of(EditStatus.CONFLICT);
                index = i;
            }
        }
        if (index < 0) return EditResult.of(EditStatus.CONFLICT);
        AreaData target = areas.get(index);
        if (!permission.test(target, areas)) return EditResult.of(EditStatus.DENIED);

        JsonObject before = document.get(index).getAsJsonObject();
        JsonObject after = before.deepCopy();
        if (kind == AreaEdit.Kind.RECOLOR) {
            // normalizeColor 会将非法输入回退为白色，需先拒绝这类输入。
            String color = value.trim();
            String named = ColorUtil.getColorHex(color);
            if (named != null) color = named;
            if (color.length() == 6) color = "#" + color;
            if (!ColorUtil.isValidColor(color)) return EditResult.of(EditStatus.INVALID);
            after.addProperty("color", ColorUtil.normalizeColor(color));
        } else {
            String subtitle = SubtitleCommand.normalizeSubtitle(value);
            if (subtitle == null || subtitle.length() > 32767) return EditResult.of(EditStatus.INVALID);
            after.addProperty("subtitle", subtitle);
            after.addProperty("subtitlecolor", target.getSubtitleColor());
        }
        if (before.equals(after)) return EditResult.of(EditStatus.APPLIED);
        String requestId = approval.submit(before, after);
        if (requestId != null) return EditResult.pending(requestId);

        document.set(index, after);
        ApprovalManager.writeDocument(file, document);
        try {
            sync.run();
        } catch (RuntimeException failure) {
            // 广播失败不改变已落盘状态，避免调用方误判并重复提交。
            Areashint.LOGGER.warn("域名修改已生效，广播失败: {}", file, failure);
        }
        return EditResult.of(EditStatus.APPLIED);
    }
}
