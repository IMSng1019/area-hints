package areahint.titleeditor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 文件名只由本机生成。工程清单从可读取的快照恢复，不依赖另一个必须同步提交的索引。 */
final class TitleLibrary {
    private static final int LIMIT = 8 * 1024 * 1024;
    private final Path directory, exports;
    private final TitleMedia media;
    final List<Entry> entries = new ArrayList<>();
    final Set<String> referenced = new HashSet<>();
    int unreadable;

    static final class Entry {
        final String id, name;
        final int styles, rules, tracks;
        Entry(String id, TitleDocument doc) {
            this.id = id;
            name = doc.name;
            styles = doc.project.styles.size();
            rules = doc.project.rules.size();
            int sum = 0;
            for (TitleProject.Style style : doc.project.styles) sum += style.audio.size();
            tracks = sum;
        }
    }

    static final class Saved {
        final String id;
        final TitleDocument doc;
        private final byte[] original;

        Saved(String id, byte[] data) throws IOException {
            this.id = id;
            original = data;
            doc = TitleDocument.read(TitleArchive.parse(data));
        }
    }

    TitleLibrary(Path config, TitleMedia media) {
        directory = config.resolve("title-projects");
        exports = config.resolve("title-exports");
        this.media = media;
    }

    private static void checkDirectory(Path folder, boolean create) throws IOException {
        if (create) Files.createDirectories(folder);
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) throw new IOException("工程目录不可用");
    }

    private static boolean validId(String id) {
        return id != null && id.matches("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");
    }

    private byte[] read(String id) throws IOException {
        if (!validId(id)) throw new IOException("未知工程");
        checkDirectory(directory, false);
        Path file = directory.resolve(id + ".json");
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("找不到工程");
        try (SeekableByteChannel in = Files.newByteChannel(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            long length = in.size();
            if (length <= 0 || length > LIMIT) throw new IOException("工程大小超出范围");
            ByteBuffer buffer = ByteBuffer.allocate((int) length);
            while (buffer.hasRemaining()) if (in.read(buffer) <= 0) throw new IOException("工程读取不完整");
            return buffer.array();
        }
    }

    Saved open(String id) throws IOException { return new Saved(id, read(id)); }

    void refresh() throws IOException {
        entries.clear();
        referenced.clear();
        unreadable = 0;
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) return;
        checkDirectory(directory, false);
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, "*.json")) {
            for (Path path : stream) {
                String file = path.getFileName().toString();
                String id = file.substring(0, file.length() - 5);
                try {
                    TitleDocument doc = open(id).doc;
                    entries.add(new Entry(id, doc));
                    referenced.addAll(TitleResources.files(doc));
                } catch (IOException invalid) {
                    // 未知版本或损坏的文件单独跳过，仍可另存其他工程。
                    unreadable++;
                }
            }
        }
        entries.sort(Comparator.comparing(row -> row.name, String.CASE_INSENSITIVE_ORDER));
    }

    boolean taken(String name, String except) {
        for (Entry entry : entries)
            if (!entry.id.equals(except) && name.equalsIgnoreCase(entry.name)) return true;
        return false;
    }

    String unique(String name) {
        if (!taken(name, null)) return name;
        String stem = name.substring(0, name.offsetByCodePoints(0, Math.min(34, name.codePointCount(0, name.length()))));
        for (int i = 2; ; i++) if (!taken(stem + " " + i, null)) return stem + " " + i;
    }

    Saved save(TitleDocument doc, Saved previous) throws IOException {
        String id = previous == null ? UUID.randomUUID().toString() : previous.id;
        byte[] data = doc.json().toString().getBytes(StandardCharsets.UTF_8);
        if (data.length > LIMIT) throw new IOException("工程超过 8 MiB");
        Saved saved = new Saved(id, data);
        checkDirectory(directory, true);
        // 多开客户端共用素材目录时，拒绝用旧快照覆盖另一窗口刚保存的修改。
        try (FileChannel channel = FileChannel.open(directory.resolve(".lock"), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS); FileLock lock = channel.tryLock()) {
            if (lock == null) throw new IOException("工程目录正忙");
            refresh();
            if (taken(doc.name, id)) throw new IOException("工程同名");
            if (previous != null && !Arrays.equals(previous.original, read(id))) throw new IOException("工程已更改");
            Path file = directory.resolve(id + ".json");
            Path temporary = Files.createTempFile(directory, "write-", ".tmp");
            try {
                Files.write(temporary, data);
                // 不支持原子替换时保留旧工程，允许用户另存为新工程。
                if (previous == null) Files.move(temporary, file);
                else Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
            entries.removeIf(entry -> entry.id.equals(id));
            entries.add(new Entry(id, doc));
            referenced.addAll(TitleResources.files(doc));
            entries.sort(Comparator.comparing(row -> row.name, String.CASE_INSENSITIVE_ORDER));
            return saved;
        }
    }

    Path export(TitleDocument doc, Set<String> excluded) throws IOException {
        if (!TitleDocument.validName(doc.name)) throw new IOException("无效工程名");
        checkDirectory(exports, true);
        Path target = exports.resolve(doc.name + ".areahints");
        for (int i = 2; Files.exists(target, LinkOption.NOFOLLOW_LINKS); i++)
            target = exports.resolve(doc.name + "-" + i + ".areahints");
        TitleArchive.write(target, doc, media, excluded);
        return target;
    }
}
