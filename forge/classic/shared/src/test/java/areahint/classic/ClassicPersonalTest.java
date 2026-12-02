package areahint.classic;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;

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
        Files.write(folder.resolve("overworld.json"),("["+areaJson.replace("\"vertices\"","\"level\":1,\"surfacename\":\"市区\",\"vertices\"")+"]").getBytes(StandardCharsets.UTF_8));
        Files.write(folder.resolve("dimensional_names.json"),"[{\"dimensionId\":\"minecraft:overworld\",\"displayName\":\"原野\",\"color\":\"#456789\"}]".getBytes(StandardCharsets.UTF_8));
        Files.write(folder.resolve("database/overworld/市区.json"),"{\"description\":\"联合域说明\"}".getBytes(StandardCharsets.UTF_8));
        ClassicEditor model=new ClassicEditor();
        ClassicLocalWorld local=new ClassicLocalWorld();
        local.load(model,game.toFile(),"play.example:25565","minecraft:overworld");
        if (!"town".equals(model.areaNameAt(0,11,0)) || !"原野".equals(local.title()) || !"#456789".equals(local.color()))
            throw new AssertionError("未安装服务端从当前地址的本地目录识别域名与维度");
        if (!"联合域说明".equals(local.book(model,0,11,0).get("text").getAsString())) throw new AssertionError("本地联合域描述");
        local.load(model,game.toFile(),"different.example","minecraft:overworld");
        if (model.areaNameAt(0,11,0)!=null || !"minecraft:overworld".equals(local.title()))
            throw new AssertionError("跨服务器不得残留旧的域名、颜色或描述");
        local.load(model,game.toFile(),"play.example","forge:dimension_12");
        if (!model.areas().isEmpty()) throw new AssertionError("模组维度串入了主世界域名");
        ClassicWorldCacheTest.run(game);
    }
}
