package areahint.api.v1;

import java.util.function.Consumer;

/** 服务端和客户端共享的域名数据监听接口。返回的订阅可由调用方关闭。 */
public interface AreaEvents {
    /** 监听全部域名和维度数据变化。一次修改可包含多种类别。 */
    Subscription onChange(Consumer<AreaChange> listener);

    /** 仅监听包含指定类别的事件。 */
    default Subscription onChange(AreaChange.Kind kind, Consumer<AreaChange> listener) {
        java.util.Objects.requireNonNull(listener);
        return onChange(event -> {
            if (event.kinds().contains(kind)) listener.accept(event);
        });
    }

    /** 监听新增记录，包括分割产生的每个新域名。 */
    default Subscription onAreaCreated(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.CREATED, listener);
    }
    /** 监听删除记录，包括分割时消失的原域名。 */
    default Subscription onAreaDeleted(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.DELETED, listener);
    }
    /** 监听同一 UUID 的真实名称变化。 */
    default Subscription onAreaRenamed(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.RENAMED, listener);
    }
    /** 监听已有普通域名的内置数据更新。仅扩展字段变化时使用 {@link #onFieldChanged}。 */
    default Subscription onAreaUpdated(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.UPDATED, listener);
    }
    /** 监听一级顶点、二级顶点或高度变化。 */
    default Subscription onBoundaryChanged(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.BOUNDARY, listener);
    }
    /** 监听等级或上级真实名称引用变化。 */
    default Subscription onHierarchyChanged(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.HIERARCHY, listener);
    }
    /** 监听服务端识别到的分割，通过 {@link AreaChange#splitResults()} 读取结果。 */
    default Subscription onAreaSplit(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.SPLIT, listener);
    }
    /** 监听扩展字段变化，通过 {@link AreaChange#changedFields()} 确认所属模组和字段名。 */
    default Subscription onFieldChanged(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.FIELD, listener);
    }
    /** 监听维度域名的显示名称、颜色或签名变化。 */
    default Subscription onDimensionChanged(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.DIMENSION, listener);
    }
}
