package areahint.titleeditor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** 只向当前游戏资源管理器请求数据，工程永远不保存原版音频或资源包路径。 */
final class TitleGameAudio {
    private final TitleSound.Resources resources;
    private final Map<String, JsonObject> catalogs = new LinkedHashMap<>();

    TitleGameAudio(TitleSound.Resources resources) { this.resources = resources; }
    void clear() { catalogs.clear(); }

    private byte[] read(String namespace, String path, int limit) throws IOException {
        try (InputStream in = resources.open(namespace, path)) {
            if (in == null) return null;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int size; (size = in.read(buffer)) >= 0; ) {
                if (bytes.size() + size > limit) return null;
                bytes.write(buffer, 0, size);
            }
            return bytes.toByteArray();
        }
    }

    private JsonObject catalog(String namespace) throws IOException {
        JsonObject data = catalogs.get(namespace);
        if (data != null) return data;
        byte[] bytes = read(namespace, "sounds.json", 4 * 1024 * 1024);
        data = bytes == null ? new JsonObject()
                : new JsonParser().parse(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        if (catalogs.size() >= 8) catalogs.remove(catalogs.keySet().iterator().next());
        catalogs.put(namespace, data);
        return data;
    }

    // 多个随机变体固定取首个，波形、试听、裁切和正式播放使用相同采样。
    byte[] resolve(String id) {
        try {
            for (int depth = 0; depth < 12 && TitleSound.validEvent(id); depth++) {
                int separator = id.indexOf(':');
                JsonElement event = catalog(id.substring(0, separator)).get(id.substring(separator + 1));
                if (event == null || !event.isJsonObject()) return null;
                JsonElement sounds = event.getAsJsonObject().get("sounds");
                if (sounds == null || !sounds.isJsonArray() || sounds.getAsJsonArray().size() == 0) return null;
                JsonElement variant = sounds.getAsJsonArray().get(0);
                JsonObject details = variant.isJsonObject() ? variant.getAsJsonObject() : null;
                if (details != null && !details.has("name")) return null;
                String name = details == null ? variant.getAsString() : details.get("name").getAsString();
                id = name.contains(":") ? name : "minecraft:" + name;
                if (!TitleSound.validEvent(id)) return null;
                if (details != null && details.has("type") && "event".equals(details.get("type").getAsString())) continue;
                separator = id.indexOf(':');
                return read(id.substring(0, separator), "sounds/" + id.substring(separator + 1) + ".ogg", 16 * 1024 * 1024);
            }
        } catch (IOException | RuntimeException | LinkageError invalid) {
            // 资源包缺少声音或清单格式不可识别时，交给平台的原生声音事件接口。
        }
        return null;
    }
}
