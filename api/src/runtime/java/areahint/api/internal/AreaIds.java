package areahint.api.internal;

import areahint.api.v1.ApiArgumentException;
import areahint.api.v1.ErrorCode;
import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

// 只迁移正式文件。旧版服务器同步来的无 ID 数据在客户端只使用临时身份。
public final class AreaIds {
    private AreaIds() {}

    static UUID read(JsonObject row) {
        JsonElement field = row.get("id");
        if (field == null || field.isJsonNull()) return null;
        if (field.isJsonPrimitive() && field.getAsJsonPrimitive().isString()) {
            String value = field.getAsString();
            try {
                UUID id = UUID.fromString(value);
                if (id.toString().equalsIgnoreCase(value)) return id;
            } catch (IllegalArgumentException invalid) {
                // 格式不正确和非标准的 UUID 都归入同一个诊断编号。
            }
        }
        throw new ApiArgumentException(ErrorCode.INVALID_AREA_ID, "Invalid area UUID");
    }

    public static boolean ensure(JsonArray records) {
        Set<UUID> seen = new HashSet<>();
        boolean changed = false;
        for (JsonElement element : records) {
            JsonObject row = element.getAsJsonObject();
            UUID id = read(row);
            if (id == null) {
                id = UUID.randomUUID();
                row.addProperty("id", id.toString());
                changed = true;
            }
            if (!seen.add(id)) throw new ApiArgumentException(ErrorCode.DUPLICATE_AREA_ID, "Duplicate area UUID: " + id);
        }
        return changed;
    }

    public static String migrate(Path file) throws IOException {
        byte[] original = Files.readAllBytes(file);
        String text = new String(original, StandardCharsets.UTF_8);
        try {
            JsonArray rows = new JsonParser().parse(text).getAsJsonArray();
            if (!ensure(rows)) return text;
            // 先校验整个数组，拒绝使用已损坏的域名文档覆盖原件。
            int index = 0;
            for (JsonElement row : rows) new View("", index++, row.getAsJsonObject());
            String next = rows.toString();
            Path backup = file.resolveSibling(file.getFileName() + ".pre-api-id.bak");
            if (Files.notExists(backup)) Files.write(backup, original, StandardOpenOption.CREATE_NEW);
            replace(file, original, next);
            return next;
        } catch (RuntimeException invalid) {
            throw new IOException("域名 ID 或原始记录无效，保留原件 " + file, invalid);
        }
    }

    // 临时文件和正式文件在同一目录，替换前再次检查管理员是否已修改原文。
    static void replace(Path file, byte[] original, String next) throws IOException {
        Path tmp = Files.createTempFile(file.toAbsolutePath().getParent(), "area-api-", ".tmp");
        try {
            Files.write(tmp, next.getBytes(StandardCharsets.UTF_8));
            if (!Arrays.equals(original, Files.readAllBytes(file))) throw new IOException("域名文件已改变");
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
