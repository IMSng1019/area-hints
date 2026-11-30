package areahint.platform;

import areahint.Areashint;
import areahint.neoforge.AreasHintNeoForge;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** NeoForge 的登记 ID 使用下划线，资源、网络以及世界数据继续沿用原命名空间。 */
public final class ModPlatform {
    private ModPlatform() { }

    private static String loaderId(String id) {
        return Areashint.MOD_ID.equals(id) ? AreasHintNeoForge.MOD_ID : id;
    }

    public static Path gameDir() {
        return FMLPaths.GAMEDIR.get();
    }

    public static boolean isModLoaded(String id) {
        return ModList.get().isLoaded(loaderId(id));
    }

    public static Optional<String> modVersion(String id) {
        return ModList.get().getModContainerById(loaderId(id))
                .map(container -> container.getModInfo().getVersion().toString());
    }

    public static Optional<Path> resourcePath(String id, String path) {
        return ModList.get().getModContainerById(loaderId(id))
                .map(container -> container.getModInfo().getOwningFile().getFile().findResource(path))
                .filter(Files::exists);
    }
}
