package areahint.integration;

import areahint.Areashint;
import areahint.api.internal.ApiRuntime;
import areahint.api.internal.AreaIds;
import areahint.api.internal.Host;
import areahint.api.internal.Position;
import areahint.api.v1.*;
import areahint.dimensional.DimensionalNameManager;
import areahint.network.Packets;
import areahint.network.ServerNetworking;
import areahint.util.ServerPlayerCompat;
import areahint.world.WorldFolderManager;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class ServerAreaApi implements Host {
    private static final ApiRuntime API = ApiRuntime.SERVER;
    private final MinecraftServer server;

    private ServerAreaApi(MinecraftServer server) {
        this.server = server;
    }

    public static void start(MinecraftServer server) {
        API.start(DataSource.SERVER, new ServerAreaApi(server));
        refreshAll(server);
    }

    public static void refreshAll(MinecraftServer server) {
        if (server == null) return;
        for (String type : List.of("overworld", "the_nether", "the_end")) refresh(type);
        refreshCustomDimensions(server);
    }

    // 自定义维度仅有维度域名，常规的三个文件广播不会触发其刷新。
    public static void refreshCustomDimensions(MinecraftServer server) {
        for (var world : server.getWorlds()) {
            String id = world.getRegistryKey().getValue().toString();
            if (fileName(id) == null) publish(id, null, null);
        }
    }

    // 路径相同而命名空间不同的维度不能共享正式域名。
    public static String fileName(String id) {
        return switch (id) {
            case "minecraft:overworld", "minecraft:the_nether", "minecraft:the_end" ->
                    Packets.getFileNameForDimension(id.substring("minecraft:".length()));
            default -> null;
        };
    }

    public static void refresh(String type) {
        String id = "minecraft:" + type;
        String fileName = fileName(id);
        if (fileName == null) return;
        Path file = WorldFolderManager.getWorldDimensionFile(fileName);
        try {
            publish(id, AreaIds.migrate(file), file);
        } catch (IOException failure) {
            API.failed(id, failure);
            Areashint.LOGGER.warn("读取服务端域名快照失败: {}", file, failure);
        }
    }

    private static void publish(String id, String json, Path file) {
        API.publish(id, DimensionalNameManager.getDimensionalName(id), json, file, false,
                DimensionalNameManager.getDimensionalColor(id), DimensionalNameManager.getDimensionalSignature(id));
    }

    public Position position(UUID id) {
        var player = id == null ? null : server.getPlayerManager().getPlayer(id);
        if (player == null) return null;
        return new Position(player, ServerPlayerCompat.world(player).getRegistryKey().getValue().toString(),
                player.getX(), player.getY(), player.getZ());
    }

    public Iterable<UUID> online() {
        List<UUID> ids = new ArrayList<>();
        for (var player : server.getPlayerManager().getPlayerList()) ids.add(player.getUuid());
        return ids;
    }

    public void saved(String dimension, boolean sync) {
        if (sync) ServerNetworking.sendAreaDataToAll(dimension.substring("minecraft:".length()));
    }

    public Optional<String> description(AreaView area) {
        return ApiEdits.description(area);
    }

    public EditPermission permission(UUID actor, AreaEdit edit) {
        return ApiEdits.permission(actor, edit);
    }

    @Override public EditResult preflight(UUID actor, AreaEdit edit) {
        return ApiEdits.preflight(actor, edit);
    }

    @Override public void externalApproval(ApprovalInfo info, ExternalApproval form, UUID reviewer, String name, String comment) {
        areahint.approval.ApprovalManager.externalApproval(info, form, reviewer, name, comment);
    }

    public Optional<ApprovalInfo> approval(UUID actor, String requestId) {
        return areahint.approval.ApprovalManager.lookup(actor, requestId);
    }

    public boolean cancel(UUID actor, String requestId) {
        return areahint.approval.ApprovalManager.cancel(actor, requestId);
    }

    public EditResult edit(UUID actor, AreaEdit edit) {
        return ApiEdits.submit(actor, edit);
    }
}
