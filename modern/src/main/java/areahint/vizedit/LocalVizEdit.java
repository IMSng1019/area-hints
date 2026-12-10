package areahint.vizedit;

import areahint.approval.JsonDocumentTransaction;
import areahint.data.AreaData;
import areahint.easyadd.EasyAddSubmission;
import areahint.file.JsonHelper;
import areahint.network.Packets;
import areahint.vizedit.geometry.VizEditGeometry;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 个人域名会话固定到打开时的服务器目录与维度，所有读写只使用该目录。
public final class LocalVizEdit {
    private final Path folder;
    private final Path areaFile;
    private final Path descriptionFolder;
    private final String dimension;
    private final String dimensionalName;
    private final JsonArray baseline;
    private final JsonObject descriptions;

    private LocalVizEdit(Path folder, String dimension, String dimensionalName, String type) throws IOException {
        this.folder = folder;
        this.dimension = dimension;
        this.dimensionalName = dimensionalName;
        areaFile = folder.resolve(Packets.getFileNameForDimension(type));
        descriptionFolder = folder.resolve("database").resolve(Packets.getDatabaseFolderForDimension(type));
        baseline = VizEditFiles.readAreas(areaFile);
        descriptions = VizEditFiles.readDescriptions(descriptionFolder);
    }

    public static LocalVizEdit open(Path folder, String dimension, String dimensionalName) throws IOException {
        String type = VizEditFiles.dimensionType(dimension);
        Path world = folder.toAbsolutePath().normalize();
        return access(world, journal -> new LocalVizEdit(world, dimension, dimensionalName, type));
    }

    public static String create(Path folder, String dimension, String dimensionalName, JsonObject area, String author) throws IOException {
        // 快捷创建只接受开放字段，署名、二级顶点和完整层级按可视化编辑相同的规则生成。
        LocalVizEdit local = open(folder, dimension, dimensionalName);
        local.save("create", null, VizEditChangeService.fields(area), author);
        return local.fileName();
    }

    public static String createEasyAdd(Path folder, String dimension, String dimensionalName, JsonObject area, String author) throws IOException {
        LocalVizEdit local = open(folder, dimension, dimensionalName);
        local.save("create", null, VizEditChangeService.fields(area), author, area);
        return local.fileName();
    }

    JsonObject snapshot() {
        JsonObject snapshot = new JsonObject();
        snapshot.addProperty("dimensionId", dimension);
        snapshot.addProperty("dimensionalName", dimensionalName);
        snapshot.addProperty("canCreate", true);
        snapshot.add("areas", baseline.deepCopy());
        snapshot.add("descriptions", descriptions.deepCopy());
        return snapshot;
    }

    boolean belongsTo(Path currentFolder) {
        return folder.equals(currentFolder.toAbsolutePath().normalize());
    }

    String fileName() {
        return areaFile.getFileName().toString();
    }

    void save(String operation, String target, JsonObject fields, String author) throws IOException {
        save(operation, target, fields, author, null);
    }

    private void save(String operation, String target, JsonObject fields, String author, JsonObject recording) throws IOException {
        access(folder, journal -> {
            // 重新读取落盘数据，在保留无关改动的同时校验同一目标、后代和共享描述的基线。
            var context = new VizEditChangeService.DescriptionContext(descriptionFolder, descriptions,
                VizEditFiles.readDescriptions(descriptionFolder), System.currentTimeMillis());
            JsonArray current = VizEditFiles.readAreas(areaFile);
            List<AreaData.Vertex> fitted = null;
            if (recording != null) {
                // 在个人目录的写锁内按最新邻域重新裁剪，其他客户端刚保存的域名也参与本次贴合。
                AreaData area = JsonHelper.fromJsonSingle(recording);
                try {
                    EasyAddSubmission.apply(recording, area, JsonHelper.fromJson(current));
                } catch (VizEditGeometry.GeometryException failure) {
                    throw new VizEditChangeService.EditException(failure.errorKey());
                }
                fitted = area.getVertices();
            }
            var prepared = VizEditChangeService.prepare(baseline, current, operation, target, fields, dimension,
                dimensionalName, author, (action, area) -> true, context, fitted);
            Map<Path, JsonElement> files = new LinkedHashMap<>();
            files.put(areaFile, prepared.document());
            var change = prepared.descriptionChange();
            if (change != null) files.put(change.file(), change.after());
            JsonDocumentTransaction.execute(journal, folder.toString(), folder, files);
            return null;
        });
    }

    // 加载个人世界前恢复上次中断的写入，让域名检测和编辑器看到一致的数据。
    public static void recover(Path folder) throws IOException {
        access(folder.toAbsolutePath().normalize(), journal -> null);
    }

    private static synchronized <T> T access(Path world, FileAction<T> action) throws IOException {
        Files.createDirectories(world);
        // 共享同一游戏目录的多个客户端也按顺序读写事务日志；进程异常退出后系统会释放锁。
        try (FileChannel channel = FileChannel.open(world.resolve(".personal-edit.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock lock = channel.lock()) {
            Path journal = world.resolve(".personal-edit-transaction");
            if (Files.exists(journal)) JsonDocumentTransaction.recover(journal, world.toString(), world);
            return action.run(journal);
        }
    }

    @FunctionalInterface
    private interface FileAction<T> {
        T run(Path journal) throws IOException;
    }
}
