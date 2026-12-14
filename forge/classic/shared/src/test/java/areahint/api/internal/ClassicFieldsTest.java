package areahint.api.internal;

import areahint.api.v1.*;
import areahint.classic.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

// 在经典版实际使用的 Gson、世界文件与审批路径上运行，覆盖五个 Forge 节点。
public final class ClassicFieldsTest {
    private static final String DIM = "minecraft:overworld";
    private static final String SHAPE = "\"vertices\":[{\"x\":0,\"z\":0},{\"x\":10,\"z\":0},{\"x\":10,\"z\":10},{\"x\":0,\"z\":10}]";

    private static AreaView latest() {
        return AreasHintApi.server().locate(DIM,4,64,4).value().get().leaf().get();
    }

    public static void verify(Path game) throws IOException {
        ClassicAreas areas = ClassicAreas.open(game.resolve("config").toFile(),"classic-api");
        areas.add(DIM,"{\"name\":\"城\",\"level\":1,"+SHAPE+"}");
        areas.add(DIM,"{\"name\":\"宫\",\"level\":2,\"base-name\":\"城\",\"signature\":\"Alice\","
                + "\"extensions\":{\"test\":{\"music\":\"spoof\"}},"+SHAPE+"}");
        equal(false,areas.area(DIM,"宫").has("extensions"));
        UUID actor = UUID.randomUUID();
        ClassicApiServer<String> host = new ClassicApiServer<>(p -> new Position(p,DIM,4,64,4),p -> p,p -> "admin".equals(p));
        host.start();
        try {
            host.bind(areas);
            host.join(actor,"Alice",false);
            ServerAreas api = AreasHintApi.server();
            equal(2,api.locatePlayer(actor).value().get().path().size());
            AreaField<Long> secret = Extensions.registry("quest").register("enabled",Long.class);
            AreaField<String> music = Extensions.registry("music").register("enabled",String.class,FieldVisibility.SYNCED);
            AreaView stale = latest();
            long beforeSync = areas.dataVersion();
            equal(FieldWriteStatus.CREATED,secret.set(stale,123456L));
            equal(beforeSync,areas.dataVersion());
            equal(FieldWriteStatus.CONFLICT,music.set(stale,"old"));
            equal(FieldWriteStatus.CREATED,music.set(latest(),"song"));
            equal(true,areas.snapshot(DIM).contains("song"));
            equal(false,areas.snapshot(DIM).contains("quest"));
            verifyClient(areas,actor,music,secret);
            ClassicEditor editor = new ClassicEditor();
            editor.load(DIM,areas.snapshot(DIM));
            editor.select("宫");
            editor.draft().addProperty("name","内殿");
            areas.edit(DIM,editor.request(),"admin",true);
            equal("内殿",latest().name());
            equal(123456L,secret.get(latest()).get());
            EditContext alice = api.context(actor).get();
            EditResult pending = api.submit(alice,AreaEdit.subtitle(latest(),"副标题"));
            equal(EditStatus.PENDING_APPROVAL,pending.status());
            String command = "approval show "+pending.requestId().get();
            String response = ClassicMenuServer.handle(areas,DIM,actor,"Alice",false,ClassicMenuServer.request("x",command));
            equal(true,response.contains("副标题"));
            equal(false,response.contains("123456"));
            // 写入通知到达时，原版服务端编辑和 API 查询必须已切换到同一份记录。
            final boolean[] fresh = {false};
            try (Subscription ignored = api.onSnapshotChanged(snapshot ->
                    fresh[0] = !areas.snapshot(DIM).contains("song") && !music.get(latest()).isPresent())) {
                equal(FieldWriteStatus.REMOVED,music.remove(latest()));
            }
            equal(true,fresh[0]);
            areas.reload();
            equal(false,music.get(latest()).isPresent());
            equal(123456L,secret.get(latest()).get());
            host.join(actor,"admin",true);
            equal(EditStatus.DENIED,api.submit(alice,AreaEdit.recolor(latest(),"#AB1234")).status());
            equal(EditStatus.APPLIED,api.submit(api.context(actor).get(),AreaEdit.recolor(latest(),"#AB1234")).status());
            equal("#AB1234",latest().color());
            equal(123456L,secret.get(latest()).get());
            verifyEdits(areas,host,actor,secret);
        } finally {
            host.stop();
        }
        equal(QueryStatus.NO_SESSION,AreasHintApi.server().snapshot(DIM).status());
    }

    private static void verifyEdits(ClassicAreas areas, ClassicApiServer<String> host, UUID adminId,
                                    AreaField<Long> secret) throws IOException {
        ServerAreas api = AreasHintApi.server();
        EditContext admin = api.context(adminId).get();
        UUID owner = UUID.randomUUID();
        host.join(owner,"Alice",false);
        EditContext alice = api.context(owner).get();
        UUID areaId = latest().id();
        equal(FieldWriteStatus.UPDATED,secret.set(latest(),9007199254740992L));
        AreaEdit subtitle = AreaEdit.subtitle(latest(),"甲/n乙\\n丙");
        equal(EditPermission.REQUIRES_APPROVAL,api.permission(alice,subtitle));
        EditResult preview = api.preflight(alice,subtitle);
        equal(EditStatus.PENDING_APPROVAL,preview.status());
        equal(false,preview.requestId().isPresent());
        AreaEdit invalid = AreaEdit.recolor(latest(),"#GGGGGG");
        equal(ErrorCode.INVALID_COLOR,api.preflight(admin,invalid).error());
        equal(EditStatus.INVALID,api.submit(admin,invalid).status());
        equal(ErrorCode.INVALID_COLOR,api.submit(admin,invalid).error());
        equal(ErrorCode.INVALID_SUBTITLE,api.preflight(admin,AreaEdit.subtitle(latest()," /n ")).error());
        equal(ErrorCode.INVALID_DESCRIPTION,api.preflight(admin,AreaEdit.description(latest()," ")).error());
        equal(ErrorCode.AREA_NAME_CONFLICT,api.preflight(admin,AreaEdit.rename(latest(),"城")).error());
        equal(ErrorCode.INVALID_NAME,api.preflight(admin,AreaEdit.rename(latest()," ")).error());
        equal(ErrorCode.INVALID_HIERARCHY,api.preflight(admin,AreaEdit.delete(api.snapshot(DIM).value().get().findByName("城").get(0))).error());
        equal("#AB1234",latest().color());
        List<ApprovalStatus> statuses = new ArrayList<>();
        List<AreaChange.Origin> origins = new ArrayList<>();
        try (Subscription listener = api.onApproval(alice,info -> statuses.add(info.status()));
             Subscription changes = api.onAreaUpdated(change -> origins.add(change.origin()))) {
            String request = api.submit(alice,subtitle).requestId().get();
            equal(ApprovalStatus.PENDING,api.approval(alice,request).get().status());
            equal(false,api.approval(admin,request).isPresent());
            equal(false,api.cancel(admin,request));
            equal(FieldWriteStatus.UPDATED,secret.set(latest(),9007199254740993L));
            ClassicCommands.execute(areas,DIM,adminId,"admin",true,new String[]{"approval","approve",request,"0"},line -> {});
            equal(9007199254740993L,secret.get(latest()).get());
            equal("甲\n乙\n丙",latest().subtitle().get());
            equal(true,origins.contains(AreaChange.Origin.APPROVAL));
            equal(EditStatus.APPLIED,api.submit(alice,AreaEdit.subtitle(latest(),"甲/n乙/n丙")).status());
            String second = api.submit(alice,AreaEdit.subtitle(latest(),"")).requestId().get();
            equal(true,api.cancel(alice,second));
            equal(false,api.cancel(alice,second));
            equal(ApprovalStatus.CANCELLED,api.approval(alice,second).get().status());
            equal(Arrays.asList(ApprovalStatus.PENDING,ApprovalStatus.APPROVED,ApprovalStatus.PENDING,ApprovalStatus.CANCELLED),statuses);
        }
        String conflict = api.submit(alice,AreaEdit.subtitle(latest(),"过期字幕")).requestId().get();
        equal(EditStatus.APPLIED,api.submit(admin,AreaEdit.subtitle(latest(),"")).status());
        try {
            ClassicCommands.execute(areas,DIM,adminId,"admin",true,new String[]{"approval","approve",conflict,"0"},line -> {});
            throw new AssertionError("旧的副字幕申请不应覆盖新值");
        } catch (IOException failed) {
            equal("approval.error.conflict",failed.getMessage());
        }
        equal(ApprovalStatus.CONFLICT,api.approval(alice,conflict).get().status());
        equal(true,api.cancel(alice,conflict));
        equal(false,latest().subtitle().isPresent());
        equal(EditStatus.APPLIED,api.submit(admin,AreaEdit.description(latest(),"旧宫介绍")).status());
        equal(EditStatus.APPLIED,api.submit(admin,AreaEdit.rename(latest(),"寝宫")).status());
        equal("旧宫介绍",api.description(latest()).get());
        equal("寝宫",api.findById(areaId).get().name());
        equal(EditStatus.APPLIED,api.submit(admin,AreaEdit.surfaceName(latest(),"皇城")).status());
        equal("皇城",latest().displayName());
        equal("旧宫介绍",api.description(latest()).get());
        equal(EditStatus.APPLIED,api.submit(admin,AreaEdit.description(latest(),"皇家建筑")).status());
        equal("皇家建筑",api.description(latest()).get());
        equal(EditStatus.APPLIED,api.submit(admin,AreaEdit.description(latest(),"")).status());
        equal(false,api.description(latest()).isPresent());
        equal(EditStatus.APPLIED,api.submit(admin,AreaEdit.altitude(latest(),30.0,120.0)).status());
        equal(30.0,latest().minY().getAsDouble());
        List<Vertex> ring = Arrays.asList(new Vertex(2,2),new Vertex(8,2),new Vertex(8,8),new Vertex(2,8));
        equal(EditStatus.APPLIED,api.submit(admin,AreaEdit.boundary(latest(),ring)).status());
        equal(2.0,latest().vertices().get(0).x());
        equal(EditStatus.APPLIED,api.submit(admin,AreaEdit.delete(latest())).status());
        equal(false,api.findById(areaId).isPresent());
        AreaEdit create = AreaEdit.create(api.snapshot(DIM).value().get(),"寝宫",2,"城",ring,null,null);
        equal(EditPermission.DIRECT,api.permission(admin,create));
        equal(EditStatus.APPLIED,api.submit(admin,create).status());
        equal(false,areaId.equals(latest().id()));
        equal(false,secret.get(latest()).isPresent());
        AreaEdit name = AreaEdit.dimensionName(api.snapshot(DIM).value().get(),"中州");
        equal(EditPermission.DENIED,api.permission(alice,name));
        equal(EditStatus.APPLIED,api.submit(admin,name).status());
        equal(EditStatus.APPLIED,api.submit(admin,AreaEdit.dimensionColor(api.snapshot(DIM).value().get(),"#777777")).status());
        areas.reload();
        equal("中州",api.snapshot(DIM).value().get().dimension().displayName());
        equal("admin",api.snapshot(DIM).value().get().dimension().signature().get());
        equal("#777777",api.snapshot(DIM).value().get().dimension().color().get());
        // 通过旧版指令实际分割，检查独立 ID 和事件的原始域名。
        UUID beforeSplit = latest().id();
        List<AreaChange> splits = new ArrayList<>();
        try (Subscription hook = api.onAreaSplit(splits::add)) {
            for (String command : Arrays.asList("dividearea select 寝宫","dividearea point 5 2","dividearea point 5 8",
                    "dividearea name 1 东殿","dividearea name 2 西殿","dividearea save")) {
                ClassicCommands.execute(areas,DIM,adminId,"admin",true,command.split(" "),line -> {});
            }
        }
        equal(1,splits.size());
        equal(beforeSplit,splits.get(0).before().get().id());
        equal(2,splits.get(0).splitResults().size());
        equal(false,api.findById(beforeSplit).isPresent());
        ClassicApiServer<String> tiny = new ClassicApiServer<>(p -> null,p -> p,p -> true,5);
        equal(true,tiny.fits("12345"));
        equal(false,tiny.fits("中文"));
    }

    private static void verifyClient(ClassicAreas areas, UUID id, AreaField<String> music, AreaField<Long> secret) {
        ClassicApiClient client = new ClassicApiClient();
        ClassicEditor editor = ClassicEditor.CLIENT;
        ClientAreas api = AreasHintApi.client();
        Object player = new Object();
        client.connection(new Object());
        try {
            editor.reset();
            client.tick(id,player,DIM,"世界",false,4,64,4);
            equal(QueryStatus.NOT_READY,api.current().status());
            editor.load(DIM,areas.snapshot(DIM));
            client.tick(id,player,DIM,"世界",false,4,64,4);
            AreaView local = api.current().value().get().leaf().get();
            equal("song",music.get(local).get());
            equal(false,secret.get(local).isPresent());
            equal(FieldWriteStatus.CONFLICT,music.set(local,"client"));
            List<String> replies = new ArrayList<>();
            FieldEditor fieldEditor = new FieldEditor() {
                public String label() { return "音乐"; }
                public void open(AreaView target) { replies.add(target.name()); }
            };
            try (Subscription editorHook = Extensions.registry("music").registerEditor(music,fieldEditor)) {
                ClassicApiClient.fields("/areahint fields","",replies::add);
                ClassicApiClient.fields("/areahint fields","1",replies::add);
                equal(Arrays.asList("/areahint fields 1  音乐","宫"),replies);
            }
            List<ChangeCause> causes = new ArrayList<>();
            try (Subscription watch = api.onLocalChange(change -> causes.add(change.cause()))) {
                client.tick(id,player,DIM,"世界",false,4,64,4,"#010203","Alice",true);
                equal("Alice",api.snapshot().value().get().dimension().signature().get());
                Object respawned = new Object();
                String nether = "minecraft:the_nether";
                client.tick(id,respawned,nether,"下界",false,4,64,4);
                editor.load(nether,"[]");
                client.tick(id,respawned,nether,"下界",false,4,64,4);
                editor.load(DIM,areas.snapshot(DIM));
                client.tick(id,player,DIM,"世界",false,4,64,4);
                equal(Arrays.asList(ChangeCause.INITIAL,ChangeCause.RESPAWN,ChangeCause.DIMENSION_CHANGE),causes);
            }
            try {
                editor.load(DIM,"[{}]");
                throw new AssertionError("不应加载损坏的域名");
            } catch (IllegalArgumentException expected) {
                client.tick(id,player,DIM,"世界",false,4,64,4);
                equal(QueryStatus.LOAD_FAILED,api.current().status());
            }
            editor.load(DIM,"[]");
            client.tick(id,player,DIM,"世界",true,4,64,4);
            equal(DataSource.PERSONAL,api.current().value().get().source());
        } finally {
            client.connection(null);
            editor.reset();
        }
        equal(QueryStatus.NO_SESSION,api.current().status());
    }

    private static void equal(Object expected,Object actual) {
        if (!Objects.equals(expected,actual)) throw new AssertionError(expected+" != "+actual);
    }
}
