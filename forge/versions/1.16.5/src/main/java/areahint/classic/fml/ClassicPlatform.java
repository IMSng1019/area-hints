package areahint.classic.fml;

import areahint.classic.ClassicAreas;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** 1.16.5 在数据包重载时重新创建命令树，并使用世界注册表键识别维度。 */
public final class ClassicPlatform {
    private final ClassicForgeMod mod;

    ClassicPlatform(ClassicForgeMod mod) {
        this.mod = mod;
    }

    @SubscribeEvent
    public void register(RegisterCommandsEvent event) {
        mod.registerCommands(event.getDispatcher());
    }

    static String worldName(MinecraftServer server) {
        return server.getServerConfiguration().getWorldName();
    }

    static String dimension(ServerPlayerEntity player) {
        return player.getEntityWorld().getDimensionKey().getLocation().toString();
    }

    static ClassicAreas.Hint hint(ClassicAreas areas, String dimension, ServerPlayerEntity player) {
        return areas.hint(dimension, player.getPosX(), player.getPosY(), player.getPosZ());
    }
}
