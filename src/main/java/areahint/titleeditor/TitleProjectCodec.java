package areahint.titleeditor;

import areahint.titleeditor.TitleProject.*;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/** 显式读写工程字段，旧版 Gson 也能解析。不把试播状态或任何世界数据放入配置。 */
final class TitleProjectCodec {
    private TitleProjectCodec() {}

    private static JsonObject timing(TitleTiming value) {
        JsonObject phases = new JsonObject();
        phases.addProperty("enterMs", value.enterMs());
        phases.addProperty("holdMs", value.holdMs());
        phases.addProperty("exitMs", value.exitMs());
        return phases;
    }

    static JsonObject write(TitleProject p) {
        JsonObject out = new JsonObject();
        // 只改三段时长时继续写入 S1 格式。
        if (!p.advanced()) {
            out.addProperty("version", 1);
            out.add("timing", timing(p.timing()));
            return out;
        }
        out.addProperty("version", 2);
        out.addProperty("legacyLayout", p.legacyLayout);
        out.addProperty("mode", p.mode.name());
        out.addProperty("overlapMs", p.overlapMs);
        out.addProperty("limit", p.limit);
        out.addProperty("gap", p.gap);
        out.addProperty("columns", p.columns);
        JsonArray styles = new JsonArray();
        for (Style style : p.styles) {
            JsonObject item = new JsonObject();
            item.add("timing", timing(style.timing));
            JsonArray layers = new JsonArray();
            for (Layer layer : style.layers) {
                JsonObject row = new JsonObject();
                row.addProperty("source", layer.source.name());
                row.addProperty("n", layer.n);
                row.addProperty("x", layer.x);
                row.addProperty("y", layer.y);
                row.addProperty("real", layer.real);
                row.addProperty("decoration", layer.decoration);
                row.addProperty("scale", layer.scale);
                if (layer.color != null) row.addProperty("color", layer.color);
                row.addProperty("text", layer.text);
                row.addProperty("motion", layer.motion.name());
                layers.add(row);
            }
            item.add("layers", layers);
            styles.add(item);
        }
        out.add("styles", styles);
        JsonArray rules = new JsonArray();
        for (Rule rule : p.rules) {
            JsonObject row = new JsonObject();
            row.addProperty("level", rule.level);
            row.addProperty("style", rule.style);
            row.addProperty("visit", rule.visit.name());
            row.addProperty("subtitle", rule.subtitle.name());
            row.addProperty("surface", rule.surface.name());
            rules.add(row);
        }
        out.add("rules", rules);
        return out;
    }

    static TitleProject read(JsonElement raw) {
        if (raw == null || !raw.isJsonObject()) return null;
        JsonObject data = raw.getAsJsonObject();
        try {
            if (integer(data, "version", 1, 2) == 1) return new TitleProject(readTiming(data));
            TitleProject p = new TitleProject(TitleTiming.DEFAULT);
            p.legacyLayout = flag(data, "legacyLayout");
            p.mode = Mode.valueOf(string(data, "mode"));
            p.overlapMs = integer(data, "overlapMs", 0, 10000);
            p.limit = integer(data, "limit", 1, 12);
            p.gap = integer(data, "gap", 0, 100);
            p.columns = flag(data, "columns");
            p.styles.clear();
            for (JsonElement value : array(data, "styles", TitleProject.MAX_STYLES)) {
                JsonObject item = value.getAsJsonObject();
                Style style = new Style();
                style.timing = readTiming(item);
                style.layers.clear();
                for (JsonElement row : array(item, "layers", TitleProject.MAX_LAYERS)) {
                    style.layers.add(readLayer(row.getAsJsonObject()));
                }
                p.styles.add(style);
            }
            if (p.styles.isEmpty()) return null;
            for (JsonElement value : array(data, "rules", TitleProject.MAX_RULES)) {
                JsonObject row = value.getAsJsonObject();
                Rule rule = new Rule();
                rule.level = integer(row, "level", -1, Integer.MAX_VALUE);
                rule.style = integer(row, "style", 0, p.styles.size() - 1);
                rule.visit = Visit.valueOf(string(row, "visit"));
                rule.subtitle = Filter.valueOf(string(row, "subtitle"));
                rule.surface = Filter.valueOf(string(row, "surface"));
                p.rules.add(rule);
            }
            return p;
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            // ConfigData 仍持有未识别原文，禁止用半份工程覆盖。
            return null;
        }
    }

    private static Layer readLayer(JsonObject row) {
        Layer layer = new Layer(Source.valueOf(string(row, "source")));
        layer.n = integer(row, "n", 1, Integer.MAX_VALUE);
        layer.x = integer(row, "x", -4096, 4096);
        layer.y = integer(row, "y", -4096, 4096);
        layer.real = flag(row, "real");
        layer.decoration = flag(row, "decoration");
        layer.scale = number(row, "scale").getAsFloat();
        if (!(layer.scale >= 0.1f && layer.scale <= 10f)) throw new IllegalArgumentException("scale");
        if (row.has("color")) {
            layer.color = string(row, "color");
            if (!layer.color.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("color");
        }
        layer.text = string(row, "text");
        if (layer.text.codePointCount(0, layer.text.length()) > 128) throw new IllegalArgumentException("text");
        layer.motion = Motion.valueOf(string(row, "motion"));
        return layer;
    }

    private static TitleTiming readTiming(JsonObject data) {
        JsonElement value = data.get("timing");
        if (value == null) throw new IllegalArgumentException("timing");
        JsonObject t = value.getAsJsonObject();
        int max = (int) TitleTiming.MAX_PHASE_MS;
        return new TitleTiming(integer(t, "enterMs", 0, max), integer(t, "holdMs", 0, max), integer(t, "exitMs", 0, max));
    }

    private static JsonArray array(JsonObject data, String key, int max) {
        JsonElement e = data.get(key);
        if (e == null || !e.isJsonArray() || e.getAsJsonArray().size() > max) throw new IllegalArgumentException(key);
        return e.getAsJsonArray();
    }

    private static JsonPrimitive primitive(JsonObject data, String key) {
        JsonElement e = data.get(key);
        if (e == null || !e.isJsonPrimitive()) throw new IllegalArgumentException(key);
        return e.getAsJsonPrimitive();
    }

    private static boolean flag(JsonObject data, String key) {
        JsonPrimitive value = primitive(data, key);
        if (!value.isBoolean()) throw new IllegalArgumentException(key);
        return value.getAsBoolean();
    }

    private static String string(JsonObject data, String key) {
        JsonPrimitive value = primitive(data, key);
        if (!value.isString()) throw new IllegalArgumentException(key);
        return value.getAsString();
    }

    private static JsonPrimitive number(JsonObject data, String key) {
        JsonPrimitive value = primitive(data, key);
        if (!value.isNumber()) throw new IllegalArgumentException(key);
        return value;
    }

    private static int integer(JsonObject data, String key, int min, int max) {
        int value = Integer.parseInt(number(data, key).getAsString());
        if (value < min || value > max) throw new IllegalArgumentException(key);
        return value;
    }
}
