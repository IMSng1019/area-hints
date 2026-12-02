package areahint.classic.fml;

import areahint.classic.xaero.ClassicMapTerrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.gen.Heightmap;

/** 地表笔划优先采样当前客户端区块，无区块时使用相同维度的地图快照。 */
final class ClassicClientSurface {
    static byte[] read(int cx,int cz) {
        Minecraft mc = Minecraft.getInstance();
        ClientWorld world = mc.world;
        if (world == null || mc.player == null) return null;
        Chunk chunk = world.getChunkProvider().getChunk(cx,cz,ChunkStatus.FULL,false);
        if (chunk == null) return ClassicMapTerrain.read(world,ClientPlatform.dimension(mc),cx,cz,ClassicClientSurface::classify);
        byte[] result = new byte[256];
        for (int x=0; x<16; x++) for (int z=0; z<16; z++) {
            int y = chunk.getTopBlockY(Heightmap.Type.WORLD_SURFACE,x,z);
            if (y < 0) continue;
            BlockPos pos = new BlockPos((cx<<4)+x,y,(cz<<4)+z);
            BlockState state = chunk.getBlockState(pos);
            if (y > 0 && (state.getBlock() == Blocks.SNOW || state.getBlock() == Blocks.LILY_PAD))
                state = chunk.getBlockState(pos.down());
            result[x*16+z] = (byte)classify(state);
        }
        return result;
    }

    private static int classify(Object raw) {
        if (!(raw instanceof BlockState)) return 0;
        BlockState state = (BlockState)raw;
        Material material = state.getMaterial();
        if (material == Material.WATER || state.getBlock() == Blocks.ICE || state.getBlock() == Blocks.FROSTED_ICE
                || state.getBlock() == Blocks.SEAGRASS || state.getBlock() == Blocks.TALL_SEAGRASS
                || state.getBlock() == Blocks.KELP || state.getBlock() == Blocks.KELP_PLANT) return 2;
        return state.isAir() || material == Material.LEAVES || !state.getFluidState().isEmpty() ? 0 : 1;
    }
}
