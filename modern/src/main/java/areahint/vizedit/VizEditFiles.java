package areahint.vizedit;

import areahint.network.Packets;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;

// 服务端与个人编辑共用维度映射和原始 JSON 读取，保留未知字段并拒绝覆盖损坏文件。
final class VizEditFiles {
    private VizEditFiles() { }

    static String dimensionType(String dimension) {
        if (dimension == null || !dimension.startsWith("minecraft:")) throw VizEditChangeService.error("dimension");
        String type = Packets.convertDimensionPathToType(dimension.substring("minecraft:".length()));
        if (type == null) throw VizEditChangeService.error("dimension");
        return type;
    }

    static JsonArray readAreas(Path file) throws IOException {
        if (Files.notExists(file)) return new JsonArray();
        try {
            JsonElement document = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (!document.isJsonArray()) throw VizEditChangeService.error("invalid");
            VizEditChangeService.index(document.getAsJsonArray());
            return document.getAsJsonArray();
        } catch (JsonParseException exception) {
            throw new IOException("域名文件 JSON 无效", exception);
        }
    }

    static JsonObject readDescriptions(Path folder) throws IOException {
        JsonObject descriptions = new JsonObject();
        if (Files.notExists(folder)) return descriptions;
        int size = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.json")) {
            for (Path path : files) {
                if (!Files.isRegularFile(path)) continue;
                if (Files.size(path) > VizEditNetworking.MAX_MESSAGE_LENGTH * 4L) throw VizEditChangeService.error("size");
                String raw = Files.readString(path, StandardCharsets.UTF_8);
                size += raw.length();
                if (size > VizEditNetworking.MAX_MESSAGE_LENGTH) throw VizEditChangeService.error("size");
                try {
                    JsonElement document = JsonParser.parseString(raw);
                    if (!document.isJsonObject()) throw new JsonParseException("Description must be an object");
                    descriptions.add(path.getFileName().toString(), document);
                } catch (JsonParseException exception) {
                    throw new IOException("域名描述文件 JSON 无效", exception);
                }
            }
        }
        return descriptions;
    }
}
