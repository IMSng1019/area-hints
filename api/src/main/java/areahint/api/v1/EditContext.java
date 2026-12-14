package areahint.api.v1;

import java.util.UUID;

// 仅由服务端签发，提交时再次核对在线实体和会话。
public interface EditContext {
    UUID playerId();
}
