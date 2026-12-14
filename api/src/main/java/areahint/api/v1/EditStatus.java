package areahint.api.v1;

/** 编辑提交或预检状态。 */
public enum EditStatus implements ApiResult<EditStatus> {
    APPLIED(ErrorCode.OK),
    PENDING_APPROVAL(ErrorCode.APPROVAL_PENDING),
    DENIED(ErrorCode.PERMISSION_DENIED),
    INVALID(ErrorCode.INVALID_EDIT),
    CONFLICT(ErrorCode.EDIT_CONFLICT),
    IO_ERROR(ErrorCode.IO_ERROR);

    private final ErrorCode error;
    EditStatus(ErrorCode error) { this.error = error; }

    /** 原枚举状态。 */
    public EditStatus status() { return this; }
    /** 仅依赖状态的通用原因，若有详细结果请优先读取结果上的 error()。 */
    public ErrorCode error() { return error; }
}
