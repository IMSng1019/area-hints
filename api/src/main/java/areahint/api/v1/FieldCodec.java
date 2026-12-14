package areahint.api.v1;

/** 业务类型与 JSON 值之间的转换器。编解码器应当线程安全且无副作用。 */
public interface FieldCodec<T> {
    /** 返回字符串、布尔、有限数字、列表或字符串键映射。允许嵌套空值，根值不可为空。 */
    Object encode(T value);

    /** 将只读 JSON 值转换为业务类型。数字为 {@link java.math.BigDecimal}，数据非法时可抛出 {@link IllegalArgumentException}。 */
    T decode(Object json);
}
