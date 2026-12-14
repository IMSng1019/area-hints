package areahint.api.v1;

import java.util.*;

// 脚本引擎只需加载这一个公开类，返回标准集合，避免反射访问内部实现类。
public final class AreaScripts {
    private AreaScripts() {}

    public static Map<String,Object> at(String dimension, double x, double y, double z) {
        return describe(AreasHintApi.server().locate(dimension, x, y, z));
    }
    public static Map<String,Object> player(String uuid) {
        return describe(AreasHintApi.server().locatePlayer(UUID.fromString(uuid)));
    }
    public static Map<String,Object> local() {
        return describe(AreasHintApi.client().current());
    }

    private static Map<String,Object> describe(Query<AreaLocation> query) {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("status", query.status().name());
        query.value().ifPresent(location -> {
            result.put("dimension", location.dimension().id());
            result.put("displayName", location.displayName());
            result.put("source", location.source().name());
            List<String> path = new ArrayList<>();
            for (AreaView area : location.path()) path.add(area.name());
            result.put("path", Collections.unmodifiableList(path));
            location.leaf().ifPresent(area -> {
                result.put("id", area.id().toString());
                result.put("name", area.name());
                result.put("level", area.level());
                result.put("color", area.color());
                result.put("signatures", area.signatures());
            });
        });
        return Collections.unmodifiableMap(result);
    }
}
