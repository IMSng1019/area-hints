package areahint.urban;

import areahint.Areashint;
import areahint.api.internal.ApiRuntime;
import areahint.api.v1.*;
import areahint.data.AreaData;
import net.minecraft.server.MinecraftServer;

import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

public final class AtpCitySync {
    public static final String MOD_ID = "advanced_teleport";
    private static final Pattern UUID_SUFFIX = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static Subscription subscription;

    private AtpCitySync() {}

    // ATP 在 SERVER_STARTING 打开当前世界的路网，等双方都启动完再读取正式快照。
    public static void start(MinecraftServer server) {
        stop();
        try {
            subscription = connect(ApiRuntime.SERVER, new AtpCityApi(server));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            Areashint.LOGGER.warn("无法启用 ATP 城市联动，请检查 Advanced Teleport 1.2.0 API 是否可用。", failure);
        }
    }

    public static void stop() {
        if (subscription != null) {
            subscription.close();
            subscription = null;
        }
    }

    // P 对应 ATP 的不可变 Point，直接与路网中已有顶点按值比较。
    interface Registry<P> {
        Map<String, List<P>> cities(String dimension) throws ReflectiveOperationException;
        P point(String dimension, double x, double y, double z) throws ReflectiveOperationException;
        void register(String dimension, Map<String, List<P>> updates) throws ReflectiveOperationException;
        void unregister(String id) throws ReflectiveOperationException;
    }

    static <P> Subscription connect(ServerAreas areas, Registry<P> registry) {
        Consumer<AreaSnapshot> sync = snapshot -> {
            if (snapshot.source() != DataSource.SERVER || !snapshot.dimension().supportsPolygons()) return;
            try {
                reconcile(snapshot, registry);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                Areashint.LOGGER.warn("同步 ATP 城市失败，维度 {}", snapshot.dimension().id(), failure);
            }
        };
        // 读取失败的维度没有可用快照，不能将它当成空文件清空城市。
        Runnable refresh = () -> {
            for (String id : areas.dimensions()) areas.snapshot(id).value().ifPresent(sync);
        };
        refresh.run();
        Subscription changes = areas.onSnapshotChanged(sync);
        // 正式文件内容不变时也支持用 /areahint reload 修复路网。
        Subscription reloads = areas.onReload(refresh);
        return () -> {
            changes.close();
            reloads.close();
        };
    }

    private static <P> void reconcile(AreaSnapshot snapshot, Registry<P> registry) throws ReflectiveOperationException {
        String dimension = snapshot.dimension().id();
        String prefix = Areashint.MOD_ID + ":urban/" + dimension.replace(':', '/') + "/";
        Map<String, List<P>> existing = registry.cities(dimension);
        Map<String, List<P>> updates = new LinkedHashMap<>();
        for (AreaView area : snapshot.areas()) {
            if (!AreaData.URBAN_TYPE.equals(area.type())) continue;
            String id = prefix + area.id();
            List<P> polygon = new ArrayList<>(area.vertices().size());
            // ATP 的城市只判断 X/Z，使用一级顶点，末边由 ATP 自动闭合。
            for (Vertex v : area.vertices()) polygon.add(registry.point(dimension, v.x(), 0, v.z()));
            int last = polygon.size() - 1;
            if (last > 0 && polygon.get(0).equals(polygon.get(last))) polygon.remove(last);
            if (!polygon.equals(existing.remove(id))) updates.put(id, polygon);
        }

        // 删除或恢复乡村后先释放容量，只清理当前维度中本联动生成的完整 ID。
        for (String id : existing.keySet()) {
            if (id.startsWith(prefix) && UUID_SUFFIX.matcher(id.substring(prefix.length())).matches()) {
                registry.unregister(id);
            }
        }
        if (!updates.isEmpty()) registry.register(dimension, updates);
    }
}
