package areahint.api.v1;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** 点击时的只读客户端信息，不持有游戏实体或界面。 */
public final class QuickActionContext {
    private final UUID playerId;
    private final Query<AreaLocation> location;

    public QuickActionContext(UUID playerId, Query<AreaLocation> location) {
        this.playerId = playerId;
        this.location = Objects.requireNonNull(location);
    }

    /** 本地玩家的 UUID，尚未取得玩家时为空。 */
    public Optional<UUID> playerId() { return Optional.ofNullable(playerId); }
    /** 点击时重新定位的结果。同步中可能为 NOT_READY，域名外仍可返回 READY。 */
    public Query<AreaLocation> location() { return location; }
}
