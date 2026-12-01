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
        verifyCanvas();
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
