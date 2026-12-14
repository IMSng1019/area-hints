package areahint.api.v1;

import java.util.Optional;
import java.util.Objects;

public final class EditResult {
    private final EditStatus status;
    private final String requestId;

    private EditResult(EditStatus status, String requestId) {
        this.status = Objects.requireNonNull(status);
        this.requestId = requestId;
    }

    public static EditResult of(EditStatus status) { return new EditResult(status, null); }
    public static EditResult pending(String id) { return new EditResult(EditStatus.PENDING_APPROVAL, Objects.requireNonNull(id)); }
    public EditStatus status() { return status; }
    public Optional<String> requestId() { return Optional.ofNullable(requestId); }
}
