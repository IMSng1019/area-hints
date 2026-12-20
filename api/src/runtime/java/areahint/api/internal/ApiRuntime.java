package areahint.api.internal;


import areahint.api.v1.*;
import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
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
    private final Map<String, ErrorCode> missing = new HashMap<>();
    private final Map<UUID, Sample> players = new HashMap<>();
    private final Set<UUID> respawns = new HashSet<>();
    private final Listeners<AreaChange> events = new Listeners<>();
    private final Listeners<ApprovalInfo> approvals = new Listeners<>();
    private final Map<String, ExternalTicket> tickets = new HashMap<>();
    private final Set<String> operations = new HashSet<>();
    private final Set<UUID> recovering = new HashSet<>();
    private final Deque<Runnable> queued = new ArrayDeque<>();
    private AreaChange.Origin origin = AreaChange.Origin.STORAGE;
    private UUID initiator;
    private boolean splitting;
    private int writesDuringCallback;
    private int writesThisTick;
    private volatile boolean active;
    private volatile boolean resetTracking;
    private Thread owner;
    private Host host;
    private UUID session;
    private DataSource source;
    private long revision;
    private boolean notifying;

    private ApiRuntime() {}

    @Override
    public Subscription registerQuickAction(Object owner, String key, Supplier<String> label, Runnable action) {
        return QuickActions.register(areahint.integration.ApiOwner.id(owner), key, label, action);
    }

    @Override
    public Subscription registerQuickAction(Object owner, String key, QuickAction action) {
        return QuickActions.register(areahint.integration.ApiOwner.id(owner), key, action);
    }

    @Override
    public Map<String, QuickActionStatus> quickActions() {
        // 已连接时沿用实时查询的线程校验，初始化阶段也允许在客户端读取注册结果。
        running();
        return QuickActions.statuses();
    }

    QuickActionContext quickActionContext() {
        Query<AreaLocation> location = current();
        UUID player = null;
        // 客户端宿主只提供本地玩家，等待同步时仍可取得 UUID。
        if (location.status() != QueryStatus.NO_SESSION && location.status() != QueryStatus.PLAYER_OFFLINE) {
            Iterator<UUID> ids = host.online().iterator();
            if (ids.hasNext()) player = ids.next();
        }
        return new QuickActionContext(player, location);
    }

    public void start(DataSource source, Host host) {
        stop();
        this.source = source;
        this.host = Objects.requireNonNull(host);
        session = UUID.randomUUID();
        owner = Thread.currentThread();
        active = true;
    }

    public void stop() {
        active = false;
        approvals.clear();
        tickets.clear();
        operations.clear();
        recovering.clear();
        writesThisTick = 0;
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

    public void failed(String dimensionId) { failed(dimensionId, null); }

    // 只缓存公开错误码，不向联动模组传递异常原文或本地路径。
    public void failed(String dimensionId, Throwable failure) {
        ErrorCode error = failure instanceof IOException && failure.getCause() == null
                ? ErrorCode.FILE_READ_FAILED : ErrorCode.LOAD_FAILED;
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ApiArgumentException) {
                error = ((ApiArgumentException) cause).error();
                break;
            }
        }
        missing.put(dimensionId, error);
        snapshots.remove(dimensionId);
    }

    public void waiting(String dimensionId) {
        missing.putIfAbsent(dimensionId, ErrorCode.NOT_READY);
        snapshots.remove(dimensionId);
    }

    public void publish(String id, String display, String json, Path file, boolean classic) {
        publish(id, display, json, file, classic, null, null);
    }

    public void publish(String id, String display, String json, Path file, boolean classic, String color, String signature) {
        if (host == null) return;
        if (display == null || display.trim().isEmpty()) display = id;
        Snapshot previous = snapshots.get(id);
        try {
            // 集成服磁盘目录可与客户端共享，客户端内存仍只接收公开字段。
            if (this == CLIENT) json = Extensions.outbound(json);
            if (previous != null && previous.displayName().equals(display)
                    && Objects.equals(color, previous.color().orElse(null))
                    && Objects.equals(signature, previous.signature().orElse(null))
                    && Objects.equals(file, previous.file) && equivalent(previous.json, json)) return;
            Snapshot next = new Snapshot(session, revision + 1, source, id, display, json, file, color, signature);
            revision++;
            missing.remove(id);
            snapshots.put(id, next);
            AreaChange.Origin reason = source == DataSource.SYNCED ? AreaChange.Origin.SYNC : origin;
            UUID actor = initiator;
            boolean split = splitting;
            queued.add(() -> {
                updates.emit(next);
                Delta.emit(events, previous, next, reason, actor, split);
            });
        } catch (RuntimeException error) {
            failed(id, error);
            LOG.log(Level.WARNING, "无法发布域名快照 " + id, error);
            return;
        }
        drainNotifications();
    }

    private void drainNotifications() {
        if (notifying) return;
        notifying = true;
        try {
            writesDuringCallback = 0;
            while (!queued.isEmpty()) queued.remove().run();
        } finally {
            notifying = false;
        }
    }

    // 每条通知链允许一次联动回写，同时限制同一刻中监听器造成的磁盘操作。
    private boolean canWrite() {
        return !notifying || (writesDuringCallback++ == 0 && writesThisTick++ < 32);
    }

    private void withSource(AreaChange.Origin cause, UUID actor, boolean split, Runnable action) {
        AreaChange.Origin last = origin;
        boolean wasSplit = splitting;
        UUID previous = initiator;
        try {
            origin = cause;
            splitting = split;
            initiator = actor;
            action.run();
        } finally {
            origin = last;
            splitting = wasSplit;
            initiator = previous;
        }
    }

    public void approved(boolean split, Runnable refresh) { withSource(AreaChange.Origin.APPROVAL, null, split, refresh); }
    public void split(Runnable refresh) { withSource(AreaChange.Origin.SPLIT, null, true, refresh); }
    public void reload(Runnable refresh) { withSource(AreaChange.Origin.RELOAD, null, false, refresh); }

    String diagnostics() {
        int count = approvals.size() + updates.size() + changes.size() + events.size() + reloads.size();
        return (active ? "active" : "idle") + " (" + count + " listeners)";
    }

    public Subscription onChange(Consumer<AreaChange> listener) { return events.add(listener); }

    public Optional<AreaView> findById(UUID id) { return queryById(id).value(); }

    public Query<AreaView> queryById(UUID id) {
        if (!running()) return result(QueryStatus.NO_SESSION, null);
        AreaView result = null;
        for (Snapshot snapshot : snapshots.values()) {
            AreaView view = snapshot.findById(id).orElse(null);
            if (view == null) continue;
            if (result != null) return result(QueryStatus.AMBIGUOUS, null);
            result = view;
        }
        if (result != null) return Query.ready(result);
        // 任一维度尚不可用时，不能可靠地断言全服没有这个 ID。
        if (!missing.isEmpty()) {
            for (ErrorCode error : missing.values())
                if (error != ErrorCode.NOT_READY) return Query.of(QueryStatus.LOAD_FAILED, error, null);
            return result(QueryStatus.NOT_READY, null);
        }
        return result(QueryStatus.NOT_FOUND, null);
    }

    public List<String> dimensions() {
        if (!running()) return Collections.emptyList();
        List<String> ids = new ArrayList<>(snapshots.keySet());
        Collections.sort(ids);
        return Collections.unmodifiableList(ids);
    }

    public List<UUID> playersIn(AreaView area) {
        if (!running() || !currentView(area)) return Collections.emptyList();
        List<UUID> result = new ArrayList<>();
        for (UUID id : host.online()) {
            if (locatePlayer(id).value().map(location -> location.path().contains(area)).orElse(false)) result.add(id);
        }
        return Collections.unmodifiableList(result);
    }

    private boolean currentView(AreaView view) {
        if (!(view instanceof View)) return false;
        Snapshot snapshot = snapshots.get(view.dimensionId());
        return snapshot != null && snapshot.findById(view.id()).orElse(null) == view;
    }

    public Optional<String> description(AreaView area) {
        return this == SERVER && running() && currentView(area) ? host.description(area) : Optional.empty();
    }

    // 比较完整数字文本，避免长整型字段因浮点精度被误认成相同值。
    private static boolean equivalent(String a, String b) {
        if (Objects.equals(a, b)) return true;
        return a != null && b != null && new JsonParser().parse(a).toString().equals(new JsonParser().parse(b).toString());
    }

    private boolean running() {
        if (host == null) return false;
        if (owner != Thread.currentThread()) throw new ApiStateException(ErrorCode.WRONG_THREAD, "Use the owning game thread");
        return true;
    }

    private static <T> Query<T> result(QueryStatus status, T value) {
        return Query.of(status, status.error(), value);
    }

    public Query<AreaSnapshot> snapshot(String id) {
        if (!running()) return result(QueryStatus.NO_SESSION, null);
        Snapshot s = snapshots.get(id);
        if (s != null) return Query.ready(s);
        ErrorCode error = missing.get(id);
        if (error == null) return result(QueryStatus.UNKNOWN_DIMENSION, null);
        if (error == ErrorCode.NOT_READY) return result(QueryStatus.NOT_READY, null);
        return Query.of(QueryStatus.LOAD_FAILED, error, null);
    }

    public Query<AreaLocation> locate(String id, double x, double y, double z) {
        Query<AreaSnapshot> s = snapshot(id);
        return Query.of(s.status(), s.error(), s.value().map(data -> data.locate(x, y, z)).orElse(null));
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
        if (running()) {
            queued.add(() -> reloads.emit(null));
            drainNotifications();
        }
    }

    public Subscription onSnapshotChanged(Consumer<AreaSnapshot> callback) { return updates.add(callback); }
    public Subscription onPlayerChange(Consumer<PlayerAreaChange> callback) {
        Subscription registration = changes.add(callback);
        return () -> {
            registration.close();
            if (changes.empty()) resetTracking = true;
        };
    }
    public Subscription onLocalChange(Consumer<PlayerAreaChange> callback) { return onPlayerChange(callback); }

    public void respawn(UUID id) {
        if (players.containsKey(id)) respawns.add(id);
    }

    public void disconnect(UUID id) {
        recovering.remove(id);
        respawns.remove(id);
        Sample old = players.remove(id);
        if (old != null && !resetTracking) changes.emit(new Change(id, ChangeCause.DISCONNECT, old.location, null));
    }

    public void tick() {
        if (!running()) return;
        writesThisTick = 0;
        if (changes.empty() || resetTracking) {
            resetTracking = false;
            recovering.clear();
            players.clear();
            respawns.clear();
            if (changes.empty()) return;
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
            // 保留最后一个可用位置用于断线清理，数据恢复时重建初始基线。
            if (old != null && missing.containsKey(p.dimension) && missing.get(p.dimension) != ErrorCode.NOT_READY) recovering.add(id);
            return;
        }
        if (recovering.remove(id)) old = null;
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

    private Actor live(EditContext context) {
        if (this != SERVER || !running() || !(context instanceof Actor)) return null;
        Actor actor = (Actor) context;
        if (actor.session != session) return null;
        Position position = host.position(actor.id);
        return position != null && position.player == actor.entity ? actor : null;
    }

    @Override public ExternalApproval.Ticket registerApproval(Object owner, ExternalApproval request, ExternalApproval.Handler handler) {
        return registerExternal(areahint.integration.ApiOwner.id(owner), request, handler);
    }

    ExternalApproval.Ticket registerExternal(String namespace, ExternalApproval request, ExternalApproval.Handler handler) {
        if (this != SERVER || !running()) throw new ApiStateException(ErrorCode.NO_SESSION, "No server session");
        if (namespace == null || namespace.trim().isEmpty() || request == null || handler == null)
            throw new ApiArgumentException(ErrorCode.INVALID_EXTERNAL_APPROVAL, "Missing mod container, form or handler");
        if (!canWrite()) throw new ApiStateException(ErrorCode.CALLBACK_LIMIT, "Approval callback limit");
        String operation = namespace + ":" + request.key();
        if (!operations.add(operation)) throw new ApiStateException(ErrorCode.APPROVAL_ALREADY_REGISTERED, operation);
        ExternalTicket ticket = new ExternalTicket(operation, request, handler);
        tickets.put(ticket.id, ticket);
        try {
            ticket.publish(ApprovalStatus.PENDING, null, "", "");
            return ticket;
        } catch (RuntimeException | LinkageError error) {
            tickets.remove(ticket.id);
            operations.remove(operation);
            throw error;
        }
    }

    // 仅由各加载器的审批入口在验证 OP、请求号和修订号后调用。客户端不能指定来源或目标版本。
    public void decideExternal(String id, UUID reviewer, String name, ApprovalStatus status, String comment,
                               Consumer<Boolean> reply) {
        ExternalTicket ticket = running() ? tickets.get(id) : null;
        if (ticket == null || ticket.attempt != null || !decision(reviewer, name, status, comment)) {
            reply.accept(false);
            return;
        }
        Object token = new Object();
        ticket.attempt = token;
        Consumer<Boolean> done = success -> {
            if (!running() || tickets.get(id) != ticket || ticket.attempt != token) return;
            ticket.attempt = null;
            reply.accept(Boolean.TRUE.equals(success) && ticket.resolve(reviewer, name, status, comment));
        };
        try {
            ticket.handler.review(reviewer, status, comment, done);
        } catch (RuntimeException | LinkageError failure) {
            LOG.log(Level.WARNING, "联动审批回调失败 " + ticket.operation, failure);
            done.accept(false);
        }
    }

    private static boolean decision(UUID reviewer, String name, ApprovalStatus status, String comment) {
        return reviewer != null && name != null && !name.trim().isEmpty() && name.length() <= 64
                && comment != null && comment.length() <= 4000 && (status == ApprovalStatus.APPROVED
                || status == ApprovalStatus.REJECTED || status == ApprovalStatus.RETURNED);
    }

    private final class ExternalTicket implements ExternalApproval.Ticket {
        final String id = UUID.randomUUID().toString();
        final String operation;
        final ExternalApproval request;
        final ExternalApproval.Handler handler;
        Object attempt;

        ExternalTicket(String operation, ExternalApproval request, ExternalApproval.Handler handler) {
            this.operation = operation;
            this.request = request;
            this.handler = handler;
        }

        public String requestId() { return id; }

        public boolean resolve(UUID reviewer, String name, ApprovalStatus status, String comment) {
            if (attempt != null || !decision(reviewer, name, status, comment)) return false;
            return finish(status, reviewer, name, comment);
        }

        public void close() { finish(ApprovalStatus.CANCELLED, null, "", ""); }

        private boolean finish(ApprovalStatus status, UUID reviewer, String name, String comment) {
            if (!running() || !tickets.remove(id, this)) return false;
            operations.remove(operation);
            publish(status, reviewer, name, comment);
            return true;
        }

        private void publish(ApprovalStatus status, UUID reviewer, String name, String comment) {
            ApprovalInfo info = new ApprovalInfo(id, request.applicant(), status, operation);
            host.externalApproval(info, request, reviewer, name, comment);
            approvalChanged(info);
        }
    }

    public Optional<ApprovalInfo> approval(EditContext context, String id) {
        Actor actor = live(context);
        return actor == null || id == null ? Optional.empty() : host.approval(actor.id, id);
    }

    public Query<ApprovalInfo> queryApproval(EditContext context, String id) {
        if (!running()) return result(QueryStatus.NO_SESSION, null);
        Actor actor = live(context);
        if (actor == null) return Query.of(QueryStatus.DENIED, ErrorCode.INVALID_CONTEXT, null);
        Optional<ApprovalInfo> info = id == null ? Optional.empty() : host.approval(actor.id, id);
        return info.map(Query::ready).orElseGet(() ->
                Query.of(QueryStatus.NOT_FOUND, ErrorCode.APPROVAL_UNAVAILABLE, null));
    }

    public boolean cancel(EditContext context, String id) { return cancelDetailed(context, id).status(); }

    public ApiResult<Boolean> cancelDetailed(EditContext context, String id) {
        if (!running()) return ApiResult.of(false, ErrorCode.NO_SESSION);
        Actor actor = live(context);
        if (actor == null) return ApiResult.of(false, ErrorCode.INVALID_CONTEXT);
        if (id == null) return ApiResult.of(false, ErrorCode.APPROVAL_UNAVAILABLE);
        if (!canWrite()) return ApiResult.of(false, ErrorCode.CALLBACK_LIMIT);
        boolean done = host.cancel(actor.id, id);
        return ApiResult.of(done, done ? ErrorCode.OK : ErrorCode.CANCEL_FAILED);
    }

    public void approvalChanged(ApprovalInfo info) {
        if (!running() || approvals.empty()) return;
        // 审批监听器同样可能再提交申请，统一排队并限制回写。
        queued.add(() -> approvals.emit(info));
        drainNotifications();
    }

    public Subscription onApproval(EditContext context, Consumer<ApprovalInfo> listener) {
        Actor actor = live(context);
        Objects.requireNonNull(listener);
        if (actor == null) throw new ApiArgumentException(ErrorCode.INVALID_CONTEXT, "Inactive player");
        UUID id = actor.id;
        return approvals.add(info -> {
            // 监听权限按每次通知时的真实在线身份重新检查，停服即释放订阅。
            if (host != null && host.position(id) != null && (id.equals(info.applicant())
                    || host.approval(id, info.requestId()).isPresent())) listener.accept(info);
        });
    }

    private EditResult validate(Actor actor, AreaEdit edit) throws IOException {
        if (actor == null) return EditResult.of(EditStatus.DENIED, host == null ? ErrorCode.NO_SESSION : ErrorCode.INVALID_CONTEXT);
        if (edit == null) return EditResult.of(EditStatus.INVALID);
        if (!host.position(actor.id).dimension.equals(edit.dimensionId()))
            return EditResult.of(EditStatus.DENIED, ErrorCode.DIMENSION_MISMATCH);
        Snapshot s = snapshots.get(edit.dimensionId());
        if (edit.target() == null) {
            if (s == null || s != edit.snapshot()) return EditResult.of(EditStatus.CONFLICT, ErrorCode.STALE_SNAPSHOT);
            if (edit.kind() == AreaEdit.Kind.CREATE && s.file == null) return EditResult.of(EditStatus.INVALID);
        } else {
            if (!(edit.target() instanceof View)) return EditResult.of(EditStatus.INVALID);
            if (s == null || s.file == null || !currentView(edit.target()))
                return EditResult.of(EditStatus.CONFLICT, ErrorCode.STALE_SNAPSHOT);
            if (s.findByName(edit.target().name()).size() != 1)
                return EditResult.of(EditStatus.CONFLICT, ErrorCode.AREA_NAME_CONFLICT);
        }
        if (s.file != null && !matchesDisk(s)) return EditResult.of(EditStatus.CONFLICT, ErrorCode.FILE_CHANGED);
        if (edit.minY() != null && !Double.isFinite(edit.minY()) || edit.maxY() != null && !Double.isFinite(edit.maxY())
                || edit.minY() != null && edit.maxY() != null && edit.minY() > edit.maxY())
            return EditResult.of(EditStatus.INVALID, ErrorCode.INVALID_ALTITUDE);
        if (edit.kind() == AreaEdit.Kind.BOUNDARY || edit.kind() == AreaEdit.Kind.CREATE) {
            if (edit.vertices().size() < 3) return EditResult.of(EditStatus.INVALID, ErrorCode.INVALID_VERTICES);
            for (Vertex point : edit.vertices())
                if (point == null || !Double.isFinite(point.x()) || !Double.isFinite(point.z()))
                    return EditResult.of(EditStatus.INVALID, ErrorCode.INVALID_VERTICES);
        }
        return null;
    }

    public EditResult preflight(EditContext context, AreaEdit edit) {
        Actor actor = live(context);
        try {
            EditResult failure = validate(actor, edit);
            return failure == null ? host.preflight(actor.id, edit) : failure;
        } catch (IOException invalid) { return EditResult.of(EditStatus.IO_ERROR, ErrorCode.FILE_READ_FAILED); }
    }

    public EditPermission permission(EditContext context, AreaEdit edit) {
        EditStatus status = preflight(context, edit).status();
        if (status == EditStatus.APPLIED) return EditPermission.DIRECT;
        return status == EditStatus.PENDING_APPROVAL ? EditPermission.REQUIRES_APPROVAL : EditPermission.DENIED;
    }

    public EditResult submit(EditContext context, AreaEdit edit) {
        Actor actor = live(context);
        try {
            EditResult failure = validate(actor, edit);
            if (failure != null) return failure;
            if (!canWrite()) return EditResult.of(EditStatus.DENIED, ErrorCode.CALLBACK_LIMIT);
            EditResult[] result = new EditResult[1];
            withSource(AreaChange.Origin.API_EDIT, actor.id, false, () -> result[0] = host.edit(actor.id, edit));
            return result[0];
        } catch (IOException error) {
            return EditResult.of(EditStatus.IO_ERROR, ErrorCode.FILE_READ_FAILED);
        }
    }

    private boolean matchesDisk(Snapshot s) throws IOException {
        String disk = new String(Files.readAllBytes(s.file), StandardCharsets.UTF_8);
        try {
            return equivalent(s.json, disk);
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    ApiResult<FieldWriteStatus> write(AreaView target, Map<Extensions.Field<?>, JsonElement> changes) {
        if (!(target instanceof View)) return FieldWriteStatus.DENIED;
        if (!running()) return ApiResult.of(FieldWriteStatus.DENIED, ErrorCode.NO_SESSION);
        if (!canWrite()) return ApiResult.of(FieldWriteStatus.DENIED, ErrorCode.CALLBACK_LIMIT);
        View view = (View) target;
        Snapshot s = snapshots.get(view.dimensionId());
        if (s == null || s.file == null || !currentView(view))
            return ApiResult.of(FieldWriteStatus.CONFLICT, ErrorCode.STALE_SNAPSHOT);
        if (s.findByName(view.name()).size() != 1)
            return ApiResult.of(FieldWriteStatus.CONFLICT, ErrorCode.AREA_NAME_CONFLICT);
        byte[] original;
        try {
            original = Files.readAllBytes(s.file);
        } catch (IOException failure) {
            LOG.log(Level.WARNING, "读取域名扩展字段失败", failure);
            return ApiResult.of(FieldWriteStatus.IO_ERROR, ErrorCode.FILE_READ_FAILED);
        }
        try {
            if (!equivalent(s.json, new String(original, StandardCharsets.UTF_8)))
                return ApiResult.of(FieldWriteStatus.CONFLICT, ErrorCode.FILE_CHANGED);
            JsonArray records = new JsonParser().parse(s.json).getAsJsonArray();
            JsonObject area = records.get(view.ordinal).getAsJsonObject();
            JsonObject fields = child(area, "extensions");
            FieldWriteStatus result = FieldWriteStatus.UNCHANGED;
            boolean sync = false;
            // 所有修改合并到临时副本，直到类型和传输上限均通过才允许写盘。
            for (Map.Entry<Extensions.Field<?>, JsonElement> entry : changes.entrySet()) {
                Extensions.Field<?> field = entry.getKey();
                JsonElement value = entry.getValue();
                JsonObject values = child(fields, field.owner);
                JsonElement existing = values.get(field.key);
                if (Objects.equals(Objects.toString(existing, null), Objects.toString(value, null))) {
                    if (values.entrySet().isEmpty()) fields.remove(field.owner);
                    continue;
                }
                if (value == null) values.remove(field.key);
                else values.add(field.key, value);
                if (values.entrySet().isEmpty()) fields.remove(field.owner);
                sync |= field.visibility == FieldVisibility.SYNCED;
                FieldWriteStatus kind = value == null ? FieldWriteStatus.REMOVED :
                        existing == null ? FieldWriteStatus.CREATED : FieldWriteStatus.UPDATED;
                result = result == FieldWriteStatus.UNCHANGED || result == kind ? kind : FieldWriteStatus.UPDATED;
            }
            if (result == FieldWriteStatus.UNCHANGED) return result;
            if (fields.entrySet().isEmpty()) area.remove("extensions");
            String next = records.toString();
            if (sync && !host.fits(Extensions.outbound(next)))
                return ApiResult.of(FieldWriteStatus.INVALID, ErrorCode.SYNC_TOO_LARGE);
            AreaIds.replace(s.file, original, next);
            boolean broadcast = sync;
            withSource(AreaChange.Origin.FIELD_WRITE, null, false, () -> {
                try {
                    host.saved(s.id(), broadcast);
                } catch (Exception error) {
                    LOG.log(Level.WARNING, "域名扩展字段已保存，同步失败", error);
                }
                if (snapshots.get(s.id()) == s)
                    publish(s.id(), s.displayName(), next, s.file, false, s.color().orElse(null), s.signature().orElse(null));
            });
            return result;
        } catch (IOException failure) {
            LOG.log(Level.WARNING, "写入域名扩展字段失败", failure);
            return ApiResult.of(FieldWriteStatus.IO_ERROR, ErrorCode.FILE_WRITE_FAILED);
        } catch (JsonParseException malformed) {
            return ApiResult.of(FieldWriteStatus.CONFLICT, ErrorCode.FILE_CHANGED);
        } catch (IllegalStateException malformed) {
            return FieldWriteStatus.INVALID;
        }
    }

    private static JsonObject child(JsonObject parent, String key) {
        if (!parent.has(key) || parent.get(key).isJsonNull()) parent.add(key, new JsonObject());
        return parent.get(key).getAsJsonObject();
    }
}
