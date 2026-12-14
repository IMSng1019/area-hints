package areahint.api.v1;

/** 同一注册方和一个域名的批量写入，最多涉及 256 个不同字段。任一字段无效则整批取消。 */
public interface FieldTransaction {
    /** 立即复制待写值，同一字段以最后一次操作为准。 */
    <T> FieldTransaction set(AreaField<T> field, T value);
    /** 在本次提交时删除字段的本地值。 */
    FieldTransaction remove(AreaField<?> field);

    /** 在服务端游戏线程提交，仅允许一次。 */
    FieldWriteStatus commit();

    /** 提交并返回详细结果。若暂存操作失败则报告首个错误，提交后不可再修改或重复提交。 */
    default ApiResult<FieldWriteStatus> commitDetailed() {
        return commit();
    }
}
