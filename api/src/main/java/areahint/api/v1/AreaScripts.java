package areahint.api.v1;

import java.util.*;

/** 脚本入口。返回只读映射，含查询状态、统一诊断和成功时的位置数据。 */
public final class AreaScripts {
    private AreaScripts() {}

    /** 服务端按维度与坐标查询，坐标须为有限数。 */
    public static Map<String,Object> at(String dimension, double x, double y, double z) {
        return describe(AreasHintApi.server().locate(dimension, x, y, z));
    }
    /** 服务端按玩家 UUID 字符串查询，格式错误抛出 ApiArgumentException。 */
    public static Map<String,Object> player(String uuid) {
        UUID id;
        try {
            id = UUID.fromString(uuid);
        } catch (IllegalArgumentException | NullPointerException invalid) {
            throw new ApiArgumentException(ErrorCode.INVALID_PLAYER_ID, "Invalid player UUID");
        }
        return describe(AreasHintApi.server().locatePlayer(id));
    }
    /** 查询本地玩家位置，仅在客户端主线程调用。 */
    public static Map<String,Object> local() {
        return describe(AreasHintApi.client().current());
    }

    private static Map<String,Object> describe(Query<AreaLocation> query) {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("status", query.status().name());
        result.put("code", query.code());
        result.put("success", query.success());
        result.put("error", query.error().name());
        result.put("message", query.message());
        result.put("retryable", query.retryable());
        result.put("details", query.details());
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
