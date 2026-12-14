package areahint.integration;

import areahint.AreashintClient;
import areahint.api.internal.ApiRuntime;
import areahint.api.internal.Host;
import areahint.api.internal.Position;
import areahint.api.v1.*;
import areahint.dimensional.ClientDimensionalNameManager;
import areahint.world.ClientWorldFolderManager;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

public final class ClientAreaApi implements Host {
    private static final ApiRuntime API = ApiRuntime.CLIENT;
    private static final ClientAreaApi INSTANCE = new ClientAreaApi();
    private static Object connection;
    private static net.minecraft.client.network.ClientPlayerEntity entity;
    private static String dimension, label, color, signature;
    private static DataSource source;
    private static boolean dirty;

    private ClientAreaApi() {}

    public static void invalidate() { dirty = true; }

    public static void stop() {
        API.stop();
        dimension = label = null;
        connection = entity = null;
        source = null;
    }

    // 只在完整同步、个人目录写入或维度切换后取数据；标题开关不影响联动。
    public static void tick(Object handler, String id) {
        var player = MinecraftClient.getInstance().player;
        DataSource next = ClientWorldFolderManager.isLocalEditing() ? DataSource.PERSONAL : DataSource.SYNCED;
        if (connection != handler || source != next) {
            stop();
            connection = handler;
            source = next;
            API.start(next, INSTANCE);
        }
        if (entity != null && entity != player && (id.equals(dimension) || entity.getHealth() <= 0)) API.respawn(player.getUuid());
        entity = player;
        String name = ClientDimensionalNameManager.getDimensionalName(id);
        String file = ServerAreaApi.fileName(id);
        String nextColor = ClientDimensionalNameManager.getDimensionalColor(id);
        String nextSignature = ClientDimensionalNameManager.getDimensionalSignature(id);
        if (!id.equals(dimension) || !java.util.Objects.equals(name, label)
                || !java.util.Objects.equals(nextColor, color) || !java.util.Objects.equals(nextSignature, signature)) dirty = true;
        color = nextColor;
        signature = nextSignature;
        dimension = id;
        label = name;
        if (!ClientWorldFolderManager.apiReady(file)) {
            API.waiting(id);
            dirty = true;
        } else if (dirty) {
            dirty = false;
            try {
                String json = null;
                if (file != null) {
                    var path = ClientWorldFolderManager.getWorldDimensionFile(file);
                    json = next == DataSource.PERSONAL ? areahint.api.internal.AreaIds.migrate(path) : Files.readString(path);
                }
                API.publish(id, name, json, null, false, color, signature);
            } catch (IOException failure) {
                API.failed(id, failure);
                AreashintClient.LOGGER.warn("读取客户端域名快照失败: {}", id, failure);
            }
        }
        API.tick();
    }

    public Position position(UUID id) {
        var player = MinecraftClient.getInstance().player;
        if (player == null || (id != null && !id.equals(player.getUuid()))) return null;
        return new Position(player, dimension, player.getX(), player.getY(), player.getZ());
    }

    public Iterable<UUID> online() { return List.of(MinecraftClient.getInstance().player.getUuid()); }
    public void saved(String dimension, boolean sync) { throw new UnsupportedOperationException(); }
    public EditResult edit(UUID actor, AreaEdit edit) { return EditResult.of(EditStatus.DENIED); }
}