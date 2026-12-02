package areahint.testdriver;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.awt.image.BufferedImage;
import java.util.BitSet;
import java.util.List;
import javax.imageio.ImageIO;

/** 只读观察审批界面的实际列表行、当前详情和当前页排版。所有输入通过 Screen 的公开事件派发。 */
public final class ApprovalGuiProbe {
    private ApprovalGuiProbe() {}

    private static Object session() throws Exception {
        return Reflect.get(Reflect.type("areahint.approval.ApprovalClientManager"), "getSession");
    }

    private static void requestFields(JsonObject out, Object record) throws Exception {
        for (String field : new String[]{"id", "applicantName", "status", "operation", "dimensionId"}) {
            out.addProperty(field, (String) Reflect.field(record, field));
        }
        out.addProperty("revision", (Number) Reflect.field(record, "revision"));
        out.addProperty("reviews", ((List<?>) Reflect.field(record, "reviews")).size());
    }

    private static JsonObject list(Object game, Object screen) throws Exception {
        JsonObject ask = new JsonObject();
        ask.addProperty("action", "snapshot");
        JsonObject layout = (JsonObject) GuiActions.inspect(game, ask);
        JsonObject bounds = null;
        for (JsonElement elt : layout.getAsJsonArray("widgets")) {
            JsonObject widget = elt.getAsJsonObject();
            if ("list".equals(widget.get("kind").getAsString())) { bounds = widget; break; }
        }
        if (bounds == null) throw new IllegalStateException("审批屏幕没有绘制列表");
        int top = bounds.get("y").getAsInt();
        int bottom = top + bounds.get("height").getAsInt();
        double x = bounds.get("x").getAsInt() + bounds.get("width").getAsInt() * .5;
        Object widget = Reflect.field(screen, "list");
        List<?> entries = (List<?>) Reflect.get(widget, "children", "method_25396", "m_6702_", "func_231039_at__");
        JsonArray rendered = new JsonArray();
        for (int i = 0; i < entries.size(); i++) {
            Object entry = entries.get(i);
            JsonObject row = new JsonObject();
            requestFields(row, Reflect.field(entry, "request"));
            int y0 = ((Number) Reflect.call(widget, new String[]{"getRowTop","method_25337","m_7610_","func_230962_i_"}, i)).intValue();
            int y1 = ((Number) Reflect.call(widget, new String[]{"getRowBottom","method_25319","m_93485_","func_238525_j_"}, i)).intValue();
            if (y0 >= top && y1 <= bottom) {
                double y = .5 * (y0 + y1);
                Object hit = Reflect.call(widget, new String[]{"getEntryAtPosition","method_25308","m_93412_","func_230933_a_"}, x, y);
                if (hit == entry) { row.addProperty("x", x); row.addProperty("y", y); }
            }
            rendered.add(row);
        }
        JsonObject out = new JsonObject();
        out.add("rows", rendered);
        Class<?> manager = Reflect.type("areahint.approval.ApprovalClientManager");
        out.addProperty("operator", (Boolean) Reflect.get(manager, "isOperator"));
        out.addProperty("version", (Number) Reflect.get(manager, "getVersion"));
        return out;
    }

    // Yarn 的 OrderedText 和 Mojang 的 FormattedCharSequence 均通过字形访问器返回真实排版字符。
    private static String formattedLine(Object sequence) throws Exception {
        for (Class<?> contract : sequence.getClass().getInterfaces()) {
            for (Method method : contract.getMethods()) {
                Class<?>[] types = method.getParameterTypes();
                if (types.length != 1 || method.getReturnType() != boolean.class || !types[0].isInterface()) continue;
                StringBuilder text = new StringBuilder();
                Object visitor = Proxy.newProxyInstance(types[0].getClassLoader(), new Class<?>[]{types[0]},
                    (proxy, action, args) -> {
                        if (args != null && args.length == 3 && args[2] instanceof Number) {
                            text.appendCodePoint(((Number)args[2]).intValue());
                            return true;
                        }
                        if ("hashCode".equals(action.getName())) return System.identityHashCode(proxy);
                        if ("equals".equals(action.getName())) return proxy == args[0];
                        return "Approval history text visitor";
                    });
                method.invoke(sequence, visitor);
                return text.toString();
            }
        }
        throw new IllegalStateException("不能读取当前版本实际绘制的历史文本行");
    }

    private static JsonObject history(Object screen) throws Exception {
        JsonObject out = new JsonObject();
        int page = ((Number) Reflect.get(screen, "getPage")).intValue();
        int rows = ((Number) Reflect.field(screen, "rows")).intValue();
        List<?> all = (List<?>) Reflect.field(screen, "lines");
        JsonArray lines = new JsonArray();
        for (int i = page * rows; i < Math.min((page + 1) * rows, all.size()); i++) {
            lines.add(new com.google.gson.JsonPrimitive(formattedLine(all.get(i))));
        }
        out.addProperty("page", page);
        out.addProperty("pages", (Number) Reflect.field(screen, "pages"));
        out.addProperty("changes", (Boolean) Reflect.field(screen, "showChanges"));
        out.add("lines", lines);
        return out;
    }

    private static JsonObject ink(Object game, JsonObject input) throws Exception {
        BufferedImage image = ImageIO.read(FrameCapture.file(input.get("frame").getAsString()).toFile());
        if (image == null) throw new IllegalStateException("审批界面的证据不是 PNG");
        JsonObject ask = new JsonObject();
        ask.addProperty("action", "viewport");
        JsonObject viewport = (JsonObject) GuiActions.inspect(game, ask);
        int width = viewport.get("width").getAsInt(), height = viewport.get("height").getAsInt();
        double sx = (double)image.getWidth()/width, sy = (double)image.getHeight()/height;
        String text = input.get("text").getAsString();
        Object font = Reflect.field(game, "font", "textRenderer", "fontRenderer", "field_1772", "f_91062_");
        int advance = ((Number) Reflect.call(font, new String[]{"width","getWidth","getStringWidth","method_1727",
                "m_92895_","func_78256_a"}, text)).intValue();
        int y = input.get("y").getAsInt(), x = input.get("x").getAsInt();
        if (input.get("center").getAsBoolean()) x -= advance / 2;
        int gray = input.get("gray").getAsInt();
        int dx = Math.max(1, (int)Math.round(sx)), dy = Math.max(1, (int)Math.round(sy));
        int left = Math.max(dx, (int)Math.floor(x*sx)), right = Math.min(image.getWidth()-dx, (int)Math.ceil((x+advance)*sx));
        int top = Math.max(dy,(int)Math.floor(y*sy)), bottom = Math.min(image.getHeight()-dy,(int)Math.ceil((y+9)*sy));
        int count = 0, rows = 0, runs = 0;
        BitSet columns = new BitSet();
        for (int row=top; row<bottom; row++) {
            int groups = 0;
            boolean last = false, ink = false;
            for (int col=left; col<right; col++) {
                int rgb = image.getRGB(col,row);
                boolean foreground = Math.abs((rgb>>16&255)-gray)<=9 && Math.abs((rgb>>8&255)-gray)<=9
                                  && Math.abs((rgb&255)-gray)<=9;
                if (foreground && !last) groups++;
                last = foreground;
                if (!foreground) continue;
                // 只计正文预期颜色且邻接暗边的像素，整块灰色背景不能证明文字画出来了。
                if (Math.min(Math.min(luma(image.getRGB(col+dx,row+dy)), luma(image.getRGB(col,row-dy))),
                             Math.min(luma(image.getRGB(col-dx,row)), luma(image.getRGB(col+dx,row)))) > gray-40) continue;
                count++; columns.set(col); ink = true;
            }
            if (ink) rows++;
            runs = Math.max(groups, runs);
        }
        JsonObject out = new JsonObject();
        out.addProperty("expectedText",text);
        out.addProperty("left",left); out.addProperty("top",top); out.addProperty("right",right); out.addProperty("bottom",bottom);
        out.addProperty("inkPixels",count); out.addProperty("glyphRows",rows); out.addProperty("glyphColumns",columns.cardinality());
        out.addProperty("maxRuns",runs); out.addProperty("scaleX",sx); out.addProperty("scaleY",sy);
        return out;
    }

    private static int luma(int rgb) {
        return (77*(rgb>>16&255)+150*(rgb>>8&255)+29*(rgb&255))>>8;
    }

    public static Object inspect(Object game, JsonObject input) throws Exception {
        Object screen = GameClient.screen(game);
        if (screen == null) throw new IllegalStateException("没有显示审批界面");
        if (input.has("frame")) return ink(game, input);
        switch (screen.getClass().getName()) {
            case "areahint.approval.ApprovalListScreen": return list(game, screen);
            case "areahint.approval.ApprovalHistoryScreen": return history(screen);
            case "areahint.approval.ApprovalDetailScreen": {
                Object current = session();
                JsonObject out = new JsonObject();
                requestFields(out, Reflect.field(current, "request"));
                out.addProperty("editing", (Boolean) Reflect.field(current, "editMode"));
                return out;
            }
            default: throw new IllegalStateException("当前界面不属于审批流程：" + screen.getClass().getName());
        }
    }
}
