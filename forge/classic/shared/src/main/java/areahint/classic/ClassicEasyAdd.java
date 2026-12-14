package areahint.classic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** 五个旧版本共享快速建域的步骤、输入校验、录点高度和最终草稿。 */
public final class ClassicEasyAdd {
    public enum Step {
        NAME("name"), SURFACE("surface"), LEVEL("level"), BASE("base"), RECORD("record.panel"),
        ALTITUDE("altitude"), HEIGHTS("altitude.custom"), COLOR("color"), CUSTOM_COLOR("color.custom"), REVIEW("confirm");
        public final String key;
        Step(String key) { this.key = "commandui.easyadd." + key; }
    }

    private static Step step;
    private static boolean crosshair;
    private static final List<Integer> heights = new ArrayList<>();
    private static JsonArray recordedVertices;
    private ClassicEasyAdd() {}

    public static Step step() { return step; }
    public static boolean isCrosshair() { return crosshair; }
    public static boolean isCommand(String name) { return "easyadd".equals(ClassicCompletions.node(name)); }
    public static String hintKey() {
        return crosshair ? "crosshairadd.record.action_hint" : "commandui.easyadd.record.action_hint";
    }
    public static void reset() { crosshair = false; step = null; recordedVertices = null; heights.clear(); }

    public static void recordBlock(ClassicEditor model, double x, double y, double z) {
        if (step != Step.RECORD) return;
        model.record(Math.floor(x),Math.floor(z));
        heights.add((int) Math.floor(y));
    }

    public static String lastPoint(ClassicEditor model) {
        int count = model.draft().getAsJsonArray("vertices").size();
        if (count == 0 || heights.isEmpty()) return "";
        JsonObject last = model.draft().getAsJsonArray("vertices").get(count - 1).getAsJsonObject();
        return last.get("x").getAsInt() + ", " + heights.get(heights.size() - 1) + ", " + last.get("z").getAsInt();
    }

    /** 返回录点时恢复原始步行路线，不能把裁剪新产生的交点当成玩家录下的点。 */
    private static void restoreRecorded(ClassicEditor model) {
        if (recordedVertices != null) model.draft().add("vertices", recordedVertices);
        recordedVertices = null;
    }

    private static String resume(ClassicEditor model) {
        restoreRecorded(model);
        return show(Step.RECORD);
    }

    /** 上级在录点或核对期间被移走时，重新选上级或等级，保留原始录点及高度。 */
    public static boolean reselectMissingParent(ClassicEditor model, String key) {
        if (!"vizedit.error.parent".equals(key) || (step != Step.RECORD && step != Step.REVIEW)
                || model.draft().get("level").getAsInt() <= 1) return false;
        restoreRecorded(model);
        model.draft().add("base-name", JsonNull.INSTANCE);
        show(parents(model).isEmpty() ? Step.LEVEL : Step.BASE);
        return true;
    }

    public static String request(ClassicEditor model) { return model.request(recordedVertices); }

    public static boolean needsAdjustment(String key) {
        return key != null && (key.startsWith("easyadd.record.") || key.startsWith("vizedit.error.geometry_") || "vizedit.error.parent".equals(key)
                || "vizedit.error.conflict".equals(key));
    }

    private static String show(Step next) { step = next; return next == Step.RECORD ? "record" : "show"; }

    public static List<String> parents(ClassicEditor model) {
        int level = model.draft().get("level").getAsInt();
        List<String> names = new ArrayList<>();
        for (JsonObject area : model.areas()) {
            if (area.get("level").getAsInt() == level - 1) names.add(area.get("name").getAsString());
        }
        return names;
    }

    public static String apply(ClassicEditor model, String[] args, double playerY) {
        return apply(model, args, playerY, false);
    }

    // 向导内继续、撤回和重试都保留开启时选定的取点方式。
    public static String apply(ClassicEditor model, String[] args, double playerY, boolean useCrosshair) {
        if (args.length == 0) {
            reset();
            crosshair = useCrosshair;
            ClassicRecording.end();
            model.select(null);
            return show(Step.NAME);
        }
        String value = String.join(" ", Arrays.copyOfRange(args,1,args.length)).trim();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) value = value.substring(1,value.length()-1);
        JsonObject draft = model.draft();
        if ("cancel".equals(args[0])) { model.select(null); reset(); return "cancel"; }
        if (step == null) throw invalid("vizedit.client.invalid_session");
        switch (args[0]) {
            case "save":
                if (step != Step.REVIEW || recordedVertices == null) throw invalid("vizedit.client.invalid_fields");
                return "save";
            case "continue": return resume(model);
            case "undo":
                if (step != Step.RECORD) throw invalid("vizedit.client.invalid_fields");
                model.undo();
                if (!heights.isEmpty()) heights.remove(heights.size() - 1);
                return show(Step.RECORD);
            case "finish":
                if (step != Step.RECORD) throw invalid("vizedit.client.invalid_fields");
                JsonArray recorded = draft.getAsJsonArray("vertices");
                if (recorded.size() < 3) throw invalid("easyadd.error.record");
                try {
                    JsonArray fitted = ClassicEasyAddBoundary.fit(draft, recorded, model.areas());
                    recordedVertices = recorded;
                    draft.add("vertices", fitted);
                }
                catch (IOException e) { throw invalid(e.getMessage()); }
                return show(Step.ALTITUDE);
            case "name":
                if (!ClassicCommands.validName(value)) throw invalid("commandui.easyadd.error.name_empty");
                for (JsonObject area : model.areas())
                    if (value.equals(area.get("name").getAsString())) throw invalid("commandui.easyadd.error.name_duplicate");
                draft.addProperty("name", value);
                return show(Step.SURFACE);
            case "surface": case "surfacename":
                if (value.isEmpty()) draft.remove("surfacename");
                else draft.addProperty("surfacename", value);
                return show(Step.LEVEL);
            case "level":
                int level;
                try { level = Integer.parseInt(value); }
                catch (NumberFormatException e) { throw invalid("vizedit.error.level"); }
                if (level < 1) throw invalid("vizedit.error.level");
                draft.addProperty("level",level);
                draft.add("base-name", JsonNull.INSTANCE);
                return level == 1 ? resume(model) : show(Step.BASE);
            case "base":
                if (!parents(model).contains(value)) throw invalid("vizedit.error.parent");
                draft.addProperty("base-name",value);
                return resume(model);
            case "altitude":
                if ("custom".equals(value)) return show(Step.HEIGHTS);
                JsonObject altitude = new JsonObject();
                if (value.startsWith("custom ")) {
                    String[] heights = value.substring(7).trim().split("\\s+");
                    if (heights.length != 2) throw invalid("vizedit.error.altitude");
                    try {
                        double min = Double.parseDouble(heights[0]), max = Double.parseDouble(heights[1]);
                        if (!Double.isFinite(min) || !Double.isFinite(max) || min >= max) throw invalid("commandui.easyadd.error.altitude_order");
                        altitude.addProperty("min", min);
                        altitude.addProperty("max", max);
                    } catch (NumberFormatException e) { throw invalid("commandui.easyadd.error.number"); }
                } else if ("auto".equals(value)) {
                    int minY = heights.isEmpty() ? (int)Math.floor(playerY) : Collections.min(heights);
                    int maxY = heights.isEmpty() ? (int)Math.floor(playerY) : Collections.max(heights);
                    altitude.addProperty("min",minY - 5);
                    altitude.addProperty("max",maxY + 10);
                } else if ("unlimited".equals(value)) {
                    altitude.add("min", JsonNull.INSTANCE);
                    altitude.add("max", JsonNull.INSTANCE);
                } else throw invalid("vizedit.error.altitude");
                draft.add("altitude", altitude);
                return show(Step.COLOR);
            case "color":
                if ("custom".equals(value)) return show(Step.CUSTOM_COLOR);
                String color = value.toUpperCase(Locale.ROOT);
                if (color.matches("[A-F0-9]{6}")) color = "#" + color;
                if (!color.matches("#[A-F0-9]{6}|FLASH_(BW|RAINBOW)_(ALL|CHAR)")) throw invalid("commandui.easyadd.error.color");
                draft.addProperty("color", color);
                return show(Step.REVIEW);
            default: throw invalid("vizedit.error.invalid");
        }
    }

    private static IllegalArgumentException invalid(String key) { return new IllegalArgumentException(key); }

    /** 核对页展示与服务端将重算的数据一致的二级顶点。 */
    public static List<String> summary(ClassicEditor model) {
        JsonObject draft = model.draft();
        List<String> lines = new ArrayList<>();
        for (String key : Arrays.asList("name","surfacename","level","base-name","color","altitude","vertices")) {
            JsonElement value = draft.get(key);
            lines.add(key + ": " + (value == null || value.isJsonNull() ? "null" : value.isJsonPrimitive() ? value.getAsString() : value.toString()));
        }
        if (draft.getAsJsonArray("vertices").size() >= 3)
            lines.add("second-vertices: " + new ClassicArea(draft).bounds());
        return lines;
    }
}
