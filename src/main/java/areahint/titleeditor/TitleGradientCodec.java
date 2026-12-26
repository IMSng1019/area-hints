package areahint.titleeditor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import static areahint.titleeditor.TitleProjectCodec.*;

/** 第 13 版渐变。画稿保留独立透明度，文字沿用图层透明度与不透明度通道。 */
final class TitleGradientCodec {
    private TitleGradientCodec() {}

    static JsonObject write(TitleGradient gradient, boolean artwork) {
        JsonObject data = new JsonObject();
        data.addProperty("curve", gradient.curve.name());
        data.addProperty("reverse", gradient.reverse);
        if (artwork) data.addProperty("geometry", gradient.geometry.name());
        JsonArray stops = new JsonArray();
        for (TitleGradient.Stop stop : gradient.stops) {
            JsonObject entry = new JsonObject();
            entry.addProperty("at", stop.at);
            entry.addProperty("color", TitleColor.hex(stop.argb, artwork));
            stops.add(entry);
        }
        data.add("stops", stops);
        return data;
    }

    static TitleGradient read(JsonObject data, boolean artwork) {
        TitleGradient result = new TitleGradient();
        result.curve = TitleGradient.Curve.valueOf(string(data, "curve"));
        result.reverse = flag(data, "reverse");
        if (artwork) result.geometry = TitleGradient.Geometry.valueOf(string(data, "geometry"));
        else if (data.has("geometry")) throw new IllegalArgumentException("geometry");
        int previous = 0;
        for (JsonElement value : array(data, "stops", TitleGradient.LIMIT)) {
            JsonObject row = value.getAsJsonObject();
            int at = integer(row, "at", previous + 1, TitleGradient.SCALE - 1);
            int color = TitleColor.parse(string(row, "color"), artwork);
            if (result.add(at, color) < 0) throw new IllegalArgumentException("stops");
            previous = at;
        }
        if (!result.used()) throw new IllegalArgumentException("ramp");
        return result;
    }
}
