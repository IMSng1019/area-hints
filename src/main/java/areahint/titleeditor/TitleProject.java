package areahint.titleeditor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** 当前工程仅保存超出旧选项的部分，公共字号、标题样式、字体和提示音仍绑定本机配置。 */
public final class TitleProject {
    private static final int VERSION = 1;
    private final TitleTiming timing;

    public TitleProject(TitleTiming timing) {
        this.timing = java.util.Objects.requireNonNull(timing);
    }

    public TitleTiming timing() { return timing; }

    public JsonObject toJson() {
        JsonObject phases = new JsonObject();
        phases.addProperty("enterMs", timing.enterMs());
        phases.addProperty("holdMs", timing.holdMs());
        phases.addProperty("exitMs", timing.exitMs());
        JsonObject project = new JsonObject();
        project.addProperty("version", VERSION);
        project.add("timing", phases);
        return project;
    }

    // 损坏或高版本工程不应连带重置旧配置，未识别的原文仍由 ConfigData 保存。
    public static TitleProject read(JsonElement raw) {
        if (raw == null || !raw.isJsonObject()) return null;
        JsonObject project = raw.getAsJsonObject();
        try {
            if (integer(project, "version") != VERSION) return null;
            JsonElement timing = project.get("timing");
            if (timing == null || !timing.isJsonObject()) return null;
            JsonObject phases = timing.getAsJsonObject();
            return new TitleProject(new TitleTiming(integer(phases, "enterMs"),
                    integer(phases, "holdMs"), integer(phases, "exitMs")));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static long integer(JsonObject object, String key) {
        JsonElement entry = object.get(key);
        if (entry == null || !entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(key);
        }
        return Long.parseLong(entry.getAsString());
    }
}
