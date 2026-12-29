package areahint.testdriver;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.awt.image.BufferedImage;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;

/** 从真实屏幕读取布局，通过同一屏幕的输入入口操作显示出来的控件。坐标为 GUI 单位。 */
public final class GuiActions {
    private GuiActions() {}

    private static final String[] CHILDREN = {"children", "method_25396", "m_6702_", "func_231039_at__"};
    private static final String[] HOVERED = {"getChildAt", "hoveredElement", "method_19355", "m_94729_", "func_212930_a"};
    private static final String[] CLICK = {"mouseClicked", "method_25402", "m_6375_", "func_231044_a_", "func_73864_a"};
    private static final String[] RELEASE = {"mouseReleased", "mouseMovedOrUp", "method_25406", "m_6348_", "func_231048_c_", "func_146286_b"};
    private static final String[] SCROLL = {"mouseScrolled", "method_25401", "m_6050_", "func_231043_a_"};
    private static final String[] CHAR = {"charTyped", "method_25400", "m_5534_", "func_231042_a_"};
    private static final String[] EMPTY = {};

    private static Object field(Object target, String... names) throws ReflectiveOperationException {
        if (target == null || names.length == 0) return null;
        try { return Reflect.field(target, names); } catch (NoSuchFieldException missing) { return null; }
    }

    private static Object property(Object target, String[] methods, String... fields) throws ReflectiveOperationException {
        if (target == null) return null;
        if (methods.length == 0) return field(target, fields);
        try { return Reflect.get(target, methods); } catch (NoSuchMethodException missing) { return field(target, fields); }
    }

    private static int integer(Object value, String label) {
        if (!(value instanceof Number)) throw new IllegalStateException("读不到当前 GUI 的 " + label);
        return ((Number)value).intValue();
    }

    private static String label(Object value) throws ReflectiveOperationException {
        return value == null ? "" : Reflect.text(value);
    }

    private static JsonObject viewport(Object game, Object screen) throws ReflectiveOperationException {
        Object window = property(game, new String[]{"getWindow", "getMainWindow", "method_22683", "m_91268_", "func_228018_at_"}, "mainWindow", "field_195558_d");
        JsonObject out = new JsonObject();
        if (window != null) {
            out.addProperty("windowWidth", integer(property(window, new String[]{"getScreenWidth", "method_4480", "m_85443_", "getWidth", "func_198105_m"}), "windowWidth"));
            out.addProperty("windowHeight", integer(property(window, new String[]{"getScreenHeight", "method_4507", "m_85444_", "getHeight", "func_198083_n"}), "windowHeight"));
            out.addProperty("framebufferWidth", integer(property(window, new String[]{"getFramebufferWidth", "method_4489", "m_85441_", "getWidth", "func_198109_k"}), "framebufferWidth"));
            out.addProperty("framebufferHeight", integer(property(window, new String[]{"getFramebufferHeight", "method_4506", "m_85442_", "getHeight", "func_198091_l"}), "framebufferHeight"));
            out.addProperty("width", integer(property(window, new String[]{"getGuiScaledWidth", "getScaledWidth", "method_4486", "m_85445_", "func_198107_o"}), "scaledWidth"));
            out.addProperty("height", integer(property(window, new String[]{"getGuiScaledHeight", "getScaledHeight", "method_4502", "m_85446_", "func_198087_p"}), "scaledHeight"));
            out.addProperty("guiScale", (Number) Reflect.get(window, "getGuiScale", "getScaleFactor", "method_4495", "m_85449_", "func_198100_s"));
        } else {
            int w = integer(Reflect.field(game, "displayWidth", "field_71443_c"), "displayWidth");
            int h = integer(Reflect.field(game, "displayHeight", "field_71440_d"), "displayHeight");
            Class<?> resolution = Reflect.type("net.minecraft.client.gui.ScaledResolution");
            Object scaled;
            try { scaled = resolution.getConstructor(game.getClass()).newInstance(game); }
            catch (NoSuchMethodException early) { scaled = resolution.getConstructor(game.getClass(), int.class, int.class).newInstance(game, w, h); }
            out.addProperty("windowWidth", w);
            out.addProperty("windowHeight", h);
            out.addProperty("framebufferWidth", w);
            out.addProperty("framebufferHeight", h);
            out.addProperty("width", integer(Reflect.get(scaled, "getScaledWidth", "func_78326_a"), "scaledWidth"));
            out.addProperty("height", integer(Reflect.get(scaled, "getScaledHeight", "func_78328_b"), "scaledHeight"));
            out.addProperty("guiScale", (Number) Reflect.get(scaled, "getScaleFactor", "func_78325_e"));
        }
        // 界面重建期间屏幕持有的坐标尺寸可能滞后一帧；保存真实值供用例判定。
        if (screen != null) {
            out.addProperty("screenWidth", integer(Reflect.field(screen, "width", "field_22789", "f_96543_", "field_146294_l", "field_230708_k_"), "screenWidth"));
            out.addProperty("screenHeight", integer(Reflect.field(screen, "height", "field_22790", "f_96544_", "field_146295_m", "field_230709_l_"), "screenHeight"));
        }
        return out;
    }

    private static final class Rect {
        final int x, y, w, h;
        Rect(int x, int y, int w, int h) { this.x=x; this.y=y; this.w=w; this.h=h; }
        Rect intersect(Rect other) {
            int left = Math.max(x, other.x), top = Math.max(y, other.y);
            return new Rect(left, top, Math.min(x+w, other.x+other.w)-left, Math.min(y+h, other.y+other.h)-top);
        }
        boolean contains(double px, double py) { return px >= x && py >= y && px < x+w && py < y+h; }
    }

    private static Rect bounds(Object widget) throws ReflectiveOperationException {
        Object x = property(widget, new String[]{"getX", "method_46426", "m_252754_"}, "x", "xPosition", "x0", "left", "field_22760", "f_93620_", "field_146128_h", "field_146209_f", "field_230690_l_", "field_19088", "f_93393_");
        Object y = property(widget, new String[]{"getY", "method_46427", "m_252907_"}, "y", "yPosition", "y0", "top", "field_22761", "f_93621_", "field_146129_i", "field_146210_g", "field_230691_m_", "field_19085", "f_93390_");
        Object w = property(widget, new String[]{"getWidth", "getButtonWidth", "method_25368", "m_5711_", "func_238483_d_", "func_146117_b"}, "width", "field_22758", "f_93618_", "field_146120_f", "field_146218_h", "field_230688_j_", "field_22742", "f_93388_");
        Object h = property(widget, new String[]{"getHeight", "method_25364", "m_93694_", "func_238481_a_"}, "height", "field_22759", "f_93619_", "field_146121_g", "field_146219_i", "field_230689_k_", "field_22743", "f_93389_");
        if (!(x instanceof Number && y instanceof Number && w instanceof Number && h instanceof Number)) return null;
        int top = ((Number)y).intValue();
        Object bottom = field(widget, "y1", "bottom", "field_19086", "f_93391_");
        int height = bottom instanceof Number ? ((Number)bottom).intValue()-top : ((Number)h).intValue();
        return new Rect(((Number)x).intValue(), top, ((Number)w).intValue(), height);
    }

    private static List<?> children(Object object) throws ReflectiveOperationException {
        Object value = property(object, CHILDREN, "buttonList", "buttons", "children", "field_146292_n", "field_22786", "f_96540_", "field_230710_m_");
        if (value instanceof List) return (List<?>)value;
        return value instanceof Collection ? new ArrayList<>((Collection<?>)value) : Collections.emptyList();
    }

    private static boolean listWidget(Object obj) {
        for (Class<?> cls=obj.getClass(); cls!=null; cls=cls.getSuperclass()) {
            String n=cls.getSimpleName();
            if (n.equals("class_350") || n.contains("SelectionList") || n.contains("EntryList") || n.contains("ListWidget")) return true;
        }
        return false;
    }

    private static boolean legacy(Object screen) {
        for (Class<?> t=screen.getClass(); t!=null; t=t.getSuperclass())
            if (t.getName().equals("net.minecraft.client.gui.GuiScreen")) return true;
        return false;
    }

    private static Object hover(Object container, double x, double y) throws ReflectiveOperationException {
        try {
            Object value = Reflect.call(container, HOVERED, x, y);
            return value instanceof Optional ? ((Optional<?>)value).orElse(null) : value;
        } catch (NoSuchMethodException oldScreen) {
            // LWJGL2 的 GuiScreen 按 buttonList 的添加顺序分派鼠标事件。
            for (Object child : children(container)) {
                Rect bound = bounds(child);
                if (bound != null && bound.contains(x,y) && !Boolean.FALSE.equals(field(child, "visible", "field_146125_m"))
                        && !Boolean.FALSE.equals(field(child, "enabled", "field_146124_l"))) return child;
            }
            return null;
        }
    }

    private static Object inputValue(Object widget) throws ReflectiveOperationException {
        return property(widget, new String[]{"getValue", "getText", "method_1882", "m_94155_", "func_146179_b", "func_212952_d"});
    }

    private static final class Snapshot {
        final Object screen, font;
        final Rect viewport;
        final String key;
        final JsonObject result;
        final JsonArray widgets = new JsonArray(), commands = new JsonArray();

        Snapshot(Object game, Object screen) throws ReflectiveOperationException {
            this.screen = screen;
            this.key = Integer.toHexString(System.identityHashCode(screen)) + "/";
            result = viewport(game, screen);
            viewport = new Rect(0,0,result.get("width").getAsInt(), result.get("height").getAsInt());
            font = property(game, EMPTY, "font", "textRenderer", "fontRenderer", "fontRendererObj", "field_1772", "f_91062_", "field_71466_p");
            result.add("widgets", widgets);
            result.add("commandIds", commands);
            result.addProperty("inventoryComplete", false);
            result.add("classicCommand", JsonNull.INSTANCE);
            if (screen == null) {
                result.add("screenClass", JsonNull.INSTANCE);
                result.addProperty("title","");
                return;
            }
            result.addProperty("screenClass", screen.getClass().getName());
            result.addProperty("title", label(property(screen, new String[]{"getTitle", "method_25440", "m_96636_", "func_231171_q_"}, "title")));
            if (screen.getClass().getName().equals("areahint.gui.TitleEditorScreen")) {
                titleEditor();
                return;
            }
            if (screen.getClass().getName().equals("areahint.classic.LegacyMenuScreen")
                    || screen.getClass().getName().equals("areahint.classic.fml.CommandMenu")) {
                Object flow = field(screen, "ui");
                if (flow != null && flow.getClass().getName().equals("areahint.classic.ClassicMenuFlow")) {
                    flowRows(flow);
                    return;
                }
            }
            if (screen.getClass().getName().equals("areahint.classic.LegacyMenuScreen")) { classicRows(); return; }
            int index=0;
            for (Object widget : children(screen)) inspectWidget(widget, Integer.toString(index++));
            if (screen.getClass().getName().equals("areahint.classic.LegacyEditorScreen")
                    && "AREAS".equals(String.valueOf(field(screen, "page")))) {
                // 经典域名树的搜索框由编辑器自行绘制和命中，不在 GuiScreen.buttonList 中。
                Object search = field(screen, "search");
                if (search != null) {
                    Rect box = bounds(search);
                    if (box == null) throw new IllegalStateException("无法读取经典域名树搜索框位置");
                    JsonObject input = describe("editor-search", "text", search, "", box, viewport, true, true, false, true);
                    input.addProperty("value", (String)inputValue(search));
                    input.addProperty("focused", (Boolean)Reflect.get(search, "isFocused", "func_146206_l"));
                }
            }
            if (screen.getClass().getName().equals("areahint.classic.LegacyEasyAddScreen")
                    || screen.getClass().getName().equals("areahint.classic.fml.EasyAddScreen")) {
                Object step=Reflect.get(Reflect.type("areahint.classic.ClassicEasyAdd"),"step");
                result.addProperty("classicEasyAddStep",String.valueOf(step));
                if (legacy(screen)) {
                    String titleKey=(String)Reflect.field(step,"key")+".title";
                    result.addProperty("title",(String)Reflect.call(screen,new String[]{"tr"},titleKey));
                    for (Object input : (List<?>)Reflect.field(screen,"fields")) {
                        Rect box=bounds(input);
                        if (box==null) throw new IllegalStateException("无法读取实际录点向导输入框");
                        JsonObject item=describe("easy-input/"+index++, "text",input,"",box,viewport,true,true,false,true);
                        item.addProperty("value",(String)inputValue(input));
                        item.addProperty("focused",(Boolean)Reflect.get(input,"isFocused","func_146206_l"));
                    }
                }
            }
            if (screen.getClass().getSimpleName().equals("CommandMenu"))
                result.addProperty("classicCommand", (String)field(screen,"command"));
        }

        JsonObject describe(String path, String kind, Object widget, String text, Rect raw, Rect clip,
                            boolean visible, boolean enabled, boolean inList, boolean hits) throws ReflectiveOperationException {
            Rect inside = raw.intersect(clip);
            JsonObject item = new JsonObject();
            item.addProperty("id", key+path);
            item.addProperty("type", widget.getClass().getName());
            item.addProperty("kind",kind);
            item.addProperty("text",text);
            item.addProperty("x",raw.x); item.addProperty("y",raw.y);
            item.addProperty("width",raw.w); item.addProperty("height",raw.h);
            item.addProperty("visible",visible); item.addProperty("enabled",enabled);
            item.addProperty("inList",inList);
            item.addProperty("onScreen",inside.w>0 && inside.h>0);
            item.addProperty("fullyVisible",inside.w==raw.w && inside.h==raw.h && raw.w>0 && raw.h>0 && visible);
            item.addProperty("hit",visible && enabled && inside.w>0 && inside.h>0 && hits);
            item.addProperty("clickX",inside.x+inside.w*.5); item.addProperty("clickY",inside.y+inside.h*.5);
            if (font!=null && !text.isEmpty()) {
                try { item.addProperty("textWidth", (Number)Reflect.call(font, new String[]{"width","getWidth","getStringWidth","method_1727","m_92895_","func_78256_a"},text)); }
                catch (NoSuchMethodException noMeasure) { /* 该界面的字体没有可确认的字宽接口。 */ }
            }
            widgets.add(item);
            return item;
        }

        JsonObject control(Object widget, String path, Rect clip, Object root, Object row) throws ReflectiveOperationException {
            Rect raw = bounds(widget);
            if (raw == null) return null;
            Object value = inputValue(widget);
            String kind = listWidget(widget) ? "list" : value instanceof String ? "text" : "button";
            Object message = property(widget, new String[]{"getMessage","method_25369","m_6035_","func_230458_i_"},
                    "displayString","message","field_146126_j","field_230684_a_");
            String text = label(message);
            boolean visible = !Boolean.FALSE.equals(field(widget,"visible","field_22764","f_93624_","field_146125_m","field_230694_p_"));
            boolean enabled = !Boolean.FALSE.equals(field(widget,"active","enabled","field_22763","f_93623_","field_146124_l","field_230693_o_"));
            Rect inside = raw.intersect(clip);
            double cx = inside.x+inside.w*.5, cy = inside.y+inside.h*.5;
            boolean hit = inside.w>0 && inside.h>0 && hover(screen,cx,cy)==root;
            if (hit && row!=null) {
                Object selected = Reflect.call(root,new String[]{"getEntryAtPosition","method_25308","m_93412_","func_230933_a_"},cx,cy);
                hit = selected==row && hover(row,cx,cy)==widget;
            }
            JsonObject item = describe(path+"-"+Integer.toHexString(System.identityHashCode(widget)),kind,widget,text,raw,clip,visible,enabled,row!=null,hit);
            if (value instanceof String) item.addProperty("value",(String)value);
            Object focus = property(widget,new String[]{"isFocused","method_25370","m_93696_","func_146206_l","func_230999_j_"});
            if (focus instanceof Boolean) item.addProperty("focused",(Boolean)focus);
            return item;
        }

        void inspectWidget(Object widget,String path) throws ReflectiveOperationException {
            JsonObject own = control(widget,path,viewport,widget,null);
            if (!listWidget(widget) || own == null) {
                if (own != null && screen.getClass().getSimpleName().equals("CommandMenu")) {
                    String captured = capturedCommand(widget);
                    if (captured!=null && field(screen,"command")==null) {
                        own.addProperty("commandId",captured);
                        commands.add(new JsonPrimitive(captured));
                    } else if (captured!=null) {
                        own.addProperty("command",captured);
                    }
                }
                return;
            }
            Rect clip = bounds(widget).intersect(viewport);
            List<?> rows = children(widget);
            boolean commandList = screen.getClass().getSimpleName().equals("CommandListScreen");
            for (int i=0; i<rows.size(); i++) {
                Object row = rows.get(i);
                Object handler = field(row, "handler");
                String command = handler==null ? null : (String)Reflect.get(handler,"id");
                if (command!=null) commands.add(new JsonPrimitive(command));
                // 列表复用可见行控件的屏幕位置，未渲染行的旧坐标不能参与命中检验。
                int top = ((Number)Reflect.call(widget,new String[]{"getRowTop","method_25337","m_7610_","func_230962_i_"},i)).intValue();
                int bottom = ((Number)Reflect.call(widget,new String[]{"getRowBottom","method_25319","m_93485_","func_238525_j_"},i)).intValue();
                if (bottom<=clip.y || top>=clip.y+clip.h) continue;
                Rect rowClip = clip.intersect(new Rect(clip.x,top,clip.w,bottom-top));
                if (screen.getClass().getSimpleName().equals("WizardSelectionListScreen")) {
                    // 通用向导把文字画在行上，整行接收点击，没有独立按钮。
                    Object selection = Reflect.field(row, "item");
                    double cx = rowClip.x + rowClip.w * .5, cy = rowClip.y + rowClip.h * .5;
                    Object at = Reflect.call(widget, new String[]{"getEntryAtPosition","method_25308","m_93412_"}, cx, cy);
                    describe(path + "/row-" + Integer.toHexString(System.identityHashCode(row)), "row", row,
                            (String) Reflect.get(selection, "title"), new Rect(clip.x,top,clip.w,bottom-top),
                            clip, true, true, true, at == row && hover(screen,cx,cy) == widget);
                }
                int j=0;
                for (Object child : children(row)) {
                    JsonObject item=control(child,path+"/"+i+"/"+j++,rowClip,widget,row);
                    if (item!=null && command!=null) item.addProperty("commandId",command);
                }
            }
            if (commandList && "".equals(field(screen,"searchQuery"))) result.addProperty("inventoryComplete",true);
            Object scroll=property(widget,new String[]{"getScrollAmount","getScrollY","scrollAmount","method_25341","m_93517_","getScrollOffset"});
            if (scroll instanceof Number) own.addProperty("scroll",(Number)scroll);
        }

        String capturedCommand(Object button) throws ReflectiveOperationException {
            // 1.14/1.16 的原生命令按钮捕获了实际条目；翻页与返回的回调没有字符串参数。
            Object press=field(button,"onPress","onPressed","f_93717_","field_230697_t_","field_212168_d");
            if (press==null) return null;
            for (Field captured : press.getClass().getDeclaredFields()) {
                if (Runnable.class.isAssignableFrom(captured.getType())) {
                    captured.setAccessible(true);
                    Object select = captured.get(press);
                    for (Field entry:select.getClass().getDeclaredFields()) {
                        if (entry.getType()==String.class) {
                            entry.setAccessible(true);
                            return (String)entry.get(select);
                        }
                    }
                }
            }
            return null;
        }

        void flowRows(Object flow) throws ReflectiveOperationException {
            Object layout = Reflect.field(screen, "layout");
            Object page = Reflect.field(flow, "page");
            result.addProperty("classicFlow", true);
            result.addProperty("classicReady", false);
            result.addProperty("classicStatus", (String)Reflect.field(flow, "status"));
            result.addProperty("classicPolicyPending", Reflect.field(flow,"pendingMeta") != null);
            if (page == null || Reflect.field(screen, "shown") != page) return;
            String title = (String)Reflect.field(page, "title");
            String query = (String)Reflect.field(page, "text");
            String pageId = Integer.toHexString(System.identityHashCode(page));
            boolean multiline = (Boolean)Reflect.field(page,"multiline");
            int offset = integer(Reflect.field(page,"offset"), "offset");
            result.addProperty("title", title);
            result.addProperty("classicPage", pageId);
            result.addProperty("classicText", query);
            result.addProperty("classicInput", Reflect.field(page,"submit") != null);
            result.addProperty("classicSearchable", (Boolean)Reflect.field(page, "searchable"));
            result.addProperty("classicMultiline", multiline);
            result.addProperty("classicOffset", offset);
            JsonArray logical = new JsonArray();
            result.add("classicRows", logical);
            int left = integer(Reflect.field(layout, "left"), "left");
            int right = integer(Reflect.field(layout, "right"), "right");
            int height = integer(Reflect.field(layout, "height"), "height");
            if (left >= right || height <= 0) return;
            int mid = (left + right) / 2;
            if (multiline) {
                JsonObject text = describe(pageId+"/editor", "text", screen, "", new Rect(left,25,right-left,height-69),
                        viewport,true,true,false,true);
                text.addProperty("value", query);
                text.addProperty("focused", true);
                flowFooter(pageId, mid-87, mid-3, height, "back", "commandui.button.back", screen);
                flowFooter(pageId, mid+3, mid+87, height, "confirm", "commandui.button.confirm", screen);
                result.addProperty("classicReady", true);
                return;
            }
            // 读取上一次真正 drawMenu 绘出并用于 click 命中的行；页面切换或查询变化时须等下一帧。
            if (Reflect.field(layout, "old") != page
                    || !Reflect.field(layout, "oldVersion").equals(Reflect.field(flow, "version"))
                    || !query.equals(Reflect.field(layout, "filter"))) return;
            List<?> rows = (List<?>)Reflect.field(layout, "rows");
            List<?> rendered = (List<?>)Reflect.field(layout, "labels");
            int top = integer(Reflect.field(layout, "top"), "top");
            int count = integer(Reflect.field(layout, "count"), "count");
            int step = integer(Reflect.field(layout.getClass(), "STEP"), "step");
            Object input = field(screen, "input");
            if (input != null) {
                Rect box = bounds(input);
                if (box == null) throw new IllegalStateException("无法读取经典菜单的文本框位置");
                JsonObject text = describe(pageId+"/input", "text", input, "", box, viewport,true,true,false,true);
                text.addProperty("value", (String)inputValue(input));
                text.addProperty("focused", Boolean.TRUE.equals(property(input,
                        new String[]{"isFocused","isFocused2","func_146206_l","func_230999_j_","func_231009_k_"})));
            }
            String commandsTitle = (String)Reflect.call(screen, new String[]{"translate"}, "commandui.commands.title");
            boolean commandsPage = title.equals(commandsTitle) && (Boolean)Reflect.field(page,"searchable");
            for (int index=0; index<rows.size(); index++) {
                Object entry=rows.get(index);
                String label=(String)Reflect.field(entry, "label");
                String shown=(String)rendered.get(index);
                boolean enabled=Reflect.field(entry, "action") != null;
                JsonObject row=new JsonObject();
                row.addProperty("text",shown);
                row.addProperty("fullText",label);
                row.addProperty("enabled",enabled);
                String command = null;
                int prefix=label.lastIndexOf("/areahint ");
                if (commandsPage && enabled && prefix >= 0) {
                    String value=label.substring(prefix+"/areahint ".length());
                    if (value.matches("[a-z][a-z_0-9]*")) {
                        command=value;
                        commands.add(new JsonPrimitive(command));
                        row.addProperty("commandId",command);
                    }
                }
                logical.add(row);
                if (index<offset || index>=offset+count) continue;
                JsonObject widget = describe(pageId+"/row/"+index, enabled ? "button" : "other", entry, shown,
                        new Rect(left,top+(index-offset)*step,right-left,20),viewport,true,enabled,true,enabled);
                widget.addProperty("fullText",label);
                if (command!=null) widget.addProperty("commandId",command);
            }
            flowFooter(pageId,left,left+36,height,"previous",null,"‹");
            flowFooter(pageId,right-36,right,height,"next",null,"›");
            flowFooter(pageId,mid-42,mid+42,height,"back","commandui.button.back",screen);
            result.addProperty("classicReady",true);
            result.addProperty("inventoryComplete",commandsPage && query.isEmpty());
        }

        void flowFooter(String page, int left, int right, int height, String id, String key, Object labelSource)
                throws ReflectiveOperationException {
            String title = key == null ? (String)labelSource :
                    (String)Reflect.call(labelSource, new String[]{"translate"}, key);
            describe(page + "/" + id, "button", screen, title, new Rect(left,height-23,right-left,18),
                    viewport,true,true,false,true);
        }

        // 跳字面板按帧生成命中区域，测试只读取草稿和布局，所有操作交给屏幕的输入回调。
        void titleEditor() throws ReflectiveOperationException {
            Object panel = Reflect.field(screen, "panel");
            Object transport = Reflect.field(panel, "transport");
            Object sound = Reflect.field(panel, "audio");
            if (sound != null) {
                JsonObject state = audioState(sound, "editor");
                result.add("audioVoices", state.get("voices"));
                result.add("audioPcm", state.get("pcm"));
            }
            Object draft = Reflect.field(panel, "draft");
            Object timing = Reflect.get(draft, "timing");
            result.addProperty("positionMs", (Number)Reflect.get(transport, "position"));
            result.addProperty("titleZoom", (Number)Reflect.get(panel, "zoom"));
            result.addProperty("titleViewX", (Number)Reflect.get(panel, "viewX"));
            if (Boolean.getBoolean("areahint.test.titleFrames"))
                result.addProperty("titleStyleIndex", (Number)Reflect.get(draft, "styleIndex"));
            result.addProperty("playing", (Boolean)Reflect.get(transport, "playing"));
            result.addProperty("titleSize", (String)Reflect.get(draft, "titleSize"));
            result.addProperty("subtitleSize", (String)Reflect.get(draft, "subtitleSize"));
            for (String phase : new String[]{"enterMs", "holdMs", "exitMs"})
                result.addProperty(phase, (Number)Reflect.get(timing, phase));
            for (Object hit : (List<?>)Reflect.field(panel, "hits")) {
                String id = (String)Reflect.field(hit, "id");
                Rect box = new Rect(integer(Reflect.field(hit, "x"), "x"), integer(Reflect.field(hit, "y"), "y"),
                        integer(Reflect.field(hit, "w"), "w"), integer(Reflect.field(hit, "h"), "h"));
                JsonObject item = describe("editor/" + id, "button", hit, "", box, viewport, true, true, false, true);
                item.addProperty("editorId", id);
            }
        }

        void classicRows() throws ReflectiveOperationException {
            Object search = Reflect.field(screen,"search");
            String parent = (String)Reflect.field(screen,"parent");
            result.addProperty("classicCommand",parent);
            String query=(String)inputValue(search);
            Rect box=bounds(search);
            JsonObject input=describe("search","text",search,"",box,viewport,true,true,false,true);
            input.addProperty("value",query);
            input.addProperty("focused",Boolean.TRUE.equals(property(search,new String[]{"isFocused","func_146206_l"})));
            List<?> entries=(List<?>)Reflect.field(screen,"entries");
            int offset=((Number)Reflect.field(screen,"offset")).intValue();
            int rows=Math.max(1,(viewport.h-34)/18);
            for (int i=0;i<entries.size();i++) {
                String entry=String.valueOf(entries.get(i));
                if (parent==null) commands.add(new JsonPrimitive(entry));
                if (i<offset || i>=offset+rows) continue;
                // 该自绘界面没有按钮对象，取本帧实际 entries/offset 与它的行布局构建点击矩形。
                Rect row=new Rect(7,29+(i-offset)*18,viewport.w-14,16);
                String text=entry;
                if (parent==null) {
                    String lang=(String)Reflect.call(Reflect.type("areahint.classic.ClassicMenu"),new String[]{"label"},entry);
                    text=(String)Reflect.call(Reflect.type("areahint.classic.LegacyPersonal"),new String[]{"tr"},lang);
                    if (lang.equals(text)) text="/areahint "+entry;
                }
                JsonObject node=describe("row/"+entry,"button",screen,text,row,viewport,true,true,true,true);
                if (parent==null) node.addProperty("commandId",entry);
            }
            result.addProperty("inventoryComplete",parent==null && query.isEmpty());
        }
    }

    // 采样注册到混音器的真实声音实例，不把工程中静音、已暂停或尚未触发的片段计入。
    private static JsonObject audioState(Object sound, String bus) throws ReflectiveOperationException {
        JsonObject state = new JsonObject();
        Object output = sound == null ? null : Reflect.field(sound, bus);
        int decoded = output == null ? 0 : ((java.util.Map<?, ?>)Reflect.field(Reflect.field(output, "pcm"), "active")).size();
        int nativeCount = output == null ? 0 : ((java.util.Map<?, ?>)Reflect.field(output, "nativeSounds")).size();
        state.addProperty("pcm", decoded);
        state.addProperty("voices", decoded + nativeCount);
        return state;
    }

    public static Object inspect(Object game, JsonObject request) throws Exception {
        String action=request.get("action").getAsString();
        if ("screen-bases".equals(action)) return screenBases(request);
        if ("buttonInk".equals(action)) return buttonInk(request);
        Object screen=GameClient.screen(game);
        if ("viewport".equals(action)) return viewport(game,screen);
        if ("restore-window".equals(action)) {
            restoreWindow(game, request.get("width").getAsInt(), request.get("height").getAsInt());
            return true;
        }
        if ("title-audio".equals(action)) return audioState(
                Reflect.field(Reflect.type("areahint.soundevent.TitleAudioClient"), "sound"), "hud");
        if ("snapshot".equals(action)) return new Snapshot(game,screen).result;
        if (screen==null) throw new IllegalStateException("当前没有打开的游戏界面");
        boolean classic=legacy(screen);
        switch(action) {
            case "title-key":
                if (!screen.getClass().getName().equals("areahint.gui.TitleEditorScreen"))
                    throw new IllegalStateException("不在跳字编辑器");
                String key = request.get("key").getAsString();
                if ("F1".equals(key)) sendKey(screen, false, "KEY_F1", 59, 290);
                else if ("F9".equals(key)) sendKey(screen, false, "KEY_F9", 67, 298);
                else if ("TAB".equals(key)) sendKey(screen, false, "KEY_TAB", 15, 258);
                else if ("J".equals(key) || "K".equals(key) || "U".equals(key) || "X".equals(key)
                        || "C".equals(key) || "V".equals(key) || "I".equals(key) || "O".equals(key))
                    sendKey(screen, false, "KEY_" + key, 0, key.charAt(0));
                else throw new IllegalArgumentException("不支持的跳字测试按键");
                return true;
            case "drag-title-head":
                if (!screen.getClass().getName().equals("areahint.gui.TitleEditorScreen"))
                    throw new IllegalStateException("不在跳字编辑器");
                double start = request.get("start").getAsDouble(), end = request.get("end").getAsDouble();
                double row = request.get("y").getAsDouble();
                double endRow = request.has("endY") ? request.get("endY").getAsDouble() : row;
                int index = request.has("button") ? request.get("button").getAsInt() : 0;
                String[] buttons = {"MOUSE_BUTTON_LEFT", "MOUSE_BUTTON_RIGHT", "MOUSE_BUTTON_MIDDLE"};
                if (index < 0 || index >= buttons.length) throw new IllegalArgumentException("鼠标键无效");
                int which = keyCode(false, buttons[index], index, index);
                if (!mouse(screen,start,row,true,false,which)) return false;
                try {
                    return start == end && row == endRow || dragTitleHead(screen,end,endRow,end-start,endRow-row,which);
                } finally {
                    mouse(screen,end,endRow,false,false,which);
                }
            case "drop-title-audio":
            case "drop-title-font":
            case "drop-title-image":
            case "drop-title-svg":
            case "drop-title-layer-font":
            case "drop-title-project":
                // 只投递本轮隔离实例中的测试文件，走游戏屏幕实际拖放回调。
                boolean settings = action.equals("drop-title-font");
                if (!screen.getClass().getSimpleName().equals(settings ? "AreasHintConfigScreen" : "TitleEditorScreen"))
                    throw new IllegalStateException("不在目标页面");
                String extension = action.equals("drop-title-project") ? "areahints" : action.equals("drop-title-svg") ? "svg"
                        : action.equals("drop-title-image") ? "png" : "ttf";
                java.nio.file.Path fixture = action.equals("drop-title-audio") ? java.nio.file.Paths.get("title-sample.wav")
                        : java.nio.file.Paths.get("ingame-test", "title-sample." + extension);
                for (Method method : screen.getClass().getDeclaredMethods()) {
                    if (java.lang.reflect.Modifier.isPublic(method.getModifiers()) && method.getReturnType()==void.class
                            && Arrays.equals(method.getParameterTypes(),new Class<?>[]{List.class})) {
                        method.invoke(screen, Collections.singletonList(fixture));
                        return true;
                    }
                }
                throw new IllegalStateException("未找到文件拖放回调");
            case "click":
                double x, y;
                if (request.has("widgetId")) {
                    JsonObject found=null;
                    for (JsonElement item : new Snapshot(game,screen).widgets) {
                        JsonObject widget=item.getAsJsonObject();
                        if (request.get("widgetId").equals(widget.get("id"))) { found=widget; break; }
                    }
                    if (found==null || !found.get("hit").getAsBoolean())
                        throw new IllegalStateException("控件不存在、被遮挡或已禁用：" + request.get("widgetId"));
                    x=found.get("clickX").getAsDouble(); y=found.get("clickY").getAsDouble();
                } else { x=request.get("x").getAsDouble(); y=request.get("y").getAsDouble(); }
                boolean accepted = mouse(screen,x,y,true,classic);
                Object releaseScreen = GameClient.screen(game);
                if (releaseScreen!=null) mouse(releaseScreen,x,y,false,legacy(releaseScreen));
                return accepted;
            case "scroll":
                scroll(screen,request.get("x").getAsDouble(),request.get("y").getAsDouble(),request.get("amount").getAsDouble());
                return true;
            case "back":
                sendKey(screen, classic, "KEY_ESCAPE", 1, 256);
                return true;
            case "enter":
                sendKey(screen, classic, "KEY_RETURN", 28, 257);
                return true;
            case "text":
                for (int cp : request.get("text").getAsString().codePoints().toArray()) type(screen,cp,classic);
                return true;
            case "clear":
                Snapshot state=new Snapshot(game,screen);
                for (JsonElement e:state.widgets) {
                    JsonObject node=e.getAsJsonObject();
                    if ("text".equals(node.get("kind").getAsString()) && node.has("focused") && node.get("focused").getAsBoolean()) {
                        sendKey(screen, classic, "KEY_END", 207, 269);
                        int length=node.get("value").getAsString().length();
                        for (int i=0;i<length;i++) sendKey(screen, classic, "KEY_BACKSPACE", 14, 259);
                        return true;
                    }
                }
                throw new IllegalStateException("没有已聚焦的文本输入框");
            default: throw new IllegalArgumentException("未知的 GUI 操作 " + action);
        }
    }

    /** 仅恢复当前测试进程创建的窗口，尺寸最终由下一次游戏帧独立读取。 */
    private static void restoreWindow(Object game, int width, int height) throws Exception {
        Object window = property(game, new String[]{"getWindow","getMainWindow","method_22683","m_91268_","func_228018_at_"}, "mainWindow", "field_195558_d");
        if (window == null) {
            Object mode = Reflect.type("org.lwjgl.opengl.DisplayMode").getConstructor(int.class, int.class).newInstance(width, height);
            Reflect.call(Reflect.type("org.lwjgl.opengl.Display"), new String[]{"setDisplayMode"}, mode);
            return;
        }
        Object handle = property(window, new String[]{"getHandle","getWindow","handle","method_4490","m_85439_","func_198092_i"});
        try {
            Class<?> glfw = Reflect.type("org.lwjgl.glfw.GLFW");
            // 只对当前 OpenGL 上下文所属的 GLFW 窗口发送恢复事件，SDL 使用游戏自己的窗口接口。
            if (handle instanceof Long && (Long)handle != 0 && handle.equals(Reflect.get(glfw, "glfwGetCurrentContext"))) {
                Reflect.call(glfw, new String[]{"glfwRestoreWindow"}, handle);
                Reflect.call(glfw, new String[]{"glfwSetWindowSize"}, handle, width, height);
                return;
            }
        } catch (ClassNotFoundException | IllegalStateException unusedGlfw) {
            // 当前运行时没有使用 GLFW。
        }
        Reflect.call(window, new String[]{"setWindowedSize","setWindowed","method_36813","m_166462_"}, width, height);
    }

    private static JsonObject screenBases(JsonObject request) throws ClassNotFoundException {
        Class<?> base = Reflect.type("net.minecraft.client.gui.screens.Screen", "net.minecraft.class_437",
                "net.minecraft.client.gui.screen.Screen", "net.minecraft.client.gui.GuiScreen");
        JsonArray matches = new JsonArray(), unresolved = new JsonArray();
        for (JsonElement item : request.getAsJsonArray("names")) {
            String name = item.getAsString().replace('/', '.');
            try {
                // 只解析父类的类型关系，不实例化界面或触发可选联动的静态初始化。
                if (base.isAssignableFrom(Reflect.type(name))) matches.add(new JsonPrimitive(name));
            } catch (ClassNotFoundException | LinkageError missingOptionalClass) {
                unresolved.add(new JsonPrimitive(name));
            }
        }
        JsonObject result = new JsonObject();
        result.add("screens", matches);
        result.add("unresolved", unresolved);
        return result;
    }

    private static int luminance(int rgb) {
        return (54 * (rgb >>> 16 & 255) + 183 * (rgb >>> 8 & 255) + 19 * (rgb & 255)) / 256;
    }

    /** 检查按钮中央的字形亮笔画与暗背景的相邻边缘，忽略四周的常亮控件边框。 */
    private static JsonObject buttonInk(JsonObject request) throws Exception {
        BufferedImage image = ImageIO.read(FrameCapture.file(request.get("frame").getAsString()).toFile());
        if (image == null) throw new IllegalArgumentException("按钮证据不是 PNG 图像");
        int guiWidth = request.get("guiWidth").getAsInt(), guiHeight = request.get("guiHeight").getAsInt();
        if (guiWidth <= 0 || guiHeight <= 0) throw new IllegalArgumentException("无效的 GUI 尺寸");
        double sx = (double)image.getWidth()/guiWidth, sy = (double)image.getHeight()/guiHeight;
        int dx = Math.max(1,(int)Math.round(sx)), dy = Math.max(1,(int)Math.round(sy));
        JsonArray buttons = new JsonArray();
        for (JsonElement entry : request.getAsJsonArray("widgets")) {
            JsonObject widget = entry.getAsJsonObject();
            int x=widget.get("x").getAsInt(), y=widget.get("y").getAsInt();
            int w=widget.get("width").getAsInt(), h=widget.get("height").getAsInt();
            double halfWidth=Math.min(w/2.0-3,widget.get("textWidth").getAsInt()/2.0+1);
            double halfHeight=Math.min(h/2.0-3,5);
            int left=Math.max(dx,(int)Math.floor((x+w/2.0-halfWidth)*sx));
            int right=Math.min(image.getWidth()-dx,(int)Math.ceil((x+w/2.0+halfWidth)*sx));
            int top=Math.max(dy,(int)Math.floor((y+h/2.0-halfHeight)*sy));
            int bottom=Math.min(image.getHeight()-dy,(int)Math.ceil((y+h/2.0+halfHeight)*sy));
            java.util.BitSet columns = new java.util.BitSet(image.getWidth());
            int count=0, rows=0, maxRuns=0;
            for (int py=top; py<bottom; py++) {
                boolean rowInk=false, previousBright=false;
                int runs=0;
                for (int px=left; px<right; px++) {
                    int center=luminance(image.getRGB(px,py));
                    boolean bright=center>=176;
                    if (bright && !previousBright) runs++;
                    previousBright=bright;
                    if (!bright) continue;
                    int neighbor = Math.min(Math.min(luminance(image.getRGB(px-dx,py)),luminance(image.getRGB(px+dx,py))),
                            Math.min(luminance(image.getRGB(px,py-dy)),luminance(image.getRGB(px,py+dy))));
                    if (center-neighbor>=60) {
                        count++;
                        rowInk=true;
                        columns.set(px);
                    }
                }
                if (rowInk) rows++;
                maxRuns=Math.max(maxRuns,runs);
            }
            JsonObject metrics=new JsonObject();
            metrics.add("id",widget.get("id"));
            metrics.addProperty("inkPixels",count); metrics.addProperty("glyphRows",rows);
            metrics.addProperty("glyphColumns",columns.cardinality()); metrics.addProperty("maxRuns",maxRuns);
            metrics.addProperty("scaleX",sx); metrics.addProperty("scaleY",sy);
            buttons.add(metrics);
        }
        JsonObject result=new JsonObject();
        result.addProperty("width",image.getWidth()); result.addProperty("height",image.getHeight());
        result.add("buttons",buttons);
        return result;
    }

    private static int keyCode(boolean classic, String name, int lwjgl2, int glfw) throws ReflectiveOperationException {
        if (classic) return lwjgl2;
        try {
            // SDL 使用硬件扫描码而非 GLFW 键码，优先取实际客户端的输入常量。
            return ((Number) Reflect.field(Reflect.type("com.mojang.blaze3d.platform.InputConstants"), name)).intValue();
        } catch (ClassNotFoundException | NoSuchFieldException older) {
            return glfw;
        }
    }

    private static void sendKey(Object screen, boolean classic, String name, int lwjgl2, int glfw) throws ReflectiveOperationException {
        int key = keyCode(classic, name, lwjgl2, glfw);
        if (!classic && key != glfw) {
            Class<?> keyboard = Reflect.type("org.lwjgl.sdl.SDLKeyboard");
            // SDL 的 EditBox 用第二个逻辑键码进行文本编辑，屏幕热键使用第一个物理键码。
            int shortcut = ((Number)Reflect.call(keyboard, new String[]{"SDL_GetKeyFromScancode"}, key, (short)0, false)).intValue();
            Object input = Reflect.type("net.minecraft.client.input.KeyEvent").getConstructor(int.class,int.class,int.class)
                    .newInstance(key, shortcut, 0);
            Reflect.call(screen,new String[]{"keyPressed"},input);
        } else {
            GameKeys.sendToScreen(screen, key);
        }
    }

    /** 世界风险/实验性设置确认页：触发其确认回调（等价于点击“我知道该怎么做”）。 */
    static void confirmWorldRisk(Object screen) throws Exception {
        for (Class<?> c = screen.getClass(); c != null; c = c.getSuperclass()) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                try {
                    java.lang.reflect.Method accept = f.getType().getMethod("accept", boolean.class);
                    f.setAccessible(true);
                    Object callback = f.get(screen);
                    if (callback != null) { accept.invoke(callback, true); return; }
                } catch (NoSuchMethodException ignored) {}
            }
        }
        // 无布尔回调（如 BackupConfirmScreen）：点击非取消的继续/加载按钮。
        for (Object child : children(screen)) {
            Object message = property(child, new String[]{"getMessage", "func_230458_i_"}, "message", "field_230684_a_");
            String text = label(message);
            String low = text.toLowerCase();
            if (low.contains("cancel") || low.contains("back") || text.contains("取消") || text.contains("返回")) continue;
            if (Boolean.FALSE.equals(field(child,"active","field_230693_o_")) ||
                    Boolean.FALSE.equals(field(child,"visible","field_230694_p_"))) continue;
            Rect button = bounds(child);
            if (button == null) continue;
            double x = button.x + button.w/2.0, y = button.y + button.h/2.0;
            if (hover(screen,x,y) != child) continue;
            if (mouse(screen,x,y,true,false)) return;
        }
        throw new IllegalStateException("确认页没有可用的确认回调");
    }

    /** 只在 Forge 已确认没有加载错误时，通过本机版本的真实“继续启动”按钮处理警告。 */
    static void continueClassicForgeWarning(Object screen) throws Exception {
        // 不同 Forge 代际/语言下继续按钮文案不一，收集本机译文与常见标签逐一匹配。
        java.util.List<String> accept = new java.util.ArrayList<>();
        try {
            accept.add((String) Reflect.call(Reflect.type("net.minecraftforge.fml.ForgeI18n"),
                    new String[]{"parseMessage"}, "fml.button.continue.launch", new Object[0]));
        } catch (ReflectiveOperationException | LinkageError ignored) {}
        accept.addAll(java.util.Arrays.asList("我知道该怎么做", "继续启动", "继续加载", "继续", "Continue",
                "I know what I'm doing", "Proceed", "Load Anyway"));
        for (Object child : children(screen)) {
            Object message = property(child, new String[]{"getMessage", "func_230458_i_"}, "message", "field_230684_a_");
            String text = label(message);
            boolean match = false;
            for (String candidate : accept) {
                if (candidate == null || candidate.isEmpty()) continue;
                if (text.equals(candidate) || text.contains(candidate)) { match = true; break; }
            }
            if (!match) continue;
            if (Boolean.FALSE.equals(field(child,"active","field_230693_o_")) ||
                    Boolean.FALSE.equals(field(child,"visible","field_230694_p_"))) continue;
            Rect button = bounds(child);
            if (button == null) continue;
            double x = button.x + button.w/2.0, y = button.y + button.h/2.0;
            if (hover(screen,x,y) != child) continue;
            if (mouse(screen,x,y,true,false)) return;
        }
        throw new IllegalStateException("Forge 警告页上没有可命中的继续启动按钮");
    }

    private static boolean mouse(Object screen,double x,double y,boolean press,boolean classic) throws Exception {
        return mouse(screen,x,y,press,classic,classic ? 0 : keyCode(false,"MOUSE_BUTTON_LEFT",0,0));
    }

    private static boolean mouse(Object screen,double x,double y,boolean press,boolean classic,int which) throws Exception {
        String[] names=press ? CLICK : RELEASE;
        if (classic) {
            Reflect.call(screen,names,(int)x,(int)y,which);
            return true;
        }
        try {
            return !Boolean.FALSE.equals(Reflect.call(screen,names,x,y,which));
        } catch (NoSuchMethodException records) {
            // 1.21.9 之后界面接收 Click/MouseButtonEvent 和其按键记录。
            for (Method method : screen.getClass().getMethods()) {
                Class<?>[] types=method.getParameterTypes();
                if (!Arrays.asList(names).contains(method.getName()) || types.length!=(press?2:1)) continue;
                for (Constructor<?> factory:types[0].getConstructors()) {
                    Class<?>[] args=factory.getParameterTypes();
                    if (args.length!=3 || args[0]!=double.class || args[1]!=double.class) continue;
                    Object button=args[2].getConstructor(int.class,int.class).newInstance(which,0);
                    Object click=factory.newInstance(x,y,button);
                    return !Boolean.FALSE.equals(Reflect.call(screen,names,press ? new Object[]{click,false} : new Object[]{click}));
                }
            }
            throw records;
        }
    }

    private static boolean dragTitleHead(Object screen,double x,double y,double dx,double dy,int which) throws Exception {
        // 按事件签名识别本屏幕唯一的拖动覆盖方法，兼容旧坐标参数和 1.21.9 起的鼠标事件记录。
        for (Method method : screen.getClass().getDeclaredMethods()) {
            if (method.getReturnType()!=boolean.class || !java.lang.reflect.Modifier.isPublic(method.getModifiers())) continue;
            Class<?>[] args = method.getParameterTypes();
            if (Arrays.equals(args,new Class<?>[]{double.class,double.class,int.class,double.class,double.class}))
                return (Boolean)method.invoke(screen,x,y,which,dx,dy);
            if (args.length!=3 || args[0].isPrimitive() || args[1]!=double.class || args[2]!=double.class) continue;
            for (Constructor<?> factory : args[0].getConstructors()) {
                Class<?>[] fields = factory.getParameterTypes();
                if (fields.length!=3 || fields[0]!=double.class || fields[1]!=double.class) continue;
                Object button = fields[2].getConstructor(int.class,int.class).newInstance(which,0);
                return (Boolean)method.invoke(screen,factory.newInstance(x,y,button),dx,dy);
            }
        }
        throw new NoSuchMethodException("跳字编辑器缺少鼠标拖动事件");
    }

    private static void scroll(Object screen,double x,double y,double amount) throws Exception {
        if (screen.getClass().getName().equals("areahint.classic.LegacyMenuScreen")) {
            // 该界面从 LWJGL2 鼠标滚轮累加器在下一帧读取实际滚动。
            Class<?> mouse=Reflect.type("org.lwjgl.input.Mouse");
            Reflect.set(mouse,((Number)Reflect.field(mouse,"dwheel")).intValue()+(int)(120*amount),"dwheel");
            return;
        }
        try {
            Reflect.call(screen,SCROLL,x,y,0.0,amount);
        } catch (NoSuchMethodException oldWidth) {
            try {
                Reflect.call(screen,SCROLL,x,y,amount);
            } catch (NoSuchMethodException legacyInput) {
                if (!"xaero.map.gui.GuiMap".equals(screen.getClass().getName())) throw legacyInput;
                // LWJGL2 的 Xaero 在收到原生滚轮事件后以滚动档数和输入类型 0 调用此入口。
                Reflect.call(screen, new String[]{"changeZoom"}, amount, 0);
            }
        }
    }

    private static void type(Object screen,int codepoint,boolean classic) throws Exception {
        if (classic) {
            for (char chr:Character.toChars(codepoint)) Reflect.call(screen,new String[]{"keyTyped","func_73869_a"},chr,0);
            return;
        }
        try {
            for (char chr:Character.toChars(codepoint)) Reflect.call(screen,CHAR,chr,0);
        } catch (NoSuchMethodException records) {
            for (Method method:screen.getClass().getMethods()) {
                if (!Arrays.asList(CHAR).contains(method.getName()) || method.getParameterTypes().length!=1) continue;
                Object input;
                Class<?> type = method.getParameterTypes()[0];
                try { input=type.getConstructor(int.class,int.class).newInstance(codepoint,0); }
                catch (NoSuchMethodException sdl) { input=type.getConstructor(int.class).newInstance(codepoint); }
                Reflect.call(screen,CHAR,input);
                return;
            }
            throw records;
        }
    }
}
