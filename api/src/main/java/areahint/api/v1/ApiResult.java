package areahint.api.v1;

import java.util.*;

/** 带原业务状态的统一结果。每次调用独立保存诊断，后续请求不会覆盖。 */
public interface ApiResult<S> {
    /** 与原接口一致的业务状态。 */
    S status();
    /** 精确原因，成功为 OK。 */
    ErrorCode error();
    /** 稳定的 AH-XXXX 编号。 */
    default String code() { return error().code(); }
    /** 开发者可读的默认说明。 */
    default String message() { return error().message(); }
    /** 仅 OK 为真。等待审批时请查看业务状态与申请编号。 */
    default boolean success() { return error() == ErrorCode.OK; }
    /** 表示等待条件满足后可重试，不保证请求幂等。 */
    default boolean retryable() { return error().retryable(); }
    /** 只读上下文，具体键随错误种类和观测点变化。 */
    default Map<String, Object> details() { return Collections.emptyMap(); }

    /** 构造无额外详情的结果。 */
    static <S> ApiResult<S> of(S status, ErrorCode error) {
        return of(status, error, Collections.emptyMap());
    }

    /** 复制详情映射，调用方应仅传入不可变的标量详情。 */
    static <S> ApiResult<S> of(S status, ErrorCode error, Map<String, ?> details) {
        Objects.requireNonNull(status);
        Objects.requireNonNull(error);
        Map<String, Object> copy = details.isEmpty() ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(details));
        return new ApiResult<S>() {
            public S status() { return status; }
            public ErrorCode error() { return error; }
            public Map<String, Object> details() { return copy; }
        };
    }
}
