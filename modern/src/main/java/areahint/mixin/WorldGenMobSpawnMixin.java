package areahint.mixin;

import areahint.mob.MobProtectionHooks;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.WorldGenRegion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldGenRegion.class)
public abstract class WorldGenMobSpawnMixin {
    // 区块生成线程会直接把新生物写进区块；这里读取所属服务端世界的只读保护索引。
    @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
    private void areahint$checkWorldGenSpawn(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (MobProtectionHooks.blocksSpawn(((WorldGenRegion) (Object) this).getLevel(), entity)) {
            result.setReturnValue(false);
        }
    }
}
