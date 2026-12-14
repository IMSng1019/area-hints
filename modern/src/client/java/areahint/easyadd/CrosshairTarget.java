package areahint.easyadd;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** 仅在绑定键录点时沿画面中心取点，第三人称下也沿实际相机方向。 */
final class CrosshairTarget {
    private CrosshairTarget() {}

    static BlockPos find(Minecraft client) {
        var world = client.level;
        //? if >=26.2 {
        /*var camera = client.gameRenderer.mainCamera();*/
        //?} else {
        var camera = client.gameRenderer.getMainCamera();
        //?}
        Vec3 eye = camera.position();
        // ClientLevel 的区块检查可能恒为真，直接查询区块缓存，不触发加载。
        return CrosshairRay.cast(eye.x, eye.y, eye.z, camera.xRot(), camera.yRot(),
                world.getMinY(), world.getHeight(), world.getChunkSource()::hasChunk,
                (x, y, z, ex, ey, ez) -> {
                    var hit = world.clip(new ClipContext(new Vec3(x, y, z), new Vec3(ex, ey, ez),
                            ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, client.player));
                    return hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
                });
    }
}
