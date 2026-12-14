package areahint.api.internal;


import areahint.api.v1.*;
import areahint.integration.ApiIndex;
import com.google.gson.*;

import java.nio.file.Path;
import java.util.*;

final class Snapshot implements AreaSnapshot, DimensionView {
    private final UUID session;
    private final String id, display, color, signature;
    private final Map<UUID, AreaView> byId = new LinkedHashMap<>();
    private final Map<AreaView, List<AreaView>> children = new IdentityHashMap<>();
    private final Map<String, List<AreaView>> groups = new HashMap<>();
    private final List<AreaView> roots = new ArrayList<>();
    private final long revision;
    private final DataSource source;
    private final List<AreaView> areas;
    private final Map<String, List<AreaView>> named = new HashMap<>();
    private final PathLookup lookup;
    final Path file;
    final String json;

    Snapshot(UUID session, long revision, DataSource source, String id, String display, String json, Path file) {
        this(session, revision, source, id, display, json, file, null, null);
    }

    Snapshot(UUID session, long revision, DataSource source, String id, String display, String json, Path file,
             String color, String signature) {
        this.color = color;
        this.signature = signature;
        this.session = session;
        this.revision = revision;
        this.source = source;
        this.id = id;
        this.display = display;
        this.file = file;
        this.json = json;
        List<AreaView> views = new ArrayList<>();
        if (json != null) {
            for (JsonElement element : new JsonParser().parse(json).getAsJsonArray()) {
                View view = new View(id, views.size(), element.getAsJsonObject());
                if (byId.put(view.id(), view) != null) throw new ApiArgumentException(ErrorCode.DUPLICATE_AREA_ID, "Duplicate area UUID");
                views.add(view);
                groups.computeIfAbsent(view.displayName(), ignored -> new ArrayList<>()).add(view);
                named.computeIfAbsent(view.name(), ignored -> new ArrayList<>()).add(view);
            }
        }
        // 上级必须唯一且低一个等级，错误的历史引用不能形成循环。
        for (AreaView view : views) {
            if (view.level() == 1) {
                roots.add(view);
                continue;
            }
            List<AreaView> parents = named.get(view.baseName().orElse(null));
            if (parents == null || parents.size() != 1 || parents.get(0).level() != view.level() - 1) continue;
            View parent = (View) parents.get(0);
            ((View) view).link(parent);
            children.computeIfAbsent(parent, ignored -> new ArrayList<>()).add(view);
        }
        areas = Collections.unmodifiableList(views);
        lookup = json == null ? null : ApiIndex.build(json);
    }

    public UUID sessionId() { return session; }
    public long revision() { return revision; }
    public DataSource source() { return source; }
    public DimensionView dimension() { return this; }
    public String id() { return id; }
    public String displayName() { return display; }
    public boolean supportsPolygons() { return lookup != null; }
    public List<AreaView> areas() { return areas; }
    public List<AreaView> findByName(String name) {
        List<AreaView> result = named.get(name);
        return result == null ? Collections.emptyList() : Collections.unmodifiableList(result);
    }

    public Optional<String> color() { return Optional.ofNullable(color); }
    public Optional<String> signature() { return Optional.ofNullable(signature); }
    public Optional<AreaView> findById(UUID id) { return Optional.ofNullable(byId.get(id)); }
    public List<AreaView> members(String name) {
        return Collections.unmodifiableList(groups.getOrDefault(name, Collections.emptyList()));
    }

    private boolean owns(AreaView area) { return area != null && byId.get(area.id()) == area; }

    public Optional<AreaView> parent(AreaView area) {
        return owns(area) ? Optional.ofNullable(((View) area).parent()) : Optional.empty();
    }
    public List<AreaView> children(AreaView area) {
        return Collections.unmodifiableList(children.getOrDefault(area, Collections.emptyList()));
    }
    public List<AreaView> ancestors(AreaView area) {
        List<AreaView> result = new ArrayList<>();
        while ((area = parent(area).orElse(null)) != null) result.add(area);
        return Collections.unmodifiableList(result);
    }
    public List<AreaView> descendants(AreaView area) {
        List<AreaView> result = new ArrayList<>(children(area));
        for (int i = 0; i < result.size(); i++) result.addAll(children(result.get(i)));
        return Collections.unmodifiableList(result);
    }
    public List<AreaView> siblings(AreaView area) {
        if (!owns(area)) return Collections.emptyList();
        List<AreaView> result = new ArrayList<>(area.level() == 1 ? roots : children(((View) area).parent()));
        result.remove(area);
        return Collections.unmodifiableList(result);
    }
    public Optional<AreaView> root(AreaView area) {
        if (!owns(area)) return Optional.empty();
        while (area != null && area.level() > 1) area = ((View) area).parent();
        return Optional.ofNullable(area);
    }

    public AreaLocation locate(double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
            throw new ApiArgumentException(ErrorCode.INVALID_COORDINATES, "Coordinates must be finite");
        List<AreaView> path = new ArrayList<>();
        if (lookup != null) for (int i : lookup.locate(x, y, z)) path.add(areas.get(i));
        return new Location(Collections.unmodifiableList(path));
    }

    private final class Location implements AreaLocation {
        private final List<AreaView> path;

        Location(List<AreaView> path) { this.path = path; }

        public UUID sessionId() { return session; }
        public long revision() { return revision; }
        public DataSource source() { return source; }
        public DimensionView dimension() { return Snapshot.this; }
        public List<AreaView> path() { return path; }
        public Optional<AreaView> leaf() {
            return path.isEmpty() ? Optional.empty() : Optional.of(path.get(path.size() - 1));
        }
        public String displayName() { return leaf().map(AreaView::displayName).orElse(display); }
    }
}
