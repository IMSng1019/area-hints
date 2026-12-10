package areahint.world;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;
import java.util.UUID;

/** 按服务器地址、端口及玩家账号隔离个人域名，旧版 Forge 也使用同一目录规则。 */
public final class PersonalWorldFolder {
    private PersonalWorldFolder() { }

    public static Path resolve(Path root, String address, UUID player) {
        if (address == null || address.trim().isEmpty()) throw new IllegalArgumentException("缺少服务器地址");
        String endpoint = address.trim().toLowerCase(Locale.ROOT);
        int firstColon = endpoint.indexOf(':');
        if (!endpoint.startsWith("[") && firstColon >= 0 && firstColon != endpoint.lastIndexOf(':')) {
            endpoint = "[" + endpoint + "]";
        }
        if (endpoint.endsWith(":25565")) endpoint = endpoint.substring(0, endpoint.length() - 6);
        UUID server = UUID.nameUUIDFromBytes(endpoint.getBytes(StandardCharsets.UTF_8));
        return root.resolve("personal").resolve(server.toString()).resolve(player.toString());
    }

    public static void initialize(Path folder, Path legacyFolder) throws IOException {
        if (Files.isDirectory(folder)) return;
        Files.createDirectories(folder.getParent());
        if (legacyFolder == null || !Files.isDirectory(legacyFolder, LinkOption.NOFOLLOW_LINKS)
                || Files.exists(legacyFolder.resolve("server-config.json"))) {
            Files.createDirectories(folder);
            return;
        }

        // 先复制旧临时目录中的域名和描述，再发布个人目录，重连或并发启动不会覆盖已有修改。
        Path staging = Files.createTempDirectory(folder.getParent(), ".import-");
        try {
            for (String name : new String[]{"overworld.json", "the_nether.json", "the_end.json", "dimensional_names.json"}) {
                Path source = legacyFolder.resolve(name);
                if (Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) Files.copy(source, staging.resolve(name));
            }
            copyDescriptions(legacyFolder.resolve("database"), staging.resolve("database"));
            try {
                Files.move(staging, folder);
            } catch (FileAlreadyExistsException concurrent) {
                if (!Files.isDirectory(folder)) throw concurrent;
            }
        } finally {
            if (Files.exists(staging)) Files.walkFileTree(staging, new SimpleFileVisitor<Path>() {
                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult postVisitDirectory(Path dir, IOException failure) throws IOException {
                    if (failure != null) throw failure;
                    Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        }
    }

    private static void copyDescriptions(Path source, Path target) throws IOException {
        if (!Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) return;
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(source)) {
            for (Path entry : entries) {
                Path destination = target.resolve(entry.getFileName());
                if (Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
                    copyDescriptions(entry, destination);
                } else if (entry.getFileName().toString().endsWith(".json") && Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) {
                    Files.createDirectories(target);
                    Files.copy(entry, destination);
                }
            }
        }
    }
}
