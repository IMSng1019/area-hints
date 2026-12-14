package areahint.api.v1;

/** 查询状态。最后三种状态用于 v1.4 的按 ID 查询和审批查询。 */
public enum QueryStatus implements ApiResult<QueryStatus> {
    READY(ErrorCode.OK),
    NO_SESSION(ErrorCode.NO_SESSION),
    NOT_READY(ErrorCode.NOT_READY),
    PLAYER_OFFLINE(ErrorCode.PLAYER_OFFLINE),
    UNKNOWN_DIMENSION(ErrorCode.UNKNOWN_DIMENSION),
    LOAD_FAILED(ErrorCode.LOAD_FAILED),
    NOT_FOUND(ErrorCode.AREA_NOT_FOUND),
    AMBIGUOUS(ErrorCode.DUPLICATE_AREA_ID),
    DENIED(ErrorCode.PERMISSION_DENIED);

    private final ErrorCode error;
    QueryStatus(ErrorCode error) { this.error = error; }

    /** 原枚举状态。 */
    public QueryStatus status() { return this; }
    /** 仅依赖状态的通用原因，若有详细结果请优先读取结果上的 error()。 */
    public ErrorCode error() { return error; }
}
