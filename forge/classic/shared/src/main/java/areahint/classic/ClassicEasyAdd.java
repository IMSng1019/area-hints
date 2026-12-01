package areahint.classic;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.util.Arrays;

/** EasyAdd 与 addarea 使用同一套草稿，聊天子命令和图形控件可交替操作。 */
public final class ClassicEasyAdd {
    private static int minY, maxY;
    private static boolean hasHeight;
    private ClassicEasyAdd() {}
    public static void reset() { hasHeight = false; }
    public static void recordHeight(double y) {
        int block = (int)Math.floor(y);
        minY = hasHeight ? Math.min(minY,block) : block;
        maxY = hasHeight ? Math.max(maxY,block) : block;
        hasHeight = true;
    }
    public static String apply(ClassicEditor model, String[] args, double playerY) {
        if (args.length == 0) { reset(); model.select(null); return "properties"; }
        String value = String.join(" ", Arrays.copyOfRange(args,1,args.length)).trim();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) value = value.substring(1,value.length()-1);
        JsonObject draft = model.draft();
        switch (args[0]) {
            case "cancel": model.select(null); reset(); return "cancel";
            case "save": return "save";
            case "continue": return "record";
            case "finish": return "properties";
            case "name": case "color":
                draft.addProperty(args[0], value); return "properties";
            case "base":
                draft.addProperty("base-name",value); return "properties";
            case "level":
                try {
                    int level = Integer.parseInt(value);
                    if (level < 1) throw new NumberFormatException();
                    draft.addProperty("level",level);
                    if (level == 1) draft.add("base-name",JsonNull.INSTANCE);
                } catch (NumberFormatException invalid) { throw new IllegalArgumentException("vizedit.error.level"); }
                return "properties";
            case "altitude":
                if ("auto".equals(value)) {
                    if (!hasHeight) recordHeight(playerY);
                    JsonObject altitude = new JsonObject();
                    altitude.addProperty("min",minY-5);
                    altitude.addProperty("max",maxY+10);
                    draft.add("altitude",altitude);
                } else if ("unlimited".equals(value)) draft.remove("altitude");
                else if (!"custom".equals(value)) throw new IllegalArgumentException("vizedit.error.altitude");
                return "properties";
            default: throw new IllegalArgumentException("vizedit.error.invalid");
        }
    }
}
