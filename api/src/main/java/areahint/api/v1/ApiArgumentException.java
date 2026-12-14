package areahint.api.v1;

/** 带诊断编号的调用参数错误，兼容已有的 IllegalArgumentException 捕获逻辑。 */
public final class ApiArgumentException extends IllegalArgumentException {
    private static final long serialVersionUID = 1L;
    private final ErrorCode error;

    /** 保留原调用上下文和可供程序判断的错误类型。 */
    public ApiArgumentException(ErrorCode error, String message) {
        super(message);
        this.error = java.util.Objects.requireNonNull(error);
    }

    /** 取得精确原因。 */
    public ErrorCode error() { return error; }
    /** 取得稳定编号。 */
    public String code() { return error.code(); }
}
