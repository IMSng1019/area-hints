package areahint.api.internal;


import areahint.api.v1.*;
import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

// 会话状态仅由所属端线程更新，已发布快照可以交给后台线程查询。
public final class ApiRuntime implements ServerAreas, ClientAreas {
    public static final ApiRuntime SERVER = new ApiRuntime();
    public static final ApiRuntime CLIENT = new ApiRuntime();
    private static final Logger LOG = Logger.getLogger("areas-hint");
    private final Listeners<Void> reloads = new Listeners<>();
    private final Listeners<AreaSnapshot> updates = new Listeners<>();
    private final Listeners<PlayerAreaChange> changes = new Listeners<>();
    private final Map<String, Snapshot> snapshots = new HashMap<>();
    private final Map<String, QueryStatus> missing = new HashMap<>();
    private final Map<UUID, Sample> players = new HashMap<>();
    private final Set<UUID> respawns = new HashSet<>();
    private final Deque<AreaSnapshot> queued = new ArrayDeque<>();
    private Thread owner;
    private Host host;
    private UUID session;
    private DataSource source;
    private long revision;
    private boolean notifying;

    private ApiRuntime() {}

    public void start(DataSource source, Host host) {
        stop();
        this.source = source;
        this.host = Objects.requireNonNull(host);
        session = UUID.randomUUID();
        owner = Thread.currentThread();
    }

    public void stop() {
        host = null;
        owner = null;
        session = null;
        snapshots.clear();
        missing.clear();
        queued.clear();
        revision = 0;
        for (UUID id : new ArrayList<>(players.keySet())) disconnect(id);
        respawns.clear();
    }

    public void failed(String dimensionId) {
        missing.put(dimensionId, QueryStatus.LOAD_FAILED);
        snapshots.remove(dimensionId);
    }

    public void waiting(String dimensionId) {
        if (!missing.containsKey(dimensionId)) missing.put(dimensionId, QueryStatus.NOT_READY);
        snapshots.remove(dimensionId);
    }

    public void publish(String id, String display, String json, Path file, boolean classic) {
        if (host == null) return;
        if (display == null || display.trim().isEmpty()) display = id;
        Snapshot previous = snapshots.get(id);
        try {
            // 集成服磁盘目录可与客户端共享，客户端内存仍只接收公开字段。
            if (this == CLIENT) json = Extensions.outbound(json);
            if (previous != null && previous.displayName().equals(display)
                    && Objects.equals(file, previous.file) && equivalent(previous.json, json)) return;
            Snapshot next = new Snapshot(session, revision + 1, source, id, display, json, file);
            revision++;
            missing.remove(id);
            snapshots.put(id, next);
            queued.add(next);
        } catch (RuntimeException error) {
            failed(id);
            LOG.log(Level.WARNING, "无法发布域名快照 " + id, error);
            return;
        }
        if (notifying) return;
        notifying = true;
        try {
            while (!queued.isEmpty()) updates.emit(queued.remove());
        } finally {
            notifying = false;
        }
    }

    // 比较完整数字文本，避免长整型字段因浮点精度被误认成相同值。
    private static boolean equivalent(String a, String b) {
        if (Objects.equals(a, b)) return true;
        return a != null && b != null && new JsonParser().parse(a).toString().equals(new JsonParser().parse(b).toString());
    }

    private boolean running() {
        if (host == null) return false;
        if (owner != Thread.currentThread()) throw new IllegalStateException("Use the owning game thread");
        return true;
    }

    private static <T> Query<T> result(QueryStatus status, T value) {
        return new Query<T>() {
            public QueryStatus status() { return status; }
            public Optional<T> value() { return Optional.ofNullable(value); }
        };
    }

    public Query<AreaSnapshot> snapshot(String id) {
        if (!running()) return result(QueryStatus.NO_SESSION, null);
        Snapshot s = snapshots.get(id);
        return s == null ? result(missing.getOrDefault(id, QueryStatus.UNKNOWN_DIMENSION), null)
                : result(QueryStatus.READY, s);
    }

    public Query<AreaLocation> locate(String id, double x, double y, double z) {
        Query<AreaSnapshot> s = snapshot(id);
        return result(s.status(), s.value().map(data -> data.locate(x, y, z)).orElse(null));
    }

    public Query<AreaLocation> locatePlayer(UUID id) {
        if (!running()) return result(QueryStatus.NO_SESSION, null);
        Position p = host.position(id);
        return p == null ? result(QueryStatus.PLAYER_OFFLINE, null) : locate(p.dimension, p.x, p.y, p.z);
    }

    public Query<AreaSnapshot> snapshot() {
        if (!running()) return result(QueryStatus.NO_SESSION, null);
        Position p = host.position(null);
        return p == null ? result(QueryStatus.NOT_READY, null) : snapshot(p.dimension);
    }

    public Query<AreaLocation> current() { return locatePlayer(null); }

    public Subscription onReload(Runnable callback) {
        Objects.requireNonNull(callback);
        return reloads.add(ignored -> callback.run());
    }

    public void reloaded() {
        if (running()) reloads.emit(null);
    }

    public Subscription onSnapshotChanged(Consumer<AreaSnapshot> callback) { return updates.add(callback); }
    public Subscription onPlayerChange(Consumer<PlayerAreaChange> callback) { return changes.add(callback); }
    public Subscription onLocalChange(Consumer<PlayerAreaChange> callback) { return changes.add(callback); }

    public void respawn(UUID id) {
        if (players.containsKey(id)) respawns.add(id);
    }

    public void disconnect(UUID id) {
        respawns.remove(id);
        Sample old = players.remove(id);
        if (old != null) changes.emit(new Change(id, ChangeCause.DISCONNECT, old.location, null));
    }

    public void tick() {
        if (!running()) return;
        if (changes.empty()) {
            players.clear();
            respawns.clear();
            return;
        }
        // 先固定本刻全部坐标，回调里传送玩家不会影响其他监听者看到的本刻采样。
        Map<UUID, Position> online = new LinkedHashMap<>();
        for (UUID id : host.online()) {
            Position p = host.position(id);
            if (p != null) online.put(id, p);
        }
        for (UUID id : new ArrayList<>(players.keySet())) if (!online.containsKey(id)) disconnect(id);
        online.forEach(this::sample);
    }

    private void sample(UUID id, Position p) {
        Sample old = players.get(id);
        Snapshot s = snapshots.get(p.dimension);
        if (s == null) {
            if (missing.get(p.dimension) == QueryStatus.LOAD_FAILED) players.remove(id);
            return;
        }
        boolean respawn = respawns.remove(id);
        if (old != null && !respawn && old.point.samePoint(p) && old.location.revision() == s.revision()) return;
        AreaLocation before = old == null ? null : old.location;
        ChangeCause cause;
        if (old == null) cause = ChangeCause.INITIAL;
        else if (respawn) cause = ChangeCause.RESPAWN;
        else if (!old.point.dimension.equals(p.dimension)) cause = ChangeCause.DIMENSION_CHANGE;
        else {
            cause = ChangeCause.POSITION;
            // 重载与移动同刻时，先在旧坐标重算，避免改名或改边界触发移动任务。
            if (before.revision() != s.revision()) {
                Position previous = old.point;
                AreaLocation updated = s.locate(previous.x, previous.y, previous.z);
                emit(id, ChangeCause.DATA_CHANGE, before, updated);
                before = updated;
            }
        }
        AreaLocation after = s.locate(p.x, p.y, p.z);
        players.put(id, new Sample(p, after));
        emit(id, cause, before, after);
    }

    private void emit(UUID id, ChangeCause cause, AreaLocation before, AreaLocation after) {
        Change event = new Change(id, cause, before, after);
        if ((cause == ChangeCause.POSITION || cause == ChangeCause.DATA_CHANGE)
                && event.entered().isEmpty() && event.left().isEmpty()) return;
        changes.emit(event);
    }

    private static final class Sample {
        final Position point;
        final AreaLocation location;
        Sample(Position point, AreaLocation location) { this.point = point; this.location = location; }
    }

    private static final class Actor implements EditContext {
        final UUID id, session;
        final Object entity;
        Actor(UUID id, UUID session, Object entity) { this.id = id; this.session = session; this.entity = entity; }
        public UUID playerId() { return id; }
    }

    public Optional<EditContext> context(UUID id) {
        if (this != SERVER || !running() || id == null) return Optional.empty();
        Position p = host.position(id);
        return p == null ? Optional.empty() : Optional.of(new Actor(id, session, p.player));
    }

    public EditResult submit(EditContext context, AreaEdit edit) {
        if (this != SERVER || !running() || !(context instanceof Actor)) return EditResult.of(EditStatus.DENIED);
        Actor actor = (Actor) context;
        Position live = host.position(actor.id);
        if (actor.session != session || live == null || actor.entity != live.player) return EditResult.of(EditStatus.DENIED);
        if (edit == null || !(edit.target() instanceof View)) return EditResult.of(EditStatus.INVALID);
        try {
            if (!live.dimension.equals(edit.target().dimensionId())) return EditResult.of(EditStatus.DENIED);
            if (checked((View) edit.target()) == null) return EditResult.of(EditStatus.CONFLICT);
            return host.edit(actor.id, edit);
        } catch (IOException error) {
            return EditResult.of(EditStatus.IO_ERROR);
        }
    }

    // 只接受当前快照中的唯一目标，并防止覆盖管理员尚未执行重载的磁盘修改。
    private Snapshot checked(View view) throws IOException {
        Snapshot s = snapshots.get(view.dimensionId());
        if (s == null || s.file == null || s.findByName(view.name()).size() != 1 ||
                s.findByName(view.name()).get(0) != view) return null;
        String disk = new String(Files.readAllBytes(s.file), StandardCharsets.UTF_8);
        try {
            return equivalent(s.json, disk) ? s : null;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    FieldWriteStatus write(AreaView target, Extensions.Field<?> field, JsonPrimitive value) {
        if (!(target instanceof View) || !running()) return FieldWriteStatus.DENIED;
        View view = (View) target;
        try {
            Snapshot s = checked(view);
            if (s == null) return FieldWriteStatus.CONFLICT;
            JsonArray records = new JsonParser().parse(s.json).getAsJsonArray();
            JsonObject area = records.get(view.ordinal).getAsJsonObject();
            JsonObject fields = child(area, "extensions");
            JsonObject values = child(fields, field.owner);
            JsonElement existing = values.get(field.key);
            if (existing == null && value == null) return FieldWriteStatus.UNCHANGED;
            if (value != null && value.toString().equals(String.valueOf(existing))) return FieldWriteStatus.UNCHANGED;
            if (value == null) values.remove(field.key);
            else values.add(field.key, value);
            if (values.entrySet().isEmpty()) fields.remove(field.owner);
            if (fields.entrySet().isEmpty()) area.remove("extensions");
            String next = records.toString();
            // 超出正式分片传输上限的公开字段不能先落盘再让客户端同步失败。
            if (field.visibility == FieldVisibility.SYNCED && value != null && next.length() > 8_000_000
                    && Extensions.outbound(next).length() > 8_000_000) return FieldWriteStatus.INVALID;
            Path tmp = Files.createTempFile(s.file.getParent(), "area-field-", ".tmp");
            try {
                Files.write(tmp, next.getBytes(StandardCharsets.UTF_8));
                Files.move(tmp, s.file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
            try {
                host.saved(s.id(), field.visibility == FieldVisibility.SYNCED);
            } catch (Exception error) {
                LOG.log(Level.WARNING, "域名扩展字段已保存，同步失败", error);
            }
            // 适配层可能已经在同步时发布，监听器也可能随即发起下一次编辑。
            if (snapshots.get(s.id()) == s) publish(s.id(), s.displayName(), next, s.file, false);
            if (value == null) return FieldWriteStatus.REMOVED;
            return existing == null ? FieldWriteStatus.CREATED : FieldWriteStatus.UPDATED;
        } catch (IOException failure) {
            LOG.log(Level.WARNING, "写入域名扩展字段失败", failure);
            return FieldWriteStatus.IO_ERROR;
        } catch (IllegalStateException malformed) {
            return FieldWriteStatus.INVALID;
        }
    }

    private static JsonObject child(JsonObject parent, String key) {
        if (!parent.has(key) || parent.get(key).isJsonNull()) parent.add(key, new JsonObject());
        return parent.get(key).getAsJsonObject();
    }
}
