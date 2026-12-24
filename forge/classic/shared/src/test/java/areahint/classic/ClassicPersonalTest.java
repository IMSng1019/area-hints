package areahint.classic;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** 用同一批地形及配置样本覆盖旧版 Gson 和 Java 8 的五个构建入口。 */
public final class ClassicPersonalTest {
    static void run(Path game) throws IOException {
        String areaJson = "{\"name\":\"town\",\"vertices\":[{\"x\":-4,\"z\":-4},{\"x\":4,\"z\":-4},"
                + "{\"x\":4,\"z\":4},{\"x\":-4,\"z\":4}],\"altitude\":{\"min\":10,\"max\":12}}";
        JsonObject area = new JsonParser().parse(areaJson).getAsJsonObject();
        ClassicLanding.Column columns = new ClassicLanding.Column() {
            public int top(int x,int z) { return 32; }
            public boolean safe(int x,int y,int z) { return x==1 && z==0 && (y==12 || y==30); }
        };
        double[] pos = ClassicLanding.find(area,false,columns);
        if (pos == null || pos[0]!=1.5 || pos[1]!=12 || pos[2]!=.5) throw new AssertionError("中心柱危险后的邻柱落点");
        area.getAsJsonObject("altitude").addProperty("min",13);
        if (ClassicLanding.find(area,true,columns)!=null) throw new AssertionError("空高度区间");
        Path config = game.resolve("areas-hint/config.json");
        Files.write(config,"{\"future\":42,\"subtitleSize\":\"small\"}".getBytes(StandardCharsets.UTF_8));
        ClassicClientSettings.load(game.toFile());
        if (!"small".equals(ClassicClientSettings.get().getSubtitleSize())) throw new AssertionError("旧字段");
        ClassicClientSettings.apply(new String[]{"frequency","2.5"});
        if (!"small".equals(ClassicClientSettings.get().getSubtitleSize())) throw new AssertionError("其他修改覆盖了旧字段");
        if (ClassicClientSettings.get().getFrequency()!=2.5) throw new AssertionError("小数频率");
        JsonObject stored = new JsonParser().parse(new String(Files.readAllBytes(config),StandardCharsets.UTF_8)).getAsJsonObject();
        if (stored.get("future").getAsInt()!=42) throw new AssertionError("未来字段");
        try {
            ClassicClientSettings.apply(new String[]{"frequency","NaN"});
            throw new AssertionError("非有限值");
        } catch (IllegalArgumentException expected) {
            if (ClassicClientSettings.get().getFrequency()!=2.5) throw new AssertionError("非法值改变了配置");
        }
        ClassicHudTest.run();
        areahint.titleeditor.ClassicTitleArchiveTest.run(game);
        Path language=game.resolve("areas-hint/lang/my_pack.json");
        Files.write(language,"{\"command.button.area\":\"本地语言 %{0}\"}".getBytes(StandardCharsets.UTF_8));
        ClassicClientSettings.apply(new String[]{"language","select","my_pack"});
        ClassicClientSettings.followLanguage("en_US");
        if (!"本地语言 %甲".equals(ClassicLanguage.format(ClassicClientSettings.translate("command.button.area"),"甲")))
            throw new AssertionError("锁定自定义语言及参数替换");
        ClassicClientSettings.apply(new String[]{"language","select","auto"});
        ClassicClientSettings.followLanguage("en_US");
        if (!"en_us".equals(ClassicClientSettings.get().getLanguage())) throw new AssertionError("自动适配原版语言");
        Path folder=game.resolve("areas-hint/play.example_TempWorld");
        Files.createDirectories(folder.resolve("database/overworld"));
        String manualAreas="["+areaJson.replace("\"vertices\"","\"level\":1,\"surfacename\":\"市区\",\"vertices\"")+"]";
        Files.write(folder.resolve("overworld.json"),manualAreas.getBytes(StandardCharsets.UTF_8));
        Files.write(folder.resolve("dimensional_names.json"),"[{\"dimensionId\":\"minecraft:overworld\",\"displayName\":\"原野\",\"color\":\"#456789\"}]".getBytes(StandardCharsets.UTF_8));
        Files.write(folder.resolve("database/overworld/市区.json"),"{\"description\":\"联合域说明\"}".getBytes(StandardCharsets.UTF_8));
        ClassicEditor model=new ClassicEditor();
        ClassicLocalWorld local=new ClassicLocalWorld();
        java.util.UUID owner=java.util.UUID.randomUUID();
        String dim="minecraft:overworld";
        local.load(model,game.toFile(),"play.example:25565",owner,dim);
        if (!"town".equals(model.areaNameAt(0,11,0)) || !"原野".equals(local.title()) || !"#456789".equals(local.color()))
            throw new AssertionError("未安装服务端从当前地址的本地目录识别域名与维度");
        if (!"联合域说明".equals(local.book(model,0,11,0).get("text").getAsString())) throw new AssertionError("本地联合域描述");
        model.select(null);
        model.draft().addProperty("name","私有域");
        model.record(10,10); model.record(15,10); model.record(10,15);
        local.save(model,model.request(),"Alice",true);
        model.select("私有域");
        model.draft().addProperty("color","#778899");
        model.setDescription("重进可见");
        local.save(model,model.request(),"Alice",false);
        local.load(model,game.toFile(),"different.example",owner,dim);
        if (model.areaNameAt(0,11,0)!=null || model.areaNameAt(11,11,11)!=null)
            throw new AssertionError("跨服务器不得残留旧的域名、颜色或描述");
        local.load(model,game.toFile(),"play.example:25566",owner,dim);
        if (model.areaNameAt(11,11,11)!=null) throw new AssertionError("同一地址不同端口共用了个人域名");
        local.load(model,game.toFile(),"play.example",java.util.UUID.randomUUID(),dim);
        if (model.areaNameAt(11,11,11)!=null) throw new AssertionError("同服不同账号共用了个人域名");
        local.load(model,game.toFile(),"PLAY.EXAMPLE",owner,dim);
        model.select("私有域");
        if (!"私有域".equals(model.areaNameAt(11,11,11)) || !"#778899".equals(model.draft().get("color").getAsString())
                || !"重进可见".equals(model.description())) throw new AssertionError("重连后个人域名或描述未恢复");
        String oldDraft=model.requestDelete();
        for (String step : new String[]{"recolor select 私有域","recolor color #DDBBAA","recolor confirm"}) {
            JsonObject answer=new JsonParser().parse(local.menu(model,ClassicMenuServer.request("editor-test",step),"Alice")).getAsJsonObject();
            if (answer.has("error")) throw new AssertionError(answer.toString());
        }
        try {
            local.save(model,oldDraft,"Alice",false);
            throw new AssertionError("旧草稿不应覆盖图形面板的新修改");
        } catch (IOException conflict) {
            if (!"vizedit.error.conflict".equals(conflict.getMessage())) throw conflict;
        }
        model.select("私有域");
        if (!"#DDBBAA".equals(model.draft().get("color").getAsString())) throw new AssertionError("个人编辑面板应即时刷新域名");
        local.save(model,model.requestDelete(),"Alice",false);
        if (model.areaNameAt(11,11,11)!=null || !manualAreas
                .equals(new String(Files.readAllBytes(folder.resolve("overworld.json")),StandardCharsets.UTF_8)))
            throw new AssertionError("删除应生效且保留旧只读文件");
        local.load(model,game.toFile(),"play.example",owner,"forge:dimension_12");
        if (!model.areas().isEmpty()) throw new AssertionError("模组维度串入了主世界域名");
        concurrentClients(game,dim,owner,areaJson.replace("\"vertices\"","\"level\":1,\"vertices\""));
        ClassicWorldCacheTest.run(game);
    }

    private static void concurrentClients(Path game,String dim,UUID owner,String json) throws IOException {
        ClassicLocalWorld first=new ClassicLocalWorld(), second=new ClassicLocalWorld();
        ClassicEditor a=new ClassicEditor(), b=new ClassicEditor();
        first.load(a,game.toFile(),"shared.example",owner,dim);
        second.load(b,game.toFile(),"shared.example",owner,dim);
        first.add(a,json.replace("town","first"),"Alice");
        JsonObject selected=new JsonParser().parse(second.menu(b,ClassicMenuServer.request("choose","recolor select first"),"Alice")).getAsJsonObject();
        if (selected.has("error")) throw new AssertionError("已打开的另一个客户端应能编辑新域名");
        b.select("first");
        b.draft().addProperty("color","#112233");
        String stale=b.request();
        a.select("first");
        a.draft().addProperty("color","#445566");
        first.save(a,a.request(),"Alice",false);
        try {
            second.save(b,stale,"Alice",false);
            throw new AssertionError("跨实例的过期编辑不能覆盖同一域名");
        } catch (IOException conflict) {
            if (!"vizedit.error.conflict".equals(conflict.getMessage())) throw conflict;
        }
        second.command(b,new String[]{"recolor","color","#AABBCC"},"Alice",line -> {});
        try {
            second.command(b,new String[]{"recolor","confirm"},"Alice",line -> {});
            throw new AssertionError("过期命令表单不能覆盖另一实例的改动");
        } catch (IOException conflict) {
            if (!"vizedit.error.conflict".equals(conflict.getMessage())) throw conflict;
        }
        // 模拟新版客户端在几何已替换、描述还在写入时异常退出。
        Path folder=areahint.world.PersonalWorldFolder.resolve(game.resolve("areas-hint"),"shared.example",owner);
        JsonObject journal=new JsonObject(), before=new JsonObject(), after=new JsonObject();
        before.add("overworld.json",ClassicDocuments.read(folder.resolve("overworld.json")));
        after.add("overworld.json",new com.google.gson.JsonArray());
        journal.addProperty("world",folder.toAbsolutePath().normalize().toString());
        journal.addProperty("committed",false);
        journal.add("before",before); journal.add("after",after);
        ClassicDocuments.write(folder.resolve(".personal-edit-transaction"),journal);
        ClassicDocuments.write(folder.resolve("overworld.json"),after.get("overworld.json"));
        CyclicBarrier start=new CyclicBarrier(2);
        ExecutorService clients=Executors.newFixedThreadPool(2);
        try {
            Future<?> writing=clients.submit(() -> {
                start.await();
                first.add(a,json.replace("town","A"),"Alice");
                return null;
            });
            Future<?> editing=clients.submit(() -> {
                start.await();
                JsonObject answer=new JsonParser().parse(second.menu(b,ClassicMenuServer.request("add","add "+json.replace("town","B")),"Alice")).getAsJsonObject();
                if (answer.has("error")) throw new AssertionError(answer.toString());
                return null;
            });
            writing.get(10,TimeUnit.SECONDS);
            editing.get(10,TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException(interrupted);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException failure) {
            throw new AssertionError("两个客户端并发写入",failure);
        } finally { clients.shutdownNow(); }
        first.load(a,game.toFile(),"shared.example",owner,dim);
        a.select("first");
        if (a.areas().size()!=3 || !"#445566".equals(a.draft().get("color").getAsString())
                || Files.exists(folder.resolve(".personal-edit-transaction")) || !Files.isRegularFile(folder.resolve(".personal-edit.lock")))
            throw new AssertionError("跨版本事务恢复和并发写入必须保留三份域名");
    }
}
