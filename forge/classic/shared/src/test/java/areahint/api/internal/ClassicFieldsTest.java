package areahint.api.internal;

import areahint.api.v1.*;
import areahint.classic.*;
import java.io.IOException;
import java.nio.file.Path;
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
        } finally {
            host.stop();
        }
        equal(QueryStatus.NO_SESSION,AreasHintApi.server().snapshot(DIM).status());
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
