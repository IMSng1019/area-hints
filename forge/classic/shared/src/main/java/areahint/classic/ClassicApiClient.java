package areahint.classic;

import areahint.api.internal.ApiRuntime;
import areahint.api.internal.Host;
import areahint.api.internal.Position;
import areahint.api.v1.AreaEdit;
import areahint.api.v1.AreaView;
import areahint.api.v1.FieldEditor;
import areahint.api.internal.Extensions;
import java.util.List;
import java.util.function.Consumer;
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
    private String displayName, color, signature;
    private boolean dead;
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
        displayName = color = signature = null;
        dead = false;
        published = null;
        source = null;
    }

    public void tick(UUID id, Object player, String dim, String title, boolean local,
                     double x, double y, double z) {
        tick(id,player,dim,title,local,x,y,z,null,null,false);
    }

    public void tick(UUID id, Object player, String dim, String title, boolean local,
                     double x, double y, double z, String tint, String author, boolean died) {
        if (connection == null) return;
        ClassicEditor editor = ClassicEditor.CLIENT;
        DataSource next = local ? DataSource.PERSONAL : DataSource.SYNCED;
        if (source != null && source != next) reset();
        if (source == null) {
            source = next;
            ApiRuntime.CLIENT.start(source,this);
        }
        // 一般跨维度也会创建新实体，只有观察到旧实体死亡时才把跨维度归为重生。
        if (entity != null && entity != player && (dead || dim.equals(dimension))) ApiRuntime.CLIENT.respawn(id);
        dead = died;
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
        if (tint != null && tint.isEmpty()) tint = null;
        if (author != null && author.isEmpty()) author = null;
        if (published != editor.areas() || !Objects.equals(displayName,title)
                || !Objects.equals(color,tint) || !Objects.equals(signature,author)) {
            color = tint;
            signature = author;
            published = editor.areas();
            displayName = title;
            String json = ClassicWorldCache.geometry(dim) == null ? null : editor.snapshot();
            ApiRuntime.CLIENT.publish(dim,title == null || title.isEmpty() ? dim : title,json,null,true,color,signature);
        }
        ApiRuntime.CLIENT.tick();
    }

    // 客户端命令只负责打开联动界面，序号从 1 开始，不接受远端指令或同步包自动触发。
    public static void fields(String command, String argument, Consumer<String> reply) {
        // 早期 FML 使用独立的客户端命令，诊断无需玩家命中普通域名。
        if ("actions".equals(argument)) {
            reply.accept(areahint.api.internal.QuickActions.report());
            return;
        }
        List<FieldEditor> editors = Extensions.editors();
        AreaView area = ApiRuntime.CLIENT.current().value().flatMap(here -> here.leaf()).orElse(null);
        if (area == null || editors.isEmpty()) {
            reply.accept(command + " ∅");
            return;
        }
        if (!argument.isEmpty()) {
            try {
                int index = Integer.parseInt(argument)-1;
                if (index >= 0 && index < editors.size()) {
                    editors.get(index).open(area);
                    return;
                }
            } catch (NumberFormatException ignored) {
                // 序号无效时列出可用控件，方便玩家重新选择。
            } catch (RuntimeException | LinkageError failure) {
                ClassicIntegrations.LOG.warning("联动编辑器打开失败 " + failure);
            }
        }
        for (int i=0; i<editors.size(); i++) {
            try {
                reply.accept(command+" "+(i+1)+"  "+editors.get(i).label());
            } catch (RuntimeException | LinkageError failure) {
                ClassicIntegrations.LOG.warning("联动编辑器标题不可用 " + failure);
            }
        }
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
