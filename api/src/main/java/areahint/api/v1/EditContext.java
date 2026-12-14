package areahint.api.v1;

import java.util.UUID;

/** 由服务端签发的编辑上下文。签发时绑定玩家实体和会话，重生或重新连接后重新获取。 */
public interface EditContext {
    /** 操作发起人的玩家 UUID。 */
    UUID playerId();
}
