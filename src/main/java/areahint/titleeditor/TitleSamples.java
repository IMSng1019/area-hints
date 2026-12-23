package areahint.titleeditor;

import java.util.function.Function;
import java.util.function.IntFunction;

/** 试播专用的本地化场景。示例链与实际检测、工程文件和首访状态完全独立。 */
public final class TitleSamples {
    public enum Kind { NORMAL, SHORT, LONG, SURFACE, BROKEN, EMPTY, MULTILINE }
    private TitleSamples() {}

    public static TitleContext create(Function<String, String> translate, int level, Kind kind, String titleStyle) {
        Function<String, String> t = key -> translate.apply("areahint.title_editor.sample_" + key);
        TitleContext.Part dimension = new TitleContext.Part(t.apply("dimension"), "#9CDAFF");
        if (level <= 0) return TitleContext.create("", dimension.text, dimension.color, titleStyle, null, name -> null);
        IntFunction<String> name = n -> n <= 4 ? t.apply(Integer.toString(n))
                : t.apply("level").replace("%s", Integer.toString(n));
        IntFunction<TitleContext.Node> node = n -> {
            boolean leaf = n == level;
            String actual = name.apply(n);
            String surface = null, sub = t.apply("guest");
            if (leaf) {
                switch (kind) {
                    case SHORT: actual = t.apply("short"); break;
                    case LONG: actual = t.apply("long"); break;
                    case SURFACE: surface = t.apply("union"); break;
                    case EMPTY: actual = t.apply("bridge"); sub = null; break;
                    case MULTILINE: sub += "\n" + t.apply("subtitle"); break;
                    default: break;
                }
            }
            return new TitleContext.Node(actual, n, n == 1 ? null : name.apply(n - 1), surface,
                    leaf ? "#FFFFFF" : "#BFE1F4", sub, "#FFE0A3");
        };
        if (kind == Kind.BROKEN) {
            return TitleContext.create("", dimension.text, dimension.color, titleStyle, node.apply(level), key -> null);
        }
        return TitleContext.example(node.apply(level), dimension, titleStyle, node);
    }
}
