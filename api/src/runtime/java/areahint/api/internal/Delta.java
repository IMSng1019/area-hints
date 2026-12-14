package areahint.api.internal;

import areahint.api.v1.*;
import com.google.gson.*;
import java.util.*;

// 首次加载只有快照通知。之后用永久 ID 匹配，避免把改名误当作删除再创建。
final class Delta implements AreaChange {
    private final Snapshot previous, current;
    private final View before, after;
    private final Set<Kind> kinds = EnumSet.noneOf(Kind.class);
    private final Map<String, Set<String>> fields = new LinkedHashMap<>();
    private final Set<String> keys = new LinkedHashSet<>();
    private final Origin source;
    private final UUID actor;
    private List<AreaView> split = Collections.emptyList();

    private Delta(Snapshot previous, Snapshot current, AreaView before, AreaView after, Origin source, UUID actor) {
        this.previous = previous;
        this.current = current;
        this.before = (View) before;
        this.after = (View) after;
        this.source = source;
        this.actor = actor;
    }

    static void emit(Listeners<AreaChange> callbacks, Snapshot previous, Snapshot current, Origin source, UUID actor, boolean splitting) {
        if (previous == null || callbacks.empty()) return;
        Delta dim = new Delta(previous, current, null, null, source, actor);
        if (!previous.displayName().equals(current.displayName())) dim.keys.add("displayName");
        if (!previous.color().equals(current.color())) dim.keys.add("color");
        if (!previous.signature().equals(current.signature())) dim.keys.add("signature");
        if (!dim.keys.isEmpty()) {
            dim.kinds.add(Kind.DIMENSION);
            callbacks.emit(dim);
        }
        List<AreaView> created = new ArrayList<>();
        for (AreaView area : current.areas()) if (!previous.findById(area.id()).isPresent()) created.add(area);
        for (AreaView old : previous.areas()) {
            AreaView next = current.findById(old.id()).orElse(null);
            Delta delta = new Delta(previous, current, old, next, source, actor);
            if (next == null) {
                delta.kinds.add(Kind.DELETED);
                if (splitting && created.size() >= 2) {
                    delta.kinds.add(Kind.SPLIT);
                    delta.split = Collections.unmodifiableList(created);
                }
            } else delta.compare();
            if (!delta.kinds.isEmpty()) callbacks.emit(delta);
        }
        for (AreaView added : created) {
            Delta delta = new Delta(previous, current, null, added, source, actor);
            delta.kinds.add(Kind.CREATED);
            callbacks.emit(delta);
        }
    }

    private static JsonObject object(JsonElement value) {
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
    }

    private static Set<String> keys(JsonObject a, JsonObject b) {
        Set<String> result = new LinkedHashSet<>();
        for (Map.Entry<String,JsonElement> e : a.entrySet()) result.add(e.getKey());
        for (Map.Entry<String,JsonElement> e : b.entrySet()) result.add(e.getKey());
        // Gson 旧版本以 double 比较数字，Long 字段必须使用精确的数字原文。
        result.removeIf(key -> Objects.equals(Objects.toString(a.get(key), null), Objects.toString(b.get(key), null)));
        return result;
    }

    private void compare() {
        keys.addAll(keys(before.row, after.row));
        if (keys.contains("name")) kinds.add(Kind.RENAMED);
        if (keys.contains("base-name") || keys.contains("level")) kinds.add(Kind.HIERARCHY);
        if (keys.contains("vertices") || keys.contains("second-vertices") || keys.contains("altitude")) kinds.add(Kind.BOUNDARY);
        if (keys.contains("extensions")) {
            JsonObject a = object(before.extensions), b = object(after.extensions);
            for (String owner : keys(a, b)) {
                Set<String> names = keys(object(a.get(owner)), object(b.get(owner)));
                if (!names.isEmpty()) fields.put(owner, Collections.unmodifiableSet(names));
            }
            if (!fields.isEmpty()) kinds.add(Kind.FIELD);
        }
        if (keys.size() > (keys.contains("extensions") ? 1 : 0)) kinds.add(Kind.UPDATED);
    }

    public Set<Kind> kinds() { return Collections.unmodifiableSet(kinds); }
    public Origin origin() { return source; }
    public Optional<UUID> actor() { return Optional.ofNullable(actor); }
    public Optional<AreaView> before() { return Optional.ofNullable(before); }
    public Optional<AreaView> after() { return Optional.ofNullable(after); }
    public AreaSnapshot previous() { return previous; }
    public AreaSnapshot current() { return current; }
    public Set<String> changedKeys() { return Collections.unmodifiableSet(keys); }
    public Map<String, Set<String>> changedFields() { return Collections.unmodifiableMap(fields); }
    public List<AreaView> splitResults() { return split; }
}
