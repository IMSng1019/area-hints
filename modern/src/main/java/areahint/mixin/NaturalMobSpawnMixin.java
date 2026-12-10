package areahint.mixin;

import areahint.mob.MobProtectionHooks;
import net.minecraft.world.entity.Mob;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NaturalSpawner.class)
public abstract class NaturalMobSpawnMixin {
    // 自然刷怪先验证已定位的生物，避免被拦下的怪物占用本刻刷怪名额或生成骑手。
    @Inject(method = "isValidPositionForMob", at = @At("HEAD"), cancellable = true)
    private static void areahint$checkNaturalSpawn(ServerLevel world, Mob mob, double squaredDistance,
                                                    CallbackInfoReturnable<Boolean> result) {
        if (MobProtectionHooks.blocksSpawn(world, mob)) {
            result.setReturnValue(false);
        }
    }
}
