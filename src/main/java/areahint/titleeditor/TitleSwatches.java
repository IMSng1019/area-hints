package areahint.titleeditor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** 只有主动收藏的色号保存到本机，不把最近取色、参考图或其他工程信息写入文件。 */
final class TitleSwatches {
    static final int LIMIT = 64;
    private final Path file;
    private boolean readOnly;
    private List<Integer> values = new ArrayList<>();

    TitleSwatches(Path directory) {
        file = directory == null ? null : directory.resolve("title-swatches.json");
        if (file == null || Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 8192) throw new IOException();
            JsonObject data = TitleArchive.parse(Files.readAllBytes(file));
            TitleProjectCodec.integer(data, "version", 1, 1);
            for (JsonElement item : data.getAsJsonArray("colors")) {
                if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString() || values.size() == LIMIT)
                    throw new IOException();
                int argb = TitleColor.parse(item.getAsString(), true);
                if (values.contains(argb)) throw new IOException();
                values.add(argb);
            }
        } catch (IOException | RuntimeException invalid) {
            values.clear();
            readOnly = true;
        }
    }

    List<Integer> values() { return values; }

    void toggle(int color) throws IOException {
        if (readOnly) throw new IOException("无法读取原色板");
        List<Integer> next = new ArrayList<>(values);
        if (!next.remove(Integer.valueOf(color))) {
            if (next.size() == LIMIT) throw new IOException("收藏色已满");
            next.add(0, color);
        }
        if (file != null) {
            JsonObject doc = new JsonObject();
            doc.addProperty("version", 1);
            JsonArray entries = new JsonArray();
            // 经典 Forge 的 Gson 只接收 JsonElement，统一显式包装色号。
            for (int value : next) entries.add(new JsonPrimitive(TitleColor.hex(value, true)));
            doc.add("colors", entries);
            write(file, doc);
        }
        values = next;
    }

    // 单色和渐变分别存档，只有新文件成功落盘后才改变收藏列表。
    static void write(Path file, JsonObject data) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "swatches-", ".tmp");
        try {
            Files.write(temp, data.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }
}
