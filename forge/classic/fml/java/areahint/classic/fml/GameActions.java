package areahint.classic.fml;

import areahint.classic.ClassicAreas;
import areahint.classic.ClassicLanding;
import areahint.classic.ClassicServerSettings;
import com.google.gson.JsonObject;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraft.world.GameType;
import net.minecraft.world.gen.Heightmap;
import net.minecraft.world.server.ServerWorld;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 服务端从自己的坐标、方块和域名文件计算传送与模式，客户端仅发起请求。 */
final class GameActions {
    private final Map<UUID,String> previous = new HashMap<>();
    void forget(UUID id) { previous.remove(id); }
    void reset() { previous.clear(); }

    void enforce(ClassicAreas areas, ServerPlayerEntity p) {
        if (!ClassicServerSettings.isForceUseAreahint()) { forget(p.getUniqueID()); return; }
        String dim = ClassicPlatform.dimension(p);
        String mode = areas.gamemodeAt(dim, ClassicPlatform.x(p),ClassicPlatform.y(p),ClassicPlatform.z(p));
        GameType desired = GameType.parseGameTypeWithDefault(mode == null ? "" : mode,GameType.getByName(ClassicServerSettings.getDefaultGamemode()));
        String key = dim + "/" + desired.getName();
        if (!key.equals(previous.put(p.getUniqueID(),key)) && p.interactionManager.getGameType() != desired) p.setGameType(desired);
    }

    static boolean teleport(JsonObject area, ServerPlayerEntity player, boolean random) {
        ServerWorld world = player.getServerWorld();
        double[] position = ClassicLanding.find(area,random,new ClassicLanding.Column() {
            public int top(int x,int z) {
                if (!world.getWorldBorder().contains(new BlockPos(x,0,z))) return -1;
                return Math.min(world.getHeight()-2,world.getHeight(Heightmap.Type.WORLD_SURFACE,x,z));
            }
            public boolean safe(int x,int y,int z) {
                BlockPos feet = new BlockPos(x,y,z), ground = feet.down();
                BlockState state = world.getBlockState(ground);
                return !dangerous(state) && ClassicPlatform.floor(world,ground,state) && passable(world,feet) && passable(world,feet.up());
            }
        });
        if (position == null) return false;
        player.teleport(world,position[0],position[1],position[2],player.rotationYaw,player.rotationPitch);
        return true;
    }
    private static boolean passable(ServerWorld world,BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        return !dangerous(state) && state.getCollisionShape(world,pos).isEmpty() && state.getFluidState().isEmpty();
    }
    private static boolean dangerous(BlockState state) {
        Block block = state.getBlock();
        return block == Blocks.LAVA || block == Blocks.FIRE || block == Blocks.CACTUS || block == Blocks.MAGMA_BLOCK
                || block == Blocks.CAMPFIRE || block == Blocks.SWEET_BERRY_BUSH || block == Blocks.WITHER_ROSE
                || ClassicPlatform.extraDanger(block);
    }

    static void description(ClassicAreas areas, ServerPlayerEntity p) throws IOException {
        String dim = ClassicPlatform.dimension(p);
        String name = areas.areaNameAt(dim,ClassicPlatform.x(p),ClassicPlatform.y(p),ClassicPlatform.z(p));
        boolean dimensional = name == null;
        if (dimensional) name = areas.dimensionName(dim);
        else {
            JsonObject area = areas.area(dim,name);
            if (area.has("surfacename") && area.get("surfacename").isJsonPrimitive()
                    && !area.get("surfacename").getAsString().trim().isEmpty()) name = area.get("surfacename").getAsString();
        }
        String body = areas.description(dim, name, dimensional);
        JsonObject packet = new JsonObject();
        packet.addProperty("title",name == null ? dim : name);
        packet.addProperty("text",body == null ? "" : body);
        EditorChannel.toClient(p,"book",packet.toString());
    }
}
