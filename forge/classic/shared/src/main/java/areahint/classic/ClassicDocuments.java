package areahint.classic;

import areahint.approval.JsonDocumentTransaction;
import areahint.api.internal.AreaIds;
import areahint.api.internal.Extensions;
import areahint.api.v1.ApprovalInfo;
import areahint.api.v1.ApprovalStatus;
import com.google.gson.*;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 审批单仅保存受影响的记录；玩家提交以后，其他域名仍可独立修改。 */
final class ClassicDocuments {
    private static final Gson JSON = new GsonBuilder().serializeNulls().setPrettyPrinting().create();
    private static final String SHRINK_RETAINED = "shrink-retained-vertices";
    private static final String SHRINK_CUT = "shrink-cut-vertices";
    private final Path world;
    private final Path requests;
    private final Path personalJournal;
    private final Map<String,JsonObject> external = new LinkedHashMap<>();

    ClassicDocuments(Path world, boolean personal) {
        this.world = world;
        this.requests = world.resolve("approval-requests");
        this.personalJournal = personal ? world.resolve(".personal-edit-transaction") : null;
    }

    static JsonElement read(Path path) throws IOException {
        if (Files.notExists(path)) return JsonNull.INSTANCE;
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader);
        } catch (RuntimeException e) {
            throw new IOException("approval.error.storage", e);
        }
    }

    // 旧版 Gson 的数值 equals 可能退化为 double，不能拿来核验 Long 类型的扩展字段。
    static boolean same(JsonElement a, JsonElement b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.isJsonObject() && b.isJsonObject()) {
            JsonObject left = a.getAsJsonObject(), right = b.getAsJsonObject();
            if (left.entrySet().size() != right.entrySet().size()) return false;
            for (Map.Entry<String,JsonElement> e : left.entrySet())
                if (!same(e.getValue(),right.get(e.getKey()))) return false;
            return true;
        }
        if (a.isJsonArray() && b.isJsonArray()) {
            JsonArray left = a.getAsJsonArray(), right = b.getAsJsonArray();
            if (left.size() != right.size()) return false;
            for (int i=0; i<left.size(); i++) if (!same(left.get(i),right.get(i))) return false;
            return true;
        }
        if (a.isJsonPrimitive() && b.isJsonPrimitive() && a.getAsJsonPrimitive().isNumber() && b.getAsJsonPrimitive().isNumber())
            return a.getAsBigDecimal().compareTo(b.getAsBigDecimal()) == 0;
        return a.equals(b);
    }

    static void write(Path file, JsonElement document) throws IOException {
        if (document.isJsonNull()) {
            Files.deleteIfExists(file);
            return;
        }
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "areahint-", ".tmp");
        try {
            Files.write(temporary, JSON.toJson(document).getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    String submit(Path target, String key, JsonElement before, JsonElement after, UUID player, String name,
                  String operation, String dimension, JsonObject editing, JsonObject related,String subject, JsonArray recorded) throws IOException {
        if (before.equals(after) && related == null) throw new IOException("approval.error.no_changes");
        String id = UUID.randomUUID().toString();
        JsonObject request = new JsonObject();
        request.addProperty("id", id);
        request.addProperty("owner", player.toString());
        request.addProperty("applicant", name);
        request.addProperty("dimension", dimension);
        request.addProperty("operation", operation);
        request.addProperty("subject",subject);
        if (operation.endsWith("description") && !operation.contains("dimensionality")
                || "vizedit".equals(operation) && before.equals(after)) {
            // 保存可视化预览的轮廓，使已打回或已审查的描述在正式域名改名后仍能定位。
            if ("name".equals(key)) {
                JsonObject record = ClassicCommands.find(after,key,subject);
                if (record != null) request.add("previewArea",record);
            } else if (dimension.equals("minecraft:overworld") || dimension.equals("minecraft:the_nether") || dimension.equals("minecraft:the_end")) {
                JsonElement current = read(world.resolve(dimension.substring("minecraft:".length())+".json"));
                if (current.isJsonArray()) {
                    JsonObject record = ClassicCommands.find(current,"name",subject);
                    if (record != null) request.add("previewArea",record);
                }
            }
        }
        request.addProperty("revision", 0);
        request.addProperty("status", "pending");
        request.addProperty("path", world.relativize(target).toString().replace('\\', '/'));
        request.addProperty("key", key);
        request.add("history", new JsonArray());
        if (related != null) request.add("related",related);
        if (recorded != null) request.add("shrinkarea".equals(operation) ? SHRINK_CUT : ClassicEasyAddBoundary.RECORDED, recorded);
        if (key == null) {
            request.add("before", before);
            request.add("after", after);
        } else {
            Map<String, JsonElement> old = index(before, key), next = index(after, key);
            request.add("before", differences(old, next));
            request.add("after", differences(next, old));
        }
        if (editing != null) {
            JsonObject returned = visible(ClassicArea.string(editing,"id"),player,false);
            if (!"returned".equals(ClassicArea.string(returned,"status")) ||
                    returned.get("revision").getAsInt() != editing.get("revision").getAsInt() ||
                    !request.get("path").equals(returned.get("path"))) throw new IOException("approval.error.stale");
            id = ClassicArea.string(returned,"id");
            request.addProperty("id",id);
            request.addProperty("revision",returned.get("revision").getAsInt()+1);
            JsonArray history = returned.getAsJsonArray("history");
            JsonObject revision = new JsonObject();
            revision.addProperty("author",name);
            revision.addProperty("result","resubmitted");
            revision.addProperty("time",System.currentTimeMillis());
            history.add(revision);
            request.add("history",history);
        }
        write(requestFile(id), request);
        return id;
    }

    private static Map<String, JsonElement> index(JsonElement array, String key) throws IOException {
        Map<String, JsonElement> result = new LinkedHashMap<>();
        for (JsonElement value : array.getAsJsonArray()) {
            String name = ClassicArea.string(value.getAsJsonObject(), key);
            if (name == null || result.put(name, value) != null) throw new IOException("approval.error.conflict");
        }
        return result;
    }

    private static JsonArray differences(Map<String, JsonElement> values, Map<String, JsonElement> other) {
        JsonArray result = new JsonArray();
        for (Map.Entry<String,JsonElement> entry : values.entrySet()) {
            if (!same(entry.getValue(),other.get(entry.getKey()))) result.add(entry.getValue());
        }
        return result;
    }

    // 审批只合并当时提交的内置属性，同名重建通过持久标识识别，历史申请只忽略缺失的标识。
    private static boolean unchanged(JsonElement original, JsonElement current) {
        if (current == null) return false;
        JsonObject old = ClassicAreas.copy(original).getAsJsonObject();
        JsonObject live = ClassicAreas.copy(current).getAsJsonObject();
        old.remove("extensions");
        live.remove("extensions");
        if (!old.has("id")) live.remove("id");
        return same(old,live);
    }

    private static void keepFields(JsonObject request, Map<String,JsonElement> old,
                                   Map<String,JsonElement> next, Map<String,JsonElement> live) {
        String operation = ClassicArea.string(request,"operation");
        String subject = ClassicArea.string(request,"subject");
        for (Map.Entry<String,JsonElement> entry : next.entrySet()) {
            JsonObject record = entry.getValue().getAsJsonObject();
            boolean created = !old.containsKey(entry.getKey());
            boolean split = "dividearea".equals(operation) && (created || entry.getKey().equals(subject));
            boolean renamed = created && ("rename".equals(operation) || "vizedit".equals(operation));
            String source = split || renamed ? subject : entry.getKey();
            record.remove("extensions");
            if (!old.containsKey(source)) continue;
            JsonObject original = live.get(source).getAsJsonObject();
            if (!split && original.has("id")) record.add("id",original.get("id"));
            if (split) {
                if (original.has("extensions") && original.get("extensions").isJsonObject()) {
                    JsonObject inherited = Extensions.split(original.getAsJsonObject("extensions"));
                    if (inherited != null && !inherited.entrySet().isEmpty()) record.add("extensions",inherited);
                }
            } else if (original.has("extensions")) {
                record.add("extensions",original.get("extensions"));
            }
        }
    }

    // 集合按主键合并，同时检查原记录和新增名称，避免并发审批覆盖用户的其他修改。
    private JsonElement merge(JsonObject request, JsonElement current) throws IOException {
        JsonElement before = request.get("before"), after = request.get("after");
        String key = ClassicArea.string(request, "key");
        if (key == null) {
            if (!same(before,current)) throw new IOException("approval.error.conflict");
            // 描述申请不能在旧域名已删除、改名或同名重建后写到另一条记录上。
            if (request.has("previewArea")) {
                String dim = ClassicWorldCache.geometry(ClassicArea.string(request,"dimension"));
                JsonObject preview = request.getAsJsonObject("previewArea");
                JsonElement records = dim == null ? JsonNull.INSTANCE : read(world.resolve(dim+".json"));
                if (!records.isJsonArray() || !unchanged(preview,ClassicCommands.find(records,"name",ClassicArea.string(preview,"name"))))
                    throw new IOException("approval.error.conflict");
            }
            return after;
        }
        Map<String, JsonElement> old = index(before, key), next = index(after, key), live = index(current, key);
        for (String name : old.keySet()) {
            boolean matches = "name".equals(key) ? unchanged(old.get(name),live.get(name)) : same(old.get(name),live.get(name));
            if (!matches) throw new IOException("approval.error.conflict");
        }
        for (String name : next.keySet()) {
            if (!old.containsKey(name) && live.containsKey(name)) throw new IOException("approval.error.conflict");
        }
        if ("easyadd".equals(ClassicArea.string(request, "operation"))) {
            if (!old.isEmpty() || next.size() != 1) throw new IOException("approval.error.invalid");
            JsonObject draft = next.values().iterator().next().getAsJsonObject();
            JsonArray preview = draft.getAsJsonArray("vertices");
            JsonArray recorded = request.has(ClassicEasyAddBoundary.RECORDED)
                    ? request.getAsJsonArray(ClassicEasyAddBoundary.RECORDED) : preview;
            // 审批只写已经核对过的轮廓，新邻区或上级变更造成差异时保留申请供打回。
            JsonArray fitted;
            try {
                fitted = ClassicEasyAddBoundary.fit(draft, recorded, current.getAsJsonArray());
            } catch (IOException invalid) {
                throw new IOException("approval.error.conflict", invalid);
            }
            if (!ClassicEasyAddBoundary.sameBoundary(fitted, preview)) throw new IOException("approval.error.conflict");
        }
        if ("shrinkarea".equals(ClassicArea.string(request, "operation"))) {
            if (old.size() != 1 || !old.keySet().equals(next.keySet())) throw new IOException("approval.error.invalid");
            fitShrinkRequest(request, current.getAsJsonArray(), true);
        }
        if ("name".equals(key)) keepFields(request,old,next,live);
        for (String name : old.keySet()) if (!next.containsKey(name)) live.remove(name);
        live.putAll(next);
        JsonArray merged = new JsonArray();
        for (JsonElement value : live.values()) merged.add(value);
        if ("name".equals(key)) AreaIds.ensure(merged);
        return merged;
    }

    static void fitShrink(JsonObject draft, JsonArray original, JsonArray cut, JsonArray areas, boolean reviewed) throws IOException {
        try {
            if (cut == null) {
                ShrinkAreaBoundary.fit(draft, original, areas, reviewed);
            } else {
                java.awt.geom.Area retained = VizEditGeometry.fromVertices(ClassicArea.readVertices(original));
                retained.subtract(VizEditGeometry.fromVertices(ClassicArea.readVertices(cut)));
                ShrinkAreaBoundary.fit(draft, retained, null, areas, reviewed);
            }
        } catch (ShrinkAreaBoundary.DetachedChildException detached) {
            throw new IOException(ClassicLanguage.server(ShrinkAreaBoundary.CHILD_OUTSIDE) + detached.childName(), detached);
        } catch (VizEditGeometry.GeometryException invalid) {
            throw new IOException(invalid.errorKey(), invalid);
        }
    }

    private static void fitShrinkRequest(JsonObject request, JsonArray current, boolean reviewed) throws IOException {
        JsonObject draft = request.getAsJsonArray("after").get(0).getAsJsonObject();
        if (request.has(SHRINK_CUT)) {
            JsonObject original = request.getAsJsonArray("before").get(0).getAsJsonObject();
            fitShrink(draft, original.getAsJsonArray("vertices"), request.getAsJsonArray(SHRINK_CUT), current, reviewed);
        } else {
            // 老申请和手工编辑的草稿直接以顶点为基线。
            JsonArray retained = request.has(SHRINK_RETAINED) ? request.getAsJsonArray(SHRINK_RETAINED) : draft.getAsJsonArray("vertices");
            fitShrink(draft, retained, null, current, reviewed);
            request.add(SHRINK_RETAINED, retained);
        }
    }

    void saveDraft(JsonObject request,int revision) throws IOException {
        Path path = requestFile(ClassicArea.string(request,"id"));
        JsonObject current = read(path).getAsJsonObject();
        if (current.get("revision").getAsInt()!=revision) throw new IOException("approval.error.stale");
        if ("easyadd".equals(ClassicArea.string(request, "operation"))) {
            // 申请的临时边界被加点或删点时，以调整后的轮廓作为下一次审批的录点基线。
            JsonObject draft = request.getAsJsonArray("after").get(0).getAsJsonObject();
            JsonArray recorded = draft.getAsJsonArray("vertices");
            draft.add("vertices", ClassicEasyAddBoundary.fit(draft, recorded, read(target(request)).getAsJsonArray()));
            draft.add("second-vertices", new ClassicArea(draft).bounds());
            request.add(ClassicEasyAddBoundary.RECORDED, recorded);
        }
        if ("shrinkarea".equals(ClassicArea.string(request, "operation"))) {
            // 加点或删点后的草稿成为新的候选轮廓。
            request.remove(SHRINK_CUT);
            request.remove(SHRINK_RETAINED);
            fitShrinkRequest(request, read(target(request)).getAsJsonArray(), false);
        }
        request.addProperty("revision",revision+1);
        write(path,request);
    }

    private Path requestFile(String id) throws IOException {
        try {
            if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            throw new IOException("approval.error.missing");
        }
        return requests.resolve(id + ".json");
    }

    JsonObject related(Path file,JsonElement original,JsonElement after) {
        JsonObject result = new JsonObject();
        result.addProperty("path",world.relativize(file).toString().replace('\\','/'));
        result.add("original",original);
        result.add("document",after);
        return result;
    }

    private Path target(JsonObject request) throws IOException {
        String relative = request.get("path").getAsString();
        Path target = world.resolve(relative).normalize();
        if (!target.startsWith(world) || target.startsWith(requests) || !relative.endsWith(".json"))
            throw new IOException("approval.error.invalid");
        return target;
    }

    // 待审项只属于当前服务器会话，正式回复沿用原有文件和可见性检查。
    void externalApproval(ApprovalInfo info, areahint.api.v1.ExternalApproval form, UUID reviewer, String name, String comment) {
        String id = info.requestId();
        if (info.status() == ApprovalStatus.CANCELLED) {
            external.remove(id);
            return;
        }
        JsonObject request = new JsonObject();
        request.addProperty("external", true);
        request.addProperty("id", id);
        request.addProperty("owner", info.applicant().toString());
        request.addProperty("applicant", form.applicantName());
        request.addProperty("dimension", form.dimension());
        request.addProperty("operation", info.operation());
        request.addProperty("subject", form.title());
        request.addProperty("revision", reviewer == null ? 1 : 2);
        request.addProperty("status", info.status().name().toLowerCase(Locale.ROOT));
        request.addProperty("before", form.title());
        request.addProperty("after", form.details());
        request.add("history", new JsonArray());
        external.put(id, request);
        if (reviewer != null) {
            JsonObject review = new JsonObject();
            review.addProperty("author", name);
            review.addProperty("result", ClassicArea.string(request, "status"));
            review.addProperty("comment", comment);
            review.addProperty("time", System.currentTimeMillis());
            request.getAsJsonArray("history").add(review);
            try {
                write(requestFile(id), request);
                external.remove(id);
            } catch (IOException failure) {
                java.util.logging.Logger.getLogger("areas-hint").log(java.util.logging.Level.WARNING, "联动审批回复保存失败 " + id, failure);
            }
        }
    }

    JsonObject visible(String id, UUID player, boolean operator) throws IOException {
        JsonElement saved = external.containsKey(id) ? ClassicAreas.copy(external.get(id)) : read(requestFile(id));
        if (!saved.isJsonObject()) throw new IOException("approval.error.missing");
        JsonObject request = saved.getAsJsonObject();
        if (!operator && !player.toString().equals(ClassicArea.string(request, "owner")))
            throw new IOException("approval.error.denied");
        return request;
    }

    static ApprovalInfo info(JsonObject request) {
        ApprovalStatus status = ApprovalStatus.valueOf(ClassicArea.string(request,"status").toUpperCase(Locale.ROOT));
        if (status == ApprovalStatus.PENDING && request.has("conflict") && request.get("conflict").getAsBoolean())
            status = ApprovalStatus.CONFLICT;
        return new ApprovalInfo(ClassicArea.string(request,"id"),UUID.fromString(ClassicArea.string(request,"owner")),
                status,
                ClassicArea.string(request,"operation"));
    }

    boolean cancel(UUID actor, String player, String id, ClassicAreas areas) throws IOException {
        // 即使是管理员也只能通过申请人接口撤销自己的未决申请。
        JsonObject request = visible(id,actor,false);
        if (request.has("external")) return false;
        String status = ClassicArea.string(request,"status");
        if (!"pending".equals(status) && !"returned".equals(status)) return false;
        request.addProperty("status","cancelled");
        request.addProperty("revision",request.get("revision").getAsInt()+1);
        JsonObject entry = new JsonObject();
        entry.addProperty("author",player);
        entry.addProperty("result","cancelled");
        entry.addProperty("time",System.currentTimeMillis());
        request.getAsJsonArray("history").add(entry);
        write(requestFile(id),request);
        JsonObject draft = areas.revisions.get(actor);
        if (draft != null && id.equals(ClassicArea.string(draft,"id"))) areas.revisions.remove(actor);
        areas.approvalChanged(request);
        return true;
    }

    List<JsonObject> list(UUID player, boolean operator) throws IOException {
        List<JsonObject> result = new ArrayList<>();
        for (JsonObject item : external.values()) {
            if (operator || player.toString().equals(ClassicArea.string(item, "owner")))
                result.add(ClassicAreas.copy(item).getAsJsonObject());
        }
        if (Files.notExists(requests)) return result;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(requests, "*.json")) {
            for (Path file : files) {
                JsonObject request = read(file).getAsJsonObject();
                if (operator || player.toString().equals(ClassicArea.string(request, "owner"))) result.add(request);
            }
        }
        return result;
    }

    void review(String action, String id, UUID player, String author, boolean operator, int revision, String comment,
                ClassicAreas areas) throws IOException {
        JsonObject request = visible(id, player, operator);
        if (request.get("revision").getAsInt() != revision) throw new IOException("approval.error.stale");
        if (comment.length()>4000) throw new IOException("approval.error.invalid");
        String status = ClassicArea.string(request, "status");
        areas.requireActiveReview(request);
        if (request.has("external")) {
            if (!operator || !"pending".equals(status)) throw new IOException("approval.error.denied");
            ApprovalStatus result;
            if ("approve".equals(action)) result = ApprovalStatus.APPROVED;
            else if ("return".equals(action)) result = ApprovalStatus.RETURNED;
            else if ("reject".equals(action)) result = ApprovalStatus.REJECTED;
            else throw new IOException("approval.error.invalid");
            areahint.api.internal.ApiRuntime.SERVER.decideExternal(id, player, author, result, comment,
                    committed -> areas.reviewed(player, id));
            return;
        }
        String next;
        if ("resubmit".equals(action)) {
            if (!player.toString().equals(ClassicArea.string(request,"owner")) || !"returned".equals(status))
                throw new IOException("approval.error.denied");
            verifyResubmit(request,player,author,operator,areas);
            next = "pending";
        } else {
            if (!operator || !"pending".equals(status)) throw new IOException("approval.error.denied");
            if ("approve".equals(action)) next = "approved";
            else if ("return".equals(action)) next = "returned";
            else if ("reject".equals(action)) next = "rejected";
            else throw new IOException("approval.error.invalid");
        }
        request.remove("conflict");
        JsonObject review = new JsonObject();
        review.addProperty("author", author);
        review.addProperty("result", next);
        review.addProperty("comment", comment);
        review.addProperty("time", System.currentTimeMillis());
        request.getAsJsonArray("history").add(review);
        request.addProperty("revision", revision + 1);
        request.addProperty("status", next);
        if ("approved".equals(next)) {
            Path target = target(request);
            JsonElement current = read(target);
            try {
                JsonElement document = merge(request, current);
                areas.validateDocument(target, document);
                // 提前持久化同意后的状态，崩溃重启时仅补写未完成的一侧。
                transaction(target,current,document,request.getAsJsonObject("related"),request);
            } catch (IOException failed) {
                // 冲突保留待审版本，不把尚未发生的通过操作写入历史。
                if ("approval.error.conflict".equals(failed.getMessage())) {
                    JsonObject pending = visible(id,player,operator);
                    if (info(pending).status() == ApprovalStatus.PENDING) {
                        pending.addProperty("conflict",true);
                        write(requestFile(id),pending);
                        areas.approvalChanged(pending);
                    }
                }
                throw failed;
            }
            areas.refreshDocument(target,ClassicArea.string(request,"operation"),true);
        } else {
            write(requestFile(id), request);
        }
        areas.approvalChanged(request);
        if (!"resubmit".equals(action)) areas.reviewed(UUID.fromString(ClassicArea.string(request,"owner")),id);
    }

    private void verifyResubmit(JsonObject request,UUID player,String author,boolean operator,ClassicAreas areas) throws IOException {
        String operation = ClassicArea.string(request,"operation"), dim = ClassicArea.string(request,"dimension");
        Path file = target(request);
        // 先复核原始值，无法重放的申请仍可用 edit 按最新域名重新准备。
        JsonElement current = read(file);
        if ("shrinkarea".equals(operation)) fitShrinkRequest(request, current.getAsJsonArray(), false);
        merge(request, current);
        String node = operation;
        if ("replacesubtitle".equals(node)) node="addsubtitle";
        if (node.startsWith("replace") && node.endsWith("description")) node="add"+node.substring(7);
        boolean allowed = operator;
        String key = ClassicArea.string(request,"key");
        if ("name".equals(key)) {
            JsonArray old = request.getAsJsonArray("before");
            JsonObject primary=ClassicCommands.find(old,"name",ClassicArea.string(request,"subject"));
            if (primary==null && "vizedit".equals(operation)) primary=areas.area(dim,ClassicArea.string(request,"subject"));
            if (primary==null && old.size()==0) allowed |= ("vizedit".equals(operation) || "easyadd".equals(operation)) &&
                    ClassicIntegrations.permission(player,"easyadd",true);
            else if (primary!=null) {
                    JsonObject record = primary;
                    allowed |= ClassicCommands.signed(record,author);
                    String parent = ClassicArea.string(record,"base-name");
                    if (Arrays.asList("expandarea","dividearea","addhint","deletehint","addsubtitle","replacesubtitle","replacesubtitlecolor").contains(operation))
                        allowed |= ClassicCommands.signed(areas.area(dim,parent),author);
                    if ("sethigh".equals(operation)) {
                        for (JsonElement live : read(file).getAsJsonArray()) {
                            JsonObject child=live.getAsJsonObject();
                            if (ClassicArea.string(record,"name").equals(ClassicArea.string(child,"base-name")) && ClassicCommands.signed(child,author)) allowed=true;
                        }
                    }
            }
        } else if (operation.startsWith("firstdimname")) allowed |= dim.equals(areas.dimensionName(dim));
        else if (operation.endsWith("description") && !operation.contains("dimensionality")) {
            JsonElement doc=request.get("after").isJsonObject() ? request.get("after") : request.get("before");
            JsonObject record=areas.area(dim, ClassicArea.string(doc.getAsJsonObject(),"targetName"));
            allowed |= ClassicCommands.signed(record,author) || record!=null &&
                    ClassicCommands.signed(areas.area(dim,ClassicArea.string(record,"base-name")),author);
            if (!allowed) throw new IOException("approval.error.denied");
        }
        if ("applyurbanarea".equals(operation) && !allowed || !ClassicIntegrations.permission(player,node,allowed))
            throw new IOException("approval.error.denied");
    }

    void transaction(Path primary,JsonElement before,JsonElement after,JsonObject extra,JsonObject request) throws IOException {
        JsonObject journal = new JsonObject();
        JsonArray changes = new JsonArray();
        changes.add(related(primary,before,after));
        if (extra != null) changes.add(extra);
        for (JsonElement entry : changes) {
            JsonObject change = entry.getAsJsonObject();
            if (!same(read(target(change)),change.get("original"))) throw new IOException("approval.error.conflict");
        }
        // 个人存档和新版共用事务格式，任一版本都可以恢复几何与介绍的一次修改。
        if (personalJournal!=null) {
            Map<Path,JsonElement> replacements=new LinkedHashMap<>();
            for (JsonElement entry : changes) {
                JsonObject change=entry.getAsJsonObject();
                replacements.put(target(change),change.get("document"));
            }
            JsonDocumentTransaction.execute(personalJournal,world.toString(),world,replacements);
            return;
        }
        journal.add("changes",changes);
        if (request!=null) journal.add("request",request);
        Path file=requests.resolve(UUID.randomUUID()+".transaction");
        write(file,journal);
        finish(file,journal);
    }

    private void finish(Path transaction, JsonObject journal) throws IOException {
        JsonArray changes = journal.getAsJsonArray("changes");
        for (JsonElement entry : changes) {
            JsonObject change = entry.getAsJsonObject();
            JsonElement current = read(target(change));
            if (!same(current,change.get("original")) && !same(current,change.get("document")))
                throw new IOException("approval.error.conflict");
        }
        for (JsonElement entry : changes) {
            JsonObject change = entry.getAsJsonObject();
            if (!same(read(target(change)),change.get("document"))) write(target(change),change.get("document"));
        }
        JsonObject request = journal.getAsJsonObject("request");
        if (request!=null) write(requestFile(ClassicArea.string(request,"id")),request);
        Files.delete(transaction);
    }

    void recover() throws IOException {
        if (personalJournal!=null && Files.exists(personalJournal)) {
            JsonDocumentTransaction.recover(personalJournal,world.toString(),world);
        }
        if (!Files.isDirectory(requests)) return;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(requests, "*.transaction")) {
            for (Path file : files) finish(file, read(file).getAsJsonObject());
        }
    }
}
