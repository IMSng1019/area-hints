package areahint.testdriver;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.imageio.ImageIO;

/** 读取域名编辑器实际用于绘制的数据及自绘树行的位置；选择、输入与提交由屏幕输入处理。 */
public final class AreaGui {
    private AreaGui() {}

    private static int number(Object value) {
        return ((Number) value).intValue();
    }

    private static JsonArray rectangle(int left, int top, int right, int bottom) {
        JsonArray result = new JsonArray();
        for (int value : new int[]{left, top, right, bottom}) {
            result.add(new com.google.gson.JsonPrimitive(value));
        }
        return result;
    }

    private static JsonObject point(String name, int x, int y) {
        JsonObject result = new JsonObject();
        result.addProperty("name", name);
        result.addProperty("x", x);
        result.addProperty("y", y);
        return result;
    }

    public static Object inspect(Object game, JsonObject request) throws Exception {
        if (request.has("frame")) return ink(request);
        Object screen = GameClient.screen(game);
        if (screen == null) throw new IllegalStateException("尚未打开域名编辑界面");
        String name = screen.getClass().getSimpleName();
        if (request.has("action")) {
            String action = request.get("action").getAsString();
            if (name.equals("LegacyEditorScreen") && "scroll-list".equals(action)) {
                // 经典手绘列表在 drawScreen 中消费 LWJGL2 滚轮累加器。
                Class<?> mouse = Reflect.type("org.lwjgl.input.Mouse");
                int current = number(Reflect.field(mouse, "dwheel"));
                Reflect.set(mouse, current - 120, "dwheel");
                return true;
            }
            if (name.equals("LegacyEditorScreen") && ("clear-field".equals(action) || "clear-search".equals(action))) {
                Object focused = "clear-search".equals(action) ? Reflect.field(screen, "search") :
                        ((List<?>)Reflect.field(screen, "fields")).get(request.get("index").getAsInt());
                if (!(Boolean)Reflect.get(focused,"isFocused","func_146206_l"))
                    throw new IllegalStateException("要清空的经典输入框尚未获得焦点");
                int count = ((String)Reflect.get(focused, "getText", "func_146179_b")).length();
                GameKeys.sendToScreen(screen,207);
                for (int i=0; i<count; i++) GameKeys.sendToScreen(screen,14);
                return true;
            }
            throw new IllegalArgumentException("未知域名界面输入 " + action);
        }
        JsonObject state = new JsonObject();
        state.addProperty("screen", name);
        if (name.equals("VizEditScreen") || name.equals("VizEditPropertiesScreen") || name.equals("VizEditDialog")) {
            Object session = Reflect.field(screen, "session");
            Object draft = Reflect.field(session, "draft");
            state.addProperty("target", (String) Reflect.field(session, "target"));
            state.addProperty("draftName", draft == null ? null : (String) Reflect.field(draft, "name"));
            state.addProperty("surface", draft == null ? null : (String) Reflect.field(draft, "surface"));
            state.addProperty("description", draft == null ? null : (String) Reflect.field(draft, "description"));
            state.addProperty("dirty", (Boolean) Reflect.get(session, "dirty"));
            if (name.equals("VizEditScreen")) modernRows(screen, session, state);
            if (name.equals("VizEditDialog")) {
                state.addProperty("unsaved", (Boolean) Reflect.field(screen, "unsaved"));
                JsonObject changes = (JsonObject) Reflect.field(screen, "fields");
                state.add("changes", changes == null ? JsonNull.INSTANCE : changes);
            }
        } else if (name.equals("WizardTextInputScreen")) {
            state.addProperty("error", (String) Reflect.field(screen, "errorKey"));
        } else if (name.equals("WizardLongTextInputScreen")) {
            state.addProperty("text", (String) Reflect.field(screen, "text"));
        } else if (name.equals("AreaManagementScreen")) {
            Object area = Reflect.field(screen, "area");
            state.addProperty("target", (String) Reflect.get(area, "name"));
            state.addProperty("dimension", (String) Reflect.field(screen, "dimensionId"));
        } else if (name.equals("LegacyEditorScreen") || name.endsWith("EditorScreen")) {
            classic(screen, name.equals("LegacyEditorScreen"), state);
        } else {
            throw new IllegalArgumentException("当前不是受支持的域名编辑页：" + screen.getClass().getName());
        }
        return state;
    }

    private static void modernRows(Object screen, Object session, JsonObject state) throws ReflectiveOperationException {
        String search = (String) Reflect.field(session, "search");
        List<?> rows = (List<?>) Reflect.call(Reflect.field(session, "tree"), new String[]{"rows"}, search);
        int top = number(Reflect.field(screen.getClass(), "TREE_TOP"));
        int height = number(Reflect.field(screen.getClass(), "TREE_ROW_HEIGHT"));
        int right = number(Reflect.field(screen, "panelWidth")) - 12;
        int bottom = number(Reflect.field(screen, "treeBottom"));
        int offset = number(Reflect.field(session, "treeOffset"));
        int capacity = number(Reflect.get(screen, "visibleTreeRows"));
        JsonArray visible = new JsonArray();
        for (int i = offset; i < Math.min(rows.size(), offset + capacity); i++) {
            Object area = Reflect.get(rows.get(i), "area");
            visible.add(point((String) Reflect.get(area, "getName"), right - 3, top + (i-offset)*height + height/2));
        }
        state.addProperty("query", search);
        state.addProperty("totalRows", rows.size());
        state.add("rect", rectangle(4, top, right, bottom));
        state.add("rows", visible);
    }

    private static void classic(Object screen, boolean old, JsonObject state) throws ReflectiveOperationException {
        Object model = Reflect.field(screen, "model");
        JsonObject draft = (JsonObject)Reflect.get(model, "draft");
        state.add("draft", draft);
        int width = number(Reflect.field(screen, "width", "field_146294_l", "field_230708_k_"));
        int height = number(Reflect.field(screen, "height", "field_146295_m", "field_230709_l_"));
        Object tree = null;
        try { tree = Reflect.field(model, "tree"); } catch (NoSuchFieldException beforeSearch) { /* 旧发布包的选择器是平面列表。 */ }
        state.addProperty("searchSupported", tree != null);
        String page = old ? String.valueOf(Reflect.field(screen, "page"))
                : (Boolean.TRUE.equals(Reflect.field(screen, "properties")) ? "PROPERTIES" : "GRID");
        if (!old && tree != null) {
            Object dialog = Reflect.field(screen, "dialog");
            if (dialog != null) page = "vizedit.ui.review".equals(dialog) ? "REVIEW" : "DISCARD";
            else if (Boolean.TRUE.equals(Reflect.field(screen, "searching"))) page = "AREAS";
        }
        state.addProperty("page", page);
        List<?> rows = (List<?>)Reflect.get(model, "areas");
        state.addProperty("totalRows", rows.size());
        if (page.equals("AREAS")) {
            int offset = number(Reflect.field(screen, old ? "firstRow" : "listOffset"));
            int capacity = old ? number(Reflect.get(screen, "rows")) : Math.max(1,(height-60)/21);
            int step = old ? 19 : 21;
            int top = old ? (tree == null ? 37 : 56) : 33;
            if (tree != null) {
                Object input = Reflect.field(screen,"search");
                String query = (String)Reflect.get(input,"getText","func_146179_b","func_146179_b_");
                rows = (List<?>)Reflect.call(tree,new String[]{"rows"},query);
                state.addProperty("query", query);
                state.add("searchInput", point("search", width/2, old ? 43 : 19));
                state.addProperty("totalRows", rows.size());
            }
            JsonArray visible = new JsonArray();
            for (int i = offset; i < Math.min(rows.size(), offset+capacity); i++) {
                Object row = rows.get(i);
                String name = tree == null ? ((JsonObject)row).get("name").getAsString() : (String)Reflect.field(row,"name");
                int left = tree == null ? 7 : 26 + number(Reflect.call(row,new String[]{"indent"},width));
                visible.add(point(name,(left + width-6)/2,top + (i-offset)*step + 8));
            }
            state.add("rect", rectangle(6,top,width-6, old ? height-2 : height-27));
            state.add("rows", visible);
        }
        state.addProperty("error", old ? (Boolean.TRUE.equals(Reflect.field(screen, "invalid")) ? "vizedit.client.invalid_fields" : "")
                : String.valueOf(Reflect.field(Reflect.type("areahint.classic.fml.ClientEditor"), "message")));
        if (page.equals("PROPERTIES")) {
            JsonArray inputs = new JsonArray();
            List<?> fields = old ? (List<?>)Reflect.field(screen, "fields")
                    : java.util.Arrays.asList((Object[])Reflect.field(screen, "inputs"));
            String[] keys = (String[])Reflect.field(screen.getClass(), old ? "KEYS" : "FIELDS");
            for (int i=0; i<fields.size(); i++) {
                Object field = fields.get(i);
                if (field == null) continue;
                int x, y;
                if (old) {
                    x = number(Reflect.call(screen, new String[]{"fieldX"}, i));
                    y = number(Reflect.call(screen, new String[]{"fieldY"}, i));
                } else {
                    x = 7+(i%2)*(width/2);
                    y = 38+(i/2)*number(Reflect.field(screen, "row"));
                }
                JsonObject input = point(keys[i], x + 8, y + 7);
                input.addProperty("value", (String)Reflect.get(field, "getText", "getValue", "func_146179_b"));
                inputs.add(input);
            }
            state.add("inputs", inputs);
        }
    }

    private static int ink(JsonObject request) throws Exception {
        BufferedImage frame = ImageIO.read(FrameCapture.file(request.get("frame").getAsString()).toFile());
        if (frame == null) throw new IllegalArgumentException("无法读取域名界面截图");
        BufferedImage previous = null;
        if (request.has("reference")) {
            previous = ImageIO.read(FrameCapture.file(request.get("reference").getAsString()).toFile());
            if (previous == null || previous.getWidth()!=frame.getWidth() || previous.getHeight()!=frame.getHeight())
                throw new IllegalArgumentException("同一编辑表单的截图尺寸不一致");
        }
        JsonArray rect = request.getAsJsonArray("rect");
        if (rect.size() != 4) throw new IllegalArgumentException("需提供界面上的取样矩形");
        double sx = (double)frame.getWidth()/request.get("guiWidth").getAsInt();
        double sy = (double)frame.getHeight()/request.get("guiHeight").getAsInt();
        int x1=(int)Math.ceil(rect.get(0).getAsInt()*sx), y1=(int)Math.ceil(rect.get(1).getAsInt()*sy);
        int x2=(int)Math.floor(rect.get(2).getAsInt()*sx), y2=(int)Math.floor(rect.get(3).getAsInt()*sy);
        if (x1<0 || y1<0 || x2>frame.getWidth() || y2>frame.getHeight() || x2<=x1 || y2<=y1)
            throw new IllegalArgumentException("截图取样区超出了实际视口");
        String color = request.get("color").getAsString();
        int count = 0;
        for (int y=y1; y<y2; y++) for (int x=x1; x<x2; x++) {
            int pixel=frame.getRGB(x,y);
            int red=pixel>>>16&255, green=pixel>>>8&255, blue=pixel&255;
            if (previous != null) {
                int prior = previous.getRGB(x,y);
                int diff = Math.max(Math.abs(red-(prior>>>16&255)),
                        Math.max(Math.abs(green-(prior>>>8&255)), Math.abs(blue-(prior&255))));
                if (diff < 40) continue;
            }
            boolean matches;
            if (color.equals("error")) matches = red>190 && red-green>70 && red-blue>70;
            else if (color.equals("warning")) matches = red>200 && green>160 && green-blue>65;
            else matches = green>180 && blue>182 && red>103;
            if (matches) count++;
        }
        return count;
    }
}
