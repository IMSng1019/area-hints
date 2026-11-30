package areahint.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.LinkedHashSet;
import java.util.Set;

/** 1.16.5 自带 Gson 2.8.0，只通过公开接口复制编辑器的草稿与审批快照。 */
public final class LegacyJson {
    private LegacyJson() {}

    public static JsonObject copy(JsonObject value) {
        JsonObject result = new JsonObject();
        value.entrySet().forEach(entry -> result.add(entry.getKey(), copy(entry.getValue())));
        return result;
    }

    public static JsonArray copy(JsonArray value) {
        JsonArray result = new JsonArray();
        value.forEach(element -> result.add(copy(element)));
        return result;
    }

    public static JsonElement copy(JsonElement value) {
        if (value.isJsonArray()) return copy(value.getAsJsonArray());
        if (value.isJsonObject()) return copy(value.getAsJsonObject());
        // JsonNull 与 JsonPrimitive 都是不可变值，复制容器时可安全共用。
        return value;
    }

    public static Set<String> keys(JsonObject value) {
        Set<String> keys = new LinkedHashSet<>();
        value.entrySet().forEach(entry -> keys.add(entry.getKey()));
        return keys;
    }
}
