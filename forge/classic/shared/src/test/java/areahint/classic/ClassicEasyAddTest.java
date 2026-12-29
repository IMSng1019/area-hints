package areahint.classic;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.geom.Area;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** 通过经典版向导、提交和审批入口验证同一条实际边界。 */
final class ClassicEasyAddTest {
    private static final String DIM = "minecraft:overworld";

    static void verify(Path game) throws IOException {
        verifyColors();
        verifyCrosshair();
        ClassicAreas areas = ClassicAreas.open(game.resolve("config").toFile(), "easyadd-fit");
        JsonObject parent = rectangle("Parent", 1, null, 0, 0, 15, 10);
        JsonObject otherParent = rectangle("Other", 1, null, 10, 0, 30, 10);
        JsonObject peer = rectangle("Peer", 2, "Other", 9.375, -1, 20, 6);
        peer.getAsJsonArray("vertices").get(3).getAsJsonObject().addProperty("x", 13);
        areas.add(DIM, parent.toString());
        areas.add(DIM, otherParent.toString());
        areas.add(DIM, peer.toString());
        ClassicEditor draft = recording(areas.snapshot(DIM), "Walk", "Parent", -4, -2, 18, 8);
        ClassicEasyAdd.apply(draft, new String[]{"finish"}, 60);
        Area expected = ClassicChanges.shape(rectangle("expected", 1, null, 0, 0, 15, 8));
        expected.subtract(ClassicChanges.shape(peer));
        check(expected.equals(ClassicChanges.shape(draft.draft())), "确认页应当展示扣除同级、裁到父级的边界");
        ClassicEasyAdd.apply(draft, new String[]{"altitude", "unlimited"}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"color", "FFFFFF"}, 60);
        String request = ClassicEasyAdd.request(draft);
        check("Walk".equals(areas.submitEdit(DIM, request, null, "owner", true, true)), "快速创建应成功保存");
        JsonObject saved = areas.area(DIM, "Walk");
        check(expected.equals(ClassicChanges.shape(saved)), "保存后应保留小数边界");
        boolean diagonalIntersection = false;
        for (com.google.gson.JsonElement item : saved.getAsJsonArray("vertices")) {
            JsonObject point = item.getAsJsonObject();
            if (point.get("z").getAsDouble() == 0 && Math.abs(point.get("x").getAsDouble() - (9.375 + 3.625 / 7)) < 1e-10)
                diagonalIntersection = true;
        }
        check(diagonalIntersection, "与斜边的交点应直接保存为小数");
        check(saved.getAsJsonArray("second-vertices").equals(new ClassicArea(saved).bounds()), "二级顶点应按贴合后的轮廓计算");
        check(areas.area(DIM,"Peer").getAsJsonArray("vertices").equals(peer.get("vertices")), "相邻域名应保留原顶点");

        verifyRecordingFailure(rectangle("Hole", 1, null, 2, 2, 5, 5), "holes");
        verifyRecordingFailure(rectangle("Divider", 1, null, 2, -1, 5, 12), "disconnected");
        verifyRecordingFailure(rectangle("Cover", 1, null, -1, -1, 11, 11), "empty");
        verifyChangedPreview(game);
        verifyOldClient(game);
        verifyMissingParent();
        verifyApproval(game);
        ClassicEasyAdd.reset();
    }

    private static void verifyColors() {
        List<String> colors = ClassicCompletions.suggest(null,DIM,new String[]{"recolor","color",""},cmd -> true);
        check(colors.size()==20 && colors.contains("#AAAAAA") && colors.contains("#FF5555")
                && colors.contains("#FFFF55") && colors.contains("#55FF55"), "聊天补全应包含全部原版色号和四种动态色");
        check(colors.equals(ClassicCompletions.suggest(null,DIM,new String[]{"dividearea","color","1",""},cmd -> true)),
                "指定分割区域后应能补全同一套颜色");
        ClassicEditor editor = recording("[]","Color",null,0,0,10,10);
        ClassicEasyAdd.apply(editor,new String[]{"finish"},60);
        ClassicEasyAdd.apply(editor,new String[]{"altitude","auto"},60);
        List<String> samples = new ArrayList<>(), selected = new ArrayList<>();
        new ClassicEasyAddPage(editor).build(new ClassicEasyAddPage.Widgets() {
            public String tr(String key) { return key; }
            public void text(String value,int x,int y,int w) {}
            public void sample(String color,int x,int y) { samples.add(color); }
            public void button(String label,int x,int y,int w,boolean enabled,Runnable action) {
                if (label.startsWith("commandui.easyadd.color.")) action.run();
            }
            public Supplier<String> input(String initial,int x,int y,int w,boolean focus) { return () -> initial; }
            public void execute(String... args) { selected.add(args[1]); }
            public void refresh() {}
        },400,360);
        check(samples.equals(colors) && selected.remove("custom") && selected.equals(colors),
                "向导色样、选择值和聊天补全应一致，并保留自定义选项");
        ClassicEasyAdd.reset();
        for (String color : colors) {
            List<Integer> frame = new ArrayList<>();
            ClassicEasyAddPage.drawSample(color,0,0,0,(glyph,x,y,argb) -> frame.add(argb));
            check(frame.size()>1 && frame.get(0)==(0xff000000 | ClassicClientSettings.rgb(color,0,0)),
                    "色样应使用 HUD 的实际颜色 " + color);
            check(color.endsWith("_CHAR") == !frame.get(0).equals(frame.get(1)), "逐字模式才应有相位差 " + color);
            List<Integer> later = new ArrayList<>();
            ClassicEasyAddPage.drawSample(color,0,0,700,(glyph,x,y,argb) -> later.add(argb));
            check(color.startsWith("FLASH_") == !frame.equals(later), "只有动态色样应随时间变化 " + color);
        }
    }

    private static void verifyMissingParent() {
        JsonArray original = new JsonArray();
        original.add(rectangle("OldParent", 1, null, 1, 1, 8, 9));
        ClassicEditor draft = recording(original.toString(), "Child", "OldParent", 0, 0, 10, 10);
        String recorded = draft.draft().get("vertices").toString();
        ClassicEasyAdd.apply(draft, new String[]{"finish"}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"altitude", "unlimited"}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"color", "FFFFFF"}, 60);
        JsonArray current = new JsonArray();
        current.add(rectangle("NextParent", 1, null, 2, 1, 8, 9));
        draft.load(DIM, current.toString());
        check(ClassicEasyAdd.reselectMissingParent(draft, "vizedit.error.parent"), "核对后原上级消失应打开选择页");
        check(ClassicEasyAdd.step() == ClassicEasyAdd.Step.BASE, "有其他上级时应直接显示候选");
        check(recorded.equals(draft.draft().get("vertices").toString()), "重新选择上级要保留裁剪前的录点");
        ClassicEasyAdd.apply(draft, new String[]{"base", "NextParent"}, 60);
        draft.load(DIM, "[]");
        try {
            ClassicEasyAdd.apply(draft, new String[]{"finish"}, 60);
            throw new AssertionError("录点期间上级消失应提示");
        } catch (IllegalArgumentException invalid) {
            check(ClassicEasyAdd.reselectMissingParent(draft, invalid.getMessage()), invalid.getMessage());
        }
        check(ClassicEasyAdd.step() == ClassicEasyAdd.Step.LEVEL, "没有可选上级时应允许返回等级选择");
        ClassicEasyAdd.apply(draft, new String[]{"level", "1"}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"finish"}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"altitude", "auto"}, 60);
        check(draft.draft().getAsJsonObject("altitude").get("max").getAsInt() == 130, "改上级和等级应保留录点高度");
    }

    private static void verifyChangedPreview(Path game) throws IOException {
        ClassicAreas areas = ClassicAreas.open(game.resolve("config").toFile(), "easyadd-retry");
        areas.add(DIM, rectangle("West", 1, null, -2, -1, 1, 11).toString());
        ClassicEditor draft = recording(areas.snapshot(DIM), "Rechecked", null, 0, 0, 10, 10);
        String recorded = draft.draft().get("vertices").toString();
        ClassicEasyAdd.apply(draft, new String[]{"finish"}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"altitude", "auto"}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"color", "FFFFFF"}, 60);
        areas.add(DIM, rectangle("East", 1, null, 8, -1, 12, 11).toString());
        try {
            areas.submitEdit(DIM, ClassicEasyAdd.request(draft), null, "owner", true, true);
            throw new AssertionError("已改变的边界必须重新核对");
        } catch (IOException expected) {
            check("vizedit.error.conflict".equals(expected.getMessage()), expected.getMessage());
        }
        check(areas.area(DIM, "Rechecked") == null, "冲突期间不能写盘");
        draft.load(DIM, areas.snapshot(DIM));
        ClassicEasyAdd.apply(draft, new String[]{"continue"}, 60);
        check(recorded.equals(draft.draft().get("vertices").toString()), "重新核对必须恢复裁剪前的录点");
        ClassicEasyAdd.apply(draft, new String[]{"finish"}, 60);
        JsonObject request = new JsonParser().parse(ClassicEasyAdd.request(draft)).getAsJsonObject();
        JsonObject fields = request.getAsJsonObject("fields");
        JsonArray preview = fields.getAsJsonArray("vertices"), rotated = new JsonArray();
        for (int i = 1; i <= preview.size(); i++) rotated.add(preview.get(i % preview.size()));
        fields.add("vertices", rotated);
        areas.submitEdit(DIM, request.toString(), null, "owner", true, true);
        check(ClassicChanges.shape(rectangle("expected", 1, null, 1, 0, 8, 10))
                .equals(ClassicChanges.shape(areas.area(DIM, "Rechecked"))), "环起点变化不应误判为并发冲突");
    }

    private static void verifyOldClient(Path game) throws IOException {
        ClassicAreas areas = ClassicAreas.open(game.resolve("config").toFile(), "easyadd-legacy");
        areas.add(DIM, rectangle("Old", 1, null, -1, -1, 3.25, 11).toString());
        ClassicEditor draft = recording("[]", "OldClient", null, 0, 0, 10, 10);
        areas.submitEdit(DIM, draft.request(), null, "owner", true, true);
        check(ClassicChanges.shape(rectangle("expected", 1, null, 3.25, 0, 10, 10))
                .equals(ClassicChanges.shape(areas.area(DIM, "OldClient"))), "旧客户端单数组提交也按当前域名裁剪");
        draft.draft().addProperty("name", "VisualEditor");
        areas.submitEdit(DIM, draft.request(), null, "owner", true, false);
        check(ClassicChanges.shape(draft.draft()).equals(ClassicChanges.shape(areas.area(DIM, "VisualEditor"))),
                "普通可视化编辑应保存它自己的轮廓");
    }

    private static void verifyRecordingFailure(JsonObject obstacle, String reason) {
        JsonArray world = new JsonArray();
        world.add(obstacle);
        ClassicEditor draft = recording(world.toString(), "New", null, 0, 0, 10, 10);
        String recorded = draft.draft().getAsJsonArray("vertices").toString();
        try {
            ClassicEasyAdd.apply(draft, new String[]{"finish"}, 60);
            throw new AssertionError("应提示 " + reason);
        } catch (IllegalArgumentException invalid) {
            check(("easyadd.record." + reason).equals(invalid.getMessage()), invalid.getMessage());
        }
        check(ClassicEasyAdd.step() == ClassicEasyAdd.Step.RECORD, "有问题的笔画应返回录点");
        check(recorded.equals(draft.draft().get("vertices").toString()), "出错时应保留全部原始录点");
        ClassicEasyAdd.apply(draft, new String[]{"undo"}, 60);
        check(draft.draft().getAsJsonArray("vertices").size()==3, "应能撤回上一个录点");
        check("10, 60, 10".equals(ClassicEasyAdd.lastPoint(draft)), "撤回后应恢复上一点的高度");
        ClassicEasyAdd.apply(draft, new String[]{"altitude", "auto"}, 60);
        check(draft.draft().getAsJsonObject("altitude").get("max").getAsInt()==70, "已撤回点不应影响自动高度");
    }

    private static void verifyApproval(Path game) throws IOException {
        ClassicAreas areas = ClassicAreas.open(game.resolve("config").toFile(), "easyadd-approval");
        UUID owner = UUID.randomUUID(), admin = UUID.randomUUID();
        ClassicEditor draft = recording("[]", "Proposed", null, 0, 0, 10, 10);
        ClassicEasyAdd.apply(draft, new String[]{"finish"}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"altitude", "unlimited"}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"color", "FFFFFF"}, 60);
        String id = areas.submitEdit(DIM, ClassicEasyAdd.request(draft), owner, "owner", false, true);
        check("easyadd".equals(areas.documents.visible(id, owner, false).get("operation").getAsString()), "申请需保留快捷创建操作");
        areas.add(DIM, rectangle("Taken",1,null,0,0,3,10).toString());
        try {
            areas.documents.review("approve", id, admin, "admin", true, 0, "", areas);
            throw new AssertionError("过期预览不能通过审批");
        } catch (IOException expected) {
            check("approval.error.conflict".equals(expected.getMessage()), expected.getMessage());
        }
        check(areas.area(DIM,"Proposed")==null, "冲突申请应保留待审");
        areas.documents.review("return", id, admin, "admin", true, 0, "", areas);
        areas.revisions.put(owner, areas.documents.visible(id, owner, false));
        ClassicEditor separate = recording(areas.snapshot(DIM), "Separate", null, 0, 0, 10, 10);
        String separateId = areas.submitEdit(DIM, separate.request(), owner, "owner", false, false);
        check(!id.equals(separateId) && "vizedit".equals(areas.documents.visible(separateId, owner, false).get("operation").getAsString()),
                "打开打回申请后，独立新建的可视化草稿不能被算作快速创建");
        draft.restoreEasyAddRevision(id);
        check(id.equals(areas.submitEdit(DIM, draft.request(), owner, "owner", false, false)), "应能通过原申请编辑入口重新提交");
        areas.documents.review("approve", id, admin, "admin", true, 2, "", areas);
        check(ClassicChanges.shape(rectangle("expected", 1, null, 3, 0, 10, 10))
                .equals(ClassicChanges.shape(areas.area(DIM, "Proposed"))), "调整后的申请应按当前邻区落盘");
    }

    private static void verifyCrosshair() {
        check(ClassicMenu.commands("crosshair").contains("crosshairadd"), "面板应可搜索准心添加");
        check("easyadd".equals(ClassicCompletions.node("crosshairadd")), "准心添加应沿用建域权限");
        ClassicEditor draft = new ClassicEditor();
        draft.load(DIM, "[]");
        ClassicEasyAdd.apply(draft, new String[0], 60, true);
        ClassicEasyAdd.apply(draft, new String[]{"name", "Far"}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"surface", ""}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"level", "1"}, 60);
        ClassicEasyAdd.recordBlock(draft, -303, 82, 0);
        ClassicEasyAdd.recordBlock(draft, -300, 84, 0);
        ClassicEasyAdd.recordBlock(draft, -300, 10, 5);
        ClassicEasyAdd.apply(draft, new String[]{"undo"}, 60);
        check(ClassicEasyAdd.isCrosshair(), "撤回应保留准心取点方式");
        ClassicEasyAdd.recordBlock(draft, -300, 85, 6);
        ClassicEasyAdd.apply(draft, new String[]{"finish"}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"altitude", "auto"}, 60);
        JsonObject altitude = draft.draft().getAsJsonObject("altitude");
        check(altitude.get("min").getAsInt() == 77 && altitude.get("max").getAsInt() == 95, "高度应取自尚未撤回的方块");
        ClassicEasyAdd.apply(draft, new String[]{"cancel"}, 60);
        ClassicEasyAdd.apply(draft, new String[0], 60);
        check(!ClassicEasyAdd.isCrosshair(), "重启普通建域应恢复玩家取点");
        ClassicEasyAdd.reset();
    }

    private static ClassicEditor recording(String world, String name, String parent, int x0, int z0, int x1, int z1) {
        ClassicEditor draft = new ClassicEditor();
        draft.load(DIM, world);
        ClassicEasyAdd.apply(draft, new String[0], 60);
        ClassicEasyAdd.apply(draft, new String[]{"name", name}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"surface", ""}, 60);
        ClassicEasyAdd.apply(draft, new String[]{"level", parent == null ? "1" : "2"}, 60);
        if (parent != null) ClassicEasyAdd.apply(draft, new String[]{"base", parent}, 60);
        ClassicEasyAdd.recordBlock(draft,x0,60,z0);
        ClassicEasyAdd.recordBlock(draft,x1,60,z0);
        ClassicEasyAdd.recordBlock(draft,x1,60,z1);
        ClassicEasyAdd.recordBlock(draft,x0,120,z1);
        return draft;
    }

    private static JsonObject rectangle(String name, int level, String parent, double x0, double z0, double x1, double z1) {
        JsonObject area = new JsonObject();
        area.addProperty("name", name);
        area.addProperty("level", level);
        if (parent != null) area.addProperty("base-name", parent);
        JsonArray points = new JsonArray();
        for (double[] point : new double[][]{{x0,z0},{x1,z0},{x1,z1},{x0,z1}}) {
            JsonObject vertex = new JsonObject();
            vertex.addProperty("x",point[0]);
            vertex.addProperty("z",point[1]);
            points.add(vertex);
        }
        area.add("vertices", points);
        return area;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
