package areahint.api.internal;

import areahint.api.v1.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class ApiRuntimeTest implements Host {
    private static final String WORLD = "minecraft:overworld";
    private static final ApiRuntime SERVER = ApiRuntime.SERVER;
    private static final ApiRuntime CLIENT = ApiRuntime.CLIENT;
    private final UUID player = UUID.randomUUID();
    private Object entity = new Object();
    private String dimension = WORLD;
    private int x = -1;
    private int scans;
    private final List<PlayerAreaChange> events = new ArrayList<>();
    private final List<Subscription> hooks = new ArrayList<>();
    @TempDir Path folder;

    public Position position(UUID id) {
        return id != null && !player.equals(id) ? null : new Position(entity, dimension, x, 64, 2);
    }
    public Iterable<UUID> online() { scans++; return Collections.singletonList(player); }
    public void saved(String dimension, boolean sync) { fail(); }
    public EditResult edit(UUID actor, AreaEdit edit) { return EditResult.pending("test"); }

    private String area(String name, int start, int end, int level) {
        String p = "[{\"x\":" + start + ",\"z\":0},{\"x\":" + end + ",\"z\":0},{\"x\":" + end
                + ",\"z\":6},{\"x\":" + start + ",\"z\":6}]";
        return "{\"name\":\"" + name + "\",\"level\":" + level + ",\"vertices\":" + p + ",\"second-vertices\":" + p
                + ",\"altitude\":{\"min\":64,\"max\":66},\"signature\":\"A\",\"signatures\":[\"A\",\"B\"]"
                + (level == 1 ? "" : ",\"base-name\":\"王都\",\"surfacename\":\"皇城\"") + "}";
    }

    private String data() {
        return "[" + area("王都", 0, 15, 1) + "," + area("王宫", 0, 4, 2) + "," + area("码头", 6, 10, 2) + "]";
    }

    private void start() {
        SERVER.start(DataSource.SERVER, this);
        SERVER.publish(WORLD, "主世界", data(), null, false);
    }

    private void expect(ChangeCause cause, String left, String entered) {
        assertEquals(1, events.size());
        PlayerAreaChange e = events.remove(0);
        assertEquals(cause, e.cause());
        assertEquals(left, e.left().stream().map(AreaView::name).collect(Collectors.joining(",")));
        assertEquals(entered, e.entered().stream().map(AreaView::name).collect(Collectors.joining(",")));
    }

    @AfterEach void close() {
        hooks.forEach(Subscription::close);
        SERVER.stop();
        CLIENT.stop();
    }

    @Test void locationAndImmutablePaths() {
        start();
        ServerAreas api = AreasHintApi.server();
        assertEquals(QueryStatus.PLAYER_OFFLINE, api.locatePlayer(UUID.randomUUID()).status());
        assertEquals(QueryStatus.UNKNOWN_DIMENSION, api.snapshot("other:overworld").status());
        assertEquals("主世界", api.locatePlayer(player).value().get().displayName());
        AreaLocation here = api.locate(WORLD, 2, 64, 2).value().get();
        assertEquals("皇城", here.displayName());
        assertEquals("王宫", here.leaf().get().name());
        assertEquals(Arrays.asList("A", "B"), here.leaf().get().signatures());
        assertThrows(UnsupportedOperationException.class, () -> here.path().clear());
        assertThrows(UnsupportedOperationException.class, () -> here.leaf().get().vertices().clear());
        assertTrue(api.locate(WORLD, 2, 67, 2).value().get().path().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> api.locate(WORLD, Double.NaN, 64, 2));
        SERVER.publish("other:overworld", "镜像", null, null, false);
        assertFalse(api.snapshot("other:overworld").value().get().dimension().supportsPolygons());
    }

    @Test void playerLifecycleAndCommonAncestor() {
        start();
        SERVER.tick();
        assertEquals(0, scans);
        hooks.add(SERVER.onPlayerChange(events::add));
        SERVER.tick();
        expect(ChangeCause.INITIAL, "", "");
        x = 2;
        SERVER.tick();
        expect(ChangeCause.POSITION, "", "王都,王宫");
        x = 7;
        SERVER.tick();
        expect(ChangeCause.POSITION, "王宫", "码头");
        x = 12;
        SERVER.tick();
        expect(ChangeCause.POSITION, "码头", "");
        SERVER.respawn(player);
        SERVER.tick();
        expect(ChangeCause.RESPAWN, "", "");
        dimension = "minecraft:the_end";
        SERVER.waiting(dimension);
        SERVER.tick();
        assertTrue(events.isEmpty());
        SERVER.publish(dimension, "末地", data(), null, false);
        SERVER.tick();
        expect(ChangeCause.DIMENSION_CHANGE, "王都", "王都");
        SERVER.disconnect(player);
        expect(ChangeCause.DISCONNECT, "王都", "");
        hooks.get(0).close();
        hooks.get(0).close();
        int previous = scans;
        SERVER.tick();
        assertEquals(previous, scans);
    }

    @Test void reloadDoesNotInventMovement() {
        List<Long> published = new ArrayList<>();
        List<Boolean> reloads = new ArrayList<>();
        hooks.add(SERVER.onSnapshotChanged(s -> published.add(s.revision())));
        hooks.add(SERVER.onReload(() -> reloads.add(true)));
        hooks.add(SERVER.onPlayerChange(events::add));
        start();
        x = 2;
        SERVER.tick();
        expect(ChangeCause.INITIAL, "", "王都,王宫");
        SERVER.publish(WORLD, "主世界", data(), null, false);
        SERVER.reloaded();
        assertEquals(1, reloads.size());
        assertEquals(1, published.size());
        SERVER.publish(WORLD, "主世界", data().replace("皇城","宫殿"), null, false);
        SERVER.tick();
        assertTrue(events.isEmpty());
        SERVER.publish(WORLD, "主世界", data().replace("王宫","内殿"), null, false);
        SERVER.tick();
        expect(ChangeCause.DATA_CHANGE, "王宫", "内殿");
        SERVER.failed(WORLD);
        SERVER.tick();
        assertEquals(QueryStatus.LOAD_FAILED, SERVER.locatePlayer(player).status());
        SERVER.publish(WORLD, "主世界", "[]", null, false);
        SERVER.tick();
        expect(ChangeCause.INITIAL, "", "");
        assertEquals(4, published.size());
    }

    @Test void integratedClientOnlySeesPublicFields() {
        start();
        x = 2;
        CLIENT.start(DataSource.SYNCED, this);
        CLIENT.waiting(WORLD);
        assertEquals(QueryStatus.NOT_READY, AreasHintApi.client().current().status());
        hooks.add(CLIENT.onLocalChange(events::add));
        FieldRegistry owner = Extensions.registry("test_client");
        AreaField<Integer> secret = owner.register("secret", Integer.class);
        AreaField<Integer> visible = owner.register("public", Integer.class, FieldVisibility.SYNCED);
        String json = data().replace("\"name\":", "\"extensions\":{\"test_client\":{\"secret\":4,\"public\":2}},\"name\":");
        CLIENT.publish(WORLD, "主世界", json, null, false);
        CLIENT.tick();
        expect(ChangeCause.INITIAL, "", "王都,王宫");
        AreaView area = CLIENT.current().value().get().leaf().get();
        assertFalse(secret.get(area).isPresent());
        assertEquals(Integer.valueOf(2), visible.get(area).get());
        assertNotEquals(FieldWriteStatus.UPDATED, visible.set(area, 8));
        assertNotEquals(SERVER.snapshot(WORLD).value().get().sessionId(), CLIENT.snapshot().value().get().sessionId());
        CLIENT.stop();
        assertEquals(QueryStatus.NO_SESSION, CLIENT.current().status());
    }

    @Test void editorChecksIdentityAndRevision() throws Exception {
        Path file = Files.write(folder.resolve("overworld.json"), data().getBytes(UTF_8));
        SERVER.start(DataSource.SERVER, this);
        SERVER.publish(WORLD, "主世界", data(), file, false);
        EditContext actor = SERVER.context(player).get();
        AreaEdit edit = AreaEdit.subtitle(SERVER.snapshot(WORLD).value().get().areas().get(0), "守卫");
        assertEquals("test", SERVER.submit(actor, edit).requestId().get());
        assertEquals(EditStatus.DENIED, SERVER.submit(() -> player, edit).status());
        entity = new Object();
        assertEquals(EditStatus.DENIED, SERVER.submit(actor, edit).status());
        SERVER.publish(WORLD, "新世界", data(), file, false);
        assertEquals(EditStatus.CONFLICT, SERVER.submit(SERVER.context(player).get(), edit).status());
    }
}
