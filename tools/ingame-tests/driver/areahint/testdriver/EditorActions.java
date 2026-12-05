package areahint.testdriver;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.geom.Area;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;

/** 驱动已打开的网格编辑器绘图、撤销、重做和提交；几何运算由模组自己的界面执行。 */
public final class EditorActions {
    private EditorActions() {}

    public static Object run(Object client, JsonObject request) throws Exception {
        Object screen = GameClient.screen(client);
        if (screen == null) throw new IllegalStateException("编辑器未打开");
        String action = request.get("action").getAsString();
        if (TestDriver.isClassic()) return classic(screen, request, action);
        Class<?> manager = Reflect.type("areahint.vizedit.VizEditClientManager");
        if ("confirm".equals(action)) {
            if (!screen.getClass().getName().endsWith(".VizEditDialog") || (Boolean)Reflect.field(screen, "unsaved")) {
                throw new IllegalStateException("未打开保存核对界面");
            }
            Reflect.call(manager, new String[]{"submit"}, Reflect.field(screen, "fields"),
                    Reflect.field(screen, "draftOnly"), Reflect.field(screen, "continuation"));
            return true;
        }
        if (!screen.getClass().getName().endsWith(".VizEditScreen")) throw new IllegalStateException("网格编辑器未打开");
        Object session = Reflect.field(screen, "session");
        if ("exit".equals(action)) {
            Reflect.get(manager, "requestClose");
            return true;
        }
        if ("select".equals(action)) {
            String name = request.get("name").getAsString();
            if (Reflect.call(session, new String[]{"find"}, name) == null) return false;
            Reflect.call(manager, new String[]{"changeTarget"}, name);
            return true;
        }
        if ("review".equals(action)) {
            Reflect.call(manager, new String[]{"review"}, false, null);
            return true;
        }
        if ("pen-drag".equals(action)) return dragPen(screen, session);
        if ("pen-state".equals(action)) return penState(session);
        if ("draw".equals(action)) {
            selectTool(screen, session, "RECTANGLE");
            Object canvas = Reflect.field(screen, "canvas");
            double x1 = coordinate(canvas, "screenX", 12);
            double y1 = coordinate(canvas, "screenY", 6);
            double x2 = coordinate(canvas, "screenX", 16);
            double y2 = coordinate(canvas, "screenY", 10);
            if (!(Boolean)Reflect.call(screen, new String[]{"inCanvas"}, x1, y1) ||
                    !(Boolean)Reflect.call(screen, new String[]{"inCanvas"}, x2, y2)) {
                throw new IllegalStateException("预定笔画未在网格视口内");
            }
            mouse(screen, x1, y1, true);
            Reflect.call(screen, new String[]{"samplePointer"}, x2, y2);
            mouse(screen, x2, y2, false);
        } else if ("undo".equals(action) || "redo".equals(action)) {
            Reflect.call(screen, new String[]{"undoOrRedo"}, "redo".equals(action));
        } else if (!"contains".equals(action)) {
            throw new IllegalArgumentException("未知的网格编辑动作 " + action);
        }
        Area shape = (Area)Reflect.field(Reflect.field(session, "draft"), "shape");
        return shape.contains(15.0, 8.0);
    }

    private static void selectTool(Object screen, Object session, String name) throws Exception {
        for (Object value : Reflect.field(session, "tool").getClass().getEnumConstants()) {
            if (name.equals(((Enum<?>)value).name())) {
                Reflect.call(screen, new String[]{"selectTool"}, value);
                return;
            }
        }
        throw new IllegalStateException("编辑器缺少绘图工具 " + name);
    }

    private static JsonObject dragPen(Object screen, Object session) throws Exception {
        selectTool(screen, session, "PEN");
        Object canvas = Reflect.field(screen, "canvas");
        double startX = coordinate(canvas, "screenX", 12), startY = coordinate(canvas, "screenY", 6);
        double dragX = coordinate(canvas, "screenX", 15), dragY = coordinate(canvas, "screenY", 8);
        double releaseX = coordinate(canvas, "screenX", 16), releaseY = coordinate(canvas, "screenY", 10);
        Class<?> eventType = Reflect.type("net.minecraft.client.input.MouseButtonEvent");
        Constructor<?> event = eventType.getConstructor(double.class, double.class,
                Reflect.type("net.minecraft.client.input.MouseButtonInfo"));
        JsonObject result = new JsonObject();
        mouse(screen, startX, startY, true);
        Reflect.call(screen, new String[]{"mouseDragged"}, clickRecord(event, dragX, dragY), dragX - startX, dragY - startY);
        result.add("dragged", penState(session));
        // 松手坐标独立于上一帧拖动，用于检查释放事件是否采样最后的指针位置。
        mouse(screen, releaseX, releaseY, false);
        result.add("released", penState(session));
        return result;
    }

    private static JsonObject penState(Object session) throws Exception {
        Object pen = Reflect.field(session, "pen");
        List<?> anchors = (List<?>)Reflect.get(Reflect.get(pen, "path"), "anchors");
        JsonObject state = new JsonObject();
        state.addProperty("dragging", (Boolean)Reflect.get(pen, "dragging"));
        state.addProperty("anchors", anchors.size());
        if (!anchors.isEmpty()) {
            Object handle = Reflect.get(anchors.get(0), "out");
            JsonArray coordinates = new JsonArray();
            coordinates.add((Number)Reflect.get(handle, "getX"));
            coordinates.add((Number)Reflect.get(handle, "getZ"));
            state.add("handle", coordinates);
        }
        return state;
    }

    private static double coordinate(Object canvas, String name, double coordinate) throws Exception {
        return ((Number)Reflect.call(canvas, new String[]{name}, coordinate)).doubleValue();
    }

    private static void mouse(Object screen, double x, double y, boolean press) throws Exception {
        String[] names = press ? new String[]{"mouseClicked", "method_25402", "m_6375_", "func_231044_a_"} :
                                 new String[]{"mouseReleased", "method_25406", "m_6348_", "func_231048_c_"};
        try {
            Reflect.call(screen, names, x, y, 0);
            return;
        } catch (NoSuchMethodException clickRecord) {
            // 新版将屏幕坐标和鼠标按键信息封装为 Click / MouseButtonEvent 记录。
            for (Method method : screen.getClass().getDeclaredMethods()) {
                if (!java.util.Arrays.asList(names).contains(method.getName())) continue;
                Class<?>[] params = method.getParameterTypes();
                if (params.length != (press ? 2 : 1)) continue;
                for (Constructor<?> constructor : params[0].getConstructors()) {
                    Class<?>[] parts = constructor.getParameterTypes();
                    if (parts.length != 3 || parts[0] != double.class || parts[1] != double.class) continue;
                    Object click = clickRecord(constructor, x, y);
                    method.invoke(screen, press ? new Object[]{click, false} : new Object[]{click});
                    return;
                }
            }
            throw clickRecord;
        }
    }

    private static Object clickRecord(Constructor<?> constructor, double x, double y) throws Exception {
        Class<?> buttonType = constructor.getParameterTypes()[2];
        Object button = buttonType.getConstructor(int.class, int.class).newInstance(leftMouseButton(), 0);
        return constructor.newInstance(x, y, button);
    }

    private static int leftMouseButton() throws ReflectiveOperationException {
        try {
            // 26.3 起左键编号来自 SDL，旧版客户端仍使用 GLFW 的 0。
            return ((Number) Reflect.field(Reflect.type("com.mojang.blaze3d.platform.InputConstants"),
                    "MOUSE_BUTTON_LEFT")).intValue();
        } catch (ClassNotFoundException | NoSuchFieldException older) {
            return 0;
        }
    }

    private static Object classic(Object screen, JsonObject request, String action) throws Exception {
        Object model = Reflect.field(screen, "model");
        Object canvas = Reflect.field(screen, "canvas");
        JsonArray vertices = ((JsonObject)Reflect.get(model, "draft")).getAsJsonArray("vertices");
        if ("select".equals(action)) {
            Reflect.call(model, new String[]{"select"}, request.get("name").getAsString());
            vertices = ((JsonObject)Reflect.get(model, "draft")).getAsJsonArray("vertices");
            Reflect.get(canvas, "forgetHistory");
            Reflect.call(canvas, new String[]{"fit"}, vertices);
            return true;
        }
        if ("draw".equals(action)) {
            for (int i = 0; i < 7 && !"vizedit.tool.rectangle".equals(Reflect.get(canvas, "toolKey")); i++) {
                Reflect.get(canvas, "nextTool");
            }
            int x1 = (int)Math.round(coordinate(canvas, "screenX", 12)), y1 = (int)Math.round(coordinate(canvas, "screenY", 6));
            int x2 = (int)Math.round(coordinate(canvas, "screenX", 16)), y2 = (int)Math.round(coordinate(canvas, "screenY", 10));
            Reflect.call(canvas, new String[]{"press"}, vertices, x1, y1, false);
            Reflect.call(canvas, new String[]{"drag"}, x2, y2);
            Reflect.call(canvas, new String[]{"release"}, vertices, x2, y2);
        } else if ("undo".equals(action) || "redo".equals(action)) {
            Reflect.call(canvas, new String[]{action}, vertices);
        } else if ("review".equals(action)) {
            return true;
        } else if ("confirm".equals(action)) {
            if (screen.getClass().getName().endsWith("LegacyEditorScreen")) {
                Reflect.get(Reflect.type("areahint.classic.LegacyEditorClient"), "save");
            } else {
                Reflect.get(screen, "save");
            }
            return true;
        } else if (!"contains".equals(action)) {
            throw new IllegalArgumentException(action);
        }
        return Reflect.call(Reflect.type("areahint.classic.ClassicEditor"), new String[]{"hit"},
                Reflect.get(model, "draft"), 15.0, 8.0);
    }
}
