package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Layer;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import static areahint.titleeditor.TitleProjectCodec.*;

/** 只保存局部图层下标，实际文字、测量结果和自动收缩后的边界均不写入工程。 */
final class TitleBackdropCodec {
    private static final String[] SIDES = {"Left", "Top", "Right", "Bottom"};
    private TitleBackdropCodec() {}

    static JsonObject write(TitleBackdrop f, List<Layer> layers) {
        JsonObject row = new JsonObject();
        row.addProperty("nineSlice", f.nineSlice);
        row.addProperty("union", f.union);
        row.addProperty("glyphCrop", f.glyphCrop);
        row.addProperty("minHeight", f.minHeight);
        row.addProperty("maxHeight", f.maxHeight);
        for (int i = 0; i < 4; i++) {
            row.addProperty("slice" + SIDES[i], f.slice[i]);
            row.addProperty("pad" + SIDES[i], f.padding[i]);
        }
        JsonArray targets = new JsonArray();
        for (Layer target : f.targets) {
            int index = layers.indexOf(target);
            if (index < 0) continue;
            JsonObject link = new JsonObject();
            link.addProperty("layer", index);
            targets.add(link);
        }
        row.add("targets", targets);
        return row;
    }

    static TitleBackdrop read(JsonObject row, List<Layer> layers) {
        TitleBackdrop f = new TitleBackdrop();
        f.nineSlice = flag(row, "nineSlice");
        f.union = flag(row, "union");
        f.glyphCrop = flag(row, "glyphCrop");
        f.minHeight = integer(row, "minHeight", 0, 4096);
        f.maxHeight = integer(row, "maxHeight", 0, 4096);
        for (int i = 0; i < 4; i++) {
            f.slice[i] = integer(row, "slice" + SIDES[i], 0, 512);
            f.padding[i] = integer(row, "pad" + SIDES[i], 0, 1024);
        }
        for (JsonElement link : array(row, "targets", TitleProject.MAX_LAYERS)) {
            Layer target = layers.get(integer(link.getAsJsonObject(), "layer", 0, layers.size() - 1));
            if (f.targets.contains(target)) throw new IllegalArgumentException("targets");
            f.targets.add(target);
        }
        return f;
    }
}
