package areahint.mob;

import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

// 原版骑手的坐标跟随载具更新，生成和移动都需要检查整组中的怪物。
public final class MobProtectionHooks {
    private MobProtectionHooks() { }

    public static boolean blocksSpawn(ServerLevel world, Entity entity) {
        if (!MobAreaProtection.isEnabled()) {
            return false;
        }
        // 原版逐个登记载具和乘员；组内任一怪物被拦截时，整组都不能登记一半。
        return anyMonster(entity.getRootVehicle(), monster ->
                MobAreaProtection.blocksSpawn(world, monster.getX(), monster.getY(), monster.getZ()));
    }

    public static boolean blocksMovement(Entity entity, Vec3 movement) {
        if (!MobAreaProtection.isEnabled() || movement.lengthSqr() == 0.0) {
            return false;
        }
        if (!(entity.level() instanceof ServerLevel world)) {
            return false;
        }
        return anyMonster(entity, monster -> {
            double x = monster.getX();
            double y = monster.getY();
            double z = monster.getZ();
            return MobAreaProtection.blocksEntry(world, x, y, z, x + movement.x, y + movement.y, z + movement.z);
        });
    }

    private static boolean anyMonster(Entity entity, Predicate<Entity> condition) {
        if (entity.getType().getCategory() == MobCategory.MONSTER && condition.test(entity)) {
            return true;
        }
        for (Entity passenger : entity.getPassengers()) {
            if (anyMonster(passenger, condition)) {
                return true;
            }
        }
        return false;
    }
}
