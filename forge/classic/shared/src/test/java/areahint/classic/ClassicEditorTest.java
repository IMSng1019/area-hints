package areahint.classic;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;

/** 通过客户端产生的真实请求验证图形编辑、回写、权限和跨玩家冲突。 */
final class ClassicEditorTest {
    static void verify(ClassicAreas areas, String dimension) throws IOException {
        ClassicEditor editor = new ClassicEditor();
        editor.load(dimension, areas.snapshot(dimension));
        editor.select(null);
        editor.draft().addProperty("name", "新城");
        editor.record(50, 50);
        editor.record(50, 60);
        editor.record(60, 60);
        editor.record(70, 70);
        editor.undo();
        require(ClassicEditor.hit(editor.draft(), 52, 55));
        require(areas.edit(dimension, editor.request(), "Alice", false).equals("新城"));
        editor.load(dimension, areas.snapshot(dimension));
        editor.select("新城");
        require("Alice".equals(editor.draft().get("signature").getAsString()));
        editor.draft().addProperty("color", "#22CC33");
        rejected(areas, dimension, editor.request(), "Bob", "denied");
        String stale = editor.request();
        areas.edit(dimension, stale, "Alice", false);
        rejected(areas, dimension, stale, "Alice", "conflict");
        // 编辑中重新同步快照不替换基线，避免把并发修改当成当前表单的原始状态。
        editor.load(dimension, areas.snapshot(dimension));
        rejected(areas, dimension, editor.request(), "Alice", "conflict");
        editor.select("新城");
        editor.draft().addProperty("surfacename", "旧城墙");
        JsonObject forged = new JsonParser().parse(editor.request()).getAsJsonObject();
        forged.getAsJsonObject("fields").addProperty("signature","Mallory");
        rejected(areas, dimension, forged.toString(),"Mallory","invalid");
        editor.select("城");
        editor.draft().addProperty("name","县城");
        areas.edit(dimension,editor.request(),"OP",true);
        editor.load(dimension, areas.snapshot(dimension));
        editor.select("县城");
        require(editor.draft().get("extension").getAsInt() == 42);
        editor.select("门");
        require("县城".equals(editor.draft().get("base-name").getAsString()));
        editor.select(null);
        editor.draft().addProperty("name", "自交草稿");
        editor.record(0,0); editor.record(2,2); editor.record(2,0); editor.record(0,2);
        rejected(areas,dimension,editor.request(),"Alice","geometry_self_intersection");
        verifyTree();
        verifyCanvas();
        verifyEasyAdd(areas, dimension);
    }

    private static void verifyEasyAdd(ClassicAreas areas, String dimension) throws IOException {
        ClassicEditor model = new ClassicEditor();
        model.load(dimension, areas.snapshot(dimension));
        ClassicEasyAdd.apply(model, new String[0], 91);
        ClassicEasyAdd.apply(model, new String[]{"name","Walking test"}, 91);
        ClassicEasyAdd.apply(model, new String[]{"surface","Central district"}, 91);
        require("Central district".equals(model.draft().get("surfacename").getAsString()));
        require("record".equals(ClassicEasyAdd.apply(model, new String[]{"level","1"}, 91)));
        ClassicEasyAdd.recordBlock(model,-.2,70.8,80.7);
        ClassicEasyAdd.recordBlock(model,9.8,85.5,80.2);
        ClassicEasyAdd.recordBlock(model,9.2,77,90.4);
        require(model.draft().getAsJsonArray("vertices").get(0).getAsJsonObject().get("x").getAsInt()==-1);
        ClassicEasyAdd.apply(model, new String[]{"finish"}, 91);
        ClassicEasyAdd.apply(model, new String[]{"altitude","auto"}, 91);
        require(model.draft().getAsJsonObject("altitude").get("max").getAsInt() == 95);
        ClassicEasyAdd.apply(model, new String[]{"altitude","custom","74.5","99"}, 91);
        require(model.draft().getAsJsonObject("altitude").get("min").getAsDouble() == 74.5);
        ClassicEasyAdd.apply(model, new String[]{"color","aaff00"}, 91);
        require("#AAFF00".equals(model.draft().get("color").getAsString()));
        require("save".equals(ClassicEasyAdd.apply(model, new String[]{"save"}, 91)));
        areas.edit(dimension, model.request(), "Alice", false);
        require(areas.area(dimension, "Walking test").getAsJsonArray("second-vertices").size() == 4);
        ClassicEasyAdd.reset();
    }

    private static void rejected(ClassicAreas areas,String dimension,String request,String author,String key) throws IOException {
        String before = areas.snapshot(dimension);
        try {
            areas.edit(dimension,request,author,false);
            throw new AssertionError("非法提交已被接受");
        } catch (IOException expected) {
            require(expected.getMessage().equals("vizedit.error." + key));
            require(before.equals(areas.snapshot(dimension)));
        }
    }

    private static void verifyTree() {
        java.util.List<JsonObject> records=new java.util.ArrayList<>();
        for (int i=0;i<70;i++) {
            JsonObject node=new JsonObject();
            node.addProperty("name","Node"+i);
            node.addProperty("surfacename","Label"+i);
            node.addProperty("level",i+1);
            if (i>0) node.addProperty("base-name","Node"+(i-1));
            records.add(node);
        }
        java.util.Collections.reverse(records);
        ClassicAreaTree tree=new ClassicAreaTree(); tree.load(records);
        require(tree.rows("").get(69).depth==69);
        tree.toggle("Node30"); tree.toggle("Node0");
        require(tree.rows("").size()==1);
        require(tree.rows("LABEL69").size()==1 && tree.rows("node69").get(0).name.equals("Node69"));
        require(tree.reveal("Node69")==69 && tree.rows("").size()==70);
        require(tree.rows("").get(69).indent(250)<100);
        tree.toggle("Node30"); tree.load(records);
        require(tree.rows("").size()==31);
    }
    private static void verifyCanvas() {
        ClassicCanvas canvas = new ClassicCanvas(10,20);
        JsonArray vertices = new JsonArray();
        ClassicCanvas.Painter painter = new ClassicCanvas.Painter() {
            public void fill(int l,int t,int r,int b,int color) {}
            public void line(int x,int y,int endX,int endY,int color) {
                require(x >= 0 && x < 200 && endX >= 0 && endX < 200);
                require(y >= 0 && y < 120 && endY >= 0 && endY < 120);
            }
            public void text(String s,int x,int y,int color) {}
        };
        canvas.draw(painter,0,0,200,120,new JsonArray(),vertices);
        canvas.click(vertices,100,60,false);
        require(vertices.get(0).getAsJsonObject().get("x").getAsDouble() == 10);
        require(vertices.get(0).getAsJsonObject().get("z").getAsDouble() == 20);
        double x = canvas.worldX(30);
        canvas.zoom(1,30,50);
        require(Math.abs(canvas.worldX(30)-x) < 1.e-9);
        canvas.pan(10,10);
        ClassicEditor.appendVertex(vertices,-100000,1000);
        ClassicEditor.appendVertex(vertices,100000,-1000);
        canvas.draw(painter,0,0,200,120,new JsonArray(),vertices);
        verifyTools(painter);
        verifyPenAndBrush(painter);
    }

    private static void verifyPenAndBrush(ClassicCanvas.Painter painter) {
        ClassicCanvas canvas=new ClassicCanvas(0,0);
        JsonArray vertices=new JsonArray();
        canvas.draw(painter,0,0,200,120,new JsonArray(),vertices);
        canvas.press(vertices,64,58,false); canvas.drag(76,36); canvas.release(vertices,76,36);
        canvas.press(vertices,124,58,false); canvas.drag(136,79); canvas.release(vertices,136,79);
        require(canvas.pendingPen() && vertices.size()==0);
        canvas.undo(vertices); canvas.redo(vertices);
        canvas.press(vertices,120,98,false); canvas.release(vertices,120,98);
        canvas.press(vertices,64,58,false); canvas.release(vertices,64,58);
        require(!canvas.pendingPen() && vertices.size()>3);
        String filled=vertices.toString();
        canvas.undo(vertices); require(vertices.size()==0);
        canvas.redo(vertices); require(filled.equals(vertices.toString()));

        ClassicCanvas brush=new ClassicCanvas(0,0);
        JsonObject holder=new JsonObject(); holder.addProperty("level",2); holder.addProperty("base-name","Parent");
        JsonArray parentVertices=new JsonArray();
        ClassicEditor.appendVertex(parentVertices,-10,-10); ClassicEditor.appendVertex(parentVertices,10,-10);
        ClassicEditor.appendVertex(parentVertices,10,10); ClassicEditor.appendVertex(parentVertices,-10,10);
        JsonObject parent=new JsonObject(); parent.addProperty("name","Parent"); parent.addProperty("level",1); parent.add("vertices",parentVertices);
        JsonArray snapshot=new JsonArray(); snapshot.add(parent);
        JsonArray painted=new JsonArray();
        brush.draftContext(holder,null);
        brush.draw(painter,0,0,200,120,snapshot,painted);
        brush.nextTool(); brush.brushWidth(6);
        brush.press(painted,100,60,false); brush.drag(134,60); brush.release(painted,134,60);
        holder.add("vertices",painted);
        require(ClassicEditor.hit(holder,5,0));
        require(!ClassicEditor.hit(holder,12,0));
        brush.undo(painted); require(painted.size()==0);
        brush.redo(painted); require(ClassicEditor.hit(holder,5,0));

        // 未闭合的钢笔可描边；分离笔画保留到下一次连接，不会丢弃其中一侧。
        brush.selectPen();
        brush.press(painted,150,60,false); brush.release(painted,150,60); brush.finishPen();
        require(brush.pendingIssue().endsWith("disconnected"));
        brush.press(painted,150,60,false); brush.release(painted,150,60);
        brush.press(painted,108,60,false); brush.release(painted,108,60); brush.finishPen();
        require(brush.pendingIssue().isEmpty() && ClassicEditor.hit(holder,25,0));
    }

    private static void verifyTools(ClassicCanvas.Painter painter) {
        ClassicCanvas canvas = new ClassicCanvas(0,0);
        JsonArray vertices = new JsonArray();
        canvas.draw(painter,0,0,200,120,new JsonArray(),vertices);
        canvas.nextTool();
        canvas.nextTool();
        require(canvas.toolKey().equals("vizedit.tool.rectangle"));
        canvas.press(vertices,84,44,false);
        canvas.drag(116,76);
        canvas.release(vertices,116,76);
        require(vertices.size() == 4);
        String rectangle = vertices.toString();
        canvas.undo(vertices);
        require(vertices.size() == 0);
        canvas.redo(vertices);
        require(rectangle.equals(vertices.toString()));
        JsonObject area = new JsonObject();
        area.add("vertices",vertices);
        JsonArray snapshot = new JsonArray();
        snapshot.add(area);
        JsonArray fill = new JsonArray();
        canvas.draw(painter,0,0,200,120,snapshot,fill);
        while (!canvas.toolKey().equals("vizedit.tool.wand")) canvas.nextTool();
        canvas.press(fill,100,60,false);
        canvas.release(fill,100,60);
        require(fill.size() == 4);
        canvas.press(fill,12,12,false);
        canvas.release(fill,12,12);
        require("vizedit.client.no_closed_region".equals(canvas.errorKey()));
    }

    private static void require(boolean result) {
        if (!result) throw new AssertionError();
    }
}
