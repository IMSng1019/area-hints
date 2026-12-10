package areahint.classic;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/** 通过实际指令分派、世界文件和审批落盘验证各版本共用的完整操作流程。 */
final class ClassicCommandsTest {
    private static final String DIM = "minecraft:overworld";
    private static final UUID OWNER = UUID.randomUUID(), ADMIN = UUID.randomUUID(), OTHER = UUID.randomUUID();
    private ClassicAreas areas;
    private final List<String> replies = new ArrayList<>();

    static void verify(Path game) throws IOException {
        new ClassicCommandsTest().run(game);
    }
    void run(Path game) throws IOException {
        Path config = game.resolve("config");
        ClassicServerSettings.load(config.toFile(),"survival");
        verifySingleplayer(config);
        areas = ClassicAreas.open(config.toFile(),"command-test");
        ClassicEditor editor = new ClassicEditor();
        editor.load(DIM,"[]");
        editor.select(null);
        editor.draft().addProperty("name","城 A");
        editor.draft().addProperty("surfacename","平原");
        editor.record(0,0); editor.record(10,0); editor.record(10,10); editor.record(0,10);
        String request = areas.submitEdit(DIM,editor.request(),OWNER,"Alice",false);
        check(areas.area(DIM,"城 A")==null);
        fail("approval.error.denied", ()->cmd(OTHER,"approval show "+request));
        fail("approval.error.denied", ()->cmd(OWNER,"approval approve "+request+" 0"));
        cmd(ADMIN,"approval return "+request+" 0 调整");
        cmd(OWNER,"approval edit "+request+" 1");
        editor.draft().addProperty("color","#228800");
        check(request.equals(areas.submitEdit(DIM,editor.request(),OWNER,"Alice",false)));
        check(areas.preview(DIM,request,0,OWNER,false).get("color").getAsString().equals("#228800"));
        areas = ClassicAreas.open(config.toFile(),"command-test");
        fail("approval.error.stale",()->cmd(ADMIN,"approval approve "+request+" 0"));
        cmd(ADMIN,"approval approve "+request+" 2 好");
        check("城 A".equals(areas.areaNameAt(DIM,4,65,4)));
        cmd(OWNER,"check 平原");
        check(replies.stream().anyMatch(line->line.contains("城 A")));
        cmd(OWNER,"addsignature select 城 A");
        cmd(OWNER,"addsignature name Bob");
        cmd(OWNER,"addsignature confirm");
        String signature = idFromReply();
        cmd(ADMIN,"approval approve "+signature+" 0");
        check(areas.area(DIM,"城 A").getAsJsonArray("signatures").size()==1);
        cmd(OWNER,"adddescription select 城 A");
        cmd(OWNER,"adddescription text 第一行 与空格");
        cmd(OWNER,"adddescription confirm");
        String description = idFromReply();
        cmd(ADMIN,"approval approve "+description+" 0");
        check("第一行 与空格".equals(areas.description(DIM,"城 A",false)));
        editor.load(DIM,areas.snapshot(DIM));
        editor.loadDescriptions(areas.descriptionSnapshot(DIM));
        editor.select("城 A");
        check("第一行 与空格".equals(editor.description()));
        editor.setDescription("城门\n沿河");
        editor.draft().addProperty("surfacename","河谷");
        String both = areas.submitEdit(DIM,editor.request(),OWNER,"Alice",false);
        cmd(ADMIN,"approval approve "+both+" 0");
        check("城门\n沿河".equals(areas.description(DIM,"城 A",false)));
        check(areas.area(DIM,"城 A").get("surfacename").getAsString().equals("河谷"));
        cmd(OWNER,"recolor select 城 A"); cmd(OWNER,"recolor color #FFFFFF"); cmd(OWNER,"recolor confirm");
        String conflict = idFromReply();
        cmd(ADMIN,"recolor select 城 A"); cmd(ADMIN,"recolor color #123456"); cmd(ADMIN,"recolor confirm");
        fail("approval.error.conflict",()->cmd(ADMIN,"approval approve "+conflict+" 0"));
        check("#123456".equals(areas.area(DIM,"城 A").get("color").getAsString()));
        cmd(ADMIN,"dividearea select 城 A");
        check(ClassicCommands.record(areas,DIM,ADMIN,5,0));
        check(ClassicCommands.record(areas,DIM,ADMIN,5,10));
        cmd(ADMIN,"dividearea name 1 西区"); cmd(ADMIN,"dividearea name 2 东区");
        cmd(ADMIN,"dividearea save");
        check(areas.area(DIM,"城 A")==null && areas.area(DIM,"西区")!=null && areas.area(DIM,"东区")!=null);
        check(!areas.areaNameAt(DIM,1,48,5).equals(areas.areaNameAt(DIM,9,48,5)));
        editor.load(DIM,areas.snapshot(DIM));
        editor.select("东区");
        String deletion = areas.submitEdit(DIM,editor.requestDelete(),OWNER,"Alice",false);
        cmd(ADMIN,"approval approve "+deletion+" 0");
        check(areas.area(DIM,"东区")==null && areas.area(DIM,"西区")!=null);
        ClassicCommands.logout(areas,ADMIN);
        check(!ClassicCommands.record(areas,DIM,ADMIN,1,1));
        check(areas.registerDimension("forge:dimension_7"));
        cmd(ADMIN,"dimensionalityname select forge:dimension_7");
        cmd(ADMIN,"dimensionalityname name 星海");
        cmd(ADMIN,"dimensionalityname confirm");
        check("星海".equals(areas.dimensionName("forge:dimension_7")));
        cmd(ADMIN,"adddimensionalitydescription select forge:dimension_7");
        cmd(ADMIN,"adddimensionalitydescription text 夜空");
        cmd(ADMIN,"adddimensionalitydescription confirm");
        check("夜空".equals(areas.description("forge:dimension_7",null,true)));
        check(areas.pollReview(OWNER)!=null && areas.pollReview(OWNER)==null);
        verifySpectator(config);
        check(ClassicSounds.browse(new String[]{"replacesoundevent","instrument","minecraft:note.harp","3"},
                Arrays.asList("minecraft:note.harp")).contains("/areahint replacesoundevent select minecraft:note.harp 2.0"));
    }

    private void verifySingleplayer(Path config) throws IOException {
        java.util.concurrent.atomic.AtomicBoolean privateWorld=new java.util.concurrent.atomic.AtomicBoolean(true);
        ClassicAreas world=ClassicAreas.open(config.toFile(),"审批切换",privateWorld::get);
        ClassicEditor editor=new ClassicEditor();
        editor.load(DIM,"[]");
        editor.select(null);
        editor.draft().addProperty("name","家");
        editor.record(0,0); editor.record(5,0); editor.record(0,5);
        check("家".equals(world.submitEdit(DIM,editor.request(),OWNER,"Alice",false)));
        check(!world.clientPolicy(DIM,true).getAsJsonObject("config").get("submit_approval").getAsBoolean());
        check(world.documents.list(OWNER,false).isEmpty());
        check(ClassicServerSettings.isSubmitApproval());
        String[] urban={"applyurbanarea","select",DIM,"家"};
        fail("approval.error.disabled",() -> ClassicCommands.execute(world,DIM,OWNER,"Alice",false,urban,replies::add));
        Path file=config.getParent().resolve("areas-hint/server-config.json");
        byte[] raw=java.nio.file.Files.readAllBytes(file);
        try {
            JsonObject enabled=ClassicServerSettings.toJson();
            enabled.addProperty("submit_urban_area",true);
            java.nio.file.Files.write(file,enabled.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ClassicServerSettings.load(config.toFile(),"survival");
            check(!world.approvalEnabled(true));
            ClassicCommands.execute(world,DIM,OWNER,"Alice",false,urban,replies::add);
            check("urban".equals(world.area(DIM,"家").get("type").getAsString()) && world.documents.list(OWNER,false).isEmpty());
        } finally {
            java.nio.file.Files.write(file,raw);
            ClassicServerSettings.load(config.toFile(),"survival");
        }
        long before=world.dataVersion();
        privateWorld.set(false);
        check(world.dataVersion()>before);
        check(world.clientPolicy(DIM,true).getAsJsonObject("config").get("submit_approval").getAsBoolean());
        editor.load(DIM,world.snapshot(DIM));
        editor.select("家");
        editor.draft().addProperty("color","#CC6699");
        String id=world.submitEdit(DIM,editor.request(),OWNER,"Alice",false);
        check(!"家".equals(id) && world.documents.list(OWNER,false).size()==1);
        String[] returnRequest={"approval","return",id,"0"};
        ClassicCommands.execute(world,DIM,ADMIN,"Admin",true,returnRequest,replies::add);
        privateWorld.set(true);
        String[] edit={"approval","edit",id,"1"};
        String[] hint={"addhint","approval",id,"0"};
        fail("approval.error.disabled",() -> ClassicCommands.execute(world,DIM,OWNER,"Alice",false,edit,replies::add));
        fail("approval.error.disabled",() -> ClassicCommands.execute(world,DIM,OWNER,"Alice",false,hint,replies::add));
        check("returned".equals(ClassicArea.string(world.documents.visible(id,OWNER,false),"status")));
    }

    private void verifySpectator(Path config) throws IOException {
        Path settings = config.getParent().resolve("areas-hint/server-config.json");
        byte[] previous = java.nio.file.Files.readAllBytes(settings);
        try {
            JsonObject enabled = ClassicServerSettings.toJson();
            enabled.addProperty("force_use_areahint",true);
            java.nio.file.Files.write(settings,enabled.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ClassicServerSettings.load(config.toFile(),"creative");
            String change = "replaceareagamemode mode "+DIM+" spectator 西区";
            cmd(ADMIN,change);
            check("spectator".equals(areas.area(DIM,"西区").get("gamemode").getAsString()));
            // 用同一份已有旁观设置的存档模拟 1.7.10，核对选项、写入拒绝和实际模式。
            areas.setSpectatorFallback("creative");
            cmd(ADMIN,"replaceareagamemode select "+DIM+" 西区");
            check(replies.stream().noneMatch(line -> line.contains(" spectator ")));
            check("creative".equals(areas.nativeGamemode(areas.area(DIM,"西区").get("gamemode").getAsString())));
            cmd(ADMIN,"replaceareagamemode mode "+DIM+" survival 西区");
            fail(ClassicLanguage.server("gamemode.error.invalid_mode","spectator"),()->cmd(ADMIN,change));
            check("survival".equals(areas.area(DIM,"西区").get("gamemode").getAsString()));
        } finally {
            areas.setSpectatorFallback(null);
            java.nio.file.Files.write(settings,previous);
            ClassicServerSettings.load(config.toFile(),"survival");
        }
    }
    private String idFromReply() { return replies.get(0).substring("/areahint approval show ".length()); }
    private void cmd(UUID player,String text) throws IOException {
        replies.clear();
        check(ClassicCommands.execute(areas,DIM,player,OWNER.equals(player) ? "Alice" : "Tester",ADMIN.equals(player),
                text.split(" "),replies::add));
    }
    interface Call { void run() throws IOException; }
    private static void fail(String key,Call action) throws IOException {
        try { action.run(); } catch (IOException e) {
            if (!key.equals(e.getMessage())) throw e;
            return;
        }
        throw new AssertionError(key);
    }
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
}
