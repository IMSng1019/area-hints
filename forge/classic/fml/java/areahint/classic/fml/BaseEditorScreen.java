package areahint.classic.fml;

import areahint.classic.ClassicCanvas;
import areahint.classic.ClassicEditor;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.util.text.TranslationTextComponent;

/** 两个 Forge 版本共用的域名选择、网格操作和属性表单。 */
abstract class BaseEditorScreen extends Screen {
    private static final String[] FIELDS = {"name", "surfacename", "color", "level", "base-name", "min", "max", "subtitle", "subtitlecolor", "description"};
    private static final String[] LABELS = {"vizedit.ui.name", "vizedit.ui.surface", "vizedit.ui.color", "vizedit.ui.level",
            "vizedit.ui.parent", "vizedit.ui.min", "vizedit.ui.max", "vizedit.properties.subtitle", "vizedit.properties.subtitle_color", "vizedit.properties.description"};
    private final ClassicEditor model = ClientEditor.EDITOR;
    private final ClassicCanvas canvas;
    private final TextFieldWidget[] inputs = new TextFieldWidget[FIELDS.length];
    private final String[] initial = new String[FIELDS.length];
    private boolean properties;
    private boolean drawing;
    private boolean confirmDelete;
    private int selection = -1;
    private int row;

    BaseEditorScreen() {
        super(new TranslationTextComponent("vizedit.ui.title"));
        Minecraft mc = Minecraft.getInstance();
        canvas = new ClassicCanvas(ClientPlatform.x(mc), ClientPlatform.z(mc));
        canvas.fit(model.draft().getAsJsonArray("vertices"));
        String selected = model.draft().get("name").getAsString();
        for (int i = 0; i < model.areas().size(); i++) {
            if (selected.equals(model.areas().get(i).get("name").getAsString())) selection = i;
        }
    }

    void showProperties() { properties = true; }

    abstract void button(int x, int y, int w, String label, Runnable action);
    abstract TextFieldWidget field(int x, int y, int w, String label);
    abstract void box(int l, int t, int r, int b, int color);
    abstract void label(String text, int x, int y, int color);

    @Override protected void init() {
        // 保留窗口大小调整前尚未提交的文字。
        if (inputs[0] != null) flush();
        java.util.Arrays.fill(inputs, null);
        row = Math.max(21, Math.min(31, (height - 76) / 5));
        button(5, 4, 22, "<", () -> select(-1));
        button(29, 4, 22, ">", () -> select(1));
        button(54, 4, 44, ClientPresentation.label("vizedit.ui.new"), () -> choose(null));
        if (properties && selection >= 0) {
            button(width-167,4,80,ClientPresentation.label(confirmDelete ? "vizedit.ui.confirm" : "vizedit.ui.delete"),() -> {
                if (!confirmDelete) { confirmDelete=true; rebuild(); }
                else if (!EditorChannel.toServer(EditorChannel.SAVE,model.dimension(),model.requestDelete()))
                    ClientEditor.message = "vizedit.error.size";
            });
        }
        button(width-84, 4, 79, ClientPresentation.label(properties ? "vizedit.ui.grid" : "vizedit.ui.properties"), () -> {
            if (!flush()) return;
            properties = !properties;
            rebuild();
        });
        int cell = (width - 10) / 3;
        if (!properties) {
            int toolWidth = (width - 10) / 3;
            button(5, 26, toolWidth-2, ClientPresentation.label(canvas.toolKey()), () -> { canvas.nextTool(); rebuild(); });
            button(5+toolWidth, 26, toolWidth-2, ClientPresentation.label("vizedit.ui.undo"), () -> canvas.undo(vertices()));
            button(5+toolWidth*2, 26, toolWidth-2, ClientPresentation.label("vizedit.ui.redo"), () -> canvas.redo(vertices()));
        }
        button(5, height-23, cell-2, ClientPresentation.label("commandui.easyadd.record.title"), () -> {
            if (!flush()) return;
            ClientEditor.recording = true;
            minecraft.displayGuiScreen(null);
            ClientEditor.notifyRecording();
        });
        button(5+cell, height-23, cell-2, ClientPresentation.label("vizedit.ui.save"), this::save);
        button(5+cell*2, height-23, cell-2, ClientPresentation.label("vizedit.ui.close"), this::onClose);
        if (!properties) return;
        JsonObject data = model.draft();
        for (int i=0; i<FIELDS.length; i++) {
            String key = FIELDS[i];
            int x = 7 + (i%2)*(width/2);
            TextFieldWidget edit = field(x, 38 + (i/2)*row, width/2-16, ClientPresentation.label(LABELS[i]));
            JsonObject owner = i == 5 || i == 6 ? altitude(data) : data;
            edit.setMaxStringLength(32767);
            edit.setText(owner.has(key) && owner.get(key).isJsonPrimitive() ? owner.get(key).getAsString() : "");
            if ("description".equals(key)) edit.setText(model.description().replace("\n","\\n"));
            initial[i] = edit.getText();
            inputs[i] = edit;
        }
    }

    private static JsonObject altitude(JsonObject data) {
        return data.has("altitude") && data.get("altitude").isJsonObject() ? data.getAsJsonObject("altitude") : new JsonObject();
    }

    private void select(int delta) {
        int size = model.areas().size();
        if (size == 0) return;
        selection = Math.floorMod(selection + delta, size);
        choose(model.areas().get(selection).get("name").getAsString());
    }

    private void choose(String name) {
        model.select(name);
        confirmDelete = false;
        canvas.forgetHistory();
        java.util.Arrays.fill(inputs, null);
        if (name == null) selection = -1;
        canvas.fit(model.draft().getAsJsonArray("vertices"));
        properties = name == null;
        ClientEditor.message = "";
        rebuild();
    }

    private void rebuild() { init(minecraft, width, height); }
    private JsonArray vertices() { return model.draft().getAsJsonArray("vertices"); }

    private boolean flush() {
        if (!properties || inputs[0] == null) return true;
        JsonObject data = model.draft();
        JsonObject alt = altitude(data);
        try {
            for (int i=0; i<FIELDS.length; i++) {
                String key = FIELDS[i], value = inputs[i].getText().trim();
                // 用户未改动的原始字段保留原类型、空值和完整长度。
                if (inputs[i].getText().equals(initial[i])) continue;
                if ("description".equals(key)) model.setDescription(value.replace("\\n","\n"));
                else if (i == 3) data.addProperty(key, Integer.parseInt(value));
                else if (i == 5 || i == 6) {
                    if (!value.isEmpty()) alt.addProperty(key, Double.parseDouble(value));
                    else alt.remove(key);
                } else if (value.isEmpty() && i != 0) data.remove(key);
                else data.addProperty(key, value);
            }
            if (!alt.entrySet().isEmpty()) data.add("altitude", alt);
            else data.remove("altitude");
            return true;
        } catch (NumberFormatException invalid) {
            ClientEditor.message = "vizedit.error.level";
            return false;
        }
    }

    private void save() {
        if (!flush()) return;
        if (model.draft().get("name").getAsString().trim().isEmpty()) {
            properties = true;
            rebuild();
            ClientEditor.message = "commandui.easyadd.error.name_empty";
        } else if (model.draft().getAsJsonArray("vertices").size() < 3) {
            ClientEditor.message = "easyadd.error.record";
        } else if (EditorChannel.toServer(EditorChannel.SAVE, model.dimension(), model.request())) {
            ClientEditor.message = "vizedit.ui.busy";
        } else ClientEditor.message = "vizedit.error.size";
    }

    void drawContent() {
        box(0,0,width,height,0xff17212a);
        String name = model.draft().get("name").getAsString();
        label(font.trimStringToWidth(name, Math.max(0,width-(properties && selection >= 0 ? 273 : 190))), 103, 10, 0xffffffff);
        if (properties) {
            for (int i=0; i<FIELDS.length; i++)
                label(ClientPresentation.label(LABELS[i]), 7+(i%2)*(width/2), 28+(i/2)*row, 0xffdddddd);
        } else {
            canvas.draw(new ClassicCanvas.Painter() {
                public void fill(int l,int t,int r,int b,int color) { box(l,t,r,b,color); }
                public void text(String text,int x,int y,int color) { label(text,x,y,color); }
                public void line(int x,int y,int endX,int endY,int color) {
                    if (x==endX || y==endY) { box(Math.min(x,endX), Math.min(y,endY), Math.max(x,endX)+1, Math.max(y,endY)+1,color); return; }
                    int steps = Math.max(Math.abs(endX-x), Math.abs(endY-y));
                    for (int i=0;i<=steps;i++) {
                        int px=x+(endX-x)*i/steps, py=y+(endY-y)*i/steps;
                        box(px,py,px+1,py+1,color);
                    }
                }
            }, 5,47,width-5,height-39,model.areas(),vertices());
        }
        if (!ClientEditor.message.isEmpty()) label(ClientPresentation.label(ClientEditor.message),6,height-36,0xffffdb80);
    }

    private boolean overGrid(double x, double y) { return !properties && x>=5 && x<width-5 && y>=47 && y<height-39; }

    @Override public boolean mouseClicked(double x, double y, int btn) {
        if (!overGrid(x,y)) return super.mouseClicked(x,y,btn);
        if (btn==0 || btn==1) {
            canvas.press(vertices(), (int)x,(int)y,btn==1);
            drawing = true;
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x,double y,double amount) {
        if (!overGrid(x,y)) return super.mouseScrolled(x,y,amount);
        canvas.zoom(amount,(int)x,(int)y);
        return true;
    }

    @Override public boolean mouseDragged(double x,double y,int btn,double dx,double dy) {
        if (!overGrid(x,y)) return super.mouseDragged(x,y,btn,dx,dy);
        if (btn==2) canvas.pan((int)Math.round(dx),(int)Math.round(dy));
        else if (drawing) canvas.drag((int)x,(int)y);
        return true;
    }

    @Override public boolean mouseReleased(double x,double y,int btn) {
        if (!properties && drawing && (btn==0 || btn==1)) {
            drawing = false;
            canvas.release(vertices(), (int)Math.max(5,Math.min(width-6,x)), (int)Math.max(47,Math.min(height-40,y)));
            if (!canvas.errorKey().isEmpty()) ClientEditor.message = canvas.errorKey();
        }
        return super.mouseReleased(x,y,btn);
    }

    @Override public boolean isPauseScreen() { return false; }
}
