package areahint.classic;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** 图形命令进入实地录点后保留本次点列，切换命令、世界或完成提交时清除。 */
public final class ClassicRecording {
    private static String operation;
    private static JsonObject overlay = empty();
    private ClassicRecording() {}
    private static JsonObject empty() {
        JsonObject draft = new JsonObject();
        draft.add("vertices",new JsonArray());
        draft.addProperty("color","#FFCF55");
        return draft;
    }
    public static void begin(String command) {
        if (!command.equals(operation)) overlay = empty();
        operation = command;
    }
    public static void end() { operation = null; overlay = empty(); }
    public static String operation() { return operation; }
    public static JsonObject overlay() { return overlay; }
    public static void point(double x,double z) {
        if (operation != null && overlay.getAsJsonArray("vertices").size() < 8192)
            ClassicEditor.appendVertex(overlay.getAsJsonArray("vertices"),x,z);
    }
}
