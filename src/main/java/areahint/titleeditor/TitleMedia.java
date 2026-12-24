package areahint.titleeditor;

import areahint.font.TitleFontStore;
import java.io.ByteArrayInputStream;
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
import java.util.function.Function;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** 本机素材目录。工程只保存文件名或游戏事件 ID，不记录源文件路径，不改写原件。 */
public final class TitleMedia {
    private static final int FILE_LIMIT = 16 * 1024 * 1024;
    private static final int CACHE_LIMIT = 64 * 1024 * 1024;
    private final Path config, directory;
    private final Function<String, byte[]> gameOgg;
    private final Map<String, TitleSamplesPcm> loaded = new LinkedHashMap<>(32, .75f, true);
    private final Map<String, TitleSamplesPcm.Waveform> waves = new LinkedHashMap<>(32, .75f, true);
    private int bytes;

    public TitleMedia(Path configDir, Function<String, byte[]> gameOgg) {
        config = configDir;
        directory = config.resolve("title-media");
        this.gameOgg = gameOgg;
    }

    // 文件名禁止分隔符、备用数据流、设备名和控制字符，资源 ID 与本地文件使用不同的命名空间。
    public static boolean validId(String id) {
        if (id == null || id.length() <= 4 || id.length() > 255 || id.startsWith(".") || !id.trim().equals(id)) return false;
        String suffix = id.substring(id.length() - 4).toLowerCase(Locale.ROOT);
        if (!".wav".equals(suffix) && !".ttf".equals(suffix) && !".png".equals(suffix)) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (Character.isISOControl(c) || "/\\:*?\"<>|".indexOf(c) >= 0) return false;
        }
        String stem = id.substring(0, id.indexOf('.')).trim().toLowerCase(Locale.ROOT);
        return !stem.isEmpty() && !stem.matches("con|prn|aux|nul|com[0-9¹²³]|lpt[0-9¹²³]");
    }

    public static boolean validAudio(String id) {
        return validId(id) && id.toLowerCase(Locale.ROOT).endsWith(".wav");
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

    private static byte[] read(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("无效的素材文件");
        try (SeekableByteChannel file = Files.newByteChannel(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            long size = file.size();
            if (size <= 0 || size > FILE_LIMIT) throw new IOException("素材为空或超过 16 MiB");
            ByteBuffer data = ByteBuffer.allocate((int) size);
            while (data.hasRemaining()) if (file.read(data) <= 0) throw new IOException("素材文件已更改");
            return data.array();
        }
    }

    private static void verifyImage(byte[] data) throws IOException {
        ImageReader png = ImageIO.getImageReadersByFormatName("png").next();
        try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            png.setInput(input, true, true);
            int w = png.getWidth(0), h = png.getHeight(0);
            if (w < 1 || h < 1 || w > 4096 || h > 4096) throw new IOException("PNG 尺寸越界");
            png.read(0).flush();
        } finally {
            png.dispose();
        }
    }

    public String add(Path file) throws IOException {
        if (file == null || file.getFileName() == null) throw new IOException("无效的素材路径");
        String name = file.getFileName().toString();
        if (!validId(name)) throw new IOException("仅支持 .wav、.png、.ttf 文件");
        try {
            if (name.toLowerCase(Locale.ROOT).endsWith(".ttf")) return TitleFontStore.addLayer(config, file);
            byte[] data = read(file);
            TitleSamplesPcm audio = validAudio(name) ? TitleSamplesPcm.wave(data) : null;
            if (audio == null) verifyImage(data);
            Files.createDirectories(directory);
            if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw new IOException("素材目录不可用");
            String id = archive(name, data);
            if (audio != null) cache(id, audio);
            return id;
        } catch (RuntimeException invalid) {
            throw new IOException("无法导入素材", invalid);
        }
    }

    private String archive(String name, byte[] data) throws IOException {
        String suffix = name.substring(name.length() - 4);
        // 一次导入只比较同格式、同长度文件。改名后重新拖入可复用已有引用。
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
            for (Path candidate : files) {
                String id = candidate.getFileName().toString();
                if (validId(id) && id.substring(id.length() - 4).equalsIgnoreCase(suffix)
                        && Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)
                        && Files.size(candidate) == data.length && Arrays.equals(data, read(candidate))) return id;
            }
        }
        String stem = name.substring(0, Math.min(220, name.length() - 4));
        String id = name;
        for (int n = 2; Files.exists(directory.resolve(id), LinkOption.NOFOLLOW_LINKS); n++) id = stem + "-" + n + suffix;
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
        loaded.clear();
        waves.clear();
        bytes = 0;
    }
}
