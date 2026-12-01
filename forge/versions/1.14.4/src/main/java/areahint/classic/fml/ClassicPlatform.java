package areahint.classic.fml;

import areahint.classic.ClassicAreas;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.dimension.DimensionType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.event.server.FMLServerStartingEvent;

/** 1.14.4 使用 DimensionType 注册表和玩家坐标字段。 */
public final class ClassicPlatform {
    private final ClassicForgeMod mod;

    ClassicPlatform(ClassicForgeMod mod) {
        this.mod = mod;
    }

    @SubscribeEvent
    public void register(FMLServerStartingEvent event) {
        mod.registerCommands(event.getCommandDispatcher());
    }

    static String worldName(MinecraftServer server) {
        return server.getWorld(DimensionType.OVERWORLD).getWorldInfo().getWorldName();
    }

    static String dimension(ServerPlayerEntity player) {
        return DimensionType.getKey(player.dimension).toString();
    }

    static ClassicAreas.Hint hint(ClassicAreas areas, String dimension, ServerPlayerEntity player) {
        return areas.hint(dimension, player.posX, player.posY, player.posZ);
    }
}
