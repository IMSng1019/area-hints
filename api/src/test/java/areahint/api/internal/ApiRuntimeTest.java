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

    private final List<ApprovalInfo> external = new ArrayList<>();

    @Override public void externalApproval(ApprovalInfo info, ExternalApproval request, UUID reviewer,
                                           String reviewerName, String comment) {
        external.add(info);
    }

    @Test void externalReviewWaitsForCommitAndRejectsStaleCompletions() {
        start();
        UUID op = UUID.randomUUID();
        List<java.util.function.Consumer<Boolean>> attempts = new ArrayList<>();
        List<Boolean> results = new ArrayList<>();
        List<ApprovalStatus> events = new ArrayList<>();
        hooks.add(SERVER.onApproval(SERVER.context(player).get(), i -> events.add(i.status())));
        ExternalApproval request = new ExternalApproval("build.1", player, "User", WORLD, "Title", "Details");
        ExternalApproval.Handler handler = (reviewer, result, comment, done) -> {
            assertEquals(op, reviewer);
            assertEquals(ApprovalStatus.APPROVED, result);
            assertEquals("yes", comment);
            attempts.add(done);
        };
        assertThrows(ApiArgumentException.class, () -> SERVER.registerApproval(null, request, handler));
        ExternalApproval.Ticket ticket = SERVER.registerExternal("demo", request, handler);
        assertEquals("demo:build.1", external.get(0).operation());
        assertThrows(ApiStateException.class, () -> SERVER.registerExternal("demo", request, handler));
        Runnable decide = () -> SERVER.decideExternal(ticket.requestId(), op, "OP", ApprovalStatus.APPROVED, "yes", results::add);
        decide.run();
        decide.run();
        assertEquals(Collections.singletonList(false), results);
        assertEquals(1, attempts.size());
        attempts.get(0).accept(false);
        decide.run();
        attempts.get(0).accept(true);
        assertEquals(Collections.singletonList(ApprovalStatus.PENDING), events);
        attempts.get(1).accept(true);
        assertEquals(Arrays.asList(false, false, true), results);
        ticket.close();
        decide.run();
        assertEquals(Arrays.asList(ApprovalStatus.PENDING, ApprovalStatus.APPROVED), events);
        assertEquals(2, external.size());
        assertEquals(2, attempts.size());
    }

    @Test void externalReviewCanBeWithdrawnOrResolvedByItsSourceAndNeverCrossesSessions() {
        start();
        ExternalApproval form = new ExternalApproval("test", player, "User", WORLD, "Title", "Details");
        ExternalApproval.Handler handler = (reviewer, result, comment, done) -> fail("Unexpected application");
        ExternalApproval.Ticket old = SERVER.registerExternal("a", form, handler);
        old.close();
        old.close();
        assertEquals(ApprovalStatus.CANCELLED, external.get(1).status());
        ExternalApproval.Ticket fresh = SERVER.registerExternal("a", form, handler);
        assertNotEquals(old.requestId(), fresh.requestId());
        assertFalse(old.resolve(player, "OP", ApprovalStatus.APPROVED, ""));
        assertTrue(fresh.resolve(player, "OP", ApprovalStatus.RETURNED, "change"));
        assertEquals(ApprovalStatus.RETURNED, external.get(3).status());
        ExternalApproval.Ticket next = SERVER.registerExternal("b", form, handler);
        start();
        assertFalse(next.resolve(player, "OP", ApprovalStatus.REJECTED, ""));
        assertThrows(ApiArgumentException.class, () -> new ExternalApproval("../bad", player, "User", WORLD, "Title", "Details"));
        assertThrows(ApiArgumentException.class, () -> new ExternalApproval("ok", player, "User", WORLD, "", "Details"));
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

    @Test void scriptsExposeStructuredStatusWithoutChangingLegacyResults() {
        assertEquals("AH-1001", AreaScripts.local().get("code"));
        start();
        Map<String,Object> outside = AreaScripts.player(player.toString());
        assertEquals("READY", outside.get("status"));
        assertEquals("AH-0000", outside.get("code"));
        assertEquals(true, outside.get("success"));
        assertFalse(outside.containsKey("id"));
        Map<String,Object> missing = AreaScripts.at("other:unknown", 0, 0, 0);
        assertEquals("UNKNOWN_DIMENSION", missing.get("error"));
        assertEquals(false, missing.get("success"));
        assertThrows(UnsupportedOperationException.class, missing::clear);
    }

    @Test void quickActionUsesLocalPlayerAndLocationAtClickEvenWhileSyncIsPending() {
        CLIENT.start(DataSource.SYNCED, this);
        CLIENT.waiting(WORLD);
        List<QuickActionContext> clicks = new ArrayList<>();
        try (Subscription hook = QuickActions.register("quest", "open", new QuickAction() {
            public String label() { return "Quest"; }
            public void execute(QuickActionContext context) { clicks.add(context); }
        })) {
            QuickActions.Entry entry = QuickActions.entries().get(0);
            entry.run();
            assertEquals(player, clicks.get(0).playerId().get());
            assertEquals(QueryStatus.NOT_READY, clicks.get(0).location().status());
            CLIENT.publish(WORLD, "主世界", data(), null, false);
            x = 2;
            entry.run();
            assertEquals("王宫", clicks.get(1).location().value().get().leaf().get().name());
            x = 7;
            entry.run();
            assertEquals("码头", clicks.get(2).location().value().get().leaf().get().name());
            assertEquals("王宫", clicks.get(1).location().value().get().leaf().get().name());
        }
    }

    @Test void stableCodesAreUniqueAndKeepLegacyStatuses() {
        Set<String> codes = new HashSet<>();
        for (ErrorCode error : ErrorCode.values()) {
            assertTrue(error.code().matches("AH-[0-9]{4}"));
            assertTrue(codes.add(error.code()), error.code());
            assertFalse(error.message().trim().isEmpty());
            assertEquals(error, ErrorCode.fromCode(error.code()).get());
        }
        assertFalse(ErrorCode.fromCode("AH-????").isPresent());
        assertTrue(AreasHintApi.supports(ApiFeature.ERROR_CODES));
        assertTrue(AreasHintApi.supports("EXTERNAL_APPROVALS"));
        assertEquals("1.7.0", AreasHintApi.version());
        assertEquals(ErrorCode.PERMISSION_DENIED, EditPermission.DENIED.error());
        assertEquals(ErrorCode.APPROVAL_PENDING, EditResult.pending("a").error());
        assertEquals(ErrorCode.APPROVAL_REJECTED, new ApprovalInfo("a", player, ApprovalStatus.REJECTED, "edit").error());
        assertEquals(ErrorCode.OK, EditResult.of(EditStatus.APPLIED).error());
        assertEquals(ErrorCode.NO_SESSION, SERVER.snapshot(WORLD).error());
        assertEquals(ErrorCode.NO_SESSION, SERVER.queryById(player).error());
        assertEquals(ErrorCode.NO_SESSION, SERVER.preflight(null, null).error());
        assertEquals(ErrorCode.NO_SESSION, SERVER.cancelDetailed(null, "a").error());
    }

    @Test void lookupDistinguishesMissingDuplicateAndUnreadable() throws Exception {
        start();
        String json = AreaIds.migrate(Files.write(folder.resolve("areas.json"), data().getBytes(UTF_8)));
        SERVER.publish(WORLD, "主世界", json, null, false);
        UUID id = SERVER.snapshot(WORLD).value().get().areas().get(0).id();
        assertEquals("AH-2001", SERVER.queryById(player).code());
        assertTrue(SERVER.queryById(id).success());
        SERVER.publish("other:world", "镜像", json, null, false);
        assertEquals("AH-2002", SERVER.queryById(id).code());
        assertFalse(SERVER.findById(id).isPresent());
        SERVER.publish(WORLD, "主世界", "[" + json.substring(1, json.length()-1) + "," + json.substring(1), null, false);
        assertEquals(QueryStatus.LOAD_FAILED, SERVER.snapshot(WORLD).status());
        assertEquals(ErrorCode.DUPLICATE_AREA_ID, SERVER.locatePlayer(player).error());
        assertEquals(ErrorCode.DUPLICATE_AREA_ID, SERVER.queryById(player).error());
        SERVER.publish(WORLD, "主世界", json, null, false);
        assertTrue(SERVER.snapshot(WORLD).success());
        SERVER.waiting(WORLD);
        assertTrue(SERVER.locatePlayer(player).retryable());
        assertEquals(ErrorCode.NOT_READY, SERVER.locatePlayer(player).error());
        assertEquals(ErrorCode.INVALID_COORDINATES,
                assertThrows(ApiArgumentException.class, () -> SERVER.locate("other:world", 0, Double.NaN, 0)).error());
        java.util.concurrent.FutureTask<Query<AreaSnapshot>> task =
                new java.util.concurrent.FutureTask<>(() -> SERVER.snapshot(WORLD));
        new Thread(task).start();
        Throwable failure = assertThrows(java.util.concurrent.ExecutionException.class, task::get).getCause();
        assertEquals(ErrorCode.WRONG_THREAD, ((ApiStateException) failure).error());
    }

    @Test void detailedEditAndApprovalErrorsPreserveTheDecision() throws Exception {
        Path file = Files.write(folder.resolve("areas.json"), data().getBytes(UTF_8));
        SERVER.start(DataSource.SERVER, this);
        SERVER.publish(WORLD, "主世界", data(), file, false);
        AreaView area = SERVER.snapshot(WORLD).value().get().areas().get(0);
        AreaEdit edit = AreaEdit.subtitle(area, "测试");
        EditContext actor = SERVER.context(player).get();
        assertEquals(EditStatus.DENIED, SERVER.preflight(actor, edit).status());
        assertEquals(EditPermission.DENIED, SERVER.permission(actor, edit));
        assertEquals(ErrorCode.INVALID_ALTITUDE, SERVER.submit(actor, AreaEdit.altitude(area, 5d, 3d)).error());
        assertEquals("AH-3002", SERVER.preflight(actor, AreaEdit.boundary(area, Collections.emptyList())).code());
        assertEquals(ErrorCode.APPROVAL_PENDING, SERVER.submit(actor, edit).error());
        assertEquals(ErrorCode.APPROVAL_UNAVAILABLE, SERVER.queryApproval(actor, "hidden").error());
        assertEquals(ErrorCode.CANCEL_FAILED, SERVER.cancelDetailed(actor, "hidden").error());
        Files.write(file, "[]".getBytes(UTF_8));
        assertEquals(ErrorCode.FILE_CHANGED, SERVER.submit(actor, edit).error());
        AreaField<String> field = Extensions.registry("diagnostic").register("music", String.class);
        assertEquals(ErrorCode.FILE_CHANGED, field.setDetailed(area, "曲").error());
        Files.delete(file);
        assertEquals(ErrorCode.FILE_READ_FAILED, SERVER.submit(actor, edit).error());
        assertEquals(ErrorCode.FILE_READ_FAILED, field.setDetailed(area, "曲").error());
        entity = new Object();
        assertEquals(ErrorCode.INVALID_CONTEXT, SERVER.submit(actor, edit).error());
        assertEquals(ErrorCode.INVALID_CONTEXT, SERVER.queryApproval(actor, "hidden").error());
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
