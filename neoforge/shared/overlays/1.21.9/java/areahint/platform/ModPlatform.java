package areahint.platform;

import areahint.Areashint;
import areahint.neoforge.AreasHintNeoForge;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.nio.file.Path;
import java.util.Optional;

/** NeoForge 的登记 ID 使用下划线，资源、网络以及世界数据继续沿用原命名空间。 */
public final class ModPlatform {
    // 打包模组通过 ZIP 文件系统枚举目录，路径与模组类加载器具有相同的生命周期。
    private static final Map<Path, FileSystem> ARCHIVES = new HashMap<>();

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
                .flatMap(container -> container.getModInfo().getOwningFile().getFile().getContents().getContentRoots().stream()
                        .map(root -> resolveResource(root, path))
                        .flatMap(Optional::stream)
                        .findFirst());
    }

    private static synchronized Optional<Path> resolveResource(Path root, String resource) {
        try {
            Path directory = root;
            if (Files.isRegularFile(root)) {
                FileSystem archive = ARCHIVES.get(root);
                if (archive == null) {
                    archive = FileSystems.newFileSystem(root);
                    ARCHIVES.put(root, archive);
                }
                directory = archive.getPath("/");
            }
            return Optional.of(directory.resolve(resource)).filter(Files::exists);
        } catch (IOException e) {
            Areashint.LOGGER.warn("无法读取模组资源 {}", root, e);
            return Optional.empty();
        }
    }
}
