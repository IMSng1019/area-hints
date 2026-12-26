package areahint.titleeditor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import static areahint.titleeditor.TitleProjectCodec.*;

/** 普通色标沿用第 13 版。独立不透明度和分段中点仅在使用时进入第 16 版。 */
final class TitleGradientCodec {
    private TitleGradientCodec() {}

    private static int midpoint(JsonObject data) {
        return data.has("midpoint") ? integer(data, "midpoint", 1, 99) : 50;
    }

    private static void midpoint(JsonObject data, int value) {
        if (value != 50) data.addProperty("midpoint", value);
    }

    static JsonObject write(TitleGradient gradient, boolean artwork) {
        JsonObject data = new JsonObject();
        data.addProperty("curve", gradient.curve.name());
        data.addProperty("reverse", gradient.reverse);
        midpoint(data, gradient.midpoint);
        if (artwork) data.addProperty("geometry", gradient.geometry.name());
        JsonArray stops = new JsonArray();
        for (TitleGradient.Stop stop : gradient.stops) {
            JsonObject entry = new JsonObject();
            entry.addProperty("at", stop.at);
            entry.addProperty("color", TitleColor.hex(stop.argb, artwork));
            midpoint(entry, stop.midpoint);
            stops.add(entry);
        }
        data.add("stops", stops);
        if (gradient.usesOpacity()) {
            JsonObject alpha = new JsonObject();
            alpha.addProperty("start", gradient.startAlpha);
            alpha.addProperty("end", gradient.endAlpha);
            alpha.addProperty("curve", gradient.alphaCurve.name());
            midpoint(alpha, gradient.alphaMidpoint);
            JsonArray points = new JsonArray();
            for (TitleGradient.Alpha point : gradient.opacity) {
                JsonObject entry = new JsonObject();
                entry.addProperty("at", point.at);
                entry.addProperty("value", point.value);
                midpoint(entry, point.midpoint);
                points.add(entry);
            }
            alpha.add("stops", points);
            data.add("opacity", alpha);
        }
        return data;
    }

    static TitleGradient read(JsonObject data, boolean artwork) {
        TitleGradient result = new TitleGradient();
        result.curve = TitleGradient.Curve.valueOf(string(data, "curve"));
        result.reverse = flag(data, "reverse");
        result.midpoint = midpoint(data);
        if (artwork) result.geometry = TitleGradient.Geometry.valueOf(string(data, "geometry"));
        else if (data.has("geometry")) throw new IllegalArgumentException("geometry");
        int previous = 0;
        for (JsonElement value : array(data, "stops", TitleGradient.LIMIT)) {
            JsonObject row = value.getAsJsonObject();
            int at = integer(row, "at", previous + 1, TitleGradient.SCALE - 1);
            int color = TitleColor.parse(string(row, "color"), artwork);
            if (result.add(at, color) < 0) throw new IllegalArgumentException("stops");
            result.stops.get(result.stops.size() - 1).midpoint = midpoint(row);
            previous = at;
        }
        if (data.has("opacity")) {
            JsonObject alpha = data.get("opacity").getAsJsonObject();
            result.startAlpha = integer(alpha, "start", 0, 100);
            result.endAlpha = integer(alpha, "end", 0, 100);
            result.alphaCurve = TitleGradient.Curve.valueOf(string(alpha, "curve"));
            result.alphaMidpoint = midpoint(alpha);
            previous = 0;
            for (JsonElement value : array(alpha, "stops", TitleGradient.LIMIT)) {
                JsonObject row = value.getAsJsonObject();
                int at = integer(row, "at", previous + 1, TitleGradient.SCALE - 1);
                int index = result.addAlpha(at, integer(row, "value", 0, 100));
                if (index < 0) throw new IllegalArgumentException("opacity");
                result.opacity.get(index - 1).midpoint = midpoint(row);
                previous = at;
            }
            if (!result.usesOpacity()) throw new IllegalArgumentException("opacity");
        }
        if (!result.used()) throw new IllegalArgumentException("ramp");
        return result;
    }
}
