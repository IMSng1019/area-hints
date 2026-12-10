package areahint.classic.fml;

import areahint.classic.ClassicAreas;
import net.minecraft.entity.Entity;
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

    static net.minecraft.world.server.ServerWorld world(MinecraftServer server,String dimension) {
        for (net.minecraft.world.server.ServerWorld world : server.getWorlds()) {
            if (dimension.equals(world.getDimensionKey().getLocation().toString())) return world;
        }
        return null;
    }

    static String dimension(net.minecraft.world.server.ServerWorld world) {
        return world.getDimensionKey().getLocation().toString();
    }

    static String dimension(ServerPlayerEntity player) {
        return player.getEntityWorld().getDimensionKey().getLocation().toString();
    }

    static ClassicAreas.Hint hint(ClassicAreas areas, String dimension, ServerPlayerEntity player) {
        return areas.hint(dimension, player.getPosX(), player.getPosY(), player.getPosZ());
    }

    static double x(Entity entity) { return entity.getPosX(); }
    static double y(Entity entity) { return entity.getPosY(); }
    static double z(Entity entity) { return entity.getPosZ(); }
    static java.io.File root(MinecraftServer server) {
        return server.func_240776_a_(net.minecraft.world.storage.FolderName.DOT).normalize().toFile();
    }
    static boolean floor(net.minecraft.world.server.ServerWorld world, net.minecraft.util.math.BlockPos pos, net.minecraft.block.BlockState state) {
        return state.isSolidSide(world,pos,net.minecraft.util.Direction.UP);
    }
    static boolean extraDanger(net.minecraft.block.Block b) {
        return b == net.minecraft.block.Blocks.SOUL_FIRE || b == net.minecraft.block.Blocks.SOUL_CAMPFIRE;
    }
}
