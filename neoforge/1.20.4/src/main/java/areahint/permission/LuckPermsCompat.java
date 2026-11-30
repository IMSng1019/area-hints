package areahint.permission;

import areahint.platform.ModPlatform;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

/** 保留显式允许、显式拒绝和未设置三种状态，未设置时由域名自己的签名和等级规则决定。 */
public final class LuckPermsCompat {
    public enum Result { TRUE, FALSE, UNDEFINED }

    private static volatile boolean available;

    private LuckPermsCompat() { }

    public static void gatherNodes(PermissionGatherEvent.Nodes event) {
        for (String node : PermissionNodes.all()) {
            int separator = node.indexOf('.');
            event.addNodes(new PermissionNode<>(node.substring(0, separator), node.substring(separator + 1),
                    PermissionTypes.BOOLEAN, (player, uuid, context) -> false));
        }
    }

    public static void registerPermissionNodes(MinecraftServer server) {
        // 节点已由 NeoForge 收集，服务端启动后才访问可选权限提供方。
        available = ModPlatform.isModLoaded("luckperms");
    }

    public static void shutdown() {
        available = false;
    }

    public static Result checkPermission(ServerCommandSource source, String node) {
        return source == null ? Result.UNDEFINED : checkPermission(source.getPlayer(), node);
    }

    public static Result checkPermission(ServerPlayerEntity player, String node) {
        if (!available || player == null || node == null || node.isBlank()) {
            return Result.UNDEFINED;
        }
        return Provider.check(player, node);
    }

    // 仅在 LuckPerms 已安装时加载含其 API 类型的类。
    private static final class Provider {
        static Result check(ServerPlayerEntity player, String node) {
            LuckPerms api;
            try {
                api = LuckPermsProvider.get();
            } catch (IllegalStateException unavailable) {
                // 提供方在服务端启动或停止期间可能尚未就绪，下次权限查询时重试。
                return Result.UNDEFINED;
            }
            var user = api.getUserManager().getUser(player.getUuid());
            if (user == null) {
                return Result.UNDEFINED;
            }
            return switch (user.getCachedData().getPermissionData().checkPermission(node)) {
                case TRUE -> Result.TRUE;
                case FALSE -> Result.FALSE;
                case UNDEFINED -> Result.UNDEFINED;
            };
        }
    }
}
