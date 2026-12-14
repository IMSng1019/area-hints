package areahint.api.v1;

/** 单字段写入及批量提交的业务状态。 */
public enum FieldWriteStatus implements ApiResult<FieldWriteStatus> {
    CREATED(ErrorCode.OK),
    UPDATED(ErrorCode.OK),
    REMOVED(ErrorCode.OK),
    UNCHANGED(ErrorCode.OK),
    CONFLICT(ErrorCode.EDIT_CONFLICT),
    DENIED(ErrorCode.PERMISSION_DENIED),
    INVALID(ErrorCode.INVALID_FIELD_VALUE),
    IO_ERROR(ErrorCode.IO_ERROR);

    private final ErrorCode error;
    FieldWriteStatus(ErrorCode error) { this.error = error; }

    /** 原枚举状态。 */
    public FieldWriteStatus status() { return this; }
    /** 仅依赖状态的通用原因，若有详细结果请优先读取结果上的 error()。 */
    public ErrorCode error() { return error; }
}
