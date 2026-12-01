package areahint.classic;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.GameType;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;

/** 1.12.2 原版地形、传送与模式接口。 */
final class LegacyTerrain implements ClassicLanding.Column {
    private final World world;

    LegacyTerrain(World world) { this.world = world; }

    static void place(EntityPlayerMP player,int dimension,double[] point) {
        if (player.dimension != dimension) {
            net.minecraft.world.WorldServer target = net.minecraftforge.common.DimensionManager.getWorld(dimension);
            net.minecraftforge.fml.common.FMLCommonHandler.instance().getMinecraftServerInstance().getPlayerList()
                    .transferPlayerToDimension(player,dimension,new net.minecraft.world.Teleporter(target) {
                        @Override public void placeInPortal(net.minecraft.entity.Entity entity,float rotation) {
                            entity.setLocationAndAngles(point[0],point[1],point[2],entity.rotationYaw,entity.rotationPitch);
                        }
                    });
        }
        player.setPositionAndUpdate(point[0],point[1],point[2]);
        player.fallDistance = 0;
    }

    @Override
    public int top(int x, int z) {
        if (!world.getWorldBorder().contains(new BlockPos(x, 0, z))) return -1;
        return Math.min(world.getActualHeight() - 2, world.getHeight(x,z));
    }

    @Override
    public boolean safe(int x, int y, int z) {
        BlockPos feet = new BlockPos(x,y,z);
        BlockPos floor = feet.down();
        return !danger(world.getBlockState(floor).getBlock()) && world.isSideSolid(floor, EnumFacing.UP)
                && passable(feet) && passable(feet.up());
    }

    private boolean passable(BlockPos pos) {
        IBlockState state = world.getBlockState(pos);
        return !state.getMaterial().isLiquid() && !danger(state.getBlock()) && state.getCollisionBoundingBox(world,pos) == null;
    }

    private boolean danger(Block block) {
        return block == Blocks.MAGMA || block == Blocks.CACTUS || block == Blocks.FIRE
                || block == Blocks.WATER || block == Blocks.FLOWING_WATER || block == Blocks.LAVA || block == Blocks.FLOWING_LAVA
                || block == Blocks.PORTAL || block == Blocks.END_PORTAL;
    }

    static void mode(EntityPlayerMP player, String mode) {
        for (GameType value : GameType.values()) {
            if (value.getName().equals(mode)) { player.setGameType(value); return; }
        }
    }
}
