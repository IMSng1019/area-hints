package areahint.api.internal;

import java.util.*;
import areahint.api.v1.*;

public interface Host {
    Position position(UUID playerId);
    Iterable<UUID> online();
    void saved(String dimensionId, boolean sync) throws Exception;
    EditResult edit(UUID actor, AreaEdit edit);
    default EditResult preflight(UUID actor, AreaEdit edit) { return EditResult.preview(permission(actor, edit)); }
    default EditPermission permission(UUID actor, AreaEdit edit) { return EditPermission.DENIED; }
    default Optional<ApprovalInfo> approval(UUID actor, String requestId) { return Optional.empty(); }
    default void externalApproval(ApprovalInfo info, ExternalApproval request, UUID reviewer, String name, String comment) {
        throw new UnsupportedOperationException("EXTERNAL_APPROVALS");
    }
    default boolean cancel(UUID actor, String requestId) { return false; }
    default Optional<String> description(AreaView area) { return Optional.empty(); }
    default boolean fits(String publicJson) { return publicJson.length() <= 8_000_000; }
}
