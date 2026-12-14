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
    public void saved(String dimension, boolean sync) { assertFalse(sync); }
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

    @Test void stableIdsHierarchyPlayersAndGeometry() throws Exception {
        Path file = Files.write(folder.resolve("areas.json"), data().getBytes(UTF_8));
        String first = AreaIds.migrate(file);
        assertEquals(first, AreaIds.migrate(file));
        assertEquals(data(), new String(Files.readAllBytes(folder.resolve("areas.json.pre-api-id.bak")), UTF_8));
        SERVER.start(DataSource.SERVER, this);
        SERVER.publish(WORLD, "主世界", first, file, false, "#112233", "A");
        x = 2;
        AreaSnapshot s = SERVER.snapshot(WORLD).value().get();
        AreaView capital = s.areas().get(0), palace = s.areas().get(1), port = s.areas().get(2);
        assertEquals("A", s.dimension().signature().get());
        assertEquals(Arrays.asList(palace,port), s.members("皇城"));
        assertEquals(capital, s.root(palace).get());
        assertEquals(capital, s.parent(palace).get());
        assertEquals(Arrays.asList(palace,port), s.children(capital));
        assertEquals(s.children(capital), s.descendants(capital));
        assertEquals(Collections.singletonList(port), s.siblings(palace));
        assertEquals(Collections.singletonList(capital), s.ancestors(palace));
        assertEquals(Collections.singletonList(player), SERVER.playersIn(capital));
        assertTrue(SERVER.playersIn(port).isEmpty());
        assertEquals(24.0, AreaGeometry.area(palace), 1e-8);
        assertEquals(2.0, AreaGeometry.center(palace).x(), 1e-8);
        assertEquals(3.0, AreaGeometry.center(palace).z(), 1e-8);
        assertEquals(2.0, AreaGeometry.distanceToBoundary(palace, 2, 3), 1e-8);
        assertTrue(AreaGeometry.intersects(capital, palace));
        assertFalse(AreaGeometry.intersects(port, palace));
        assertTrue(AreaGeometry.contains(palace, 2, 64, 2));
        assertFalse(AreaGeometry.contains(palace, 2, 100, 2));
        assertEquals(palace, s.nearestArea(2, 64, 2).get());
        assertEquals(capital, s.nearestArea(22, 64, 2).get());
        assertEquals(palace.id().toString(), AreaScripts.player(player.toString()).get("id"));
        assertTrue(AreasHintApi.supports(ApiFeature.GEOMETRY));
        assertTrue(AreasHintApi.diagnostics().contains(AreasHintApi.version()));
        SERVER.publish(WORLD, "主世界", first.replace("王宫", "内殿"), file, false);
        assertEquals("内殿", SERVER.findById(palace.id()).get().name());
        assertTrue(SERVER.playersIn(palace).isEmpty());
        assertFalse(s.parent(SERVER.findById(palace.id()).get()).isPresent());
    }

    @Test void malformedIdDoesNotOverwriteOriginal() throws Exception {
        String invalid = data().replaceFirst("name", "id");
        Path file = Files.write(folder.resolve("areas.json"), invalid.getBytes(UTF_8));
        assertThrows(java.io.IOException.class, () -> AreaIds.migrate(file));
        assertEquals(invalid, new String(Files.readAllBytes(file), UTF_8));
    }

    @Test void transitionEventsAndCallbackWriteLimit() throws Exception {
        Path file = Files.write(folder.resolve("areas.json"), data().getBytes(UTF_8));
        String first = AreaIds.migrate(file);
        SERVER.start(DataSource.SERVER, this);
        SERVER.publish(WORLD, "主世界", first, file, false);
        List<AreaChange> deltas = new ArrayList<>();
        hooks.add(SERVER.onChange(deltas::add));
        String second = first.replace("王宫", "内殿");
        Files.write(file, second.getBytes(UTF_8));
        SERVER.reload(() -> SERVER.publish(WORLD, "主世界", second, file, false));
        assertEquals(1, deltas.size());
        AreaChange change = deltas.remove(0);
        assertEquals(AreaChange.Origin.RELOAD, change.origin());
        assertTrue(change.kinds().contains(AreaChange.Kind.RENAMED));
        assertEquals(change.before().get().id(), change.after().get().id());
        final AreaField<Long> counter = Extensions.registry("event_test").register("changes", Long.class);
        List<FieldWriteStatus> outcomes = new ArrayList<>();
        hooks.add(SERVER.onFieldChanged(event -> {
            AreaView area = event.after().get();
            if (outcomes.size() < 10) outcomes.add(counter.set(area, counter.get(area).get() + 1L));
        }));
        assertEquals(FieldWriteStatus.CREATED, counter.set(change.after().get(), 9007199254740992L));
        assertEquals(Arrays.asList(FieldWriteStatus.UPDATED, FieldWriteStatus.DENIED), outcomes);
        assertEquals(2, deltas.size());
        assertTrue(deltas.get(1).changedFields().get("event_test").contains("changes"));
        assertEquals(AreaChange.Origin.FIELD_WRITE, deltas.get(1).origin());
        assertEquals(Long.valueOf(9007199254740993L), counter.get(deltas.get(1).after().get()).get());
    }

    @Test void replacingLastListenerAndDisconnectDuringFailure() {
        start();
        Subscription first = SERVER.onPlayerChange(events::add);
        SERVER.tick();
        first.close();
        events.clear();
        hooks.add(SERVER.onPlayerChange(events::add));
        SERVER.tick();
        expect(ChangeCause.INITIAL, "", "");
        SERVER.failed(WORLD);
        SERVER.tick();
        SERVER.disconnect(player);
        expect(ChangeCause.DISCONNECT, "", "");
    }

    @Test void approvalSubscriptionsAreScopedToPlayerAndWorld() {
        start();
        EditContext actor = SERVER.context(player).get();
        List<ApprovalInfo> results = new ArrayList<>();
        hooks.add(SERVER.onApproval(actor, results::add));
        SERVER.approvalChanged(new ApprovalInfo("other", UUID.randomUUID(), ApprovalStatus.REJECTED, "recolor"));
        SERVER.approvalChanged(new ApprovalInfo("own", player, ApprovalStatus.RETURNED, "recolor"));
        assertEquals(1, results.size());
        assertEquals("own", results.get(0).requestId());
        start();
        SERVER.approvalChanged(new ApprovalInfo("after", player, ApprovalStatus.APPROVED, "recolor"));
        assertEquals(1, results.size());
        assertFalse(SERVER.cancel(actor, "own"));
    }
}
