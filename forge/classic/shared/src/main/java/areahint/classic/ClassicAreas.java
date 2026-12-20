package areahint.classic;

import areahint.data.ConfigData;
import areahint.api.internal.Extensions;
import areahint.api.internal.AreaIds;
import areahint.api.internal.PathLookup;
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
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** 五个旧 Forge 入口共用的世界文件和域名检测；每次开启服务端创建独立实例。 */
public final class ClassicAreas {
    private static final String[] PATHS = {"overworld", "the_nether", "the_end"};
    private static final Gson JSON = new GsonBuilder().serializeNulls().setPrettyPrinting().create();
    private final Path directory;
    private final BooleanSupplier privateWorld;
    private boolean lastPrivateWorld;
    final ClassicDocuments documents;
    final Map<UUID, ClassicCommands.Session> commands = new HashMap<>();
    final Map<UUID, JsonObject> revisions = new HashMap<>();
    private final Map<UUID,String> reviewReplies = new HashMap<>();
    private final Map<String,String> descriptionSnapshots = new HashMap<>();
    private long dataVersion;
    // 只为当前服务端世界安装回调，个人目录与临时解析器不会修改服务端快照。
    private ClassicApiServer<?> api;

    synchronized void bind(ClassicApiServer<?> live) {
        api = live;
        publishAll();
    }

    private void publishAll() {
        if (api == null) return;
        LinkedHashSet<String> ids = new LinkedHashSet<>(dimensions.keySet());
        ids.addAll(dimensionInfo.keySet());
        for (String id : ids) api.publish(id, dimensionName(id), dimensions.get(id));
    }

    /** 维度名称、描述或域名几何变化均触发在线客户端重新读取当前维度。 */
    public synchronized long dataVersion() {
        // 局域网在玩家在线时开放，既有客户端也要重新获取生效的审批策略。
        boolean current = privateWorld.getAsBoolean();
        if (lastPrivateWorld != current) {
            lastPrivateWorld = current;
            dataVersion++;
        }
        return dataVersion;
    }

    public boolean approvalEnabled(boolean urban) {
        return !privateWorld.getAsBoolean() && (urban ? ClassicServerSettings.isSubmitUrbanArea() : ClassicServerSettings.isSubmitApproval());
    }

    boolean approvalEnabled(JsonObject request) {
        if (request.has("external")) return "pending".equals(ClassicArea.string(request, "status"));
        return approvalEnabled("applyurbanarea".equals(ClassicArea.string(request,"operation")));
    }

    void requireActiveReview(JsonObject request) throws IOException {
        if (!approvalEnabled(request)) throw new IOException("approval.error.disabled");
    }

    // 仅 1.7.10 缺少旁观模式，跨版本存档仍保留原值，应用时使用该世界的原版默认模式。
    private String spectatorFallback;

    void setSpectatorFallback(String vanillaDefaultMode) { spectatorFallback = vanillaDefaultMode; }

    String nativeGamemode(String mode) {
        return spectatorFallback != null && "spectator".equals(mode) ? spectatorFallback : mode;
    }
    private Map<String, Dimension> dimensions;
    private Map<String, Hint> fallbacks;
    private Map<String, JsonObject> dimensionInfo;
    private JsonArray dimensionRows;

    public static final class Hint {
        static final Hint EMPTY = new Hint(null, null);
        public final String title;
        public final String subtitle;

        private Hint(String title, String subtitle) {
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    private ClassicAreas(Path directory, BooleanSupplier privateWorld, boolean personal) {
        this.directory = directory;
        this.privateWorld = privateWorld;
        this.lastPrivateWorld = privateWorld.getAsBoolean();
        this.documents = new ClassicDocuments(directory,personal);
    }

    public static ClassicAreas open(File configDir, String worldName) throws IOException {
        return open(configDir, worldName, () -> false);
    }

    public static ClassicAreas open(File configDir, String worldName, BooleanSupplier privateWorld) throws IOException {
        return open(configDir, worldName, privateWorld, privateWorld.getAsBoolean());
    }

    public static ClassicAreas open(File configDir, String worldName, BooleanSupplier privateWorld, boolean integratedServer) throws IOException {
        // 沿用 WorldFolderManager 的中文世界名及 Windows 文件名清理规则。
        String name = worldName == null ? "" : worldName.replaceAll("[<>:\"|?*\\\\/\\p{Cntrl}]", "_")
                .trim().replaceAll("^[.\\s]+|[.\\s]+$", "");
        if (name.isEmpty()) name = "Unknown";
        if (name.length() > 50) name = name.substring(0, 50);
        Path game = configDir.toPath().toAbsolutePath().normalize().getParent();
        Path directory = game.resolve("areas-hint").resolve("localhost_" + name);
        // 局域网开放状态控制审批，首次生成维度域名则由集成服读取房主的个人配置。
        Map<String, String> dimensionDefaults = integratedServer
                ? ClassicClientSettings.get().getSingleplayerDimensionNames() : ConfigData.DEFAULT_DIMENSION_NAMES;
        return open(directory, privateWorld, false, dimensionDefaults);
    }

    static ClassicAreas openPersonal(Path directory) throws IOException {
        return open(directory, () -> true, true, ConfigData.DEFAULT_DIMENSION_NAMES);
    }

    // 个人目录和服务端存档复用几何校验、写入事务及旧字段兼容逻辑。
    private static ClassicAreas open(Path directory, BooleanSupplier privateWorld, boolean personal,
                                     Map<String, String> dimensionDefaults) throws IOException {
        Files.createDirectories(directory);
        JsonArray defaults = new JsonArray();
        for (String path : PATHS) {
            Files.createDirectories(directory.resolve("database").resolve(path));
            createDefault(directory.resolve(path + ".json"), "[]");
            String id = "minecraft:" + path;
            JsonObject dimension = new JsonObject();
            dimension.addProperty("dimensionId", id);
            dimension.addProperty("displayName", dimensionDefaults.get(id));
            defaults.add(dimension);
        }
        createDefault(directory.resolve("dimensional_names.json"), JSON.toJson(defaults));
        ClassicAreas result = new ClassicAreas(directory,privateWorld,personal);
        result.documents.recover();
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
        reload(false);
    }

    // 命令重载单独标记来源，审批刷新维度名称时保留审批来源。
    public synchronized void reloadCommand() throws IOException {
        reload(true);
    }

    private void reload(boolean command) throws IOException {
        try {
            loadDocuments(command);
        } catch (IOException e) {
            if (api != null) api.failed(e);
            throw e;
        }
    }

    private void loadDocuments(boolean command) throws IOException {
        Map<String, Dimension> loaded = new HashMap<>();
        for (String path : PATHS) {
            Path file = directory.resolve(path + ".json");
            // 先验证旧文件结构，再为正式存档或个人目录补充稳定标识。
            JsonArray records = read(file);
            Dimension parsed = new Dimension(file, records);
            try {
                if (AreaIds.ensure(records))
                    parsed = new Dimension(file,new JsonParser().parse(AreaIds.migrate(file)).getAsJsonArray());
            } catch (IllegalArgumentException invalid) {
                throw new IOException("域名标识无效 " + file,invalid);
            }
            loaded.put("minecraft:" + path, parsed);
        }
        Map<String, Hint> names = new HashMap<>();
        Map<String, JsonObject> info = new HashMap<>();
        Path file = directory.resolve("dimensional_names.json");
        JsonArray rows=read(file);
        for (JsonElement element : rows) {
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
        dimensionRows = rows;
        descriptionSnapshots.clear();
        dataVersion++;
        ClassicIntegrations.changed();
        if (api != null && command) areahint.api.internal.ApiRuntime.SERVER.reload(this::publishAll);
        else publishAll();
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

    public synchronized List<String> recordNames(String dimensionId) {
        Dimension current = dimensions.get(dimensionId);
        return current == null ? Collections.<String>emptyList() : new ArrayList<>(current.records.keySet());
    }

    public synchronized List<String> dimensionIds() {
        return new ArrayList<>(dimensionInfo.keySet());
    }

    public synchronized String snapshot(String dimensionId) {
        Dimension current = dimensions.get(dimensionId);
        return current == null ? "[]" : Extensions.outbound(current.snapshot);
    }

    public synchronized String edit(String dimensionId, String request, String playerName, boolean operator) throws IOException {
        return submitEdit(dimensionId, request, null, playerName, operator);
    }

    public synchronized String submitEdit(String dimensionId, String request, UUID playerId, String playerName, boolean operator) throws IOException {
        return submitEdit(dimensionId,request,playerId,playerName,operator,false);
    }

    public synchronized String submitEdit(String dimensionId,String request,UUID playerId,String playerName,boolean operator,boolean createOnly) throws IOException {
        Dimension current = dimensions.get(dimensionId);
        if (current == null) throw new IOException("vizedit.error.dimension");
        if (!ClassicIntegrations.permission(playerId,createOnly ? "easyadd" : "vizedit",true)) throw new IOException("vizedit.error.denied");
        JsonArray entries = read(current.file);
        ClassicChanges change = new ClassicChanges(copy(entries).getAsJsonArray(), dimensionId, dimensionInfo.get(dimensionId), playerId, playerName, operator);
        try {
            JsonObject action = new JsonParser().parse(request).getAsJsonObject();
            if (createOnly && (ClassicArea.string(action,"target")!=null || action.has("delete") && action.get("delete").getAsBoolean()))
                throw new IOException("vizedit.error.denied");
            JsonObject revision = revisions.get(playerId);
            // 打回的快捷创建申请也能沿用已有的可视化草稿修改流程，提交时按原申请类型重新贴边。
            boolean revisingEasyAdd = revision != null && "easyadd".equals(ClassicArea.string(revision,"operation"))
                    && dimensionId.equals(ClassicArea.string(revision,"dimension"))
                    && revision.get("id").equals(action.get("easyadd-revision"))
                    && ClassicArea.string(action,"target") == null;
            boolean easyAdd = createOnly || revisingEasyAdd;
            String name = change.apply(action, easyAdd);
            JsonArray updated = change.document();
            JsonObject description = editDescription(dimensionId,playerId,playerName,operator,action,
                    ClassicCommands.find(updated,"name",name));
            String subject = ClassicArea.string(action,"target");
            JsonArray recorded = easyAdd ? (action.has(ClassicEasyAddBoundary.RECORDED)
                    ? action.getAsJsonArray(ClassicEasyAddBoundary.RECORDED) : action.getAsJsonObject("fields").getAsJsonArray("vertices")) : null;
            return save(current.file, "name", entries, updated, playerId, playerName, operator,
                    easyAdd ? "easyadd" : "vizedit", dimensionId, name, description, subject==null ? name : subject, recorded);
        } catch (RuntimeException failure) {
            throw new IOException("vizedit.error.invalid", failure);
        }
    }

    public synchronized String add(String dimensionId, String json) throws IOException {
        return submitAdd(dimensionId, json, null, "", true);
    }

    public synchronized String submitAdd(String dimensionId, String json, UUID playerId, String playerName, boolean operator) throws IOException {
        Dimension current = dimensions.get(dimensionId);
        if (current == null) throw new IOException("未知维度 " + dimensionId);
        // 以磁盘上的最新 JSON 为基础，避免覆盖手工新增的域名及未识别字段。
        JsonArray entries = read(current.file);
        Dimension onDisk = new Dimension(current.file, entries);
        JsonObject object;
        ClassicArea area;
        try {
            object = new JsonParser().parse(json).getAsJsonObject();
            // 原始 JSON 指令也必须经过字段注册方写入，不允许代写其他模组的配置。
            object.remove("extensions");
            object.remove("id");
            area = new ClassicArea(object);
        } catch (RuntimeException e) {
            throw new IOException("域名 JSON 无效: " + e.getMessage(), e);
        }
        if (onDisk.byName.containsKey(area.name)) throw new IOException("域名已存在: " + area.name);
        ClassicArea parent = onDisk.byName.get(area.parent);
        if ((area.level == 1 && area.parent != null && !area.parent.equals(dimensionId) && !area.parent.equals(dimensionName(dimensionId)))
                || (area.level > 1 && (parent == null || parent.level != area.level - 1))) {
            throw new IOException("上级域名与等级不符: " + area.name);
        }
        // /add 与可视建域一样保留创建者身份，非管理员不能通过原始 JSON 跳过城市化审批。
        if (ClassicArea.string(object,"signature") == null && playerName != null && !playerName.isEmpty())
            object.addProperty("signature",playerName);
        if (!operator) object.remove("type");
        if (object.has("color") || playerId != null)
            object.addProperty("color",areahint.util.ColorUtil.normalizeColor(ClassicArea.string(object,"color")));
        object.add("second-vertices", area.bounds());
        JsonArray proposed = copy(entries).getAsJsonArray();
        proposed.add(object);
        return save(current.file, "name", entries, proposed, playerId, playerName, operator, "add", dimensionId, area.name);
    }

    static JsonElement copy(JsonElement element) { return new JsonParser().parse(element.toString()); }

    Path areaFile(String dimension) throws IOException {
        Dimension current = dimensions.get(dimension);
        if (current == null) throw new IOException("vizedit.error.dimension");
        return current.file;
    }

    Path dimensionFile() { return directory.resolve("dimensional_names.json"); }

    /** 客户端只镜像服务端已发布的维度表和描述；未能读取的文件不当作删除通知。 */
    public synchronized JsonObject clientPolicy(String dimension,boolean enabled) {
        JsonObject policy=new JsonObject();
        policy.addProperty("enabled",enabled);
        policy.addProperty("title",dimensionName(dimension));
        policy.addProperty("color",dimensionColor(dimension));
        policy.addProperty("signature",dimensionSignature(dimension));
        policy.addProperty("world",directory.getFileName().toString().substring("localhost_".length()));
        policy.add("dimensions",dimensionRows);
        JsonObject config = ClassicServerSettings.toJson();
        config.addProperty("submit_approval",approvalEnabled(false));
        policy.add("config",config);
        try { policy.add("dimensionDocument",ClassicDocuments.read(descriptionFile(dimension,dimension,true))); }
        catch (IOException e) { ClassicIntegrations.LOG.warning("读取维度介绍失败："+e); }
        return policy;
    }

    synchronized String save(Path path, String key, JsonElement before, JsonElement after, UUID id, String player,
                             boolean operator, String operation, String dimension, String name) throws IOException {
        return save(path,key,before,after,id,player,operator,operation,dimension,name,null,name,null);
    }

    String save(Path path, String key, JsonElement before, JsonElement after, UUID id, String player,
                        boolean operator, String operation, String dimension, String name, JsonObject related,String subject,
                        JsonArray recorded) throws IOException {
        return save(path,key,before,after,id,player,operator,operation,dimension,name,related,subject,recorded,true);
    }

    // 联动提交使用独立上下文，不消费玩家正在修订的打回申请。
    String save(Path path, String key, JsonElement before, JsonElement after, UUID id, String player,
                boolean operator, String operation, String dimension, String name, JsonObject related,String subject,
                JsonArray recorded, boolean useRevision) throws IOException {
        if (!ClassicDocuments.same(ClassicDocuments.read(path),before)) throw new IOException("approval.error.conflict");
        if ("name".equals(key)) AreaIds.ensure(after.getAsJsonArray());
        // 下级占满被切除的部分时，贴合可能恰好恢复原边界。
        if ("shrinkarea".equals(operation) && before.equals(after)) return name;
        validateDocument(path, after);
        boolean urban = "applyurbanarea".equals(operation);
        if (urban && !ClassicServerSettings.isSubmitUrbanArea()) throw new IOException("approval.error.disabled");
        if (id != null && !operator && approvalEnabled(urban)) {
            JsonObject edit = useRevision ? revisions.get(id) : null;
            boolean revising = edit != null && operation.equals(ClassicArea.string(edit,"operation")) &&
                    dimension.equals(ClassicArea.string(edit,"dimension"));
            String requestId = documents.submit(path, key, before, after, id, player, operation, dimension,
                    revising ? edit : null,related,subject,recorded);
            if (revising) revisions.remove(id);
            if (api != null) approvalChanged(documents.visible(requestId,id,false));
            return requestId;
        }
        if (related == null) ClassicDocuments.write(path, after);
        else documents.transaction(path,before,after,related,null);
        refreshDocument(path,operation,false);
        return name;
    }

    void validateDocument(Path path, JsonElement document) throws IOException {
        for (Map.Entry<String,Dimension> entry : dimensions.entrySet()) {
            Dimension current=entry.getValue();
            if (current.file.equals(path)) {
                Dimension validated = new Dimension(path, document.getAsJsonArray());
                if (api != null && !api.fits(Extensions.outbound(validated.snapshot))) throw new IOException("vizedit.error.size");
                for (ClassicArea area : validated.byName.values()) {
                    if (area.level == 1) {
                        if (area.parent!=null && (validated.byName.containsKey(area.parent) ||
                                !entry.getKey().equals(area.parent) && !dimensionName(entry.getKey()).equals(area.parent))) {
                            // 手工存档可能保留改名前的维度名，仅保留本次未改动的旧上级。
                            ClassicArea old=current.byName.get(area.name);
                            if (old==null || old.level!=1 || !area.parent.equals(old.parent) || validated.byName.containsKey(area.parent))
                                throw new IOException("vizedit.error.parent");
                        }
                        continue;
                    }
                    ClassicArea parent = validated.byName.get(area.parent);
                    if (parent == null || parent.level != area.level - 1) throw new IOException("vizedit.error.parent");
                }
                return;
            }
        }
    }

    void refreshDocument(Path path, String operation, boolean approved) throws IOException {
        dataVersion++;
        descriptionSnapshots.clear();
        if (dimensionFile().equals(path)) { reload(); return; }
        for (Map.Entry<String,Dimension> entry : dimensions.entrySet()) {
            if (entry.getValue().file.equals(path)) {
                entry.setValue(new Dimension(path, read(path)));
                ClassicIntegrations.changed();
                if (api != null) {
                    Runnable refresh = () -> api.publish(entry.getKey(), dimensionName(entry.getKey()), entry.getValue());
                    boolean split = "dividearea".equals(operation);
                    if (approved) areahint.api.internal.ApiRuntime.SERVER.approved(split,refresh);
                    else if (split) areahint.api.internal.ApiRuntime.SERVER.split(refresh);
                    else refresh.run();
                }
                return;
            }
        }
    }

    // 写盘后先刷新本地检测，再通知 API 监听器；私有字段变动不触发客户端全量同步。
    synchronized void fieldSaved(String id, boolean sync) throws IOException {
        Path file = areaFile(id);
        Dimension data = new Dimension(file, read(file));
        dimensions.put(id, data);
        if (sync) dataVersion++;
        if (api != null) api.publish(id, dimensionName(id), data);
    }

    public synchronized JsonObject area(String dimension, String name) {
        Dimension current = dimensions.get(dimension);
        JsonObject result = current == null ? null : current.records.get(name);
        return result == null ? null : copy(result).getAsJsonObject();
    }

    public synchronized String areaNameAt(String dimension, double x, double y, double z) {
        Dimension current = dimensions.get(dimension);
        ClassicArea area = current == null ? null : current.find(x,y,z);
        return area == null ? null : area.name;
    }

    public synchronized String gamemodeAt(String dimension, double x, double y, double z) {
        Dimension current = dimensions.get(dimension);
        ClassicArea area = current == null ? null : current.find(x,y,z);
        return area == null ? null : ClassicArea.string(current.records.get(area.name), "gamemode");
    }

    public synchronized boolean blocksMobSpawn(String dimension, double minLevel, double x, double y, double z) {
        if (minLevel == 0.5) return true;
        Dimension current = dimensions.get(dimension);
        if (minLevel < 1 || current == null) return false;
        for (ClassicArea area : current.mobCandidates(x, z, x, z)) {
            if (area.level >= minLevel && area.coversSpawn(x, y, z)) return true;
        }
        return false;
    }

    public synchronized boolean hasMobBoundaries(String dimension, double minLevel) {
        Dimension current = dimensions.get(dimension);
        return minLevel >= 1 && current != null && current.highestLevel >= minLevel;
    }

    public synchronized boolean blocksMobEntry(String dimension, double minLevel, double fromX, double fromY, double fromZ,
                                               double toX, double toY, double toZ) {
        Dimension current = dimensions.get(dimension);
        if (minLevel < 1 || current == null || (fromX == toX && fromY == toY && fromZ == toZ)) return false;
        for (ClassicArea area : current.mobCandidates(fromX, fromZ, toX, toZ)) {
            // 起点所在的域名允许离开，同一步穿入其他达标域名仍须拦截。
            if (area.level >= minLevel && area.intersectsMovement(fromX, fromY, fromZ, toX, toY, toZ)
                    && !area.coversSpawn(fromX, fromY, fromZ)) {
                return true;
            }
        }
        return false;
    }

    public synchronized String dimensionName(String id) {
        JsonObject info = dimensionInfo.get(id);
        return info == null ? id : ClassicArea.string(info, "displayName");
    }

    public synchronized String dimensionSignature(String id) {
        JsonObject info = dimensionInfo.get(id);
        return info == null ? null : ClassicArea.string(info,"signature");
    }

    void approvalChanged(JsonObject request) {
        // 个人目录和临时解析器均不得向集成服务端发送审批事件。
        if (api != null) areahint.api.internal.ApiRuntime.SERVER.approvalChanged(ClassicDocuments.info(request));
    }

    public synchronized String dimensionColor(String id) {
        JsonObject info=dimensionInfo.get(id);
        return info==null ? null : ClassicArea.string(info,"color");
    }

    public synchronized String bookTitle(String dimension,String areaName) {
        if (areaName == null) return dimensionName(dimension);
        Dimension current = dimensions.get(dimension);
        ClassicArea area = current == null ? null : current.byName.get(areaName);
        return area == null ? areaName : area.displayName;
    }

    /** 在首次进入模组维度时登记原始标识，首次命名与后续维度描述共用这条记录。 */
    public synchronized boolean registerDimension(String id) throws IOException {
        if (id==null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || dimensionInfo.containsKey(id)) return false;
        JsonArray entries = read(dimensionFile());
        if (ClassicCommands.find(entries,"dimensionId",id)==null) {
            JsonObject info = new JsonObject();
            info.addProperty("dimensionId",id);
            info.addProperty("displayName",id);
            entries.add(info);
            ClassicDocuments.write(dimensionFile(),entries);
        }
        reload();
        return true;
    }

    public synchronized String previewDimension(String request, UUID viewer, boolean operator) throws IOException {
        return ClassicArea.string(documents.visible(request,viewer,operator),"dimension");
    }

    void reviewed(UUID applicant,String request) { reviewReplies.put(applicant,request); }
    public synchronized String pollReview(UUID player) { return reviewReplies.remove(player); }

    public synchronized JsonObject preview(String dim, String id, int index, UUID viewer, boolean operator) throws IOException {
        JsonObject request = documents.visible(id,viewer,operator);
        if (request.has("external") || !dim.equals(ClassicArea.string(request,"dimension")) || index < 0)
            throw new IOException("approval.error.preview_unavailable");
        if ("name".equals(ClassicArea.string(request,"key"))) {
            JsonArray entries = request.getAsJsonArray("after");
            if (entries.size()==0) entries = request.getAsJsonArray("before");
            if (index < entries.size()) return copy(entries.get(index)).getAsJsonObject();
            if (entries.size()!=0) throw new IOException("approval.error.preview_unavailable");
        }
        // 单独编辑描述时 diff 可能只含文档，预览仍指向申请提交时的域名。
        if (index == 0) {
            JsonElement saved = request.get("previewArea");
            if (saved != null && saved.isJsonObject()) return copy(saved).getAsJsonObject();
            String op = ClassicArea.string(request,"operation");
            if ("vizedit".equals(op) || op != null && op.endsWith("description") && !op.contains("dimensionality")) {
                JsonObject live = area(dim,ClassicArea.string(request,"subject"));
                if (live != null) return live;
            }
        }
        throw new IOException("approval.error.preview_unavailable");
    }

    Path descriptionFile(String dim, String name, boolean dimensional) throws IOException {
        JsonObject area = dimensional ? null : area(dim, name);
        String surface = area == null ? name : new ClassicArea(area).displayName;
        String label = dimensional ? dimensionName(dim) : surface;
        return descriptionPath(dim,label,dimensional);
    }

    private Path descriptionPath(String dim,String label,boolean dimensional) throws IOException {
        if (label == null || label.isEmpty()) throw new IOException("vizedit.error.invalid");
        String safe = label.replaceAll("[<>:\"|?*\\\\/\\p{Cntrl}]", "_").trim().replaceAll("^[.\\s]+|[.\\s]+$", "");
        if (safe.isEmpty()) safe = "Unknown";
        if (safe.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?")) safe += "_";
        Path folder = directory.resolve("database");
        if (!dimensional) folder = folder.resolve(areaFile(dim).getFileName().toString().replaceFirst("\\.json$", ""));
        return folder.resolve(safe + ".json");
    }

    public synchronized String descriptionSnapshot(String dim) {
        if (!dimensions.containsKey(dim)) return "{}";
        String cached = descriptionSnapshots.get(dim);
        if (cached != null) return cached;
        JsonObject docs = new JsonObject();
        for (String surface : names(dim)) {
            try {
                JsonElement doc = ClassicDocuments.read(descriptionPath(dim,surface,false));
                if (doc.isJsonObject()) docs.add(surface,doc);
            } catch (IOException e) {
                ClassicIntegrations.LOG.warning(surface+" "+e);
            }
        }
        String snapshot = docs.toString();
        descriptionSnapshots.put(dim,snapshot);
        return snapshot;
    }

    // 联动改名和改联合域名沿用可视化编辑器的介绍迁移规则，目标已有介绍时保留原文。
    JsonObject renameDescription(String dim,UUID playerId,String author,boolean operator,JsonObject original,JsonObject next) throws IOException {
        String source = new ClassicArea(original).displayName;
        String target = new ClassicArea(next).displayName;
        if (source.equals(target)) return null;
        JsonObject action = new JsonObject();
        action.add("before",original);
        action.add("sourceBefore",ClassicDocuments.read(descriptionPath(dim,source,false)));
        action.add("descriptionBefore",ClassicDocuments.read(descriptionPath(dim,target,false)));
        return editDescription(dim,playerId,author,operator,action,next);
    }

    private JsonObject editDescription(String dim,UUID playerId,String author,boolean operator,JsonObject action,JsonObject next) throws IOException {
        if (next == null) return null;
        JsonObject original = action.get("before").isJsonObject() ? action.getAsJsonObject("before") : null;
        String surface = new ClassicArea(next).displayName;
        String oldSurface = original == null ? null : new ClassicArea(original).displayName;
        boolean explicit = action.has("description");
        if (!explicit && (oldSurface == null || surface.equals(oldSurface))) return null;
        Path path = descriptionPath(dim,surface,false);
        JsonElement target = ClassicDocuments.read(path);
        JsonElement source = oldSurface == null ? com.google.gson.JsonNull.INSTANCE :
                ClassicDocuments.read(descriptionPath(dim,oldSurface,false));
        if (!explicit && (source.isJsonNull() || !target.isJsonNull())) return null;
        if (!target.equals(action.get("descriptionBefore")) || !source.equals(action.get("sourceBefore")))
            throw new IOException("vizedit.error.conflict");
        if (target.isJsonObject() && !surface.equals(ClassicArea.string(target.getAsJsonObject(),"surfaceName")) ||
                source.isJsonObject() && !oldSurface.equals(ClassicArea.string(source.getAsJsonObject(),"surfaceName")))
            throw new IOException("vizedit.error.description_conflict");
        String text = explicit ? action.get("description").getAsString() : ClassicArea.string(source.getAsJsonObject(),"description");
        if (text==null || text.trim().isEmpty()) text="";
        if (text.length()>32767) throw new IOException("description.error.too_long");
        if (explicit) {
            JsonObject subject = original==null ? next : original;
            String parent = ClassicArea.string(subject,"base-name");
            boolean signed = operator || ClassicCommands.signed(subject,author) || ClassicCommands.signed(area(dim,parent),author) ||
                    (dim.equals(parent) || dimensionName(dim).equals(parent)) && ClassicCommands.signed(dimensionInfo.get(dim),author);
            String node = text.isEmpty() ? "deletedescription" : "adddescription";
            if (!signed || !ClassicIntegrations.permission(playerId,node,true)) throw new IOException("vizedit.error.denied");
        }
        if (text.isEmpty()) return target.isJsonNull() ? null : documents.related(path,target,com.google.gson.JsonNull.INSTANCE);
        if (target.isJsonObject() && text.equals(ClassicArea.string(target.getAsJsonObject(),"description"))) return null;
        JsonObject doc = target.isJsonObject() ? copy(target).getAsJsonObject() : new JsonObject();
        doc.addProperty("schemaVersion",1); doc.addProperty("dimension",dim.substring(dim.indexOf(':')+1));
        doc.addProperty("targetType","area"); doc.addProperty("targetName",ClassicArea.string(next,"name"));
        doc.addProperty("surfaceName",surface); doc.addProperty("description",text);
        doc.addProperty("author",author); doc.addProperty("updatedAt",System.currentTimeMillis());
        return documents.related(path,target,doc);
    }

    public synchronized String description(String dim, String name, boolean dimensional) throws IOException {
        JsonElement doc = ClassicDocuments.read(descriptionFile(dim,name,dimensional));
        return doc.isJsonObject() ? ClassicArea.string(doc.getAsJsonObject(),"description") : null;
    }

    // API 与提示沿用同一个查找实现；序号对应文件顺序，不依赖名称回查父级。
    public static PathLookup apiIndex(String json) {
        try {
            Dimension dimension = new Dimension(java.nio.file.Paths.get("snapshot"),new JsonParser().parse(json).getAsJsonArray());
            return (x,y,z) -> {
                List<Integer> path = new ArrayList<>();
                dimension.find(x,y,z,path);
                return path.stream().mapToInt(Integer::intValue).toArray();
            };
        } catch (IOException e) {
            throw new IllegalArgumentException("vizedit.error.invalid",e);
        }
    }

    static final class Dimension {
        final Path file;
        final String snapshot;
        final int highestLevel;
        final List<ClassicArea> roots = new ArrayList<>();
        final Map<String, List<ClassicArea>> children = new HashMap<>();
        final Map<String, ClassicArea> byName = new HashMap<>();
        final Map<ClassicArea, Integer> ordinals = new java.util.IdentityHashMap<>();
        // 仅保存近期活动区块的候选，超大域名的占用不随覆盖的区块数膨胀。
        private final Map<Long, List<ClassicArea>> mobChunks = new LinkedHashMap<Long, List<ClassicArea>>(32, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Long, List<ClassicArea>> eldest) { return size() > 256; }
        };
        final Map<String, JsonObject> records = new java.util.LinkedHashMap<>();
        final List<String> names;

        Dimension(Path file, JsonArray entries) throws IOException {
            this.file = file;
            this.snapshot = entries.toString();
            LinkedHashSet<String> displayNames = new LinkedHashSet<>();
            int highest = 0;
            for (JsonElement item : entries) {
                try {
                    ClassicArea area = new ClassicArea(item.getAsJsonObject());
                    ordinals.put(area, ordinals.size());
                    highest = Math.max(highest, area.level);
                    if (byName.put(area.name, area) != null) throw new IllegalArgumentException("duplicate: " + area.name);
                    records.put(area.name, item.getAsJsonObject());
                    displayNames.add(area.displayName);
                    if (area.level == 1) roots.add(area);
                    else children.computeIfAbsent(area.parent, key -> new ArrayList<>()).add(area);
                } catch (RuntimeException e) {
                    throw new IOException(file.getFileName() + ": " + e.getMessage(), e);
                }
            }
            names = Collections.unmodifiableList(new ArrayList<>(displayNames));
            highestLevel = highest;
        }

        Collection<ClassicArea> mobCandidates(double fromX, double fromZ, double toX, double toZ) {
            int chunkX = (int) Math.floor(fromX / 16);
            int chunkZ = (int) Math.floor(fromZ / 16);
            // 留一格余量覆盖常见跨区块步幅，长距离位移走全体候选以保留完整路径。
            double minX = chunkX * 16.0 - 1, minZ = chunkZ * 16.0 - 1;
            double maxX = minX + 18, maxZ = minZ + 18;
            if (toX < minX || toX > maxX || toZ < minZ || toZ > maxZ) return byName.values();
            long key = ((long) chunkX << 32) | (chunkZ & 0xffffffffL);
            List<ClassicArea> nearby = mobChunks.get(key);
            if (nearby == null) {
                nearby = new ArrayList<>();
                for (ClassicArea area : byName.values()) {
                    if (area.overlapsBounds(minX, minZ, maxX, maxZ)) nearby.add(area);
                }
                mobChunks.put(key, nearby);
            }
            return nearby;
        }

        ClassicArea find(double x, double y, double z) {
            return find(x,y,z,null);
        }

        ClassicArea find(double x, double y, double z, List<Integer> path) {
            List<ClassicArea> candidates = roots;
            int level = 1;
            ClassicArea parent = null;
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
                if (path != null) path.add(ordinals.get(selected));
                // 与默认 mixed 标题一致，二级显示父子路径，三级及以下显示自身。
                parent = selected;
                candidates = children.get(selected.name);
                level++;
            }
            return parent;
        }

        Hint hint(double x, double y, double z) {
            ClassicArea area = find(x,y,z);
            if (area == null) return null;
            ClassicArea parent = byName.get(area.parent);
            String title = area.level == 2 && parent != null ? parent.coloredName + "·" + area.coloredName : area.coloredName;
            return new Hint(title, area.subtitle);
        }
    }
}
