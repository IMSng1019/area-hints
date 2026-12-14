package areahint.font;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;

/** 仅保存本机的一份标题字体，不把路径写进世界文件或传给服务器。 */
public final class TitleFontStore {
    private final Path file;
    private TitleFont current;

    public TitleFontStore(Path directory) {
        file = directory.resolve("title-font.ttf");
        if (Files.isRegularFile(file)) {
            try {
                current = decode(read(file));
            } catch (IOException | FontFormatException | RuntimeException ignored) {
                // 文件损坏或失去读取权限时继续使用原版字体。
            }
        }
    }

    private static byte[] read(Path path) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > 64L * 1024 * 1024) {
            throw new IOException("无效或过大的字体文件");
        }
        return Files.readAllBytes(path);
    }

    private static TitleFont decode(byte[] bytes) throws IOException, FontFormatException {
        // 由字体解析器验证文件，使用流避免长期占用源文件或锁住已保存的副本。
        return new TitleFont(Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(bytes)));
    }

    public TitleFont current() {
        return current;
    }

    public Draft edit() {
        return new Draft();
    }

    /** 拖入和重置只改变当前面板的草稿，取消时无需还原任何文件。 */
    public final class Draft {
        private TitleFont preview = current;
        private byte[] pending;

        public TitleFont preview() {
            return preview;
        }

        // 早期 Forge 和没有原生文件选择器的版本也可粘贴资源管理器复制的路径。
        public boolean paste(String value) {
            String path = value.trim();
            if (path.length() >= 2 && path.startsWith("\"") && path.endsWith("\"")) {
                path = path.substring(1, path.length() - 1);
            }
            try {
                return drop(java.util.Collections.singletonList(java.nio.file.Paths.get(path)));
            } catch (java.nio.file.InvalidPathException invalid) {
                return false;
            }
        }

        public boolean drop(List<Path> paths) {
            if (paths.size() != 1) return false;
            Path path = paths.get(0);
            if (path.getFileName() == null || !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ttf")) {
                return false;
            }
            try {
                byte[] bytes = read(path);
                preview = decode(bytes);
                pending = bytes;
                return true;
            } catch (IOException | FontFormatException | RuntimeException invalid) {
                return false;
            }
        }

        public void reset() {
            preview = null;
            pending = null;
        }

        public void save() throws IOException {
            if (preview == current) return;
            if (preview == null) {
                Files.deleteIfExists(file);
            } else {
                // 同目录写完再替换，写入失败时保留上一份字体。
                Files.createDirectories(file.getParent());
                Path temp = Files.createTempFile(file.getParent(), "title-font-", ".tmp");
                try {
                    Files.write(temp, pending);
                    try {
                        Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException unsupported) {
                        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                    }
                } finally {
                    Files.deleteIfExists(temp);
                }
            }
            current = preview;
            pending = null;
        }
    }
}
