package areahint.titleeditor;

import areahint.titleeditor.TitleSound.Asset;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** 本机素材分类独立于工程，移动到文件夹只改索引，不移动原件或改变其他工程的引用。 */
final class TitleAssetIndex {
    private final Path file;
    private final Map<String, String> folders = new HashMap<>();
    private final java.util.Set<String> stars = new java.util.HashSet<>();
    private boolean readOnly;

    TitleAssetIndex(Path file) {
        this.file = file;
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 2 * 1024 * 1024)
                throw new IOException("素材索引不可用");
            JsonObject json = TitleArchive.parse(Files.readAllBytes(file));
            if (json.get("version").getAsInt() != 1) throw new IOException("未知素材索引");
            for (JsonElement entry : json.getAsJsonArray("assets")) {
                JsonObject item = entry.getAsJsonObject();
                String key = item.get("id").getAsString();
                if (item.get("star").getAsBoolean()) stars.add(key);
                folders.put(key, item.get("folder").getAsString());
            }
        } catch (IOException | RuntimeException invalid) {
            // 损坏或更新版本的分类文件不能被当前客户端覆盖，仍可正常加入工程。
            readOnly = true;
            folders.clear();
            stars.clear();
        }
    }

    private String key(Asset asset) { return asset.id + "|" + asset.note + "|" + asset.pitch; }
    boolean starred(Asset asset) { return stars.contains(key(asset)); }
    String folder(Asset asset) { return folders.getOrDefault(key(asset), ""); }

    List<String> names() {
        TreeSet<String> names = new TreeSet<>(folders.values());
        names.remove("");
        return new ArrayList<>(names);
    }

    void update(Asset asset, String name, boolean star) throws IOException {
        if (readOnly) throw new IOException("素材索引为只读");
        String id = key(asset);
        Map<String, String> next = new HashMap<>(folders);
        if (name.isEmpty() && !star) next.remove(id);
        else next.put(id, name);
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonArray entries = new JsonArray();
        next.forEach((key, folder) -> {
            JsonObject item = new JsonObject();
            item.addProperty("id", key);
            item.addProperty("folder", folder);
            item.addProperty("star", key.equals(id) ? star : stars.contains(key));
            entries.add(item);
        });
        root.add("assets", entries);
        byte[] bytes = root.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 2 * 1024 * 1024) throw new IOException("素材索引过大");
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "collections-", ".tmp");
        try {
            Files.write(temp, bytes);
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
        folders.clear();
        folders.putAll(next);
        if (star) stars.add(id);
        else stars.remove(id);
    }
}
