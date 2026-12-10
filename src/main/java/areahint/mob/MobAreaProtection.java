package areahint.mob;

import areahint.Areashint;
import areahint.config.ServerConfig;
import areahint.file.JsonHelper;
import areahint.network.Packets;
import areahint.world.WorldFolderManager;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 只在服务端启动和正式域名变更时读盘，区块生成线程通过同一份不可变快照查询。
public final class MobAreaProtection {
    private record Snapshot(double minimumLevel, Map<RegistryKey<World>, MobAreaIndex> dimensions) { }
    private static final Snapshot OFF = new Snapshot(-1, Map.of());
    private static volatile Snapshot current = OFF;

    private MobAreaProtection() { }

    public static void start() {
        double level = ServerConfig.getPreventMobSpawning();
        Map<RegistryKey<World>, MobAreaIndex> dimensions = new HashMap<>();
        if (level >= 1) {
            for (String type : List.of(Packets.DIMENSION_OVERWORLD, Packets.DIMENSION_NETHER, Packets.DIMENSION_END)) {
                readDimension(dimensions, type, (int) level);
            }
        }
        current = new Snapshot(level, Map.copyOf(dimensions));
    }

    public static void clear() {
        current = OFF;
    }

    public static void reloadDimension(String type) {
        Snapshot previous = current;
        if (previous.minimumLevel < 1) return;
        Map<RegistryKey<World>, MobAreaIndex> dimensions = new HashMap<>(previous.dimensions);
        readDimension(dimensions, type, (int) previous.minimumLevel);
        current = new Snapshot(previous.minimumLevel, Map.copyOf(dimensions));
    }

    private static void readDimension(Map<RegistryKey<World>, MobAreaIndex> dimensions, String type, int minimumLevel) {
        RegistryKey<World> key = switch (type) {
            case Packets.DIMENSION_OVERWORLD -> World.OVERWORLD;
            case Packets.DIMENSION_NETHER -> World.NETHER;
            case Packets.DIMENSION_END -> World.END;
            default -> null;
        };
        if (key == null) return;
        Path file = WorldFolderManager.getWorldDimensionFile(Packets.getFileNameForDimension(type));
        try {
            var areas = JsonHelper.fromJson(Files.readString(file));
            dimensions.put(key, new MobAreaIndex(areas, minimumLevel));
        } catch (java.nio.file.NoSuchFileException missing) {
            dimensions.remove(key);
        } catch (IOException | RuntimeException error) {
            // 编辑中遇到损坏文件时保留最后一次成功读取的保护范围。
            Areashint.LOGGER.warn("读取怪物保护域名失败，保留已有范围: {}", file, error);
        }
    }

    public static boolean isEnabled() {
        return current.minimumLevel > 0;
    }

    public static boolean blocksSpawn(ServerWorld world, double x, double y, double z) {
        Snapshot rules = current;
        // 0.5 级是整个维度，包含没有多边形域名文件的自定义维度。
        if (rules.minimumLevel == 0.5) return true;
        MobAreaIndex index = rules.dimensions.get(world.getRegistryKey());
        return index != null && index.contains(x, y, z);
    }

    public static boolean blocksEntry(ServerWorld world, double fromX, double fromY, double fromZ,
                                      double toX, double toY, double toZ) {
        MobAreaIndex index = current.dimensions.get(world.getRegistryKey());
        return index != null && index.blocksEntry(fromX, fromY, fromZ, toX, toY, toZ);
    }
}
