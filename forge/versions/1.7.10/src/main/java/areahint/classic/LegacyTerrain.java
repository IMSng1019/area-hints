package areahint.classic;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraft.entity.player.EntityPlayerMP;

/** 1.7.10 原版地形、传送与模式接口。 */
final class LegacyTerrain implements ClassicLanding.Column {
    private final World world;

    LegacyTerrain(World world) { this.world = world; }

    static void place(EntityPlayerMP player,int dimension,double[] point) {
        if (player.dimension != dimension) {
            net.minecraft.world.WorldServer target = net.minecraftforge.common.DimensionManager.getWorld(dimension);
            cpw.mods.fml.common.FMLCommonHandler.instance().getMinecraftServerInstance().getConfigurationManager()
                    .transferPlayerToDimension(player,dimension,new net.minecraft.world.Teleporter(target) {
                        @Override public void placeInPortal(net.minecraft.entity.Entity entity,double x,double y,double z,float rotation) {
                            entity.setLocationAndAngles(point[0],point[1],point[2],entity.rotationYaw,entity.rotationPitch);
                        }
                    });
        }
        player.setPositionAndUpdate(point[0],point[1],point[2]);
        player.fallDistance = 0;
    }

    @Override
    public int top(int x, int z) {
        return Math.min(world.getActualHeight() - 2, world.getHeightValue(x,z));
    }

    @Override
    public boolean safe(int x, int y, int z) {
        Block floor = world.getBlock(x,y-1,z);
        return !danger(floor) && world.isSideSolid(x,y-1,z, net.minecraftforge.common.util.ForgeDirection.UP)
                && passable(x,y,z) && passable(x,y+1,z);
    }

    private boolean passable(int x,int y,int z) {
        Block block = world.getBlock(x,y,z);
        return !block.getMaterial().isLiquid() && !danger(block) && block.getCollisionBoundingBoxFromPool(world,x,y,z) == null;
    }

    private boolean danger(Block block) {
        return block == Blocks.cactus || block == Blocks.fire
                || block == Blocks.water || block == Blocks.flowing_water || block == Blocks.lava || block == Blocks.flowing_lava
                || block == Blocks.portal || block == Blocks.end_portal;
    }

    static void mode(EntityPlayerMP player, String mode) {
        for (GameType value : GameType.values()) {
            if (value.getName().equals(mode)) { player.setGameType(value); return; }
        }
    }
}
