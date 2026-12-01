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
    }
}
