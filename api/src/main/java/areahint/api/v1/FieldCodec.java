package areahint.api.v1;

// 只处理 JSON 值，解码得到的 Map 和 List 均只读，数字用 BigDecimal 保留精度。
public interface FieldCodec<T> {
    // 支持字符串、布尔值、有限数字、List、字符串键 Map 和嵌套 null，根值不能为 null。
    Object encode(T value);

    // 解码可能在后台快照查询中运行，应保持纯函数，遇到无效值可抛出 IllegalArgumentException。
    T decode(Object json);
}
