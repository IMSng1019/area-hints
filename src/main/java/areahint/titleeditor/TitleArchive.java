package areahint.titleeditor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** .areahints 容器独立于工程格式。包内只按内容摘要寻址，绝不将压缩条目名拼接到磁盘路径。 */
final class TitleArchive {
    private static final String PROJECT = "project.json", MANIFEST = "manifest.json";
    private static final int MIB = 1024 * 1024, MAX_TOTAL = 128 * MIB, MAX_FILES = 256;
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private TitleArchive() {}

    private static void require(boolean ok) throws IOException {
        if (!ok) throw new IOException("分享包格式、引用或容量无效");
    }

    private static String digest(byte[] data) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder result = new StringBuilder(64);
            for (byte b : hash) result.append(HEX[(b & 255) >>> 4]).append(HEX[b & 15]);
            return result.toString();
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    private static String member(String id, byte[] data) {
        return "media/" + digest(data) + TitleResources.extension(id);
    }

    private static JsonObject manifest(byte[] project, TitleDocument doc, JsonObject resources) {
        JsonObject result = new JsonObject();
        result.addProperty("version", 1);
        result.addProperty("projectSha256", digest(project));
        result.add("resources", resources);
        JsonArray events = new JsonArray();
        for (String id : TitleResources.events(doc)) events.add(new JsonPrimitive(id));
        result.add("events", events);
        return result;
    }

    static void write(Path target, TitleDocument doc, TitleMedia media, Set<String> excluded) throws IOException {
        require(target.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".areahints"));
        Path folder = target.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        require(Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS) && Files.notExists(target, LinkOption.NOFOLLOW_LINKS));
        byte[] project = doc.json().toString().getBytes(StandardCharsets.UTF_8);
        TitleDocument.read(parse(project));
        List<String> files = TitleResources.files(doc);
        require(files.size() <= MAX_FILES);
        // 同目录完成临时包，再无覆盖移动，写失败或同名均不破坏已有导出。
        Path staging = Files.createTempFile(folder, "share-", ".tmp");
        try {
            try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(staging)))) {
                put(zip, PROJECT, project);
                int total = project.length;
                Set<String> included = new HashSet<>();
                JsonObject resources = new JsonObject();
                for (String id : files) {
                    require(TitleMedia.validId(id));
                    byte[] data = excluded.contains(id) ? null : media.export(id);
                    // 空路径表示作者未分发或本地缺失。声明携带却缺件时，接收方拒收整个包。
                    String key = data == null ? "" : member(id, data);
                    resources.addProperty(id, key);
                    if (data != null && included.add(key)) {
                        total += data.length;
                        require(total <= MAX_TOTAL);
                        put(zip, key, data);
                    }
                }
                byte[] index = manifest(project, doc, resources).toString().getBytes(StandardCharsets.UTF_8);
                require(index.length <= MIB && total + index.length <= MAX_TOTAL);
                put(zip, MANIFEST, index);
            }
            Files.move(staging, target);
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    static TitleDocument read(Path file, TitleMedia media) throws IOException {
        return read(file, media, Collections.<String>emptySet());
    }

    static TitleDocument read(Path file, TitleMedia media, Set<String> reserved) throws IOException {
        try {
            require(file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".areahints"));
            Map<String, byte[]> entries = unpack(file);
            JsonObject index = parse(entries.remove(MANIFEST));
            require(index.has("version") && "1".equals(index.get("version").toString()));
            byte[] project = entries.remove(PROJECT);
            TitleDocument doc = TitleDocument.read(parse(project));
            JsonObject resources = index.getAsJsonObject("resources");
            List<String> files = TitleResources.files(doc);
            require(files.size() <= MAX_FILES && resources != null && resources.entrySet().size() == files.size());
            require(index.equals(manifest(project, doc, resources)));

            Map<String, String> names = new LinkedHashMap<>();
            Set<String> verified = new HashSet<>();
            for (String id : files) {
                require(TitleMedia.validId(id));
                JsonElement value = resources.get(id);
                require(value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString());
                String key = value.getAsString();
                names.put(id, key);
                if (key.isEmpty()) continue;
                require(entries.containsKey(key) && key.endsWith(TitleResources.extension(id)));
                if (verified.add(key)) {
                    byte[] bytes = entries.get(key);
                    require(key.equals(member(id, bytes)));
                    TitleMedia.verify(id, bytes);
                }
            }
            require(verified.size() == entries.size());
            install(doc, media, names, entries, reserved);
            return doc;
        } catch (RuntimeException invalid) {
            throw new IOException("无法读取分享包", invalid);
        }
    }

    // 全包通过校验才允许入库，每种内容仅写一次。缺件不得借用接收端无关的同名素材。
    private static void install(TitleDocument doc, TitleMedia media, Map<String, String> names,
                                Map<String, byte[]> entries, Set<String> reserved) throws IOException {
        Map<String, String> moved = new HashMap<>(), installed = new HashMap<>();
        // 生效工程中暂时遗失的文件名也受保护，尤其要防止大小写不敏感的平台自动串用素材。
        Set<String> protectedIds = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        protectedIds.addAll(reserved);
        for (Map.Entry<String, String> item : names.entrySet()) {
            String id = item.getKey(), key = item.getValue();
            if (key.isEmpty()) continue;
            if (!installed.containsKey(key)) installed.put(key, media.archive(id, entries.get(key), protectedIds));
            moved.put(id, installed.get(key));
        }
        Set<String> unavailable = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        unavailable.addAll(protectedIds);
        unavailable.addAll(names.keySet());
        for (Map.Entry<String, String> item : names.entrySet()) {
            if (!item.getValue().isEmpty()) continue;
            String id = item.getKey();
            if (!media.occupied(id) && !protectedIds.contains(id)) continue;
            String stem = TitleMedia.stem(id);
            String next;
            int n = 1;
            do {
                require(n <= 10000);
                next = stem + "-missing-" + n++ + TitleResources.extension(id);
            } while (media.occupied(next) || !unavailable.add(next));
            moved.put(id, next);
        }
        TitleResources.remap(doc, moved);
        media.clear();
    }

    private static int limit(String name) throws IOException {
        if (PROJECT.equals(name)) return 8 * MIB;
        if (MANIFEST.equals(name)) return MIB;
        require(name.matches("media/[0-9a-f]{64}\\.(png|wav|ttf)"));
        return TitleMedia.limit(name);
    }

    // 格式 1 使用无注释的单卷 ZIP32，先限制中央目录大小，防止打开时分配过大的索引。
    private static int entryCount(Path file) throws IOException {
        require(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS));
        try (SeekableByteChannel channel = Files.newByteChannel(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            long length = channel.size();
            require(length >= 22 && length <= MAX_TOTAL + 4 * MIB);
            ByteBuffer end = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN);
            channel.position(length - 22);
            while (end.hasRemaining()) require(channel.read(end) > 0);
            require(end.getInt(0) == 0x06054b50 && end.getInt(4) == 0 && end.getShort(20) == 0);
            int count = end.getShort(10), size = end.getInt(12), offset = end.getInt(16);
            require(count >= 2 && count <= MAX_FILES + 2 && count == end.getShort(8));
            require(size > 0 && size <= MIB && offset > 0 && offset + (long) size == length - 22);
            return count;
        }
    }

    // 交叉校验中央目录和实际流，既拒绝截尾/重复路径，也不能靠伪造长度绕过体积上限。
    private static Map<String, byte[]> unpack(Path file) throws IOException {
        int count = entryCount(file);
        Map<String, ZipEntry> directory = new HashMap<>();
        try (ZipFile zip = new ZipFile(file.toFile())) {
            require(zip.size() == count);
            Enumeration<? extends ZipEntry> rows = zip.entries();
            long total = 0;
            while (rows.hasMoreElements()) {
                ZipEntry row = rows.nextElement();
                String name = row.getName();
                require(directory.put(name, row) == null && row.getSize() > 0 && row.getSize() <= limit(name));
                total += row.getSize();
                require(total <= MAX_TOTAL);
            }
        }
        require(directory.containsKey(MANIFEST) && directory.containsKey(PROJECT));
        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)))) {
            ZipEntry item;
            while ((item = zip.getNextEntry()) != null) {
                ZipEntry expected = directory.remove(item.getName());
                require(expected != null && expected.getMethod() == item.getMethod());
                byte[] data = new byte[(int) expected.getSize()];
                int pos = 0;
                while (pos < data.length) {
                    int n = zip.read(data, pos, data.length - pos);
                    require(n > 0);
                    pos += n;
                }
                require(zip.read() == -1 && item.getCrc() == expected.getCrc()
                        && item.getCompressedSize() == expected.getCompressedSize());
                entries.put(item.getName(), data);
            }
        }
        require(directory.isEmpty());
        return entries;
    }

    // 使用旧版 Gson 也具备的流式接口，解析前限制字节数，解析中限制深度并拒绝重复键。
    static JsonObject parse(byte[] raw) throws IOException {
        require(raw != null && raw.length > 0 && raw.length <= 8 * MIB);
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString();
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            JsonElement value = json(reader, 0, new int[] {500000});
            require(value.isJsonObject() && reader.peek() == JsonToken.END_DOCUMENT);
            return value.getAsJsonObject();
        } catch (RuntimeException invalid) {
            throw new IOException("工程 JSON 无效", invalid);
        }
    }

    private static JsonElement json(JsonReader reader, int depth, int[] budget) throws IOException {
        require(depth <= 32 && --budget[0] >= 0);
        switch (reader.peek()) {
            case BEGIN_OBJECT:
                JsonObject object = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    require(name.length() <= 255 && !object.has(name));
                    object.add(name, json(reader, depth + 1, budget));
                }
                reader.endObject();
                return object;
            case BEGIN_ARRAY:
                JsonArray array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) array.add(json(reader, depth + 1, budget));
                reader.endArray();
                return array;
            case BOOLEAN:
                return new JsonPrimitive(reader.nextBoolean());
            case NUMBER:
                String number = reader.nextString();
                require(number.length() <= 64);
                return new JsonPrimitive(new BigDecimal(number));
            case STRING:
                String value = reader.nextString();
                require(value.length() <= 1024 && StandardCharsets.UTF_8.newEncoder().canEncode(value));
                return new JsonPrimitive(value);
            default:
                throw new IOException("工程字段无效");
        }
    }
}
