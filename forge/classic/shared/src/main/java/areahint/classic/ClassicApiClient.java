package areahint.classic;

import areahint.api.internal.ApiRuntime;
import areahint.api.internal.Host;
import areahint.api.internal.Position;
import areahint.api.v1.AreaEdit;
import areahint.api.v1.DataSource;
import areahint.api.v1.EditResult;
import areahint.api.v1.EditStatus;
import java.util.Collections;
import java.util.Objects;
import java.util.UUID;

// 只消费编辑器已经校验过的正式数据，草稿、审批预览和标题开关都不影响 API。
public final class ClassicApiClient implements Host {
    private Object connection;
    private Object entity;
    private UUID playerId;
    private Position current;
    private String dimension;
    private String displayName;
    private Object published;
    private DataSource source;

    public void connection(Object next) {
        if (connection == next) return;
        reset();
        connection = next;
    }

    private void reset() {
        if (source != null) ApiRuntime.CLIENT.stop();
        entity = null;
        playerId = null;
        current = null;
        dimension = null;
        displayName = null;
        published = null;
        source = null;
    }

    public void tick(UUID id, Object player, String dim, String title, boolean local,
                     double x, double y, double z) {
        if (connection == null) return;
        ClassicEditor editor = ClassicEditor.CLIENT;
        DataSource next = local ? DataSource.PERSONAL : DataSource.SYNCED;
        if (source != null && source != next) reset();
        if (source == null) {
            source = next;
            ApiRuntime.CLIENT.start(source,this);
        }
        if (entity != null && entity != player && dim.equals(dimension)) ApiRuntime.CLIENT.respawn(id);
        playerId = id;
        entity = player;
        current = new Position(player,dim,x,y,z);
        if (!dim.equals(dimension)) {
            dimension = dim;
            published = null;
            ApiRuntime.CLIENT.waiting(dim);
        }
        if (editor.invalidSnapshot()) {
            ApiRuntime.CLIENT.failed(dim);
            published = null;
            ApiRuntime.CLIENT.tick();
            return;
        }
        if (!dim.equals(editor.dimension())) {
            if (published != null) ApiRuntime.CLIENT.waiting(dim);
            published = null;
            return;
        }
        if (published != editor.areas() || !Objects.equals(displayName,title)) {
            published = editor.areas();
            displayName = title;
            String json = ClassicWorldCache.geometry(dim) == null ? null : editor.snapshot();
            ApiRuntime.CLIENT.publish(dim,title == null || title.isEmpty() ? dim : title,json,null,true);
        }
        ApiRuntime.CLIENT.tick();
    }

    @Override public Position position(UUID id) {
        return id == null || id.equals(playerId) ? current : null;
    }

    @Override public Iterable<UUID> online() {
        return playerId == null ? Collections.emptyList() : Collections.singletonList(playerId);
    }

    @Override public void saved(String dimensionId, boolean sync) {
        throw new UnsupportedOperationException();
    }

    @Override public EditResult edit(UUID actor, AreaEdit edit) {
        return EditResult.of(EditStatus.DENIED);
    }
}
