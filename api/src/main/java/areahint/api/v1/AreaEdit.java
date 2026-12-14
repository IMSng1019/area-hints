package areahint.api.v1;

import java.util.Objects;

public final class AreaEdit {
    public enum Kind { RECOLOR, SUBTITLE }

    private final Kind kind;
    private final AreaView target;
    private final String value;

    private AreaEdit(Kind kind, AreaView target, String value) {
        this.kind = kind;
        this.target = Objects.requireNonNull(target);
        this.value = Objects.requireNonNull(value);
    }

    public static AreaEdit recolor(AreaView target, String color) { return new AreaEdit(Kind.RECOLOR, target, color); }
    public static AreaEdit subtitle(AreaView target, String text) { return new AreaEdit(Kind.SUBTITLE, target, text); }
    public Kind kind() { return kind; }
    public AreaView target() { return target; }
    public String value() { return value; }
}
