package areahint.titleeditor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** 工程只含创作数据。规则引用样式表，多个条件可共用同一套图层与时间轴。 */
public final class TitleProject {
    public static final int MAX_STYLES = 128, MAX_RULES = 512, MAX_LAYERS = 128;
    public enum Mode { REPLACE, CROSSFADE, QUEUE, TEXT, PARALLEL }
    public enum Source { TITLE, CURRENT, UP, LEVEL, TOP, PATH, DIMENSION, SUBTITLE, TEXT }
    public enum Motion { INHERIT, FADE, RISE, STATIC }
    public enum Visit { ANY, FIRST, RETURN }
    public enum Filter {
        ANY, YES, NO;
        boolean accepts(boolean present) { return this == ANY || (this == YES) == present; }
    }

    public static final class Layer {
        public Source source;
        public int n = 1, x, y;
        public boolean real, decoration;
        public float scale = 1;
        public String color, text = "";
        public Motion motion = Motion.INHERIT;

        public Layer(Source source) { this.source = Objects.requireNonNull(source); }

        public Layer copy() {
            Layer copy = new Layer(source);
            copy.n = n;
            copy.x = x;
            copy.y = y;
            copy.real = real;
            copy.decoration = decoration;
            copy.scale = scale;
            copy.color = color;
            copy.text = text;
            copy.motion = motion;
            return copy;
        }

        boolean sameAs(Layer other) {
            return source == other.source && n == other.n && x == other.x && y == other.y
                    && real == other.real && decoration == other.decoration && scale == other.scale
                    && Objects.equals(color, other.color) && text.equals(other.text) && motion == other.motion;
        }
    }

    public static final class Style {
        public TitleTiming timing = TitleTiming.DEFAULT;
        public final List<Layer> layers = new ArrayList<>();

        public Style() {
            layers.add(new Layer(Source.TITLE));
            layers.add(new Layer(Source.SUBTITLE));
        }

        public Style copy() {
            Style copy = new Style();
            copy.timing = timing;
            copy.layers.clear();
            for (Layer layer : layers) copy.layers.add(layer.copy());
            return copy;
        }

        boolean sameLayout(Style other) {
            if (layers.size() != other.layers.size()) return false;
            for (int i = 0; i < layers.size(); i++) {
                if (!layers.get(i).sameAs(other.layers.get(i))) return false;
            }
            return true;
        }
    }

    public static final class Rule {
        public int level = -1, style;
        public Visit visit = Visit.ANY;
        public Filter subtitle = Filter.ANY, surface = Filter.ANY;

        boolean matches(TitleContext context, Visit actual) {
            return (level == -1 || level == context.level()) && (visit == Visit.ANY || visit == actual)
                    && subtitle.accepts(context.hasSubtitle()) && surface.accepts(context.hasSurface());
        }
    }

    public final List<Style> styles = new ArrayList<>();
    public final List<Rule> rules = new ArrayList<>();
    public Mode mode = Mode.REPLACE;
    public int overlapMs = 300, limit = 4, gap = 8;
    public boolean columns, legacyLayout;

    public TitleProject(TitleTiming timing) {
        Style base = new Style();
        base.timing = Objects.requireNonNull(timing);
        styles.add(base);
    }

    public TitleTiming timing() { return styles.get(0).timing; }

    // 回滚输入与后续撤销操作使用独立副本，无需经过 JSON 编解码。
    TitleProject copy() {
        TitleProject next = new TitleProject(timing());
        next.styles.clear();
        for (Style style : styles) next.styles.add(style.copy());
        for (Rule rule : rules) {
            Rule copy = new Rule();
            copy.level = rule.level;
            copy.style = rule.style;
            copy.visit = rule.visit;
            copy.surface = rule.surface;
            copy.subtitle = rule.subtitle;
            next.rules.add(copy);
        }
        next.mode = mode;
        next.gap = gap;
        next.limit = limit;
        next.overlapMs = overlapMs;
        next.columns = columns;
        next.legacyLayout = legacyLayout;
        return next;
    }

    public int match(TitleContext context, Visit visit) {
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i).matches(context, visit)) return i;
        }
        return -1;
    }

    public void removeStyle(int index) {
        if (index <= 0 || index >= styles.size()) return;
        styles.remove(index);
        for (Rule rule : rules) {
            if (rule.style == index) rule.style = 0;
            else if (rule.style > index) rule.style--;
        }
    }

    public boolean hasCustomLayout() {
        Style defaults = new Style();
        for (Style style : styles) if (!style.sameLayout(defaults)) return true;
        return false;
    }

    public boolean advanced() {
        return styles.size() > 1 || !rules.isEmpty() || mode != Mode.REPLACE || overlapMs != 300
                || limit != 4 || gap != 8 || columns || hasCustomLayout();
    }

    // 旧样式指令只临时切回标准主副行，等级条件和每套样式自己的时间不变。
    public Style effectiveStyle(int index) {
        Style style = styles.get(index);
        if (!legacyLayout) return style;
        Style standard = new Style();
        standard.timing = style.timing;
        return standard;
    }

    public JsonObject toJson() { return TitleProjectCodec.write(this); }
    public static TitleProject read(JsonElement raw) { return TitleProjectCodec.read(raw); }
}
