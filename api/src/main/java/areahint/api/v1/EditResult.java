package areahint.api.v1;

import java.util.Optional;
import java.util.Objects;

/** 提交结果或预检判断。预检不会写入或生成申请。 */
public final class EditResult implements ApiResult<EditStatus> {
    private final EditStatus status;
    private final ErrorCode error;
    private final String requestId;

    private EditResult(EditStatus status, ErrorCode error, String requestId) {
        this.status = Objects.requireNonNull(status);
        this.error = Objects.requireNonNull(error);
        if (status.success() != (error == ErrorCode.OK))
            throw new IllegalArgumentException("Inconsistent edit result");
        this.requestId = requestId;
    }

    /** 从兼容状态构造通用结果。 */
    public static EditResult of(EditStatus status) { return of(status, status.error()); }
    /** 保留编辑器或存储层已知的精确原因。 */
    public static EditResult of(EditStatus status, ErrorCode error) { return new EditResult(status, error, null); }
    /** 构造已提交的待审批结果。 */
    public static EditResult pending(String id) {
        return new EditResult(EditStatus.PENDING_APPROVAL, ErrorCode.APPROVAL_PENDING, Objects.requireNonNull(id));
    }
    /** 将旧预检结论转换为未提交的结果。 */
    public static EditResult preview(EditPermission permission) {
        if (permission == EditPermission.DIRECT) return of(EditStatus.APPLIED);
        return of(permission == EditPermission.REQUIRES_APPROVAL ? EditStatus.PENDING_APPROVAL : EditStatus.DENIED);
    }

    /** 保留原编辑状态。 */
    public EditStatus status() { return status; }
    /** 当前调用的精确诊断。 */
    public ErrorCode error() { return error; }
    /** 仅实际提交并进入审批队列后返回申请编号。 */
    public Optional<String> requestId() { return Optional.ofNullable(requestId); }
}
