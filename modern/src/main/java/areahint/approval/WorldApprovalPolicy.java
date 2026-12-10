package areahint.approval;

import areahint.config.ServerConfig;
import net.minecraft.server.MinecraftServer;

// 只在当前世界决定是否排队审批，城市化功能本身仍由独立配置开启。
record WorldApprovalPolicy(boolean submitApproval, boolean urbanApproval) {
    static boolean isMultiplayer(MinecraftServer server) {
        return server.isDedicatedServer() || server.isPublished();
    }

    static WorldApprovalPolicy forServer(MinecraftServer server) {
        return forWorld(isMultiplayer(server), ServerConfig.isSubmitApproval(), ServerConfig.isSubmitUrbanArea());
    }

    static WorldApprovalPolicy forWorld(boolean multiplayer, boolean submitApproval, boolean submitUrbanArea) {
        return new WorldApprovalPolicy(multiplayer && submitApproval, multiplayer && submitUrbanArea);
    }

    boolean enabledFor(String operation) {
        return "applyurbanarea".equals(operation) ? urbanApproval : submitApproval;
    }
}
