package areahint.classic;

import areahint.api.internal.EditErrors;
import areahint.api.v1.AreaEdit;
import areahint.api.v1.ErrorCode;
import areahint.api.v1.EditPermission;
import areahint.api.v1.Vertex;
import areahint.api.v1.EditResult;
import areahint.api.v1.EditStatus;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/** 旧版指令树共同使用的服务端会话，按世界、玩家、操作和维度隔离。 */
public final class ClassicCommands {
    private static final Set<String> NAMES = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "check","approval","delete","rename","recolor","sethigh","addsignature","deletesignature",
            "addsubtitle","replacesubtitle","deletesubtitle","replacesubtitlecolor",
            "adddescription","replacedescription","deletedescription","adddimensionalitydescription",
            "replacedimensionalitydescription","deletedimensionalitydescription","dimensionalityname",
            "dimensionalitycolor","firstdimname","firstdimname_skip","replaceareagamemode","applyurbanarea",
            "expandarea","shrinkarea","dividearea","addhint","deletehint")));

    private ClassicCommands() {}
    public static Set<String> names() { return NAMES; }

    static final class Session {
        final String op, dimension, target;
        final JsonObject original;
        final JsonArray points = new JsonArray();
        final Set<Integer> removed = new TreeSet<>();
        final JsonObject[] parts = { new JsonObject(), new JsonObject() };
        String value, color, surface;
        String chatStep, topHeight;
        JsonElement originalDescription;
        boolean confirmed;
        String approvalId;
        int approvalIndex, approvalRevision;
        Session(String op, String dimension, String target, JsonObject original) {
            this.op = op;
            this.dimension = dimension;
            this.target = target;
            this.original = original;
        }
    }

    public static boolean execute(ClassicAreas areas, String dimension, UUID playerId, String playerName,
                                  boolean operator, String[] args, Consumer<String> reply) throws IOException {
        if (args.length == 0 || !NAMES.contains(args[0].toLowerCase(Locale.ROOT))) return false;
        synchronized (areas) {
            try {
                new Action(areas, dimension, playerId, playerName, operator, args, reply).run();
            } catch (IllegalArgumentException | IllegalStateException | IndexOutOfBoundsException e) {
                throw new IOException("vizedit.error.invalid", e);
            }
        }
        return true;
    }

    // 预检只执行与提交相同的规则，既不创建审批单，也不更新玩家正在进行的命令会话。
    static EditPermission permission(ClassicAreas areas, UUID id, String player, boolean operator, AreaEdit edit) {
        switch (preflight(areas,id,player,operator,edit).status()) {
            case APPLIED: return EditPermission.DIRECT;
            case PENDING_APPROVAL: return EditPermission.REQUIRES_APPROVAL;
            default: return EditPermission.DENIED;
        }
    }

    static EditResult preflight(ClassicAreas areas, UUID id, String player, boolean operator, AreaEdit edit) {
        synchronized (areas) {
            EditResult result = apply(areas,id,player,operator,edit,true);
            if (result.status() != EditStatus.APPLIED || operator || !areas.approvalEnabled(false)) return result;
            return EditResult.of(EditStatus.PENDING_APPROVAL);
        }
    }

    static EditResult edit(ClassicAreas areas, UUID id, String player, boolean operator, AreaEdit edit) {
        synchronized (areas) {
            return apply(areas,id,player,operator,edit,false);
        }
    }

    private static String operation(AreaEdit edit) {
        switch (edit.kind()) {
            case RECOLOR: return "recolor";
            case SUBTITLE: return edit.value().isEmpty() ? "deletesubtitle" : "addsubtitle";
            case DELETE: return "delete";
            case RENAME: case SURFACE_NAME: return "rename";
            case ALTITUDE: return "sethigh";
            case DESCRIPTION: return edit.value().isEmpty() ? "deletedescription" : "adddescription";
            case DIMENSION_NAME: return "dimensionalityname";
            case DIMENSION_COLOR: return "dimensionalitycolor";
            case CREATE: case BOUNDARY: return "vizedit";
            default: throw new IllegalArgumentException();
        }
    }

    private static EditResult apply(ClassicAreas areas, UUID id, String player, boolean operator, AreaEdit edit, boolean check) {
        String dim = edit.dimensionId();
        String op = operation(edit);
        Action action = new Action(areas,dim,id,player,operator,new String[]{op},ignored -> {});
        action.api = true;
        action.check = check;
        String target = edit.target() == null ? (action.isDim() ? dim : edit.value()) : edit.target().name();
        try {
            action.require(ClassicIntegrations.permission(id,action.node(),!action.isDim() || operator));
            JsonObject original = action.isDim() ? action.dimension(dim) : areas.area(dim,target);
            if (original == null && edit.kind() != AreaEdit.Kind.CREATE)
                return EditResult.of(EditStatus.CONFLICT,ErrorCode.AREA_NOT_FOUND);
            Session s = new Session(op,dim,target,original);
            s.value = edit.value();
            String receipt;
            if ("vizedit".equals(op)) {
                receipt = action.geometry(s,edit);
            } else if (action.isDim()) {
                if (edit.kind() == AreaEdit.Kind.DIMENSION_COLOR) s.color = normalizeColor(s.value.trim());
                receipt = action.dimensionChange(s);
            } else if (edit.kind() == AreaEdit.Kind.DESCRIPTION) {
                if (s.value.length() > 32767) action.invalid();
                s.originalDescription = ClassicDocuments.read(areas.descriptionFile(dim,target,false));
                receipt = action.descriptionChange(s);
            } else {
                switch (edit.kind()) {
                    case RECOLOR: s.color = normalizeColor(s.value.trim()); break;
                    case SURFACE_NAME:
                        if (!s.value.isEmpty() && !validName(s.value)) action.invalid();
                        s.surface = s.value;
                        s.value = target;
                        break;
                    case ALTITUDE:
                        s.value = edit.minY() == null && edit.maxY() == null ? "unlimited" : edit.minY()+" "+edit.maxY();
                        break;
                    default: break;
                }
                receipt = action.areaChange(s);
            }
            return receipt.equals(target) ? EditResult.of(EditStatus.APPLIED) : EditResult.pending(receipt);
        } catch (IOException failure) {
            String key = String.valueOf(failure.getMessage());
            if (key.endsWith(".denied")) return EditResult.of(EditStatus.DENIED);
            if (key.endsWith(".conflict") || key.endsWith(".duplicate")) {
                // 旧版重命名将名称非法和重名都报告为冲突，保留原状态并细分原因。
                if (edit.kind() == AreaEdit.Kind.RENAME && key.endsWith(".duplicate") && !validName(edit.value()))
                    return EditResult.of(EditStatus.CONFLICT,ErrorCode.INVALID_NAME);
                return EditResult.of(EditStatus.CONFLICT,EditErrors.code(key,edit.kind()));
            }
            if (key.endsWith(".no_changes")) return EditResult.of(EditStatus.APPLIED);
            if (key.startsWith("vizedit.error.") || key.startsWith("approval.error.") || key.startsWith("description."))
                return EditResult.of(EditStatus.INVALID,EditErrors.code(key,edit.kind()));
            return EditResult.of(EditStatus.IO_ERROR,check ? ErrorCode.FILE_READ_FAILED : ErrorCode.IO_ERROR);
        } catch (IllegalArgumentException | IllegalStateException malformed) {
            return EditResult.of(EditStatus.INVALID);
        }
    }

    public static boolean record(ClassicAreas areas, String dim, UUID playerId, double x, double z) {
        synchronized (areas) {
            Session session = areas.commands.get(playerId);
            if (session == null || !dim.equals(session.dimension) || !ClassicGeometryCommands.acceptsPoints(session.op)) return false;
            return ClassicGeometryCommands.record(session, x, z);
        }
    }

    public static void logout(ClassicAreas areas, UUID id) {
        if (areas != null) synchronized (areas) { areas.commands.remove(id); areas.revisions.remove(id); }
    }

    /** 只消费该玩家当前维度会话正在等待的普通文字，实际权限和保存仍走同一个命令处理器。 */
    public static String[] chatInput(ClassicAreas areas, String dim, UUID id, String message) throws IOException {
        if (areas == null || message == null || message.startsWith("/")) return null;
        Session session = areas.commands.get(id);
        if (session == null || !dim.equals(session.dimension) || session.chatStep == null) return null;
        String value = message.trim();
        if ("cancel".equalsIgnoreCase(value) || "取消".equals(value)) return new String[]{session.op,"cancel"};
        if ("height.max".equals(session.chatStep) || "height.min".equals(session.chatStep)) {
            double y;
            try { y = Double.parseDouble(value); }
            catch (NumberFormatException invalid) { throw new IOException("vizedit.error.altitude"); }
            if (!Double.isFinite(y)) throw new IOException("vizedit.error.altitude");
            if ("height.max".equals(session.chatStep)) {
                session.topHeight = value;
                session.chatStep = "height.min";
                return new String[0];
            }
            if (y > Double.parseDouble(session.topHeight)) throw new IOException("vizedit.error.altitude");
            return new String[]{session.op,"custom",value,session.topHeight};
        }
        return new String[]{session.op,session.chatStep,message};
    }

    /** GUI 有独立草稿和输入框，打开时结束此前尚未完成的聊天输入。 */
    public static void releaseChat(ClassicAreas areas,UUID id) {
        Session s = areas == null ? null : areas.commands.get(id);
        if (s != null) s.chatStep = null;
    }

    private static final class Action {
        final ClassicAreas areas;
        final String dim, player, op, step;
        final UUID id;
        final boolean operator;
        boolean api, check;
        final String[] args;
        final Consumer<String> reply;
        Action(ClassicAreas areas, String dim, UUID id, String player, boolean operator, String[] args, Consumer<String> reply) {
            this.areas = areas; this.dim = dim; this.id = id; this.player = player;
            this.operator = operator; this.reply = line -> {
                // 旧版聊天包仍有限长，描述和审批历史分段发送。
                for (int start=0; start<line.length();) {
                    int end = Math.min(start+2000,line.length());
                    if (end<line.length() && Character.isHighSurrogate(line.charAt(end-1))) end--;
                    reply.accept(line.substring(start,end));
                    start=end;
                }
            };
            this.args = args.length > 1 && "gui".equals(args[1]) && ("applyurbanarea".equals(args[0]) || "replaceareagamemode".equals(args[0]))
                    ? withoutGui(args) : args;
            this.op = args[0].toLowerCase(Locale.ROOT);
            this.step = this.args.length < 2 ? "" : this.args[1].toLowerCase(Locale.ROOT);
        }
        static String[] withoutGui(String[] args) {
            String[] copy = Arrays.copyOfRange(args,1,args.length);
            copy[0] = args[0];
            return copy;
        }

        String value(int from) {
            if (from >= args.length) return "";
            String result = String.join(" ", Arrays.copyOfRange(args, from, args.length)).trim();
            return result.length() >= 2 && result.startsWith("\"") && result.endsWith("\"")
                    ? result.substring(1,result.length()-1) : result;
        }
        String node() {
            if ("replacesubtitle".equals(op)) return "addsubtitle";
            if (op.startsWith("replace") && op.endsWith("description")) return "add" + op.substring(7);
            return op;
        }
        void require(boolean allowed) throws IOException { if (!allowed) throw new IOException("vizedit.error.denied"); }
        void invalid() throws IOException { throw new IOException("vizedit.error.invalid"); }
        void prompt(String suffix) { reply.accept("/areahint " + op + " " + suffix); }
        boolean isDim() { return op.startsWith("dimensionality") || op.contains("dimensionalitydescription"); }

        void run() throws IOException {
            if ("approval".equals(op)) { approval(); return; }
            boolean restricted = isDim() || "replaceareagamemode".equals(op);
            require(ClassicIntegrations.permission(id, node(), !restricted || operator));
            if ("check".equals(op)) { check(); return; }
            if (op.startsWith("firstdimname")) { firstDimension(); return; }
            if ("applyurbanarea".equals(op) || "replaceareagamemode".equals(op)) { modeOrUrban(); return; }
            if ("approval".equals(step) && ("addhint".equals(op) || "deletehint".equals(op))) {
                if (args.length<3) invalid();
                int index = args.length>3 ? Integer.parseInt(args[3]) : 0;
                JsonObject request = areas.documents.visible(args[2],id,operator);
                areas.requireActiveReview(request);
                JsonObject original = areas.preview(dim,args[2],index,id,operator);
                String status = ClassicArea.string(request,"status");
                require(operator && "pending".equals(status) || id.toString().equals(ClassicArea.string(request,"owner")) && "returned".equals(status));
                if (request.getAsJsonArray("after").size() <= index) throw new IOException("approval.error.preview_unavailable");
                Session session = new Session(op,dim,ClassicArea.string(original,"name"),original);
                session.approvalId=args[2]; session.approvalIndex=index; session.approvalRevision=request.get("revision").getAsInt();
                areas.commands.put(id,session);
                prompt("deletehint".equals(op) ? "toggle <index>" : "point <x> <z>");
                return;
            }
            if ("cancel".equals(step)) { areas.commands.remove(id); reply.accept("✓"); return; }
            if (step.isEmpty() || "search".equals(step)) {
                if (step.isEmpty()) areas.commands.remove(id);
                list(value(2));
                return;
            }
            if ("select".equals(step)) { select(value(2)); return; }
            Session s = areas.commands.get(id);
            if ("sethigh".equals(op) && ("unlimited".equals(step) || "custom".equals(step)) && args.length > 2 &&
                    areas.area(dim, value(2)) != null) {
                s = select(value(2));
                if ("custom".equals(step)) {
                    s.chatStep = "height.max";
                    reply.accept(ClassicLanguage.server("command.prompt.altitude_4"));
                    prompt("custom <min> <max>");
                    return;
                }
            }
            if (s == null || !s.op.equals(op) || !s.dimension.equals(dim)) {
                if (areas.area(dim,value(1)) != null) { select(value(1)); return; }
                throw new IOException("vizedit.error.session");
            }
            if (ClassicGeometryCommands.stage(s, step, value(2), reply)) return;
            if ("name".equals(step) || "text".equals(step) || "surface".equals(step) || "color".equals(step) || "custom".equals(step)) {
                String input = value(2);
                if ((input.isEmpty() && !"surface".equals(step)) || input.length() > 32767) invalid();
                if ("color".equals(step)) s.color = normalizeColor(input);
                else if ("surface".equals(step)) s.surface = input;
                else s.value = input;
                s.chatStep = null;
                if ("rename".equals(op) && "name".equals(step)) {
                    s.chatStep = "surface";
                    prompt("surface <name>");
                } else if (("addsubtitle".equals(op) || "replacesubtitle".equals(op)) && "text".equals(step)) {
                    s.chatStep = "color";
                    prompt("color <#RRGGBB>");
                }
                prompt("confirm");
                return;
            }
            if ("unlimited".equals(step) && "sethigh".equals(op)) s.value = "unlimited";
            else if (!Arrays.asList("confirm","confirm2","save","submit").contains(step)) invalid();
            if (Arrays.asList("deletesignature","deletedescription","deletedimensionalitydescription").contains(op)) {
                if ("confirm".equals(step)) { s.confirmed = true; prompt("confirm2"); return; }
                if (!"confirm2".equals(step) || !s.confirmed) invalid();
            }
            if (s.approvalId != null) { savePreview(s); return; }
            String result = isDim() && !op.endsWith("description") ? dimensionChange(s)
                    : op.endsWith("description") ? descriptionChange(s) : areaChange(s);
            success(result, s.target);
        }

        void check() throws IOException {
            String name = value(1);
            if (name.isEmpty()) {
                for (String surface : areas.names(dim)) reply.accept("/areahint check \"" + surface + "\"");
                if (areas.names(dim).isEmpty()) reply.accept("∅");
                return;
            }
            boolean found = false;
            for (JsonElement entry : ClassicDocuments.read(areas.areaFile(dim)).getAsJsonArray()) {
                JsonObject data = entry.getAsJsonObject();
                ClassicArea area = new ClassicArea(data);
                if (!area.displayName.equals(name)) continue;
                found = true;
                for (String key : Arrays.asList("name","surfacename","level","base-name","color","signature","signatures","altitude","gamemode","type")) {
                    if (data.has(key) && !data.get(key).isJsonNull()) reply.accept(key + " = " + data.get(key));
                }
                JsonArray vertices = data.getAsJsonArray("vertices");
                JsonArray sample = new JsonArray();
                for (int i = 0; i < Math.min(3,vertices.size()); i++) sample.add(vertices.get(i));
                reply.accept("vertices (" + vertices.size() + ") = " + sample);
            }
            if (!found) throw new IOException("vizedit.error.invalid");
        }

        void approval() throws IOException {
            if ("cancel".equals(step)) { areas.revisions.remove(id); reply.accept("✓"); return; }
            if (step.isEmpty() || "list".equals(step)) {
                List<JsonObject> requests = areas.documents.list(id, operator);
                if (requests.isEmpty()) reply.accept("∅");
                for (JsonObject request : requests) reply.accept(request.get("status").getAsString() + " "
                        + request.get("applicant").getAsString() + " " + request.get("operation").getAsString()
                        + " /areahint approval show " + request.get("id").getAsString());
                return;
            }
            if (args.length < 3) invalid();
            JsonObject request = areas.documents.visible(args[2], id, operator);
            if ("edit".equals(step)) {
                areas.requireActiveReview(request);
                if (args.length != 4 || !id.toString().equals(ClassicArea.string(request,"owner"))
                        || !"returned".equals(ClassicArea.string(request,"status"))) throw new IOException("approval.error.denied");
                if (Integer.parseInt(args[3]) != request.get("revision").getAsInt()) throw new IOException("approval.error.stale");
                areas.revisions.put(id,request);
                reply.accept("/areahint " + ClassicArea.string(request,"operation"));
                return;
            }
            if ("show".equals(step)) {
                request = areahint.api.internal.Extensions.outbound(request).getAsJsonObject();
                for (String key : Arrays.asList("applicant","operation","dimension","status","before","after","history"))
                    reply.accept(key + " = " + request.get(key));
                if (request.has("related")) reply.accept("description = " + request.get("related"));
                if (!areas.approvalEnabled(request)) return;
                String suffix = args[2] + " " + request.get("revision").getAsInt() + " [comment]";
                if (operator && "pending".equals(ClassicArea.string(request,"status")))
                    for (String action : Arrays.asList("approve","return","reject")) prompt(action + " " + suffix);
                if (id.toString().equals(ClassicArea.string(request,"owner")) && "returned".equals(ClassicArea.string(request,"status"))) {
                    prompt("edit " + args[2] + " " + request.get("revision").getAsInt());
                    prompt("resubmit " + suffix);
                }
                return;
            }
            if (args.length < 4) invalid();
            areas.documents.review(step, args[2], id, player, operator, Integer.parseInt(args[3]), value(4), areas);
            // 联动处理器可能异步完成，不能提前确认已获批。
            if (request.has("external")) reply.accept("… " + args[2]);
            else reply.accept("✓ " + args[2]);
        }

        void list(String search) throws IOException {
            boolean shown = false;
            JsonArray list = ClassicDocuments.read(isDim() ? areas.dimensionFile() : areas.areaFile(dim)).getAsJsonArray();
            for (JsonElement entry : list) {
                String name = ClassicArea.string(entry.getAsJsonObject(), isDim() ? "dimensionId" : "name");
                if (!name.toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT))) continue;
                prompt("select " + name);
                shown = true;
            }
            if (!shown) reply.accept("∅");
        }
        Session select(String target) throws IOException {
            JsonObject original = isDim() ? dimension(target) : areas.area(dim,target);
            if (original == null) throw new IOException("vizedit.error.invalid");
            Session s = new Session(op, dim, target, original);
            if (op.endsWith("description")) s.originalDescription = ClassicDocuments.read(
                    areas.descriptionFile(isDim() ? target : dim, target, isDim()));
            areas.commands.put(id,s);
            if (ClassicGeometryCommands.isGeometry(op)) {
                prompt("continue");
                if ("deletehint".equals(op)) {
                    JsonArray vertices=original.getAsJsonArray("vertices");
                    for (int i=0; i<vertices.size(); i++) reply.accept(i+" = "+vertices.get(i));
                    prompt("toggle <index>");
                } else prompt("point <x> <z>");
                if ("dividearea".equals(op)) { prompt("name 1 <name>"); prompt("name 2 <name>"); }
                prompt("addhint".equals(op) || "deletehint".equals(op) ? "submit" : "save");
            }
            else if (op.contains("color")) { s.chatStep = "color"; prompt("color <#RRGGBB>"); }
            else if (op.contains("signature") || "rename".equals(op) || "dimensionalityname".equals(op)) {
                s.chatStep = "name"; prompt("name <name>");
            }
            else if ("sethigh".equals(op)) { prompt("custom <min> <max>"); prompt("unlimited"); }
            else if (op.startsWith("delete")) prompt("confirm");
            else { s.chatStep = "text"; prompt("text <text>"); }
            return s;
        }
        JsonObject dimension(String name) throws IOException {
            for (JsonElement e : ClassicDocuments.read(areas.dimensionFile()).getAsJsonArray())
                if (name.equals(ClassicArea.string(e.getAsJsonObject(),"dimensionId"))) return e.getAsJsonObject();
            return null;
        }
        void success(String result, String name) {
            areas.commands.remove(id);
            reply.accept(result.equals(name) ? "✓ " + name : "/areahint approval show " + result);
        }
        void firstDimension() throws IOException {
            JsonObject original = dimension(dim);
            if (original == null || !dim.equals(ClassicArea.string(original,"displayName"))) throw new IOException("vizedit.error.conflict");
            Session s = new Session(op,dim,dim,original);
            s.value = op.endsWith("skip") ? dim.substring(dim.indexOf(':')+1) : value(1);
            success(dimensionChange(s),dim);
        }
        // 建域和边界修改走可视化编辑器，沿用多边形校验、层级与收缩扩张权限检查。
        String geometry(Session s, AreaEdit edit) throws IOException {
            boolean create = edit.kind() == AreaEdit.Kind.CREATE;
            if (create && !validName(s.target)) invalid();
            if (create && s.original != null) throw new IOException("vizedit.error.duplicate");
            Path file = areas.areaFile(dim);
            JsonArray before = ClassicDocuments.read(file).getAsJsonArray();
            JsonObject message = new JsonObject(), fields = new JsonObject();
            JsonArray points = new JsonArray();
            for (Vertex point : edit.vertices()) {
                if (point == null || !Double.isFinite(point.x()) || !Double.isFinite(point.z())) invalid();
                JsonObject vertex = new JsonObject();
                vertex.addProperty("x",point.x());
                vertex.addProperty("z",point.z());
                points.add(vertex);
            }
            fields.add("vertices",points);
            if (create) {
                if (edit.level() < 1) throw new IOException("vizedit.error.level");
                fields.addProperty("name",s.target);
                fields.addProperty("level",edit.level());
                if (edit.baseName() != null) fields.addProperty("base-name",edit.baseName());
                if (edit.minY() != null || edit.maxY() != null) altitude(fields,edit.minY()+" "+edit.maxY());
            } else {
                boolean owner = operator || signed(s.original,player);
                // 即使提交了相同轮廓也要检查权限，实际收缩和扩大部分再由几何服务分别判定。
                require(ClassicIntegrations.permission(id,"shrinkarea",owner) ||
                        ClassicIntegrations.permission(id,"expandarea",owner || parentSigned(s.original)));
                message.addProperty("target",s.target);
                message.add("before",areahint.api.internal.Extensions.outbound(s.original));
            }
            message.add("fields",fields);
            ClassicChanges changes = new ClassicChanges(ClassicAreas.copy(before).getAsJsonArray(),
                    dim,dimension(dim),id,player,operator);
            changes.apply(message,false);
            return save(file,"name",before,changes.document(),dim,s,null);
        }

        String save(Path path,String key,JsonElement before,JsonElement after,String dimension,Session s,JsonArray cut) throws IOException {
            if (api && ClassicDocuments.same(before,after)) return s.target;
            JsonObject related = null;
            if (api && "rename".equals(op)) {
                JsonObject renamed = find(after,"name",s.value);
                related = areas.renameDescription(dim,id,player,operator,s.original,renamed);
            }
            if (check) {
                areas.validateDocument(path,after);
                return s.target;
            }
            return areas.save(path,key,before,after,id,player,operator || "replaceareagamemode".equals(op),
                    op,dimension,s.target,related,s.target,cut,!api);
        }

        String dimensionChange(Session s) throws IOException {
            Path file = areas.dimensionFile();
            JsonElement before = ClassicDocuments.read(file), after = ClassicAreas.copy(before);
            JsonObject record = find(after, "dimensionId", s.target);
            if (!s.original.equals(record)) throw new IOException("vizedit.error.conflict");
            if (op.endsWith("color")) { color(s.color); record.addProperty("color",s.color); }
            else {
                if (s.value == null || s.value.trim().isEmpty() || s.value.length()>50) invalid();
                record.addProperty("displayName",s.value);
                if (ClassicArea.string(record,"signature") == null) record.addProperty("signature",player);
            }
            return save(file,"dimensionId",before,after,s.target,s,null);
        }
        String descriptionChange(Session s) throws IOException {
            boolean dimensional = isDim();
            String dimension = dimensional ? s.target : dim;
            JsonObject current = dimensional ? dimension(dimension) : areas.area(dim,s.target);
            if (!s.original.equals(current)) throw new IOException("vizedit.error.conflict");
            if (!dimensional) require(operator || signed(current,player) || parentSigned(current));
            Path file = areas.descriptionFile(dimension,s.target,dimensional);
            JsonElement before = ClassicDocuments.read(file);
            if (!before.equals(s.originalDescription)) throw new IOException("approval.error.conflict");
            String surface = dimensional ? areas.dimensionName(dimension) : new ClassicArea(current).displayName;
            if (before.isJsonObject() && !surface.equals(ClassicArea.string(before.getAsJsonObject(),"surfaceName")))
                throw new IOException("vizedit.error.description_conflict");
            JsonElement after = JsonNull.INSTANCE;
            if (!op.startsWith("delete")) {
                if (s.value == null || s.value.trim().isEmpty()) throw new IOException("description.server.error.empty");
                if (api && before.isJsonObject() && s.value.equals(ClassicArea.string(before.getAsJsonObject(),"description"))) return s.target;
                JsonObject doc = before.isJsonObject() ? ClassicAreas.copy(before).getAsJsonObject() : new JsonObject();
                doc.addProperty("schemaVersion",1); doc.addProperty("targetType",dimensional ? "dimension" : "area");
                doc.addProperty("targetName",s.target); doc.addProperty("surfaceName",surface);
                doc.addProperty("dimension",dimensional ? dimension : dim.substring(dim.indexOf(':')+1));
                doc.addProperty("description",s.value); doc.addProperty("author",player);
                doc.addProperty("updatedAt",System.currentTimeMillis());
                after = doc;
            }
            return save(file,null,before,after,dimension,s,null);
        }
        boolean parentSigned(JsonObject record) throws IOException {
            String base = ClassicArea.string(record,"base-name");
            return base != null && (signed(areas.area(dim,base),player) ||
                    ((dim.equals(base) || areas.dimensionName(dim).equals(base)) && signed(dimension(dim),player)));
        }
        void modeOrUrban() throws IOException {
            boolean mode = "replaceareagamemode".equals(op);
            if (mode && !ClassicServerSettings.isForceUseAreahint()) throw new IOException("gamemode.error.force_required");
            if (!mode && !ClassicServerSettings.isSubmitUrbanArea()) throw new IOException("approval.error.disabled");
            if (step.isEmpty()) {
                for (JsonElement e : ClassicDocuments.read(areas.areaFile(dim)).getAsJsonArray())
                    prompt("select " + dim + " " + ClassicArea.string(e.getAsJsonObject(),"name"));
                return;
            }
            if (args.length < 4 || !dim.equals(args[2].replace("\"",""))) throw new IOException("gamemode.error.dimension_changed");
            if (mode && "select".equals(step)) {
                for (String m : MODES) {
                    if (m.equals(areas.nativeGamemode(m))) prompt("mode " + dim + " " + m + " " + value(3));
                }
                return;
            }
            if (!(mode ? "mode" : "select").equals(step)) invalid();
            String target = value(mode ? 4 : 3);
            Session s = new Session(op,dim,target,areas.area(dim,target));
            if (s.original == null) invalid();
            s.value = mode ? args[3] : "urban";
            success(areaChange(s),target);
        }

        void savePreview(Session s) throws IOException {
            JsonObject request = areas.documents.visible(s.approvalId,id,operator);
            areas.requireActiveReview(request);
            String status = ClassicArea.string(request,"status");
            require(operator && "pending".equals(status) || id.toString().equals(ClassicArea.string(request,"owner")) && "returned".equals(status));
            if (request.get("revision").getAsInt()!=s.approvalRevision) throw new IOException("approval.error.stale");
            JsonObject record = request.getAsJsonArray("after").get(s.approvalIndex).getAsJsonObject();
            if (!record.equals(s.original)) throw new IOException("approval.error.stale");
            JsonObject live = areas.area(dim,s.target);
            boolean permitted = operator || signed(live==null ? record : live,player) || live!=null && parentSigned(live);
            require(ClassicIntegrations.permission(id,node(),permitted));
            ClassicGeometryCommands.apply(s,request.getAsJsonArray("after"),record);
            areas.documents.saveDraft(request,s.approvalRevision);
            areas.commands.remove(id);
            reply.accept("/areahint approval show " + s.approvalId);
        }

        String areaChange(Session s) throws IOException {
            Path path = areas.areaFile(dim);
            JsonElement before = ClassicDocuments.read(path);
            JsonArray after = ClassicAreas.copy(before).getAsJsonArray();
            JsonObject record = find(after,"name",s.target);
            if (!ClassicDocuments.same(s.original,record)) throw new IOException("vizedit.error.conflict");
            boolean owner = operator || signed(record,player);
            boolean permitted = owner;
            if (Arrays.asList("addsubtitle","replacesubtitle","replacesubtitlecolor","expandarea","dividearea","addhint","deletehint").contains(op))
                permitted |= parentSigned(record);
            if ("sethigh".equals(op)) for (JsonElement entry : after) {
                JsonObject child = entry.getAsJsonObject();
                if (s.target.equals(ClassicArea.string(child,"base-name")) && signed(child,player)) permitted = true;
            }
            if ("applyurbanarea".equals(op)) require(owner);
            else require(ClassicIntegrations.permission(id,node(),permitted));
            if (ClassicGeometryCommands.isGeometry(op)) ClassicGeometryCommands.apply(s, after, record);
            else switch (op) {
                case "delete":
                    for (JsonElement e : after) if (s.target.equals(ClassicArea.string(e.getAsJsonObject(),"base-name"))) throw new IOException("vizedit.error.children");
                    for (Iterator<JsonElement> it = after.iterator(); it.hasNext();) if (it.next() == record) it.remove();
                    break;
                case "rename":
                    if (!validName(s.value) || !s.target.equals(s.value) && find(after,"name",s.value) != null ||
                            s.value.equals(dim) || s.value.equals(areas.dimensionName(dim))) throw new IOException("vizedit.error.duplicate");
                    for (JsonElement e : after) if (s.target.equals(ClassicArea.string(e.getAsJsonObject(),"base-name"))) e.getAsJsonObject().addProperty("base-name",s.value);
                    record.addProperty("name",s.value);
                    if (s.surface != null) {
                        if (s.surface.isEmpty()) record.remove("surfacename");
                        else record.addProperty("surfacename",s.surface);
                    }
                    break;
                case "recolor": color(s.color); record.addProperty("color",s.color); break;
                case "addsignature": case "deletesignature": signatures(record,s); break;
                case "sethigh": altitude(record,s.value); break;
                case "addsubtitle": case "replacesubtitle":
                    if (s.value == null) invalid();
                    s.value = s.value.replace("/n","\n").replace("\\n","\n").trim();
                    if (s.value.isEmpty() || s.value.length()>32767) invalid();
                    record.addProperty("subtitle",s.value);
                    if (s.color != null) record.addProperty("subtitlecolor",s.color);
                    break;
                case "deletesubtitle": record.remove("subtitle"); record.remove("subtitlecolor"); break;
                case "replacesubtitlecolor":
                    if (ClassicArea.string(record,"subtitle")==null) invalid();
                    color(s.color); record.addProperty("subtitlecolor",s.color); break;
                case "replaceareagamemode":
                    if (!s.value.equals(areas.nativeGamemode(s.value)))
                        throw new IOException(ClassicLanguage.server("gamemode.error.invalid_mode", s.value));
                    if (!MODES.contains(s.value)) invalid();
                    record.addProperty("gamemode",s.value); break;
                case "applyurbanarea":
                    String type = ClassicArea.string(record,"type");
                    if (type != null && !"rural".equals(type)) throw new IOException("urban.error.already_urban");
                    record.addProperty("type","urban"); break;
                default: invalid();
            }
            JsonArray shrinkCut = "shrinkarea".equals(op) ? s.points : null;
            return save(path,"name",before,after,dim,s,shrinkCut);
        }
    }

    private static final List<String> MODES = Arrays.asList("survival","creative","adventure","spectator");
    static JsonObject find(JsonElement array,String key,String name) {
        for (JsonElement entry : array.getAsJsonArray()) if (name.equals(ClassicArea.string(entry.getAsJsonObject(),key))) return entry.getAsJsonObject();
        return null;
    }
    static boolean validName(String value) {
        return value != null && !value.trim().isEmpty() && value.length() <= 256 && value.chars().noneMatch(Character::isISOControl);
    }
    static boolean signed(JsonObject record,String name) {
        if (record == null) return false;
        if (name.equals(ClassicArea.string(record,"signature"))) return true;
        JsonElement signatures = record.get("signatures");
        if (signatures != null && signatures.isJsonArray()) for (JsonElement entry : signatures.getAsJsonArray())
            if (entry.isJsonPrimitive() && name.equals(entry.getAsString())) return true;
        return false;
    }
    static void color(String value) throws IOException {
        if (value == null || !value.matches("#[a-fA-F0-9]{6}|FLASH_(BW|RAINBOW)_(ALL|CHAR)")) throw new IOException("vizedit.error.color");
    }
    static String normalizeColor(String value) throws IOException {
        if (value != null && (value.matches("[0-9a-fA-F]{6}") || areahint.util.ColorUtil.getColorHex(value) != null))
            return areahint.util.ColorUtil.normalizeColor(value);
        color(value);
        return areahint.util.ColorUtil.normalizeColor(value);
    }
    private static void signatures(JsonObject record, Session session) throws IOException {
        String name = session.value;
        if (!validName(name) || name.equals(ClassicArea.string(record,"signature"))) throw new IOException("vizedit.error.invalid");
        JsonElement old = record.get("signatures");
        JsonArray signatures = old != null && old.isJsonArray() ? old.getAsJsonArray() : new JsonArray();
        boolean exists = signed(record,name);
        if (session.op.startsWith("add")) {
            if (exists) throw new IOException("vizedit.error.duplicate");
            signatures.add(new JsonPrimitive(name));
        } else {
            if (!exists) throw new IOException("signature.server.error.not_exists");
            for (Iterator<JsonElement> it = signatures.iterator(); it.hasNext();) if (name.equals(it.next().getAsString())) it.remove();
        }
        record.add("signatures",signatures);
    }
    private static void altitude(JsonObject record, String value) throws IOException {
        if ("unlimited".equals(value)) { record.add("altitude",JsonNull.INSTANCE); return; }
        String[] limits = value == null ? new String[0] : value.trim().split("\\s+");
        if (limits.length != 2) throw new IOException("vizedit.error.altitude");
        JsonObject range = new JsonObject();
        for (int i=0; i<2; i++) if (!"null".equals(limits[i])) {
            double y = Double.parseDouble(limits[i]);
            if (!Double.isFinite(y)) throw new IOException("vizedit.error.altitude");
            range.addProperty(i==0 ? "min" : "max",y);
        }
        if (range.has("min") && range.has("max") && range.get("min").getAsDouble()>range.get("max").getAsDouble()) throw new IOException("vizedit.error.altitude");
        record.add("altitude",range);
    }
}
