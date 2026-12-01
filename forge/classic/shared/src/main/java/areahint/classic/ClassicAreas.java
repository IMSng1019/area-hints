package areahint.classic;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** 五个旧 Forge 入口共用的世界文件和域名检测；每次开启服务端创建独立实例。 */
public final class ClassicAreas {
    private static final String[] PATHS = {"overworld", "the_nether", "the_end"};
    private static final String[] DEFAULT_NAMES = {"蛮荒大陆", "恶堕之域", "终末之地"};
    private static final Gson JSON = new GsonBuilder().serializeNulls().setPrettyPrinting().create();
    private final Path directory;
    private Map<String, Dimension> dimensions;
    private Map<String, Hint> fallbacks;
    private Map<String, JsonObject> dimensionInfo;

    public static final class Hint {
        static final Hint EMPTY = new Hint(null, null);
        public final String title;
        public final String subtitle;

        private Hint(String title, String subtitle) {
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    private ClassicAreas(Path directory) {
        this.directory = directory;
    }

    public static ClassicAreas open(File configDir, String worldName) throws IOException {
        // 沿用 WorldFolderManager 的中文世界名及 Windows 文件名清理规则。
        String name = worldName == null ? "" : worldName.replaceAll("[<>:\"|?*\\\\/\\p{Cntrl}]", "_")
                .trim().replaceAll("^[.\\s]+|[.\\s]+$", "");
        if (name.isEmpty()) name = "Unknown";
        if (name.length() > 50) name = name.substring(0, 50);
        Path game = configDir.toPath().toAbsolutePath().normalize().getParent();
        Path directory = game.resolve("areas-hint").resolve("localhost_" + name);
        Files.createDirectories(directory);
        JsonArray defaults = new JsonArray();
        for (int i = 0; i < PATHS.length; i++) {
            createDefault(directory.resolve(PATHS[i] + ".json"), "[]");
            JsonObject dimension = new JsonObject();
            dimension.addProperty("dimensionId", "minecraft:" + PATHS[i]);
            dimension.addProperty("displayName", DEFAULT_NAMES[i]);
            defaults.add(dimension);
        }
        createDefault(directory.resolve("dimensional_names.json"), JSON.toJson(defaults));
        ClassicAreas result = new ClassicAreas(directory);
        result.reload();
        return result;
    }

    public static String dimension(int id) {
        switch (id) {
            case 0: return "minecraft:overworld";
            case -1: return "minecraft:the_nether";
            case 1: return "minecraft:the_end";
            default: return "forge:dimension_" + id;
        }
    }

    private static void createDefault(Path path, String text) throws IOException {
        try {
            Files.write(path, text.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW);
        } catch (FileAlreadyExistsException ignored) {
            // 已有世界继续使用用户编辑过的文件。
        }
    }

    private static JsonArray read(Path path) throws IOException {
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader).getAsJsonArray();
        } catch (RuntimeException e) {
            throw new IOException(path.getFileName() + ": " + e.getMessage(), e);
        }
    }

    public synchronized void reload() throws IOException {
        Map<String, Dimension> loaded = new HashMap<>();
        for (String path : PATHS) {
            Path file = directory.resolve(path + ".json");
            loaded.put("minecraft:" + path, new Dimension(file, read(file)));
        }
        Map<String, Hint> names = new HashMap<>();
        Map<String, JsonObject> info = new HashMap<>();
        Path file = directory.resolve("dimensional_names.json");
        for (JsonElement element : read(file)) {
            try {
                JsonObject data = element.getAsJsonObject();
                String id = ClassicArea.string(data, "dimensionId");
                String name = ClassicArea.string(data, "displayName");
                if (id != null && name != null) {
                    names.put(id, new Hint(ClassicArea.colored(name, ClassicArea.string(data, "color")), null));
                    info.put(id, data);
                }
            } catch (RuntimeException e) {
                throw new IOException(file.getFileName() + ": " + e.getMessage(), e);
            }
        }
        // 只有所有文件都解析成功才切换，避免一次失败的 reload 清空其他维度。
        dimensions = loaded;
        fallbacks = names;
        dimensionInfo = info;
    }

    public synchronized Hint hint(String dimensionId, double x, double y, double z) {
        Dimension current = dimensions.get(dimensionId);
        Hint area = current == null ? null : current.hint(x, y, z);
        return area == null ? fallbacks.getOrDefault(dimensionId, Hint.EMPTY) : area;
    }

    public String title(String dimensionId, double x, double y, double z) {
        return hint(dimensionId, x, y, z).title;
    }

    public synchronized List<String> names(String dimensionId) {
        Dimension current = dimensions.get(dimensionId);
        return current == null ? Collections.<String>emptyList() : current.names;
    }

    public synchronized String snapshot(String dimensionId) {
        Dimension current = dimensions.get(dimensionId);
        return current == null ? "[]" : current.snapshot;
    }

    public synchronized String edit(String dimensionId, String request, String playerName, boolean operator) throws IOException {
        Dimension current = dimensions.get(dimensionId);
        if (current == null) throw new IOException("vizedit.error.dimension");
        JsonArray entries = read(current.file);
        ClassicChanges change = new ClassicChanges(entries, dimensionId, dimensionInfo.get(dimensionId), playerName, operator);
        try {
            String name = change.apply(new JsonParser().parse(request).getAsJsonObject());
            writeDimension(dimensionId, current.file, change.document());
            return name;
        } catch (RuntimeException failure) {
            throw new IOException("vizedit.error.invalid", failure);
        }
    }

    public synchronized String add(String dimensionId, String json) throws IOException {
        Dimension current = dimensions.get(dimensionId);
        if (current == null) throw new IOException("未知维度 " + dimensionId);
        // 以磁盘上的最新 JSON 为基础，避免覆盖手工新增的域名及未识别字段。
        JsonArray entries = read(current.file);
        Dimension onDisk = new Dimension(current.file, entries);
        JsonObject object;
        ClassicArea area;
        try {
            object = new JsonParser().parse(json).getAsJsonObject();
            area = new ClassicArea(object);
        } catch (RuntimeException e) {
            throw new IOException("域名 JSON 无效: " + e.getMessage(), e);
        }
        if (onDisk.byName.containsKey(area.name)) throw new IOException("域名已存在: " + area.name);
        ClassicArea parent = onDisk.byName.get(area.parent);
        if ((area.level == 1 && area.parent != null)
                || (area.level > 1 && (parent == null || parent.level != area.level - 1))) {
            throw new IOException("上级域名与等级不符: " + area.name);
        }
        object.add("second-vertices", area.bounds());
        entries.add(object);
        writeDimension(dimensionId, current.file, entries);
        return area.name;
    }

    private void writeDimension(String dimensionId, Path file, JsonArray entries) throws IOException {
        Dimension updated = new Dimension(file, entries);
        Path temp = Files.createTempFile(directory, "areahint-", ".tmp");
        try {
            Files.write(temp, JSON.toJson(entries).getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            dimensions.put(dimensionId, updated);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static final class Dimension {
        final Path file;
        final String snapshot;
        final List<ClassicArea> roots = new ArrayList<>();
        final Map<String, List<ClassicArea>> children = new HashMap<>();
        final Map<String, ClassicArea> byName = new HashMap<>();
        final List<String> names;

        Dimension(Path file, JsonArray entries) throws IOException {
            this.file = file;
            this.snapshot = entries.toString();
            LinkedHashSet<String> displayNames = new LinkedHashSet<>();
            for (JsonElement item : entries) {
                try {
                    ClassicArea area = new ClassicArea(item.getAsJsonObject());
                    byName.put(area.name, area);
                    displayNames.add(area.displayName);
                    if (area.level == 1) roots.add(area);
                    else children.computeIfAbsent(area.parent, key -> new ArrayList<>()).add(area);
                } catch (RuntimeException e) {
                    throw new IOException(file.getFileName() + ": " + e.getMessage(), e);
                }
            }
            names = Collections.unmodifiableList(new ArrayList<>(displayNames));
        }

        Hint hint(double x, double y, double z) {
            List<ClassicArea> candidates = roots;
            int level = 1;
            ClassicArea parent = null;
            String title = null;
            while (candidates != null) {
                double nearest = Double.POSITIVE_INFINITY;
                ClassicArea selected = null;
                for (ClassicArea area : candidates) {
                    if (area.level != level || !area.contains(x, y, z)) continue;
                    double distance = area.distanceSquared(x, z);
                    if (distance < nearest) {
                        nearest = distance;
                        selected = area;
                    }
                }
                if (selected == null) break;
                // 与默认 mixed 标题一致，二级显示父子路径，三级及以下显示自身。
                title = level == 2 ? parent.coloredName + "·" + selected.coloredName : selected.coloredName;
                parent = selected;
                candidates = children.get(selected.name);
                level++;
            }
            return parent == null ? null : new Hint(title, parent.subtitle);
        }
    }
}
