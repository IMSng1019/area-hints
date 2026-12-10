package areahint.mixin;

import areahint.mob.MobProtectionHooks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class MobMovementMixin {
    // 碰撞求解已计入台阶和滑动，以真正要执行的位移判定；零位移由原版处理碰撞与速度。
    @Inject(method = "adjustMovementForCollisions(Lnet/minecraft/util/math/Vec3d;)Lnet/minecraft/util/math/Vec3d;",
            at = @At("RETURN"), cancellable = true)
    private void areahint$checkMovement(Vec3d requested, CallbackInfoReturnable<Vec3d> result) {
        if (MobProtectionHooks.blocksMovement((Entity) (Object) this, result.getReturnValue())) {
            result.setReturnValue(Vec3d.ZERO);
        }
    }

    // 恼鬼等怪物穿墙时会跳过碰撞求解，直接按原始位移移动。
    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void areahint$checkNoClipMovement(MovementType type, Vec3d movement, CallbackInfo info) {
        Entity entity = (Entity) (Object) this;
        if (entity.noClip && MobProtectionHooks.blocksMovement(entity, movement)) {
            info.cancel();
        }
    }
}
