package areahint.classic;

import areahint.easyadd.CrosshairRay;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.init.Blocks;
import net.minecraft.world.chunk.Chunk;
import areahint.classic.xaero.ClassicMapTerrain;

/** 在客户端已经收到的区块中分类地表；离开视距时再读取 Xaero 的已探索瓦片。 */
final class ClassicClientSurface {
    static WorldClient world() { return Minecraft.getMinecraft().world; }

    // 使用本版的视点坐标，沿视线分段检测，包含水面和岩浆表面。
    static int[] crosshair() {
        WorldClient world = world();
        EntityPlayer player = LegacyClientEvents.player();
        Vec3d eye = player.getPositionEyes(1.0F);
        return CrosshairRay.cast(eye.x, eye.y, eye.z, player.rotationPitch, player.rotationYaw, 0, 256,
                (cx, cz) -> world.getChunkProvider().getLoadedChunk(cx, cz) != null,
                (x, y, z, ex, ey, ez) -> {
                    RayTraceResult hit = world.rayTraceBlocks(new Vec3d(x, y, z), new Vec3d(ex, ey, ez), true, false, false);
                    if (hit == null || hit.typeOfHit != RayTraceResult.Type.BLOCK) return null;
                    return new int[]{hit.getBlockPos().getX(), hit.getBlockPos().getY(), hit.getBlockPos().getZ()};
                });
    }

    static byte[] read(int cx,int cz) {
        WorldClient world = world();
        if (world == null) return null;
        Chunk chunk = world.getChunkProvider().getLoadedChunk(cx,cz);
        if (chunk == null || chunk.isEmpty()) return ClassicMapTerrain.read(world,ClassicEditor.CLIENT.dimension(),cx,cz,ClassicClientSurface::archived);
        byte[] result = new byte[256];
        for (int x=0; x<16; x++) for (int z=0; z<16; z++) {
            int y = chunk.getHeightValue(x,z)-1;
            if (y < 0) continue;
            Block block = chunk.getBlockState(x,y,z).getBlock();
            if (y > 0 && (block == Blocks.SNOW_LAYER || block == Blocks.WATERLILY)) {
                y--;
                block = chunk.getBlockState(x,y,z).getBlock();
            }
            result[x*16+z] = (byte)classify(block);
        }
        return result;
    }

    private static int archived(Object state) {
        if (!(state instanceof Number)) return 0;
        int packed = ((Number)state).intValue();
        return classify(Block.getStateById(packed).getBlock());
    }

    private static int classify(Block block) {
        if (block == null) return 0;
        Material material = block.getDefaultState().getMaterial();
        if (material == Material.WATER || material == Material.ICE) return 2;
        return material == Material.AIR || material == Material.LEAVES || material.isLiquid() ? 0 : 1;
    }
}
