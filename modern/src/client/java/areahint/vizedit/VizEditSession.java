package areahint.vizedit;

import areahint.data.AreaData;
import areahint.data.AreaData.Vertex;
import areahint.util.ColorUtil;
import areahint.i18n.I18nManager;
import areahint.vizedit.geometry.GeometryIssueFocus;
import areahint.vizedit.geometry.DraftHistory;
import areahint.vizedit.geometry.BoundaryBrush;
import areahint.vizedit.geometry.BoundarySaveGuard;
import areahint.vizedit.geometry.VizEditGeometry;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.screens.Screen;

import java.awt.geom.Area;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

// 两种画布只改变投影，不持有独立草稿；切换画布、表单和窗口大小均复用本会话。
public final class VizEditSession {
    static final Gson GSON = new GsonBuilder().serializeNulls().create();
    public final String id;
    public final String dimension;
    public final Screen parentScreen;
    public final List<AreaData> areas = new ArrayList<>();
    public final Map<String, Set<String>> capabilities = new LinkedHashMap<>();
    public final Set<String> creationCapabilities = new HashSet<>();
    public final JsonObject descriptions;
    final VizEditAreaTree tree;
    public final DraftHistory<Draft> history = new DraftHistory<>(64, Draft::copy);
    public final boolean canCreate;
    public final boolean readOnly;
    final LocalVizEdit local;
    public final String approvalId;
    public final boolean canResubmit;
    public final int approvalRevision;
    public final String dimensionalName;
    public String target;
    // 新建子域名时保存树中选定的上级，提交新建操作的目标仍为空。
    private String creationParent;
    public String operation = "update";
    public Draft draft;
    public Draft originalDraft;
    public AreaData originalArea;
    public String search = "";
    public int treeOffset;
    public int brushWidth = 4;
    public Tool tool = Tool.BOUNDARY;
    // 路径属于当前编辑会话，切换网格、地图或属性页时保留未完成的锚点。
    final PenController pen = new PenController(this);
    public String status = "";
    public boolean invalid;
    public boolean mapMode;
    public boolean focusRequested;
    public final GeometryIssueFocus geometryFocus = new GeometryIssueFocus();
    public VizEditCanvas.Grid grid = new VizEditCanvas.Grid();

    public VizEditSession(JsonObject data, Screen parentScreen, boolean readOnly) {
        this(data, parentScreen, readOnly, null);
    }

    VizEditSession(LocalVizEdit local, Screen parentScreen) {
        this(local.snapshot(), parentScreen, false, local);
    }

    private VizEditSession(JsonObject data, Screen parentScreen, boolean readOnly, LocalVizEdit local) {
        this.local = local;
        this.id = string(data, "sessionId", "");
        this.dimension = string(data, "dimensionId", "");
        this.dimensionalName = string(data, "dimensionalName", this.dimension);
        this.approvalId = string(data, "approvalId", null);
        this.canResubmit = data.has("canResubmit") && data.get("canResubmit").getAsBoolean();
        this.approvalRevision = data.has("approvalRevision") ? data.get("approvalRevision").getAsInt() : 0;
        this.canCreate = data.has("canCreate") && data.get("canCreate").getAsBoolean();
        this.parentScreen = parentScreen;
        this.readOnly = readOnly;
        this.descriptions = data.has("descriptions") && data.get("descriptions").isJsonObject()
            ? data.getAsJsonObject("descriptions").deepCopy() : new JsonObject();
        if (data.has("creationCapabilities")) for (JsonElement item : data.getAsJsonArray("creationCapabilities")) creationCapabilities.add(item.getAsString());
        if (data.has("areas")) for (JsonElement item : data.getAsJsonArray("areas")) {
            AreaData area = GSON.fromJson(item, AreaData.class);
            if (area != null && area.getName() != null) areas.add(area);
        }
        tree = new VizEditAreaTree(areas);
        if (data.has("capabilities")) for (var item : data.getAsJsonObject("capabilities").entrySet()) {
            Set<String> actions = new HashSet<>();
            if (item.getValue().isJsonArray()) for (JsonElement action : item.getValue().getAsJsonArray()) actions.add(action.getAsString());
            capabilities.put(item.getKey(), actions);
        }
        if (approvalId != null) {
            target = string(data, "target", null);
            operation = string(data, "operation", "update");
            originalArea = find(target);
            draft = originalArea == null ? new Draft() : draftFrom(originalArea);
            if (data.has("fields") && data.get("fields").isJsonObject()) draft.read(data.getAsJsonObject("fields"));
            refreshDescriptionTarget();
            originalDraft = draft.copy();
            focusRequested = true;
        }
    }

    // 错误位置只关联当前草稿形状；网络、权限等没有空间位置的错误不会移动画布。
    public String reportError(String key) {
        geometryFocus.report(draft == null ? null : draft.shape, key);
        status = I18nManager.translate(key);
        return status;
    }

    public AreaData find(String name) {
        return tree.find(name);
    }

    public void select(String name) {
        if (approvalId != null && !readOnly) return;
        AreaData area = find(name);
        if (area == null) return;
        Draft next;
        try { next = draftFrom(area); }
        catch (VizEditGeometry.GeometryException e) { VizEditClientManager.report(e.errorKey()); return; }
        target = name;
        creationParent = null;
        pen.cancel();
        operation = "update";
        originalArea = area;
        draft = next;
        originalDraft = draft.copy();
        focusRequested = true;
        history.clear();
        status = "";
    }

    private Draft draftFrom(AreaData area) {
        Draft result = Draft.from(area);
        String surface = area.getSurfacename() == null || area.getSurfacename().isBlank() ? area.getName() : area.getSurfacename();
        result.description = VizEditDescriptions.content(VizEditDescriptions.document(descriptions, VizEditDescriptions.key(surface)));
        result.originalDescription = result.description;
        return result;
    }

    private JsonElement descriptionTarget() {
        String surface = draft.surface.isBlank() ? draft.name.trim() : draft.surface.trim();
        return VizEditDescriptions.document(descriptions, VizEditDescriptions.key(surface));
    }

    public String descriptionAction() { return descriptionTarget().isJsonNull() ? "adddescription" : "replacedescription"; }

    public String storedDescription() { return VizEditDescriptions.content(descriptionTarget()); }

    public void setDescription(String text) {
        if (draft == null) return;
        draft.description = text;
        draft.descriptionSpecified = true;
    }

    // 未主动编辑的描述跟随联合域名切换，空目标沿用旧描述；用户输入始终保留在草稿。
    public void refreshDescriptionTarget() {
        if (draft == null || draft.descriptionSpecified || !Objects.equals(draft.description, draft.originalDescription)) return;
        JsonElement target = descriptionTarget();
        String text = VizEditDescriptions.content(target);
        if (target.isJsonNull() && originalArea != null) {
            String source = originalArea.getSurfacename() == null || originalArea.getSurfacename().isBlank()
                ? originalArea.getName() : originalArea.getSurfacename();
            text = VizEditDescriptions.content(VizEditDescriptions.document(descriptions, VizEditDescriptions.key(source)));
        }
        draft.description = text;
        draft.originalDescription = text;
    }

    public void create() {
        if (!canCreate || readOnly || approvalId != null) return;
        AreaData selected = find(selectedAreaName());
        if (selected != null && selected.getLevel() == Integer.MAX_VALUE) {
            VizEditClientManager.report("vizedit.error.level");
            return;
        }
        pen.cancel();
        target = null;
        operation = "create";
        originalArea = null;
        draft = new Draft();
        creationParent = selected == null ? null : selected.getName();
        if (selected != null) {
            draft.parent = creationParent;
            draft.level = Integer.toString(selected.getLevel() + 1);
        }
        originalDraft = draft.copy();
        history.clear();
        status = "";
    }

    String selectedAreaName() {
        return creationParent == null ? target : creationParent;
    }

    boolean canEditHierarchy() {
        return creationParent == null && !"delete".equals(operation) && allows("rename");
    }

    boolean setHierarchy(int level, String parent) {
        if (!canEditHierarchy()) return false;
        draft.level = Integer.toString(level);
        draft.parent = parent;
        return true;
    }

    public boolean allows(String action) {
        if (readOnly || invalid || draft == null || VizEditClientManager.isDraftLocked()) return false;
        // 个人目录中的全部域名都由本机玩家管理，保存时仍校验几何、层级及并发更改。
        if (local != null) return true;
        if ("create".equals(operation)) {
            boolean metadata = Set.of("adddescription", "replacedescription", "deletedescription", "addsubtitle", "replacesubtitle", "deletesubtitle", "replacesubtitlecolor").contains(action);
            return canCreate && (!metadata || creationCapabilities.contains(action));
        }
        return capabilities.getOrDefault(target, Set.of()).contains(action);
    }

    public boolean canDraw() {
        return !"delete".equals(operation) && (allows("expandarea") || allows("shrinkarea"));
    }

    // 上级采用当前草稿引用，同级按当前维度与等级筛选，永远不把当前目标当作障碍。
    public BoundaryBrush.Stroke startBoundaryStroke(BoundaryBrush.Terrain terrain) {
        int level = Integer.parseInt(draft.level.trim());
        AreaData parent = find(draft.parent.trim());
        Area parentShape = parent == null ? null : VizEditGeometry.fromVertices(parent.getVertices());
        List<Area> peers = new ArrayList<>();
        for (AreaData area : areas) if (area.getLevel() == level && !Objects.equals(area.getName(), target))
            peers.add(VizEditGeometry.fromVertices(area.getVertices()));
        return new BoundaryBrush.Stroke(draft.shape, parentShape, peers, draft.boundaryState, terrain, brushWidth);
    }

    // 其他工具明确涂入的已有面积照常保留，优化只能禁止额外越过尚未涂入的限制。
    public boolean keepsBrushBoundary(Area candidate, Area before) {
        return BoundarySaveGuard.allows(candidate, before, draft.boundaryState.forbidden());
    }

    public boolean dirty() {
        return draft != null && ("delete".equals(operation) || pen.path().size() > 0 || !draft.sameContent(originalDraft));
    }

    // 只在一次完整操作开始前保存历史，连续拖动不会用采样点挤掉撤销额度。
    public void checkpoint() {
        if (draft != null) history.push(draft);
    }

    public void undo() {
        if (draft != null && history.canUndo()) { draft = history.undo(draft); status = ""; }
    }

    public void redo() {
        if (draft != null && history.canRedo()) { draft = history.redo(draft); status = ""; }
    }

    // 提交核对前统一生成最终轮廓；验证失败不替换草稿，成功的整体优化作为独立一步支持撤销。
    public JsonObject prepareSave() {
        if ("delete".equals(operation)) return draft.fields(true);
        if (pen.path().size() > 0) throw new VizEditGeometry.GeometryException("vizedit.pen.unfinished");
        Draft prepared = draft.preparedForSave();
        JsonObject fields = prepared.fields(false);
        if (!permitsBoundary(prepared.shape)) throw new VizEditGeometry.GeometryException("vizedit.client.denied");
        if (!draft.same(prepared)) checkpoint();
        draft = prepared;
        return fields;
    }

    // 自动、手动和保存前简化都按原正式域名的真实面积差检查，最终仍由服务端再次核验权限。
    public boolean permitsBoundary(Area shape) {
        boolean expand = allows("expandarea"), shrink = allows("shrinkarea");
        if (expand && shrink) return true;
        if (originalArea == null) return false;
        Area baseline = VizEditGeometry.fromVertices(originalArea.getVertices());
        return (expand || VizEditGeometry.subtract(shape, baseline).isEmpty())
            && (shrink || VizEditGeometry.subtract(baseline, shape).isEmpty());
    }

    public List<AreaData> affectedDescendants() {
        if (draft == null || originalArea == null) return List.of();
        int level;
        try { level = Integer.parseInt(draft.level); } catch (NumberFormatException e) { return List.of(); }
        boolean relevel = level != originalArea.getLevel();
        boolean rename = !Objects.equals(draft.name.trim(), target);
        if (!relevel && !rename) return List.of();
        List<AreaData> affected = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        visited.add(target);
        List<String> parents = new ArrayList<>();
        parents.add(target);
        for (int i = 0; i < parents.size(); i++) for (AreaData area : areas) {
            if (!Objects.equals(area.getBaseName(), parents.get(i)) || !visited.add(area.getName())) continue;
            affected.add(area);
            if (relevel) parents.add(area.getName());
        }
        return affected;
    }

    public boolean hasChildren() {
        return tree.hasChildren(target);
    }

    static String string(JsonObject object, String name, String fallback) {
        return object.has(name) && !object.get(name).isJsonNull() && object.get(name).isJsonPrimitive()
            ? object.get(name).getAsString() : fallback;
    }

    public enum Tool {
        BOUNDARY, PEN, RECTANGLE, ELLIPSE, ERASER, WAND, PAN;
        public String key() { return "vizedit.tool." + name().toLowerCase(java.util.Locale.ROOT); }
    }

    // 原始文本也属于草稿；非法中间输入可以继续编辑，不会因临时关闭表单而消失。
    public static final class Draft {
        public String name = "";
        public String surface = "";
        public String color = "#FFFFFF";
        public String level = "1";
        public String parent = "";
        public String min = "";
        public String max = "";
        public String description = "";
        public String subtitle = "";
        public String subtitleColor = "#FFFFFF";
        private String originalDescription = "";
        private String originalSubtitle = "";
        private String originalSubtitleColor = "#FFFFFF";
        private boolean descriptionSpecified;
        private boolean subtitleSpecified;
        private boolean subtitleColorSpecified;
        public Area shape = new Area();
        // 自然岸段偏移和保存保护属于草稿，撤销时必须与面积一起恢复。
        public BoundaryBrush.State boundaryState = new BoundaryBrush.State();
        private boolean altitudeObject;
        private List<Vertex> saveVertices;
        private Area saveShape;

        public static Draft from(AreaData area) {
            Draft value = new Draft();
            value.name = area.getName();
            value.surface = text(area.getSurfacename());
            value.color = area.getColor();
            value.level = Integer.toString(area.getLevel());
            value.parent = text(area.getBaseName());
            value.subtitle = text(area.getSubtitle());
            value.subtitleColor = area.getSubtitleColor();
            value.originalSubtitle = value.subtitle;
            value.originalSubtitleColor = value.subtitleColor;
            if (area.getAltitude() != null) {
                value.altitudeObject = true;
                value.min = text(area.getAltitude().getMin());
                value.max = text(area.getAltitude().getMax());
            }
            value.shape = VizEditGeometry.fromVertices(area.getVertices());
            return value;
        }

        void read(JsonObject data) {
            if (data.has("name")) name = string(data, "name", "");
            if (data.has("description")) { description = string(data, "description", ""); descriptionSpecified = true; }
            if (data.has("subtitle")) { subtitle = string(data, "subtitle", ""); subtitleSpecified = true; }
            if (data.has("subtitlecolor")) { subtitleColor = string(data, "subtitlecolor", "#FFFFFF"); subtitleColorSpecified = true; }
            if (data.has("surfacename")) surface = string(data, "surfacename", "");
            if (data.has("color")) color = string(data, "color", "#FFFFFF");
            if (data.has("level")) level = string(data, "level", "1");
            if (data.has("base-name")) parent = string(data, "base-name", "");
            if (data.has("altitude")) {
                min = ""; max = "";
                altitudeObject = data.get("altitude").isJsonObject();
                if (data.get("altitude").isJsonObject()) {
                    min = string(data.getAsJsonObject("altitude"), "min", "");
                    max = string(data.getAsJsonObject("altitude"), "max", "");
                }
            }
            if (data.has("vertices")) {
                List<Vertex> points = new ArrayList<>();
                for (JsonElement item : data.getAsJsonArray("vertices")) points.add(GSON.fromJson(item, Vertex.class));
                shape = VizEditGeometry.fromVertices(points);
                saveVertices = null; saveShape = null;
            }
        }

        // 缓存确切的一位小数顶点，避免 Area 路径正规化重新生成长小数，也避免返回核对页面时重复移动边界。
        private Draft preparedForSave() {
            Draft result = copy();
            if (saveVertices == null || saveShape == null || !shape.equals(saveShape)) {
                result.saveVertices = BoundarySaveGuard.prepare(shape, boundaryState.forbidden());
                result.shape = VizEditGeometry.fromVertices(result.saveVertices);
                result.saveShape = new Area(result.shape);
            }
            return result;
        }

        public JsonObject fields(boolean deleting) {
            JsonObject value = new JsonObject();
            if (deleting) return value;
            int number = Integer.parseInt(level.trim());
            if (number < 1 || name.trim().isEmpty() || name.trim().length() > 256
                    || !(color.matches("#[0-9a-fA-F]{6}") || ColorUtil.isFlashColor(color))) throw new IllegalArgumentException();
            Double low = number(min), high = number(max);
            if (low != null && high != null && low > high) throw new IllegalArgumentException();
            value.addProperty("name", name.trim());
            if (descriptionSpecified || !Objects.equals(description, originalDescription)) value.addProperty("description", description);
            if (subtitleSpecified || !Objects.equals(subtitle, originalSubtitle)) value.addProperty("subtitle", subtitle);
            if (subtitleColorSpecified || !Objects.equals(subtitleColor, originalSubtitleColor)) value.addProperty("subtitlecolor", subtitleColor);
            value.addProperty("surfacename", surface.trim().isEmpty() ? null : surface.trim());
            value.addProperty("color", color);
            value.addProperty("level", number);
            value.addProperty("base-name", parent.trim().isEmpty() ? null : parent.trim());
            if (low == null && high == null && !altitudeObject) value.add("altitude", JsonNull.INSTANCE);
            else {
                JsonObject altitude = new JsonObject();
                altitude.addProperty("min", low);
                altitude.addProperty("max", high);
                value.add("altitude", altitude);
            }
            if (saveVertices == null || saveShape == null || !shape.equals(saveShape)) throw new IllegalArgumentException("Unprepared boundary");
            value.add("vertices", VizEditVertexFormat.encode(saveVertices));
            return value;
        }

        private static Double number(String text) {
            if (text.isBlank()) return null;
            double value = Double.parseDouble(text);
            if (!Double.isFinite(value)) throw new IllegalArgumentException();
            return value;
        }

        public Draft copy() {
            Draft value = new Draft();
            value.name = name; value.surface = surface; value.color = color; value.level = level;
            value.parent = parent; value.min = min; value.max = max; value.shape = new Area(shape);
            value.altitudeObject = altitudeObject;
            value.description = description; value.subtitle = subtitle; value.subtitleColor = subtitleColor;
            value.originalDescription = originalDescription; value.originalSubtitle = originalSubtitle;
            value.originalSubtitleColor = originalSubtitleColor;
            value.descriptionSpecified = descriptionSpecified; value.subtitleSpecified = subtitleSpecified;
            value.subtitleColorSpecified = subtitleColorSpecified;
            value.boundaryState = boundaryState.copy();
            // 顶点列表只在准备保存时整体赋值，历史快照可共享只读列表；用于比较的 Area 单独复制。
            value.saveVertices = saveVertices;
            value.saveShape = saveShape == null ? null : new Area(saveShape);
            return value;
        }

        public boolean same(Draft other) {
            return sameContent(other) && descriptionSpecified == other.descriptionSpecified
                && boundaryState.same(other.boundaryState);
        }

        // 偏移记忆参与撤销，但仅记忆变化不要求玩家保存一份没有数据变更的域名。
        public boolean sameContent(Draft other) {
            return other != null && Objects.equals(name, other.name) && Objects.equals(surface, other.surface)
                && Objects.equals(color, other.color) && Objects.equals(level, other.level)
                && Objects.equals(parent, other.parent) && Objects.equals(min, other.min)
                && Objects.equals(max, other.max) && Objects.equals(description, other.description)
                && Objects.equals(subtitle, other.subtitle) && Objects.equals(subtitleColor, other.subtitleColor) && shape.equals(other.shape);
        }

        private static String text(Object value) { return value == null ? "" : value.toString(); }
    }
}
