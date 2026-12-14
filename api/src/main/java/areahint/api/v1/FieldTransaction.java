package areahint.api.v1;

// 绑定一个域名和一个模组，每次 set 立即复制值，同一字段以最后一次操作为准。
public interface FieldTransaction {
    <T> FieldTransaction set(AreaField<T> field, T value);
    FieldTransaction remove(AreaField<?> field);

    // 只能提交一次，任一字段非法或无权操作时整批作废。
    FieldWriteStatus commit();
}
