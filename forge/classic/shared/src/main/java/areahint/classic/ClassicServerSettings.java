package areahint.classic;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** 五个版本共用主版的全局服务端配置，未知字段在升级和回写时保留。 */
public final class ClassicServerSettings {
    private static volatile JsonObject current = defaults("survival");
    private ClassicServerSettings() {}

    private static JsonObject defaults(String mode) {
        JsonObject result = new JsonObject();
        result.addProperty("submit_approval", true);
        result.addProperty("submit_urban_area", false);
        result.addProperty("force_use_areahint", false);
        result.addProperty("default_gamemode", validMode(mode) ? mode : "survival");
        result.addProperty("PreventMobSpawning", -1);
        return result;
    }

    private static boolean validMode(String mode) {
        return "survival".equals(mode) || "creative".equals(mode) || "adventure".equals(mode) || "spectator".equals(mode);
    }

    private static boolean validSetting(String key, JsonElement value) {
        if (value == null || !value.isJsonPrimitive()) return false;
        if ("default_gamemode".equals(key)) {
            return value.getAsJsonPrimitive().isString() && validMode(value.getAsString());
        }
        if ("PreventMobSpawning".equals(key)) {
            if (!value.getAsJsonPrimitive().isNumber()) return false;
            try {
                // 0.5 代表维度域名，其余启用值须为可表示的正整数等级。
                BigDecimal number = value.getAsBigDecimal();
                if (number.compareTo(BigDecimal.valueOf(0.5)) == 0) return true;
                int level = number.intValueExact();
                return level == -1 || level >= 1;
            } catch (NumberFormatException | ArithmeticException invalid) {
                return false;
            }
        }
        return value.getAsJsonPrimitive().isBoolean();
    }

    public static void load(File configDir, String defaultMode) throws IOException {
        Path directory = configDir.toPath().toAbsolutePath().getParent().resolve("areas-hint");
        Files.createDirectories(directory);
        Path file = directory.resolve("server-config.json");
        JsonObject loaded = new JsonObject();
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                loaded = new JsonParser().parse(reader).getAsJsonObject();
            } catch (RuntimeException malformed) {
                Files.copy(file, Files.createTempFile(directory, "server-config.invalid-", ".json.bak"), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        JsonObject known = defaults(defaultMode);
        boolean changed = false;
        for (java.util.Map.Entry<String,JsonElement> entry : known.entrySet()) {
            String key = entry.getKey();
            JsonElement value = loaded.get(key);
            if (validSetting(key, value)) entry.setValue(value);
            else {
                loaded.add(key, entry.getValue());
                changed = true;
            }
        }
        current = known;
        if (changed) {
            Path temp = Files.createTempFile(directory,"server-config-", ".tmp");
            try {
                Files.write(temp,new GsonBuilder().setPrettyPrinting().create().toJson(loaded).getBytes(StandardCharsets.UTF_8));
                try {
                    Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);
                }
            } finally { Files.deleteIfExists(temp); }
        }
    }

    public static boolean isSubmitApproval() { return current.get("submit_approval").getAsBoolean(); }
    public static boolean isSubmitUrbanArea() { return current.get("submit_urban_area").getAsBoolean(); }
    public static boolean isForceUseAreahint() { return current.get("force_use_areahint").getAsBoolean(); }
    public static double getPreventMobSpawning() { return current.get("PreventMobSpawning").getAsDouble(); }
    public static String getDefaultGamemode() { return current.get("default_gamemode").getAsString(); }
    public static JsonObject toJson() { return new JsonParser().parse(current.toString()).getAsJsonObject(); }
}
