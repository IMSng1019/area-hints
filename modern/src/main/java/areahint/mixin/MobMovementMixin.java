package areahint.mixin;

import areahint.mob.MobProtectionHooks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class MobMovementMixin {
    // 碰撞求解已计入台阶和滑动，以真正要执行的位移判定；零位移由原版处理碰撞与速度。
    @Inject(method = "collide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
            at = @At("RETURN"), cancellable = true)
    private void areahint$checkMovement(Vec3 requested, CallbackInfoReturnable<Vec3> result) {
        if (MobProtectionHooks.blocksMovement((Entity) (Object) this, result.getReturnValue())) {
            result.setReturnValue(Vec3.ZERO);
        }
    }

    // 恼鬼等怪物穿墙时会跳过碰撞求解，直接按原始位移移动。
    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void areahint$checkNoClipMovement(MoverType type, Vec3 movement, CallbackInfo info) {
        Entity entity = (Entity) (Object) this;
        if (entity.noPhysics && MobProtectionHooks.blocksMovement(entity, movement)) {
            info.cancel();
        }
    }
}
