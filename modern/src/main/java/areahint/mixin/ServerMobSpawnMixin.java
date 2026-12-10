package areahint.mixin;

import areahint.mob.MobProtectionHooks;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
public abstract class ServerMobSpawnMixin {
    // 只在登记新实体时拦截，刷怪笼和召唤命令也会收到整组生成失败的返回值。
    @Inject(method = {"addFreshEntity", "tryAddFreshEntityWithPassengers"}, at = @At("HEAD"), cancellable = true)
    private void areahint$checkSpawn(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (MobProtectionHooks.blocksSpawn((ServerLevel) (Object) this, entity)) {
            result.setReturnValue(false);
        }
    }
}
