package areahint.util;

import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

/** 旧版命令源以实际执行者区分玩家、控制台和命令方块。 */
public final class LegacyCommandSource {
    private LegacyCommandSource() { }

    public static ServerPlayerEntity player(ServerCommandSource source) {
        return source.getEntity() instanceof ServerPlayerEntity player ? player : null;
    }

    public static void message(ServerCommandSource source, Text message) {
        // 玩家直接接收聊天消息，其余执行者走原版命令反馈通道。
        ServerPlayerEntity player = player(source);
        if (player == null) {
            source.sendFeedback(message, false);
        } else {
            player.sendMessage(message, false);
        }
    }
}
