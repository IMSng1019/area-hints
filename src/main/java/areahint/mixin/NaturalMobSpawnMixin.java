package areahint.mixin;

import areahint.mob.MobProtectionHooks;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.SpawnHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SpawnHelper.class)
public abstract class NaturalMobSpawnMixin {
    // 自然刷怪先验证已定位的生物，避免被拦下的怪物占用本刻刷怪名额或生成骑手。
    @Inject(method = "isValidSpawn", at = @At("HEAD"), cancellable = true)
    private static void areahint$checkNaturalSpawn(ServerWorld world, MobEntity mob, double squaredDistance,
                                                    CallbackInfoReturnable<Boolean> result) {
        if (MobProtectionHooks.blocksSpawn(world, mob)) {
            result.setReturnValue(false);
        }
    }
}
