package areahint.api.v1;

import java.util.Optional;

/** 查询结果。READY 才能取得值，域名外的位置仍是有效的查询结果。 */
public interface Query<T> extends ApiResult<QueryStatus> {
    /** 保留原始查询状态。 */
    QueryStatus status();
    /** 取得成功时的快照、位置、域名或申请摘要。 */
    Optional<T> value();
    /** 实现可以保留比查询状态更具体的失败原因。 */
    default ErrorCode error() { return status().error(); }

    /** 构造成功的只读查询结果。 */
    static <T> Query<T> ready(T value) {
        return of(QueryStatus.READY, ErrorCode.OK, value);
    }

    /** 用于实现查询适配器，状态、原因和值必须一致。 */
    static <T> Query<T> of(QueryStatus status, ErrorCode error, T value) {
        if (status == null || error == null || (status == QueryStatus.READY) != (value != null)
                || (error == ErrorCode.OK) != (value != null))
            throw new IllegalArgumentException("Inconsistent query result");
        return new Query<T>() {
            public QueryStatus status() { return status; }
            public ErrorCode error() { return error; }
            public Optional<T> value() { return Optional.ofNullable(value); }
        };
    }
}
