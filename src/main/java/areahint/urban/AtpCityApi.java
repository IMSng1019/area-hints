package areahint.urban;

import areahint.Areashint;
import net.minecraft.server.MinecraftServer;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 仅在安装 ATP 时绑定其公开 API，其他加载器和独立构建无需引入 ATP 的游戏依赖。
final class AtpCityApi implements AtpCitySync.Registry<Object> {
    private final MinecraftServer server;
    private final Constructor<?> point, city, batch;
    private final Method snapshot, cities, id, dimension, vertices;
    private final Method registerCity, registerBatch, unregister, accepted, format;

    AtpCityApi(MinecraftServer server) throws ReflectiveOperationException {
        this.server = server;
        Class<?> api = Class.forName("advanced_teleport.api.AdvancedTeleportApi");
        Class<?> cityType = Class.forName("advanced_teleport.graph.GraphData$City");
        Class<?> batchType = Class.forName("advanced_teleport.api.RegistrationBatch");
        point = Class.forName("advanced_teleport.graph.GraphData$Point")
                .getConstructor(String.class, double.class, double.class, double.class);
        city = cityType.getConstructor(String.class, String.class, List.class, boolean.class);
        batch = batchType.getConstructor(List.class, List.class, List.class, List.class);
        snapshot = api.getMethod("snapshot", MinecraftServer.class);
        cities = snapshot.getReturnType().getMethod("cities");
        id = cityType.getMethod("id");
        dimension = cityType.getMethod("dimension");
        vertices = cityType.getMethod("vertices");
        registerCity = api.getMethod("tryRegisterCity", MinecraftServer.class, String.class, String.class, List.class);
        registerBatch = api.getMethod("tryRegisterBatch", MinecraftServer.class, batchType);
        unregister = api.getMethod("tryUnregister", MinecraftServer.class, String.class, String.class);
        accepted = registerCity.getReturnType().getMethod("accepted");
        format = registerCity.getReturnType().getMethod("format");
    }

    @Override public Map<String, List<Object>> cities(String world) throws ReflectiveOperationException {
        Map<String, List<Object>> result = new HashMap<>();
        for (Object entry : (List<?>) cities.invoke(snapshot.invoke(null, server))) {
            if (world.equals(dimension.invoke(entry))) {
                result.put((String) id.invoke(entry), List.copyOf((List<?>) vertices.invoke(entry)));
            }
        }
        return result;
    }

    @Override public Object point(String world, double x, double y, double z) throws ReflectiveOperationException {
        return point.newInstance(world, x, y, z);
    }

    @Override public void register(String world, Map<String, List<Object>> updates) throws ReflectiveOperationException {
        if (updates.size() == 1) {
            var entry = updates.entrySet().iterator().next();
            check(entry.getKey(), registerCity.invoke(null, server, entry.getKey(), world, entry.getValue()));
            return;
        }

        // 启动和批量编辑时只提交一次路网变更，单个自交或退化多边形不阻塞其他城市。
        List<Object> valid = new ArrayList<>();
        for (var entry : updates.entrySet()) {
            try {
                valid.add(city.newInstance(entry.getKey(), world, entry.getValue(), true));
            } catch (InvocationTargetException failure) {
                if (!(failure.getCause() instanceof IllegalArgumentException)) throw failure;
                Areashint.LOGGER.warn("ATP 拒绝城市 {} 的边界，{}", entry.getKey(), failure.getCause().getMessage());
            }
        }
        if (!valid.isEmpty()) {
            Object changes = batch.newInstance(valid, List.of(), List.of(), List.of());
            check(world, registerBatch.invoke(null, server, changes));
        }
    }

    @Override public void unregister(String cityId) throws ReflectiveOperationException {
        check(cityId, unregister.invoke(null, server, "city", cityId));
    }

    private void check(String target, Object result) throws ReflectiveOperationException {
        if (!Boolean.TRUE.equals(accepted.invoke(result))) {
            Areashint.LOGGER.warn("ATP 城市同步未生效，{} {}", target, format.invoke(result));
        }
    }
}
