package areahint.api.v1;

import java.util.Optional;

/** 一个由联动模组注册的域名扩展字段。读取使用给定快照，写入在服务端游戏线程执行。 */
public interface AreaField<T> {
    /** 注册方的模组 ID。 */
    String owner();
    /** 注册方命名空间内的字段键。 */
    String key();
    /** 字段是否会同步给客户端。 */
    FieldVisibility visibility();
    /** 域名分割时是否向新域名复制本地值。 */
    boolean copyOnSplit();
    /** 是否允许通过 {@link #getInherited} 查找上级值。 */
    boolean inheritable();

    /** 仅读取本域名的值。字段缺失、不可见或解码失败时返回空。 */
    Optional<T> get(AreaView area);
    /** 启用继承时，缺少可用的本地值就从最近上级开始查找。 */
    Optional<T> getInherited(AreaView area);
    /** 新增或覆盖本地值。需要具体失败原因时调用 {@link #setDetailed}。 */
    FieldWriteStatus set(AreaView area, T value);
    /** 删除本地值。已经没有本地值时返回 {@link FieldWriteStatus#UNCHANGED}。 */
    FieldWriteStatus remove(AreaView area);

    /** 写入并返回状态和错误详情。写入成功后重新查询域名以读取新值。 */
    default ApiResult<FieldWriteStatus> setDetailed(AreaView area, T value) {
        return set(area, value);
    }

    /** 删除并返回状态和错误详情。启用继承时，删除后仍可读到上级值。 */
    default ApiResult<FieldWriteStatus> removeDetailed(AreaView area) {
        return remove(area);
    }
}
