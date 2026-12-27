package areahint.font;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleMedia;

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
    // 仅供图层使用的逻辑字体。保留名含冒号，永远不会与可导入的文件名重合。
    public static final List<String> SYSTEM_FACES = Collections.unmodifiableList(Arrays.asList(
            "system:sans", "system:sans_bold", "system:serif", "system:serif_bold", "system:italic"));
    private static final String[] SANS = {"Noto Sans CJK SC", "Source Han Sans SC", "Microsoft YaHei",
            "PingFang SC", "Noto Sans CJK TC", "Microsoft JhengHei", "SimHei", "Yu Gothic", "Malgun Gothic"};
    private static final String[] SERIF = {"Noto Serif CJK SC", "Source Han Serif SC", "Songti SC",
            "Noto Serif CJK TC", "SimSun", "Yu Mincho", "Batang"};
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

    // 部分运行时将两种逻辑字族的汉字都映射到宋体。仅检查预选字族，不扫描或导出系统字体文件。
    private TitleFont systemFont(String id) {
        boolean serif = id.startsWith("system:serif");
        int style = id.endsWith("_bold") ? Font.BOLD : id.endsWith("italic") ? Font.BOLD | Font.ITALIC : Font.PLAIN;
        Font logical = new Font(serif ? Font.SERIF : Font.SANS_SERIF, style, 1);
        for (String name : serif ? SERIF : SANS) {
            Font face = new Font(name, style, 1);
            if (!Font.DIALOG.equals(face.getFamily(Locale.ROOT)) && face.canDisplay('域'))
                return new TitleFont(logical, atlas, face);
        }
        return new TitleFont(logical, atlas, logical);
    }

    // 失败也缓存到下次刷新，避免每次测量和逐帧预览都重复打开损坏的字体。
    public TitleFont resolve(String id, TitleFont inherited) {
        if (id == null || id.isEmpty()) return inherited;
        if (loaded.containsKey(id)) return loaded.get(id);
        boolean system = SYSTEM_FACES.contains(id);
        if (!system && ("minecraft".equals(id) || !validId(id))) return null;
        TitleFont font = null;
        try {
            if (system) {
                // 复用本机字形图集，缺字依然交回游戏。分享包只记录字族与字重。
                font = systemFont(id);
            } else {
                Path path = library.resolve(id);
                if (Files.isDirectory(library, LinkOption.NOFOLLOW_LINKS) && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    font = new TitleFont(Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(read(path))), atlas);
                }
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
        return TitleMedia.archiveFont(directory, source.getFileName().toString(), read(source));
    }

    // 导入分享包先解码验证全部素材，只有整包可读后才把字体写进素材库。
    public static void verifyLayer(byte[] bytes) throws IOException {
        try {
            decode(bytes);
        } catch (FontFormatException invalid) {
            throw new IOException("无效的字体内容", invalid);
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

        public boolean changed() { return preview != current; }

        // 编辑器主动选择工程字体时，丢弃旧的待保存字节，不触碰磁盘上的公共字体。
        public void discard() {
            preview = current;
            pending = null;
            pendingName = null;
        }

        public void save() throws IOException { save(new ConfigData[0]); }

        public void save(ConfigData... settings) throws IOException {
            if (!changed()) return;
            if (preview == null) {
                Files.deleteIfExists(file);
            } else {
                // 同目录写完再替换，写入失败时保留上一份字体。
                Files.createDirectories(file.getParent());
                if (Files.isDirectory(file)) throw new IOException("公共字体路径不可用");
                Path temp = Files.createTempFile(file.getParent(), "title-font-", ".tmp");
                try {
                    Files.write(temp, pending);
                    TitleMedia.archiveFont(file.getParent(), pendingName, pending, settings);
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
