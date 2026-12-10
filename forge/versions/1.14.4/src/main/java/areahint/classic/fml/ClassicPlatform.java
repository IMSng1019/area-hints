package areahint.classic.fml;

import areahint.classic.ClassicAreas;
import net.minecraft.entity.Entity;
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

    static net.minecraft.world.server.ServerWorld world(MinecraftServer server,String dimension) {
        DimensionType type = DimensionType.byName(new net.minecraft.util.ResourceLocation(dimension));
        return type == null ? null : server.getWorld(type);
    }

    static String dimension(net.minecraft.world.server.ServerWorld world) {
        return DimensionType.getKey(world.getDimension().getType()).toString();
    }

    static String dimension(ServerPlayerEntity player) {
        return DimensionType.getKey(player.dimension).toString();
    }

    static ClassicAreas.Hint hint(ClassicAreas areas, String dimension, ServerPlayerEntity player) {
        return areas.hint(dimension, player.posX, player.posY, player.posZ);
    }

    static double x(Entity entity) { return entity.posX; }
    static double y(Entity entity) { return entity.posY; }
    static double z(Entity entity) { return entity.posZ; }
    static java.io.File root(MinecraftServer server) {
        return server.getWorld(DimensionType.OVERWORLD).getSaveHandler().getWorldDirectory();
    }
    static boolean floor(net.minecraft.world.server.ServerWorld world, net.minecraft.util.math.BlockPos pos, net.minecraft.block.BlockState state) {
        return net.minecraft.block.Block.hasSolidSide(state,world,pos,net.minecraft.util.Direction.UP);
    }
    static boolean extraDanger(net.minecraft.block.Block b) {
        return false;
    }
}
