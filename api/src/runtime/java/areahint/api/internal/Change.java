package areahint.api.internal;


import areahint.api.v1.*;
import java.util.*;

final class Change implements PlayerAreaChange {
    private final UUID id;
    private final ChangeCause cause;
    private final AreaLocation before, after;
    private final List<AreaView> left, entered;

    Change(UUID id, ChangeCause cause, AreaLocation before, AreaLocation after) {
        this.id = id;
        this.cause = cause;
        this.before = before;
        this.after = after;
        List<AreaView> a = before == null ? Collections.emptyList() : before.path();
        List<AreaView> b = after == null ? Collections.emptyList() : after.path();
        int common = 0;
        // 跨维度时同名也要触发离开和进入，共同上级留在原位。
        while (common < a.size() && common < b.size()
                && a.get(common).dimensionId().equals(b.get(common).dimensionId())
                && a.get(common).id().equals(b.get(common).id())
                && a.get(common).name().equals(b.get(common).name())) common++;
        List<AreaView> removed = new ArrayList<>(a.subList(common, a.size()));
        Collections.reverse(removed);
        left = Collections.unmodifiableList(removed);
        entered = Collections.unmodifiableList(new ArrayList<>(b.subList(common, b.size())));
    }

    public UUID playerId() { return id; }
    public ChangeCause cause() { return cause; }
    public Optional<AreaLocation> before() { return Optional.ofNullable(before); }
    public Optional<AreaLocation> after() { return Optional.ofNullable(after); }
    public List<AreaView> left() { return left; }
    public List<AreaView> entered() { return entered; }
}
