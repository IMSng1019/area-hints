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
    private Runnable confirmAction;
    private String dialog;
    private boolean searching;
    private TextFieldWidget search;
    private String query="";
    private int listOffset;
    private boolean space;

    BaseEditorScreen() {
        super(new TranslationTextComponent("vizedit.ui.title"));
        Minecraft mc = Minecraft.getInstance();
        canvas = new ClassicCanvas(ClientPlatform.x(mc), ClientPlatform.z(mc));
        canvas.setTerrain(ClassicClientSurface::read);
        canvas.fit(model.draft().getAsJsonArray("vertices"));
        canvas.setTarget(model.targetName());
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
        if (dialog!=null) {
            button(6,height-24,width/2-9,ClientPresentation.label("vizedit.ui.confirm"),() -> {
                if (ClientEditor.busy) return;
                if (confirmAction!=null) confirmAction.run();
            });
            button(width/2+3,height-24,width/2-9,ClientPresentation.label("vizedit.ui.continue"),() -> { if (!ClientEditor.busy) { dialog=null; rebuild(); } });
            return;
        }
        if (searching) { buildSearch(); return; }
        row = Math.max(21, Math.min(31, (height - 76) / 5));
        button(5, 4, 22, "<", () -> select(-1));
        button(29, 4, 22, ">", () -> select(1));
        button(54,4,44,ClientPresentation.label("vizedit.ui.new"),() -> guard(() -> choose(null)));
        if (!properties) button(100,4,Math.min(90,Math.max(40,width-188)),ClientPresentation.label("vizedit.ui.search"),() -> {
            searching=true; listOffset=model.tree.reveal(model.targetName()); query=""; rebuild();
        });
        if (properties && selection >= 0) {
            button(width-167,4,80,ClientPresentation.label(confirmDelete ? "vizedit.ui.confirm" : "vizedit.ui.delete"),() -> {
                if (!confirmDelete) { confirmDelete=true; rebuild(); }
                else ClientEditor.submit(model.requestDelete());
            });
        }
        button(width-84, 4, 79, ClientPresentation.label(properties ? "vizedit.ui.grid" : "vizedit.ui.properties"), () -> {
            if (!flush()) return;
            properties = !properties;
            rebuild();
        });
        int cell = (width - 10) / 3;
        if (!properties) {
            int toolWidth = (width - 10) / 4;
            button(5, 26, toolWidth-2, ClientPresentation.label(canvas.toolKey()), () -> { canvas.nextTool(); rebuild(); });
            button(5+toolWidth, 26, toolWidth-2, ClientPresentation.label("vizedit.ui.undo"), () -> canvas.undo(vertices()));
            button(5+toolWidth*2, 26, toolWidth-2, ClientPresentation.label("vizedit.ui.redo"), () -> canvas.redo(vertices()));
            button(5+toolWidth*3,26,toolWidth-2,ClientPresentation.label("vizedit.ui.simplify"),() -> canvas.simplify(vertices()));
        }
        button(5, height-23, cell-2, ClientPresentation.label("commandui.easyadd.record.title"), () -> {
            if (!flush() || ClientEditor.busy) return;
            if (!canvas.pendingIssue().isEmpty()) { ClientEditor.message=canvas.pendingIssue(); return; }
            ClientEditor.recording = true;
            minecraft.displayGuiScreen(null);
            ClientEditor.notifyRecording();
        });
        button(5+cell, height-23, cell-2, ClientPresentation.label("vizedit.ui.save"), this::save);
        button(5+cell*2, height-23, cell-2, ClientPresentation.label("vizedit.ui.close"), this::requestClose);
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

    private void buildSearch() {
        search=field(6,12,width-12,ClientPresentation.label("vizedit.ui.search"));
        search.setMaxStringLength(256); search.setText(query);
        java.util.List<areahint.classic.ClassicAreaTree.Row> rows=model.tree.rows(query);
        int count=Math.max(1,(height-60)/21);
        listOffset=Math.max(0,Math.min(Math.max(0,rows.size()-count),listOffset));
        for (int i=0;i<count && i+listOffset<rows.size();i++) {
            areahint.classic.ClassicAreaTree.Row result=rows.get(i+listOffset);
            int left=6+result.indent(width), y=33+i*21;
            if (result.branch && query.trim().isEmpty())
                button(left,y,19,model.tree.folded(result.name) ? "+" : "−",() -> { model.tree.toggle(result.name); rebuild(); });
            left+=20;
            button(left,y,width-left-6,result.display,() -> guard(() -> choose(result.name)));
        }
        button(6,height-24,36,"<",() -> { listOffset-=count; rebuild(); });
        button(46,height-24,36,">",() -> { listOffset+=count; rebuild(); });
        button(width-80,height-24,74,ClientPresentation.label("vizedit.ui.back"),() -> { searching=false; rebuild(); });
    }
    private void guard(Runnable action) {
        if (ClientEditor.busy) return;
        if (model.changed() || !canvas.pendingIssue().isEmpty()) {
            dialog="vizedit.ui.unsaved";
            confirmAction=() -> { dialog=null; action.run(); };
            rebuild();
        } else action.run();
    }
    private void select(int delta) {
        int size = model.areas().size();
        if (size == 0) return;
        String next = model.areas().get(Math.floorMod(selection+delta,size)).get("name").getAsString();
        guard(() -> choose(next));
    }

    private void choose(String name) {
        model.select(name);
        searching=false;
        canvas.setTarget(name);
        selection=model.areas().indexOf(model.areas().stream().filter(a -> a.get("name").getAsString().equals(name)).findFirst().orElse(null));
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
        if (!flush() || ClientEditor.busy) return;
        if (!canvas.pendingIssue().isEmpty()) { ClientEditor.message=canvas.pendingIssue(); return; }
        if (model.draft().get("name").getAsString().trim().isEmpty()) {
            properties = true;
            rebuild();
            ClientEditor.message = "commandui.easyadd.error.name_empty";
        } else if (model.geometryChanged() && !canvas.prepare(vertices())) {
            ClientEditor.message = canvas.errorKey();
        } else {
            dialog="vizedit.ui.review";
            confirmAction=() -> ClientEditor.submit(model.request());
            rebuild();
        }
    }

    void drawContent() {
        box(0,0,width,height,0xff17212a);
        if (dialog!=null) {
            label(ClientPresentation.label(dialog),6,16,0xffffd15b);
            int y=35;
            for (String line : model.review()) {
                if (y+10>=height-38) break;
                label(font.trimStringToWidth(line,width-12),6,y,0xffeeeeee);
                y+=12;
            }
            if (!ClientEditor.message.isEmpty()) label(ClientPresentation.label(ClientEditor.message),6,height-36,0xffffdb80);
            return;
        }
        if (searching) return;
        String name = model.draft().get("name").getAsString();
        label(font.trimStringToWidth(name, Math.max(0,width-(properties && selection >= 0 ? 273 : 190))), 103, 10, 0xffffffff);
        if (properties) {
            for (int i=0; i<FIELDS.length; i++)
                label(ClientPresentation.label(LABELS[i]), 7+(i%2)*(width/2), 28+(i/2)*row, 0xffdddddd);
        } else {
            canvas.draftContext(model.draft(),model.targetName());
            canvas.draw(new ClassicCanvas.Painter() {
                public void terrain(double west,double north,double scale,int l,int t,int r,int b) {
                    areahint.classic.xaero.ClassicMapTerrain.draw(minecraft.world,model.dimension(),west,north,scale,l,t,r,b);
                }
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
            int w=Math.min(128,width/2);
            box(5,height-58,w+5,height-40,0xff344552);
            String brush=ClientPresentation.label("vizedit.ui.brush_width").replace("%s",String.valueOf(canvas.brushWidth()));
            label(font.trimStringToWidth(brush,w-8),9,height-54,0xffffffff);
            if (areahint.classic.xaero.ClassicMapTerrain.available()) {
                box(width-84,height-58,width-5,height-40,0xff344552);
                label(ClientPresentation.label(canvas.terrainToggleKey()),width-79,height-54,0xffffffff);
            }
        }
        if (!ClientEditor.message.isEmpty()) label(ClientPresentation.label(ClientEditor.message),6,height-36,0xffffdb80);
    }

    private boolean overGrid(double x, double y) { return !properties && x>=5 && x<width-5 && y>=47 && y<height-39; }

    @Override public boolean mouseClicked(double x, double y, int btn) {
        if (ClientEditor.busy) return true;
        if (dialog!=null || searching || !overGrid(x,y)) return super.mouseClicked(x,y,btn);
        modifiers();
        if (btn == 0 && x >= width-84 && x < width-5 && y >= height-58 && y < height-40
                && areahint.classic.xaero.ClassicMapTerrain.available()) {
            canvas.toggleTerrain();
            return true;
        }
        if (space && btn==0) return true;
        if (btn==0 || btn==1) {
            if (x<=Math.min(128,width/2)+5 && y>=height-58 && y<height-40) {
                canvas.brushWidth(canvas.brushWidth()+(btn==0 ? 1 : -1)*(hasShiftDown() ? 8 : 1)); return true;
            }
        }
        if (btn==0 || btn==1) {
            canvas.press(vertices(), (int)x,(int)y,btn==1);
            drawing = true;
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x,double y,double amount) {
        if (searching && dialog==null) { listOffset -= (int)Math.signum(amount); rebuild(); return true; }
        if (dialog!=null || !overGrid(x,y)) return super.mouseScrolled(x,y,amount);
        canvas.zoom(amount,(int)x,(int)y);
        return true;
    }

    @Override public boolean mouseDragged(double x,double y,int btn,double dx,double dy) {
        if (!overGrid(x,y)) return super.mouseDragged(x,y,btn,dx,dy);
        if (dialog!=null || searching) return super.mouseDragged(x,y,btn,dx,dy);
        modifiers();
        if (btn==2 || space) canvas.pan((int)Math.round(dx),(int)Math.round(dy));
        else if (drawing) canvas.drag((int)x,(int)y);
        return true;
    }

    @Override public boolean mouseReleased(double x,double y,int btn) {
        if (!properties && drawing && (btn==0 || btn==1)) {
            modifiers();
            drawing = false;
            canvas.release(vertices(), (int)Math.max(5,Math.min(width-6,x)), (int)Math.max(47,Math.min(height-40,y)));
            if (!canvas.errorKey().isEmpty()) ClientEditor.message = canvas.errorKey();
        }
        return super.mouseReleased(x,y,btn);
    }

    private void modifiers() { canvas.modifiers(hasShiftDown(),hasAltDown(),hasControlDown()); }
    @Override public boolean keyPressed(int key,int scan,int flags) {
        if (ClientEditor.busy) return true;
        if (searching && dialog==null) {
            boolean handled=super.keyPressed(key,scan,flags);
            if (!query.equals(search.getText())) updateSearch();
            return handled;
        }
        if (dialog==null && !properties) {
            if (key==org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE) { space=true; return true; }
            if (key==org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && canvas.pendingPen()) { canvas.cancelPen(); return true; }
            if (key==org.lwjgl.glfw.GLFW.GLFW_KEY_P && !hasControlDown()) { canvas.selectPen(); rebuild(); return true; }
            if (key==org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key==org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) { canvas.finishPen(); return true; }
            if (key==org.lwjgl.glfw.GLFW.GLFW_KEY_DELETE || key==org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE) { canvas.deleteAnchor(); return true; }
            if (hasControlDown() && key==org.lwjgl.glfw.GLFW.GLFW_KEY_Z && !hasShiftDown()) { canvas.undo(vertices()); return true; }
            if (hasControlDown() && (key==org.lwjgl.glfw.GLFW.GLFW_KEY_Z || key==org.lwjgl.glfw.GLFW.GLFW_KEY_Y)) { canvas.redo(vertices()); return true; }
        }
        return super.keyPressed(key,scan,flags);
    }
    @Override public boolean keyReleased(int key,int scan,int flags) {
        if (key==org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE) space=false;
        return super.keyReleased(key,scan,flags);
    }
    @Override public boolean charTyped(char ch,int flags) {
        boolean handled=super.charTyped(ch,flags);
        if (searching && dialog==null && !query.equals(search.getText())) updateSearch();
        return handled;
    }
    private void updateSearch() {
        int cursor = search.getCursorPosition();
        query=search.getText(); listOffset=0; rebuild();
        // 重建树行时还原输入位置，连续输入和在词中插入都保持原顺序。
        focusInput(search);
        search.setCursorPosition(cursor);
    }
    abstract void focusInput(TextFieldWidget field);
    // 各版本的 Esc 回调名称不同，界面被替换时原版另行执行自己的移除回调。
    final void requestClose() {
        if (ClientEditor.busy) return;
        if (dialog!=null) { dialog=null; rebuild(); }
        else if (searching) { searching=false; rebuild(); }
        else { flush(); guard(() -> minecraft.displayGuiScreen(null)); }
    }
    @Override public boolean isPauseScreen() { return false; }
}
