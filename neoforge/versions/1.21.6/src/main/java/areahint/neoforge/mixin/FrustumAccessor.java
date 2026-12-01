package areahint.neoforge.mixin;

import net.minecraft.client.render.Frustum;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Frustum.class)
public interface FrustumAccessor {
    // 原版视锥已经合成当前帧的投影与视图矩阵，域名剔除直接使用该乘积。
    @Accessor("positionProjectionMatrix")
    Matrix4f areashint$getViewProjection();
}
