package areahint.font;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** 公共字体保留旧文件名，独立图层只引用本机字体目录内的文件名。 */
public final class TitleFontStore {
    private static final Pattern DEVICE = Pattern.compile("con|prn|aux|nul|conin\\$|conout\\$|com[0-9¹²³]|lpt[0-9¹²³]");
    private final Path file, library;
    private final Map<String, TitleFont> loaded = new HashMap<>();
    private TitleFont.Atlas atlas = new TitleFont.Atlas(TitleFont.PAGES);
    private TitleFont current;

    public TitleFontStore(Path directory) {
        file = directory.resolve("title-font.ttf");
        library = directory.resolve("title-fonts");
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

    // 拒绝相对路径、驱动器、备用数据流和控制符；继承与原版是两种保留值。
    public static boolean validId(String id) {
        if (id == null) return false;
        if (id.isEmpty() || "minecraft".equals(id)) return true;
        return safeFilename(id) && id.toLowerCase(Locale.ROOT).endsWith(".ttf");
    }

    // 所有素材沿用同一套跨平台文件名限制，禁止用双向控制字符伪装文件扩展名。
    public static boolean safeFilename(String id) {
        if (id == null || id.length() <= 4 || id.length() > 255 || id.startsWith(".") || !id.trim().equals(id)) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (Character.isISOControl(c) || "/\\:*?\"<>|".indexOf(c) >= 0
                    || c >= '\u202a' && c <= '\u202e' || c >= '\u2066' && c <= '\u2069') return false;
        }
        int separator = id.indexOf('.');
        if (separator < 1) return false;
        String stem = id.substring(0, separator).trim().toLowerCase(Locale.ROOT);
        return !stem.isEmpty() && !DEVICE.matcher(stem).matches();
    }

    public void releaseLayers() {
        loaded.clear();
        atlas = new TitleFont.Atlas(TitleFont.PAGES);
    }

    // 断线和资源重载还需释放常驻公共字体的位图，下次显示时按需重建。
    public void releasePages() {
        releaseLayers();
        if (current != null) current.releasePages();
    }

    // 只在打开编辑器时刷新目录，允许用户在本机直接补齐或替换缺失的素材。
    public List<String> names() {
        releaseLayers();
        List<String> names = new ArrayList<>();
        if (!Files.isDirectory(library, LinkOption.NOFOLLOW_LINKS)) return names;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(library)) {
            for (Path path : files) {
                String id = path.getFileName().toString();
                if (validId(id) && !"minecraft".equals(id) && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    names.add(id);
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // 没有列目录的权限时仍允许使用公共字体与原版字体。
        }
        Collections.sort(names);
        return names;
    }

    // 失败也缓存到下次刷新，避免每次测量和逐帧预览都重复打开损坏的字体。
    public TitleFont resolve(String id, TitleFont inherited) {
        if (id == null || id.isEmpty()) return inherited;
        if (loaded.containsKey(id)) return loaded.get(id);
        if ("minecraft".equals(id) || !validId(id)) return null;
        TitleFont font = null;
        try {
            Path path = library.resolve(id);
            if (Files.isDirectory(library, LinkOption.NOFOLLOW_LINKS) && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                font = new TitleFont(Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(read(path))), atlas);
            }
        } catch (IOException | FontFormatException | RuntimeException ignored) {
            // 工程保留原引用，文件不可用时由游戏字体绘制。
        }
        loaded.put(id, font);
        return font;
    }

    // 素材库只存档图层字体，沿用公共字体的校验和重名规则，不更改当前公共字体。
    public static String addLayer(Path directory, Path source) throws IOException {
        if (source.getFileName() == null || !validId(source.getFileName().toString())
                || "minecraft".equals(source.getFileName().toString()) || !Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("无效的字体文件");
        }
        byte[] bytes = read(source);
        verifyLayer(bytes);
        return archive(directory.resolve("title-fonts"), source.getFileName().toString(), bytes);
    }

    // 导入分享包先解码验证全部素材，只有整包可读后才把字体写进素材库。
    public static void verifyLayer(byte[] bytes) throws IOException {
        try {
            decode(bytes);
        } catch (FontFormatException invalid) {
            throw new IOException("无效的字体内容", invalid);
        }
    }

    // 同名但内容不同的字体自动编号，换公共字体时不会悄悄替换旧图层。
    private static String archive(Path library, String name, byte[] bytes) throws IOException {
        Files.createDirectories(library);
        if (!Files.isDirectory(library, LinkOption.NOFOLLOW_LINKS)) throw new IOException("字体目录不可用");
        String stem = validId(name) && name.length() <= 220 ? name.substring(0, name.length() - 4) : "font";
        for (int i = 1; ; i++) {
            String id = i == 1 && validId(name) ? name : stem + (i == 1 ? "" : "-" + i) + ".ttf";
            Path dest = library.resolve(id);
            if (Files.exists(dest, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.isRegularFile(dest, LinkOption.NOFOLLOW_LINKS) && Files.size(dest) == bytes.length
                        && Arrays.equals(bytes, read(dest))) return id;
                continue;
            }
            Path temp = Files.createTempFile(library, "font-", ".tmp");
            try {
                Files.write(temp, bytes);
                Files.move(temp, dest);
            } finally {
                Files.deleteIfExists(temp);
            }
            return id;
        }
    }

    public Draft edit() {
        return new Draft();
    }

    /** 拖入和重置只改变当前面板的草稿，取消时无需还原任何文件。 */
    public final class Draft {
        private TitleFont preview = current;
        private byte[] pending;
        private String pendingName;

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
                pendingName = path.getFileName().toString();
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
                if (Files.isDirectory(file)) throw new IOException("公共字体路径不可用");
                Path temp = Files.createTempFile(file.getParent(), "title-font-", ".tmp");
                try {
                    Files.write(temp, pending);
                    archive(library, pendingName, pending);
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
            releaseLayers();
        }
    }
}
