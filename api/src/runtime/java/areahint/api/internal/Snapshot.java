package areahint.api.internal;


import areahint.api.v1.*;
import areahint.integration.ApiIndex;
import com.google.gson.*;

import java.nio.file.Path;
import java.util.*;

final class Snapshot implements AreaSnapshot, DimensionView {
    private final UUID session;
    private final String id, display;
    private final long revision;
    private final DataSource source;
    private final List<AreaView> areas;
    private final Map<String, List<AreaView>> named = new HashMap<>();
    private final PathLookup lookup;
    final Path file;
    final String json;

    Snapshot(UUID session, long revision, DataSource source, String id, String display, String json, Path file) {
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
                views.add(view);
                named.computeIfAbsent(view.name(), ignored -> new ArrayList<>()).add(view);
            }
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

    public AreaLocation locate(double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
            throw new IllegalArgumentException("Coordinates must be finite");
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
