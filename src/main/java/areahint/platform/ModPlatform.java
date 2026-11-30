package areahint.platform;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;
import java.util.Optional;

/** 共享逻辑通过此入口读取当前加载器的安装信息与内置资源。 */
public final class ModPlatform {
    private ModPlatform() { }

    public static Path gameDir() {
        return FabricLoader.getInstance().getGameDir();
    }

    public static boolean isModLoaded(String id) {
        return FabricLoader.getInstance().isModLoaded(id);
    }

    public static Optional<String> modVersion(String id) {
        return FabricLoader.getInstance().getModContainer(id)
                .map(container -> container.getMetadata().getVersion().getFriendlyString());
    }

    public static Optional<Path> resourcePath(String id, String path) {
        return FabricLoader.getInstance().getModContainer(id).flatMap(container -> container.findPath(path));
    }
}
