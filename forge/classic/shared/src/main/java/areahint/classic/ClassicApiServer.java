package areahint.classic;

import areahint.api.internal.ApiRuntime;
import areahint.api.internal.Host;
import areahint.api.internal.Position;
import areahint.api.v1.*;
import java.util.Optional;
import java.nio.charset.StandardCharsets;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

// 两代 FML 在登录、重生和退出事件中维护在线玩家，不为 API 额外扫描服务器。
public final class ClassicApiServer<P> implements Host {
    private final Map<UUID,P> players = new HashMap<>();
    private final Function<P,Position> locate;
    private final Function<P,String> names;
    private final Predicate<P> operators;
    private final int maxPayload;
    private ClassicAreas areas;

    public ClassicApiServer(Function<P,Position> locate, Function<P,String> names, Predicate<P> operators) {
        this(locate,names,operators,8 * 1024 * 1024);
    }

    public ClassicApiServer(Function<P,Position> locate, Function<P,String> names, Predicate<P> operators, int maxPayload) {
        this.maxPayload = maxPayload;
        this.locate = locate;
        this.names = names;
        this.operators = operators;
    }

    public void start() {
        ApiRuntime.SERVER.start(DataSource.SERVER,this);
    }

    public void bind(ClassicAreas data) {
        areas = data;
        data.bind(this);
    }

    public void stop() {
        ApiRuntime.SERVER.stop();
        players.clear();
        areas = null;
    }

    public void failed(Throwable failure) {
        for (int id = -1; id <= 1; id++) ApiRuntime.SERVER.failed(ClassicAreas.dimension(id), failure);
    }

    void publish(String id, String title, ClassicAreas.Dimension dimension) {
        ApiRuntime.SERVER.publish(id,title,dimension == null ? null : dimension.snapshot,
                dimension == null ? null : dimension.file,true,areas.dimensionColor(id),areas.dimensionSignature(id));
    }

    public void join(UUID id, P player, boolean respawn) {
        players.put(id,player);
        if (respawn) ApiRuntime.SERVER.respawn(id);
    }

    public void leave(UUID id) {
        players.remove(id);
        ApiRuntime.SERVER.disconnect(id);
    }

    public void tick() {
        ApiRuntime.SERVER.tick();
    }

    @Override public Position position(UUID id) {
        P player = players.get(id);
        return player == null ? null : locate.apply(player);
    }

    @Override public Iterable<UUID> online() {
        return new ArrayList<>(players.keySet());
    }

    @Override public void saved(String dimension, boolean sync) throws IOException {
        areas.fieldSaved(dimension,sync);
    }

    @Override public boolean fits(String publicJson) {
        return publicJson.getBytes(StandardCharsets.UTF_8).length <= maxPayload;
    }

    @Override public EditPermission permission(UUID id, AreaEdit edit) {
        P player = players.get(id);
        if (areas == null || player == null) return EditPermission.DENIED;
        return ClassicCommands.permission(areas,id,names.apply(player),operators.test(player),edit);
    }

    @Override public EditResult preflight(UUID id, AreaEdit edit) {
        P player = players.get(id);
        if (areas == null) return EditResult.of(EditStatus.DENIED,ErrorCode.NOT_READY);
        if (player == null) return EditResult.of(EditStatus.DENIED,ErrorCode.PLAYER_OFFLINE);
        return ClassicCommands.preflight(areas,id,names.apply(player),operators.test(player),edit);
    }

    @Override public void externalApproval(ApprovalInfo info, ExternalApproval request, UUID reviewer, String name, String comment) {
        if (areas == null) throw new ApiStateException(ErrorCode.NOT_READY, "World not ready");
        areas.documents.externalApproval(info, request, reviewer, name, comment);
        if (reviewer != null) areas.reviewed(info.applicant(), info.requestId());
    }

    @Override public Optional<ApprovalInfo> approval(UUID id, String requestId) {
        P player = players.get(id);
        if (areas == null || player == null) return Optional.empty();
        try {
            return Optional.of(ClassicDocuments.info(areas.documents.visible(requestId,id,false)));
        } catch (IOException | IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    @Override public boolean cancel(UUID id, String requestId) {
        P player = players.get(id);
        if (areas == null || player == null) return false;
        try {
            return areas.documents.cancel(id,names.apply(player),requestId,areas);
        } catch (IOException | IllegalArgumentException invalid) {
            return false;
        }
    }

    @Override public Optional<String> description(AreaView area) {
        if (areas == null) return Optional.empty();
        try {
            return Optional.ofNullable(areas.description(area.dimensionId(), area.name(), false));
        } catch (IOException invalid) {
            return Optional.empty();
        }
    }

    @Override public EditResult edit(UUID id, AreaEdit edit) {
        P player = players.get(id);
        if (areas == null) return EditResult.of(EditStatus.DENIED,ErrorCode.NOT_READY);
        if (player == null) return EditResult.of(EditStatus.DENIED,ErrorCode.PLAYER_OFFLINE);
        return ClassicCommands.edit(areas,id,names.apply(player),operators.test(player),edit);
    }
}
