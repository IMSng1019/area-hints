package areahint.api.v1;

import java.util.function.Consumer;

public interface AreaEvents {
    Subscription onChange(Consumer<AreaChange> listener);

    default Subscription onChange(AreaChange.Kind kind, Consumer<AreaChange> listener) {
        java.util.Objects.requireNonNull(listener);
        return onChange(event -> {
            if (event.kinds().contains(kind)) listener.accept(event);
        });
    }

    default Subscription onAreaCreated(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.CREATED, listener);
    }
    default Subscription onAreaDeleted(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.DELETED, listener);
    }
    default Subscription onAreaRenamed(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.RENAMED, listener);
    }
    default Subscription onAreaUpdated(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.UPDATED, listener);
    }
    default Subscription onBoundaryChanged(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.BOUNDARY, listener);
    }
    default Subscription onHierarchyChanged(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.HIERARCHY, listener);
    }
    default Subscription onAreaSplit(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.SPLIT, listener);
    }
    default Subscription onFieldChanged(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.FIELD, listener);
    }
    default Subscription onDimensionChanged(Consumer<AreaChange> listener) {
        return onChange(AreaChange.Kind.DIMENSION, listener);
    }
}
