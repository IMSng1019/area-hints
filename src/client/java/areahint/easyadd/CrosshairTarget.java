package areahint.easyadd;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/** 仅在绑定键录点时沿画面中心取点，第三人称下也沿实际相机方向。 */
final class CrosshairTarget {
    private CrosshairTarget() {}

    static BlockPos find(MinecraftClient client) {
        var world = client.world;
        var camera = client.gameRenderer.getCamera();
        //? if >=1.21.11 {
        /*Vec3d eye = camera.getCameraPos();*/
        //?} else {
        Vec3d eye = camera.getPos();
        //?}
        // ClientWorld 的区块检查可能恒为真，直接查询区块管理器，不触发加载。
        return CrosshairRay.cast(eye.x, eye.y, eye.z, camera.getPitch(), camera.getYaw(),
                world.getBottomY(), world.getHeight(), world.getChunkManager()::isChunkLoaded,
                (x, y, z, ex, ey, ez) -> {
                    var hit = world.raycast(new RaycastContext(new Vec3d(x, y, z), new Vec3d(ex, ey, ez),
                            RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.ANY, client.player));
                    return hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
                });
    }
}
