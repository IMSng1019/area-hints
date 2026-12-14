package areahint.api.v1;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 一名玩家在两次采样间的命中路径变化，共同前缀不会再次计入进出列表。 */
public interface PlayerAreaChange {
    /** 玩家 UUID。 */
    UUID playerId();
    /** 本次事件的触发原因，发放奖励前应先筛选。 */
    ChangeCause cause();
    /** 变化前的位置结果，首次采样时为空。 */
    Optional<AreaLocation> before();
    /** 变化后的位置结果，断线时为空。 */
    Optional<AreaLocation> after();
    /** 从内到外离开的普通域名。 */
    List<AreaView> left();
    /** 从外到内进入的普通域名。 */
    List<AreaView> entered();
}
