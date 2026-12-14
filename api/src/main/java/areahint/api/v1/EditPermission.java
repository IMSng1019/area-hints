package areahint.api.v1;

/** 旧权限预检状态。详细原因请用 ServerAreas.preflight。 */
public enum EditPermission implements ApiResult<EditPermission> {
    DENIED(ErrorCode.PERMISSION_DENIED),
    DIRECT(ErrorCode.OK),
    REQUIRES_APPROVAL(ErrorCode.APPROVAL_PENDING);

    private final ErrorCode error;
    EditPermission(ErrorCode error) { this.error = error; }

    /** 原枚举状态。 */
    public EditPermission status() { return this; }
    /** 仅依赖状态的通用原因，若有详细结果请优先读取结果上的 error()。 */
    public ErrorCode error() { return error; }
}
