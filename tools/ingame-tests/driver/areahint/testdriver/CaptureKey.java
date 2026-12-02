package areahint.testdriver;

import com.google.gson.JsonObject;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** 测试借用已打开界面的输入与确认回调，读取结果仍由正式模组的配置、存档和界面负责。 */
public final class CaptureKey {
    private CaptureKey() {}

    public static Object press(Object minecraft, JsonObject request) throws Exception {
        String key = request.get("name").getAsString();
        if (!"v".equals(key) && !"b".equals(key) && !"x".equals(key)) {
            throw new IllegalArgumentException("试验录键使用 V、B 和默认 X");
        }
        int glfw = Character.toUpperCase(key.charAt(0));
        Class<?> managerClass;
        try {
            managerClass = Reflect.type("areahint.replacebutton.ReplaceButtonManager");
        } catch (ClassNotFoundException classic) {
            return classicKey(minecraft, key, glfw);
        }
        Object manager = Reflect.get(managerClass, "getInstance");
        if (!"WAITING_FOR_KEY".equals(String.valueOf(Reflect.get(manager, "getCurrentState")))) {
            throw new IllegalStateException("客户端尚未进入按键捕获状态");
        }
        int physicalKey = glfw;
        try {
            physicalKey = ((Number)Reflect.field(Reflect.type("com.mojang.blaze3d.platform.InputConstants"),
                    "KEY_" + key.toUpperCase(java.util.Locale.ROOT))).intValue();
        } catch (ClassNotFoundException | NoSuchFieldException older) { /* 早期 GLFW 客户端沿用字母键码。 */ }
        // SDL 收到物理扫描码；产品确认后将其转换成历史配置编号，二者要分别核验。
        Reflect.call(manager, new String[]{"handleKeyPress"}, physicalKey, key.toUpperCase(java.util.Locale.ROOT));
        if (!"CONFIRMING".equals(String.valueOf(Reflect.get(manager, "getCurrentState")))) {
            throw new IllegalStateException("更换按键没有进入待确认状态");
        }
        return glfw;
    }

    private static Object classicKey(Object minecraft, String key, int glfw) throws Exception {
        Object screen = screen(minecraft);
        if (screen == null) throw new IllegalStateException("游戏控制设置尚未打开");
        Object binding = Reflect.field(Reflect.type("areahint.classic.LegacyClientEvents",
                "areahint.classic.fml.ClientEditor"), "RECORD");
        // 点击记录键那一行后，原版控制界面使用唯一的 KeyBinding 字段保存正在修改的键。
        Field selected = null;
        for (Field field : screen.getClass().getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && field.getType().equals(binding.getClass())) selected = field;
        }
        if (selected == null) throw new IllegalStateException("当前界面没有可编辑的按键 " + screen.getClass().getName());
        selected.setAccessible(true);
        selected.set(screen, binding);
        try {
            Reflect.call(screen, new String[]{"keyPressed", "func_231046_a_"}, glfw, 0, 0);
            return glfw;
        } catch (NoSuchMethodException preGlfw) {
            int scanCode = "v".equals(key) ? 47 : ("x".equals(key) ? 45 : 48);
            Reflect.call(screen, new String[]{"keyTyped", "func_73869_a"}, key.charAt(0), scanCode);
            return scanCode;
        }
    }

    private static Object screen(Object minecraft) throws Exception {
        return Reflect.field(minecraft, "currentScreen", "screen", "field_71462_r", "field_1755", "f_91080_");
    }

    public static Object book(Object minecraft, JsonObject request) throws Exception {
        Object editor = screen(minecraft);
        if (editor == null || !editor.getClass().getName().equals("areahint.description.DescriptionBookEditScreen")) {
            throw new IllegalStateException("尚未打开域名描述书本编辑器");
        }
        Reflect.call(editor, new String[]{"setCurrentPageContent"}, request.get("text").getAsString());
        Reflect.get(editor, "submit");
        return true;
    }

    public static Object approval(Object minecraft, JsonObject request) throws Exception {
        Class<?> manager = Reflect.type("areahint.approval.ApprovalClientManager");
        String action = request.get("action").getAsString();
        if ("list".equals(action)) {
            Reflect.call(manager, new String[]{"openList"}, screen(minecraft));
            return true;
        }
        String id = request.get("requestId").getAsString();
        if ("open".equals(action)) {
            if (Reflect.call(manager, new String[]{"find"}, id) == null) return false;
            Reflect.call(manager, new String[]{"openRequest"}, id, screen(minecraft));
            return Reflect.get(manager, "getSession") != null;
        }
        Object session = Reflect.get(manager, "getSession");
        if (session == null) throw new IllegalStateException("没有选定审批记录");
        Object row = Reflect.field(session, "request");
        if (!id.equals(Reflect.field(row, "id")) ||
                request.get("revision").getAsInt() != ((Number)Reflect.field(row, "revision")).intValue()) {
            throw new IllegalStateException("当前审批面板的记录或版本已改变");
        }
        Reflect.set(session, request.get("comment").getAsString(), "comment");
        if ("resubmit".equals(action)) {
            Reflect.get(manager, "resubmit");
        } else {
            String result;
            if ("approve".equals(action)) result = "approved";
            else if ("reject".equals(action)) result = "rejected";
            else if ("return".equals(action)) result = "returned";
            else throw new IllegalArgumentException("未知审批操作 " + action);
            Reflect.call(manager, new String[]{"decide"}, result);
        }
        return true;
    }
}
