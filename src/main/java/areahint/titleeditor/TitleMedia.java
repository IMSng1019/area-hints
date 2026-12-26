package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.font.TitleFontStore;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** 本机素材目录。工程只保存文件名或游戏事件 ID，不记录源文件路径，不改写原件。 */
public final class TitleMedia {
    private static final int FILE_LIMIT = 16 * 1024 * 1024;
    private static final int CACHE_LIMIT = 64 * 1024 * 1024;
    private final Path config, directory;
    private final Function<String, byte[]> gameOgg;
    private final Map<String, TitleSamplesPcm> loaded = new LinkedHashMap<>(32, .75f, true);
    private final Map<String, TitleSamplesPcm.Waveform> waves = new LinkedHashMap<>(32, .75f, true);
    private int bytes;
    private final Map<String, BufferedImage> images = new LinkedHashMap<>(32, .75f, true);
    private final Map<TitleArtwork, FrameSlot[]> slots = new java.util.WeakHashMap<>();
    private final Map<FrameSlot, BufferedImage> composites = new LinkedHashMap<>(16, .75f, true);
    private long imagePixels, framePixels;

    public TitleMedia(Path configDir, Function<String, byte[]> gameOgg) {
        config = configDir;
        directory = config.resolve("title-media");
        this.gameOgg = gameOgg;
    }

    Path assetIndex() { return config.resolve("title-collections.json"); }
    Path exports() { return config.resolve("title-exports"); }

    // 文件名禁止分隔符、备用数据流、设备名和控制字符，资源 ID 与本地文件使用不同的命名空间。
    public static boolean validId(String id) {
        if (!TitleFontStore.safeFilename(id)) return false;
        String suffix = id.substring(id.length() - 4).toLowerCase(Locale.ROOT);
        return ".wav".equals(suffix) || ".ttf".equals(suffix) || ".png".equals(suffix);
    }

    public static boolean validAudio(String id) {
        return validId(id) && id.toLowerCase(Locale.ROOT).endsWith(".wav");
    }

    static boolean validImage(String id) {
        return validId(id) && id.toLowerCase(Locale.ROOT).endsWith(".png");
    }

    public String name(String id) { return id; }

    private static void list(Path path, List<String> ids, boolean fonts) {
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) return;
        try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
            for (Path file : children) {
                String id = file.getFileName().toString();
                if (validId(id) && id.toLowerCase(Locale.ROOT).endsWith(".ttf") == fonts
                        && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) ids.add(id);
            }
        } catch (IOException | RuntimeException ignored) {
            // 只读或缺失目录不会影响其他素材与游戏事件。
        }
    }

    public List<String> files() {
        List<String> ids = new ArrayList<>();
        list(directory, ids, false);
        list(config.resolve("title-fonts"), ids, true);
        Collections.sort(ids);
        return ids;
    }

    static int limit(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".ttf") ? 64 * 1024 * 1024 : FILE_LIMIT;
    }

    private static byte[] read(Path path) throws IOException {
        return readLocal(path, limit(path.getFileName().toString()));
    }

    static byte[] readLocal(Path path, int limit) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("无效的素材文件");
        try (SeekableByteChannel file = Files.newByteChannel(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            long size = file.size();
            if (size <= 0 || size > limit) throw new IOException("素材为空或过大");
            ByteBuffer data = ByteBuffer.allocate((int) size);
            while (data.hasRemaining()) if (file.read(data) <= 0) throw new IOException("素材文件已更改");
            if (file.size() != size) throw new IOException("素材文件已更改");
            return data.array();
        }
    }

    private static BufferedImage verifyImage(byte[] data) throws IOException {
        // 部分读图器解出最后一行后即返回，先独立检查各块长度、校验值和结束位置。
        ByteBuffer chunks = ByteBuffer.wrap(data);
        if (data.length < 20 || chunks.getLong() != 0x89504e470d0a1a0aL) throw new IOException("PNG 文件头无效");
        CRC32 crc = new CRC32();
        while (true) {
            if (chunks.remaining() < 12) throw new IOException("PNG 截断");
            int length = chunks.getInt();
            if (length < 0 || length > chunks.remaining() - 8) throw new IOException("PNG 块长度无效");
            crc.reset();
            crc.update(data, chunks.position(), length + 4);
            int kind = chunks.getInt();
            chunks.position(chunks.position() + length);
            if (chunks.getInt() != (int) crc.getValue()) throw new IOException("PNG 校验失败");
            if (kind == 0x49454e44) {
                if (length != 0 || chunks.hasRemaining()) throw new IOException("PNG 末尾无效");
                break;
            }
        }
        ImageReader png = ImageIO.getImageReadersByFormatName("png").next();
        try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            png.setInput(input, true, true);
            int w = png.getWidth(0), h = png.getHeight(0);
            if (w < 1 || h < 1 || w > 4096 || h > 4096) throw new IOException("PNG 尺寸越界");
            return png.read(0);
        } finally {
            png.dispose();
        }
    }

    // 截图只解码到当前面板，只有玩家确认使用的局部才会另存到素材库。
    static BufferedImage reference(Path file) throws IOException {
        if (!validImage(file.getFileName().toString())) throw new IOException("需要 PNG 截图");
        return verifyImage(read(file));
    }

    String store(BufferedImage image) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
            if (!ImageIO.write(image, "png", out)) throw new IOException("缺少 PNG 编码器");
        }
        String name = "paint-" + java.util.UUID.randomUUID() + ".png";
        byte[] data = bytes.toByteArray();
        verify(name, data);
        return archive(name, data, Collections.<String>emptySet());
    }

    private static long pixels(BufferedImage image) {
        return image == null ? 0 : (long) image.getWidth() * image.getHeight();
    }

    // 原图和合成帧分别限制驻留像素数，缺件同样缓存，资源重载后才重新读盘。
    BufferedImage image(String id) {
        if (!validImage(id)) return null;
        if (images.containsKey(id)) return images.get(id);
        BufferedImage image = null;
        try {
            image = verifyImage(read(folder(id).resolve(id)));
        } catch (IOException | RuntimeException unavailable) {
            // 缺件不影响其他图层，素材核对页可以重新链接。
        }
        images.put(id, image);
        imagePixels += pixels(image);
        Iterator<BufferedImage> iter = images.values().iterator();
        while (images.size() > 256 || imagePixels > CACHE_LIMIT / 4) {
            imagePixels -= pixels(iter.next());
            iter.remove();
        }
        return image;
    }

    private boolean missingImage(String id) { return !id.isEmpty() && image(id) == null; }

    // 缓存键不反向持有原稿和历史。只有常驻层的帧共享合成结果，有单帧图层时再独立缓存。
    private static final class FrameSlot {
        Boolean missing;
    }

    private static FrameSlot[] slots(TitleArtwork art) {
        FrameSlot[] result = new FrameSlot[art.frames];
        Arrays.fill(result, new FrameSlot());
        for (TitleArtwork.Plane plane : art.layers) {
            if (!plane.hidden && plane.frame >= 0) result[plane.frame] = new FrameSlot();
        }
        return result;
    }

    boolean missing(TitleArtwork art, int index) {
        FrameSlot slot = slots.computeIfAbsent(art, TitleMedia::slots)[index];
        if (slot.missing == null) {
            slot.missing = false;
            for (TitleArtwork.Plane p : art.layers) {
                if (p.hidden || p.frame >= 0 && p.frame != index) continue;
                if (missingImage(p.source) || missingImage(p.ink) || missingImage(p.mask)) {
                    slot.missing = true;
                    break;
                }
            }
        }
        return slot.missing;
    }

    BufferedImage frame(TitleArtwork art, int index) {
        FrameSlot slot = slots.computeIfAbsent(art, TitleMedia::slots)[index];
        BufferedImage image = composites.get(slot);
        if (image != null) return image;
        image = TitlePaintPanel.composite(art, this, index);
        composites.put(slot, image);
        framePixels += pixels(image);
        // 只淘汰最久未用的帧，保持原有 64 MiB 像素上限和最多 256 份满帧原稿的条目预算。
        Iterator<BufferedImage> iter = composites.values().iterator();
        while (composites.size() > 256 * TitleArtwork.MAX_FRAMES || framePixels > CACHE_LIMIT / 4) {
            framePixels -= pixels(iter.next());
            iter.remove();
        }
        return image;
    }

    public String add(Path file) throws IOException {
        return add(file, Collections.<String>emptySet());
    }

    // 设置页拖入的旧公共字体也会收入素材库，须避开生效配置、设置草稿和已保存工程的缺件。
    public static String archiveFont(Path config, String name, byte[] data, ConfigData... settings) throws IOException {
        TitleMedia media = new TitleMedia(config, null);
        TitleLibrary library = new TitleLibrary(config, media);
        library.refresh();
        Set<String> reserved = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        reserved.addAll(library.referenced);
        for (ConfigData source : settings) {
            reserved.add(source.getTitleFontId());
            TitleProject project = source.getTitleProject();
            if (project != null) project.eachLayer(layer -> reserved.add(layer.format.font));
        }
        if (!validId(name) || !name.toLowerCase(Locale.ROOT).endsWith(".ttf")) name = "font.ttf";
        verify(name, data);
        return media.archive(name, data, reserved);
    }

    String add(Path file, Set<String> reserved) throws IOException {
        if (file == null || file.getFileName() == null) throw new IOException("无效的素材路径");
        String name = file.getFileName().toString();
        if (!validId(name)) throw new IOException("仅支持 .wav、.png、.ttf 文件");
        byte[] data = read(file);
        TitleSamplesPcm audio = verify(name, data);
        String id = archive(name, data, reserved);
        if (audio != null) cache(id, audio);
        return id;
    }

    // 仅在保存或分享时给旧版公共字体创建稳定引用，不触碰原文件。
    public String snapshotFont() throws IOException {
        return snapshotFont(Collections.<String>emptySet());
    }

    String snapshotFont(Set<String> reserved) throws IOException {
        Path font = config.resolve("title-font.ttf");
        return Files.notExists(font, LinkOption.NOFOLLOW_LINKS) ? "minecraft" : add(font, reserved);
    }

    static TitleSamplesPcm verify(String id, byte[] data) throws IOException {
        if (!validId(id) || data.length == 0 || data.length > limit(id)) throw new IOException("素材无效");
        try {
            if (validAudio(id)) return TitleSamplesPcm.wave(data);
            if (id.toLowerCase(Locale.ROOT).endsWith(".ttf")) TitleFontStore.verifyLayer(data);
            else verifyImage(data);
            return null;
        } catch (RuntimeException invalid) {
            throw new IOException("无法导入素材", invalid);
        }
    }

    private Path folder(String id) throws IOException {
        if (!validId(id)) throw new IOException("素材名无效");
        Path folder = id.toLowerCase(Locale.ROOT).endsWith(".ttf") ? config.resolve("title-fonts") : directory;
        if (!Files.notExists(folder, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("素材目录不可用");
        return folder;
    }

    boolean occupied(String id) throws IOException {
        return !Files.notExists(folder(id).resolve(id), LinkOption.NOFOLLOW_LINKS);
    }

    byte[] export(String id) throws IOException {
        Path file = folder(id).resolve(id);
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return null;
        byte[] data = read(file);
        verify(id, data);
        return data;
    }

    public boolean available(String id) {
        try {
            return export(id) != null;
        } catch (IOException | RuntimeException invalid) {
            return false;
        }
    }

    // 为编号后缀预留空间，不在表情字符的代理对中间截断。
    static String stem(String name) {
        return name.substring(0, name.offsetByCodePoints(0, Math.min(70, name.codePointCount(0, name.length() - 4))));
    }

    // 不覆盖任何已有引用。调用方先校验完整内容，再按文件种类提交。
    String archive(String name, byte[] data, Set<String> reserved) throws IOException {
        Path directory = folder(name);
        Files.createDirectories(directory);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw new IOException("素材目录不可用");
        String suffix = name.substring(name.length() - 4);
        if (".ttf".equalsIgnoreCase(suffix)) suffix = ".ttf";
        // 一次导入只比较同格式、同长度文件。改名后重新拖入可复用已有引用。
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
            for (Path candidate : files) {
                String id = candidate.getFileName().toString();
                if (validId(id) && id.substring(id.length() - 4).equalsIgnoreCase(suffix)
                        && Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)
                        && Files.size(candidate) == data.length && Arrays.equals(data, read(candidate))) return id;
            }
        }
        String stem = stem(name);
        String id = name;
        for (int n = 2; reserved.contains(id) || Files.exists(directory.resolve(id), LinkOption.NOFOLLOW_LINKS); n++)
            id = stem + "-" + n + suffix;
        Path staging = Files.createTempFile(directory, "media-", ".tmp");
        try {
            Files.write(staging, data);
            Files.move(staging, directory.resolve(id));
        } finally {
            Files.deleteIfExists(staging);
        }
        return id;
    }

    public long duration(String id) {
        TitleSamplesPcm.Waveform data = waveform(id);
        return data == null ? 0 : data.duration();
    }

    public float peak(String id, long from, long to) {
        TitleSamplesPcm.Waveform data = waveform(id);
        return data == null ? 0 : data.peak(from, to);
    }

    private TitleSamplesPcm.Waveform waveform(String id) {
        if (waves.containsKey(id)) return waves.get(id);
        TitleSamplesPcm data = samples(id);
        return data == null ? null : data.waveform;
    }

    // 采样被淘汰后波形仍保留实际解码大小，预算预检不能触发文件读取。
    int knownBytes(String id) {
        TitleSamplesPcm.Waveform wave = waves.get(id);
        return wave == null ? 0 : wave.decodedBytes;
    }

    // 客户端线程只在首次引用或重载后解码，失败同样缓存，播放线程仅接收不可变的采样。
    TitleSamplesPcm samples(String id) {
        if (id == null) return null;
        if (loaded.containsKey(id)) return loaded.get(id);
        TitleSamplesPcm data = null;
        try {
            if (validAudio(id) && Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                data = TitleSamplesPcm.wave(read(directory.resolve(id)));
            } else if (id.indexOf(':') > 0 && gameOgg != null && TitleSound.validEvent(id)) {
                byte[] ogg = gameOgg.apply(id);
                if (ogg != null && ogg.length <= FILE_LIMIT) data = TitleSamplesPcm.game(ogg);
            }
        } catch (IOException | ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // 老平台解码器不可用或本地素材损坏，由上层提示缺失或选择可用的游戏试听路径。
        }
        cache(id, data);
        return data;
    }

    private void cache(String id, TitleSamplesPcm data) {
        waves.put(id, data == null ? null : data.waveform);
        if (waves.size() > 256) waves.remove(waves.keySet().iterator().next());
        TitleSamplesPcm previous = loaded.put(id, data);
        if (previous != null) bytes -= previous.bytes();
        if (data != null) bytes += data.bytes();
        Iterator<TitleSamplesPcm> entries = loaded.values().iterator();
        while (loaded.size() > 256 || bytes > CACHE_LIMIT) {
            TitleSamplesPcm old = entries.next();
            if (old != null) bytes -= old.bytes();
            entries.remove();
        }
    }

    public void clear() {
        images.clear();
        slots.clear();
        composites.clear();
        imagePixels = framePixels = 0;
        loaded.clear();
        waves.clear();
        bytes = 0;
    }
}
