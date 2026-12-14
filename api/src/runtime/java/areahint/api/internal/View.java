package areahint.api.internal;


import areahint.api.v1.*;
import com.google.gson.*;

import java.util.*;

// 独立持有原始记录的只读引用，所有可变的集合均只在构造时填充。
final class View implements AreaView {
    final int ordinal;
    final JsonObject extensions;
    final JsonObject row;
    private final UUID id;
    private View parent;
    void link(View parent) { this.parent = parent; }
    View parent() { return parent; }
    public UUID id() { return id; }
    private final String dimension;
    private final List<Vertex> vertices;
    private final List<String> signatures;
    private final Bounds bounds;
    private final OptionalDouble low, high;

    View(String dimension, int ordinal, JsonObject row) {
        this.dimension = dimension;
        this.ordinal = ordinal;
        this.row = row;
        if (name().trim().isEmpty() || level() < 1) throw new IllegalArgumentException("Invalid area");
        UUID stored = AreaIds.read(row);
        String fallback = dimension + "/" + ordinal + "/" + name();
        id = stored == null ? UUID.nameUUIDFromBytes(fallback.getBytes(java.nio.charset.StandardCharsets.UTF_8)) : stored;
        extensions = object("extensions");
        List<Vertex> points = new ArrayList<>();
        double x0 = Double.POSITIVE_INFINITY, x1 = Double.NEGATIVE_INFINITY, z0 = x0, z1 = x1;
        for (JsonElement e : row.getAsJsonArray("vertices")) {
            double x = e.isJsonArray() ? e.getAsJsonArray().get(0).getAsDouble() : e.getAsJsonObject().get("x").getAsDouble();
            double z = e.isJsonArray() ? e.getAsJsonArray().get(1).getAsDouble() : e.getAsJsonObject().get("z").getAsDouble();
            if (!Double.isFinite(x) || !Double.isFinite(z)) throw new IllegalArgumentException("Invalid vertex");
            x0 = Math.min(x0, x);
            z0 = Math.min(z0, z);
            x1 = Math.max(x1, x);
            z1 = Math.max(z1, z);
            points.add(new Vertex(x, z));
        }
        if (points.size() < 3) throw new IllegalArgumentException("Invalid polygon");
        vertices = Collections.unmodifiableList(points);
        bounds = new Bounds(x0, z0, x1, z1);
        low = altitude("min");
        high = altitude("max");
        Set<String> names = new LinkedHashSet<>();
        text("signature").ifPresent(name -> names.add(name.trim()));
        if (row.has("signatures") && row.get("signatures").isJsonArray()) {
            for (JsonElement e : row.getAsJsonArray("signatures"))
                if (e.isJsonPrimitive() && !e.getAsString().trim().isEmpty()) names.add(e.getAsString().trim());
        }
        signatures = Collections.unmodifiableList(new ArrayList<>(names));
    }

    private JsonObject object(String key) {
        return row.has(key) && row.get(key).isJsonObject() ? row.getAsJsonObject(key) : null;
    }

    private OptionalDouble altitude(String key) {
        JsonObject range = object("altitude");
        if (range == null || !range.has(key) || range.get(key).isJsonNull()) return OptionalDouble.empty();
        return OptionalDouble.of(range.get(key).getAsDouble());
    }

    private Optional<String> text(String key) {
        JsonElement value = row.get(key);
        if (value == null || !value.isJsonPrimitive() || value.getAsString().trim().isEmpty()) return Optional.empty();
        return Optional.of(value.getAsString());
    }

    public String dimensionId() { return dimension; }
    public String name() { return row.get("name").getAsString(); }
    public int level() { return row.get("level").getAsBigDecimal().intValueExact(); }
    public Optional<String> baseName() { return text("base-name"); }
    public Optional<String> surfaceName() { return text("surfacename"); }
    public String displayName() { return surfaceName().orElse(name()); }
    public String color() { return text("color").orElse("#FFFFFF"); }
    public Optional<String> subtitle() { return text("subtitle"); }
    public Optional<String> subtitleColor() { return text("subtitlecolor"); }
    public Optional<String> gamemode() { return text("gamemode"); }
    public String type() { return text("type").orElse("rural"); }
    public List<Vertex> vertices() { return vertices; }
    public List<String> signatures() { return signatures; }
    public Bounds bounds() { return bounds; }
    public OptionalDouble minY() { return low; }
    public OptionalDouble maxY() { return high; }
}
