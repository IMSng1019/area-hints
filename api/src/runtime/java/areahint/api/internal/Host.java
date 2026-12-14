package areahint.api.internal;

import java.util.UUID;

import areahint.api.v1.*;

public interface Host {
    Position position(UUID playerId);
    Iterable<UUID> online();
    void saved(String dimensionId, boolean sync) throws Exception;
    EditResult edit(UUID actor, AreaEdit edit);
}
