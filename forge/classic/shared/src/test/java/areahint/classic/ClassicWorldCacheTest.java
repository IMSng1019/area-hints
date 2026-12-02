package areahint.classic;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** 多人镜像要能跨连接恢复和更新，并隔离远程地址、维度和本机集成服务端。 */
final class ClassicWorldCacheTest {
    static void run(Path game) throws IOException {
        String dim="minecraft:overworld";
        JsonObject policy=new JsonParser().parse("{\"world\":\"村庄\",\"dimensions\":[{\"dimensionId\":\"minecraft:overworld\",\"displayName\":\"原野\"}],"
                + "\"dimensionDocument\":{\"description\":\"维度介绍\"},\"config\":{\"submit_approval\":true}}").getAsJsonObject();
        String record="[{\"name\":\"test\",\"surfacename\":\"市区\"}]";
        ClassicWorldCache cache=new ClassicWorldCache();
        cache.policy(game.toFile(),"host.example:25565",false,dim,policy);
        cache.areas(dim,record);
        cache.descriptions(dim,"{\"市区\":{\"description\":\"市区介绍\"}}");
        Path base=game.resolve("areas-hint/host.example_村庄");
        Path file=base.resolve("overworld.json");
        Path description=base.resolve("database/overworld/市区.json");
        if (!ClassicDocuments.read(file).equals(new JsonParser().parse(record)) || !Files.isRegularFile(description)
                || !Files.isRegularFile(base.resolve("database/原野.json")) || !Files.isRegularFile(base.resolve("server-config.json")))
            throw new AssertionError("首次镜像丢失域名、政策或描述");
        cache.reset();
        cache.areas(dim,"[]");
        if (ClassicDocuments.read(file).getAsJsonArray().size()!=1) throw new AssertionError("断线后写入旧缓存");
        cache.policy(game.toFile(),"host.example",false,dim,policy);
        cache.areas(dim,"[]");
        cache.descriptions(dim,"{}");
        if (ClassicDocuments.read(file).getAsJsonArray().size()!=0 || Files.exists(description)) throw new AssertionError("重连未清理已删除的域名说明");
        cache.policy(game.toFile(),"host.example:25566",false,dim,policy);
        cache.areas(dim,record);
        if (ClassicDocuments.read(file).getAsJsonArray().size()!=0) throw new AssertionError("不同端口串档");
        cache.policy(game.toFile(),"localhost",true,dim,policy);
        cache.areas(dim,record);
        if (Files.exists(game.resolve("areas-hint/localhost_村庄"))) throw new AssertionError("客户端写回集成服务端");
        cache.policy(game.toFile(),"localhost",false,dim,policy);
        if (!Files.isDirectory(game.resolve("areas-hint/!localhost_村庄"))) throw new AssertionError("本机专服镜像");
        policy.addProperty("world","迁移后");
        cache.policy(game.toFile(),"host.example",false,"forge:dimension_9",policy);
        cache.areas("forge:dimension_9",record);
        cache.areas(dim,record);
        if (Files.exists(game.resolve("areas-hint/host.example_迁移后/overworld.json"))) throw new AssertionError("模组维度或过期包串入主世界");
    }
}
