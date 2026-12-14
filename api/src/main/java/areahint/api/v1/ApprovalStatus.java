package areahint.api.v1;

/** 申请的审批状态。只有 APPROVED 表示已批准。 */
public enum ApprovalStatus implements ApiResult<ApprovalStatus> {
    PENDING(ErrorCode.APPROVAL_PENDING),
    APPROVED(ErrorCode.OK),
    REJECTED(ErrorCode.APPROVAL_REJECTED),
    RETURNED(ErrorCode.APPROVAL_RETURNED),
    CANCELLED(ErrorCode.APPROVAL_CANCELLED),
    CONFLICT(ErrorCode.APPROVAL_CONFLICT);

    private final ErrorCode error;
    ApprovalStatus(ErrorCode error) { this.error = error; }

    /** 原枚举状态。 */
    public ApprovalStatus status() { return this; }
    /** 仅依赖状态的通用原因，若有详细结果请优先读取结果上的 error()。 */
    public ErrorCode error() { return error; }
}
