package areahint.mixin;

import areahint.mob.MobProtectionHooks;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerWorld.class)
public abstract class ServerMobSpawnMixin {
    // 只在登记新实体时拦截，刷怪笼和召唤命令也会收到整组生成失败的返回值。
    @Inject(method = {"spawnEntity", "spawnNewEntityAndPassengers"}, at = @At("HEAD"), cancellable = true)
    private void areahint$checkSpawn(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (MobProtectionHooks.blocksSpawn((ServerWorld) (Object) this, entity)) {
            result.setReturnValue(false);
        }
    }
}
