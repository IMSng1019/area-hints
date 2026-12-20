package areahint.classic;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.UUID;
import java.util.List;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;

/** 使用真实指令保存数据，覆盖旧版本首次建域后的权限、颜色和重载行为。 */
final class ClassicServerParityTest {
    static void verify(Path game) throws java.io.IOException {
        String dimension = ClassicAreas.dimension(0);
        UUID owner = UUID.randomUUID();
        ClassicAreas areas = ClassicAreas.open(game.resolve("config").toFile(), "parity");
        String external = UUID.randomUUID().toString();
        areahint.api.v1.ExternalApproval form = new areahint.api.v1.ExternalApproval("job", owner, "Builder", dimension, "Title", "Details");
        areas.documents.externalApproval(new areahint.api.v1.ApprovalInfo(external, owner, areahint.api.v1.ApprovalStatus.PENDING,
                "example:job"), form, null, "", "");
        check(areas.documents.list(owner, false).size() == 1 && areas.documents.list(UUID.randomUUID(), false).isEmpty(), "联动申请隔离");
        check(!areas.documents.cancel(owner, "Builder", external, areas), "联动申请由来源撤回");
        areas.documents.externalApproval(new areahint.api.v1.ApprovalInfo(external, owner, areahint.api.v1.ApprovalStatus.RETURNED,
                "example:job"), form, UUID.randomUUID(), "OP", "revise");
        JsonObject reply = areas.documents.visible(external, owner, false);
        check(!areas.approvalEnabled(reply) && reply.getAsJsonArray("history").size() == 1, "联动回复只读");
        String json = "{\"name\":\"West Gate\",\"level\":1,\"type\":\"urban\",\"color\":\"ff00bb\","
                + "\"vertices\":[{\"x\":0,\"z\":0},{\"x\":9,\"z\":0},{\"x\":0,\"z\":9}]}";
        String id = areas.submitAdd(dimension,json,owner,"Builder",false);
        ClassicCommands.execute(areas,dimension,UUID.randomUUID(),"Admin",true,
                new String[]{"approval","approve",id,"0"},line -> {});
        JsonObject approved = areas.area(dimension,"West Gate");
        if (!"Builder".equals(ClassicArea.string(approved,"signature"))) throw new AssertionError("添加域名后应能以创建者身份编辑");
        if ("urban".equals(ClassicArea.string(approved,"type"))) throw new AssertionError("普通添加申请应遵守独立的城市化开关");
        if (!"#FF00BB".equals(ClassicArea.string(approved,"color"))) throw new AssertionError("十六进制颜色缺少标准化");
        JsonObject corner = approved.getAsJsonArray("second-vertices").get(0).getAsJsonObject();
        check(corner.get("y").equals(corner.get("z")),"二级顶点在两代文件读取器中必须指向同一坐标");
        List<String> completions = ClassicCompletions.suggest(areas,dimension,new String[]{"rename","select","West","G"},cmd -> true);
        check(completions.equals(java.util.Collections.singletonList("Gate")),"含空格域名的补全");
        UUID admin=UUID.randomUUID();
        edit(areas,dimension,admin,"rename","select","West Gate");
        check(ClassicCommands.chatInput(areas,ClassicAreas.dimension(-1),admin,"South")==null,"跨维度聊天不能意外录入");
        edit(areas,dimension,admin,ClassicCommands.chatInput(areas,dimension,admin,"South Gate"));
        edit(areas,dimension,admin,ClassicCommands.chatInput(areas,dimension,admin,"南城"));
        edit(areas,dimension,admin,"rename","confirm");
        long revision=areas.dataVersion();
        edit(areas,dimension,admin,"adddescription","select","South Gate");
        edit(areas,dimension,admin,"adddescription","text","First line\n第二行");
        edit(areas,dimension,admin,"adddescription","confirm");
        check(areas.dataVersion()>revision,"单独编辑描述必须刷新已连接客户端");
        check("南城".equals(areas.bookTitle(dimension,"South Gate")),"书名使用联合域名");
        check("First line\n第二行".equals(areas.description(dimension,"South Gate",false)),"书正文换行");
        edit(areas,dimension,admin,"sethigh","custom","South Gate");
        check(ClassicCommands.chatInput(areas,dimension,admin,"77.25").length==0,"先记录最高高度");
        edit(areas,dimension,admin,ClassicCommands.chatInput(areas,dimension,admin,"65.5"));
        edit(areas,dimension,admin,"sethigh","confirm");
        check(areas.areaNameAt(dimension,1,65.25,1)==null && "South Gate".equals(areas.areaNameAt(dimension,1,65.5,1)),"小数高度边界");
        Path base=game.resolve("log-test");
        try (ClassicAreaLog log=new ClassicAreaLog(base,true)) {
            log.sample(areas,owner,"Builder",dimension,1,70,1);
            log.sample(areas,owner,"Builder",dimension,1,70,1);
            log.sample(areas,owner,"Builder",dimension,1,80,1);
        }
        try (java.util.stream.Stream<Path> files=Files.list(base.resolve("server_log"))) {
            List<String> lines=Files.readAllLines(files.filter(f->f.toString().endsWith(".log")).findFirst().get(),StandardCharsets.UTF_8);
            check(lines.size()==2 && lines.stream().allMatch(line->line.contains("Builder") && line.contains("南城") && line.contains("South Gate")),
                    "同一域名内停留不会重复记录进出日志");
        }
    }

    private static void edit(ClassicAreas areas,String dim,UUID id,String... args) throws java.io.IOException {
        check(ClassicCommands.execute(areas,dim,id,"Admin",true,args,line -> {}),"命令必须由共同分派器处理");
    }

    private static void check(boolean passed,String description) {
        if (!passed) throw new AssertionError(description);
    }
}
