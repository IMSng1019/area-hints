package areahint.api.v1;

import java.util.function.Consumer;

public interface ClientAreas extends AreaEvents {
    Query<AreaLocation> current();
    Query<AreaSnapshot> snapshot();
    Subscription onLocalChange(Consumer<PlayerAreaChange> listener);
    Subscription onSnapshotChanged(Consumer<AreaSnapshot> listener);
}
