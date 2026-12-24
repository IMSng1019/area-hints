package areahint.titleeditor;

import java.util.function.Function;
import java.util.function.IntFunction;

/** 试播专用的本地化场景。示例链与实际检测、工程文件和首访状态完全独立。 */
public final class TitleSamples {
    public enum Kind {
        NORMAL, SHORT, LONG, SURFACE, BROKEN, EMPTY, MULTILINE, WIDE,
        ONE, TWO, THREE, SEVEN, LANGUAGES, COMBINING, CODES, GLYPH
    }
    private TitleSamples() {}

    public static TitleContext create(Function<String, String> translate, int level, Kind kind, String titleStyle) {
        return create(translate, level, kind, titleStyle, null, null);
    }

    static TitleContext create(Function<String, String> translate, int level, Kind kind, String titleStyle,
                               String previewName, String previewSubtitle) {
        Function<String, String> t = key -> translate.apply("areahint.title_editor.sample_" + key);
        TitleContext.Part dimension = new TitleContext.Part(t.apply("dimension"), "#9CDAFF");
        if (level <= 0) return TitleContext.create("", dimension.text, dimension.color, titleStyle, null, name -> null);
        IntFunction<String> name = n -> n <= 4 ? t.apply(Integer.toString(n))
                : t.apply("level").replace("%s", Integer.toString(n));
        IntFunction<TitleContext.Node> node = n -> {
            boolean leaf = n == level;
            String actual = name.apply(n);
            String surface = null, sub = t.apply("guest");
            if (leaf && previewName != null) {
                actual = previewName;
                sub = previewSubtitle;
            } else if (leaf) {
                switch (kind) {
                    case SHORT: actual = t.apply("short"); break;
                    case LONG: actual = t.apply("long"); break;
                    case SURFACE: surface = t.apply("union"); break;
                    case EMPTY: actual = t.apply("bridge"); sub = null; break;
                    case MULTILINE: sub += "\n" + t.apply("subtitle"); break;
                    // 这些输入只构造临时域名，编辑器和 HUD 均从绑定后的文字计算动画。
                    case ONE: actual = t.apply("one"); break;
                    case TWO: actual = t.apply("two"); break;
                    case THREE: actual = t.apply("three"); break;
                    case SEVEN: actual = t.apply("seven"); break;
                    case WIDE:
                        String block = t.apply("long");
                        StringBuilder wide = new StringBuilder(block);
                        for (int i = 0; i < 11; i++) wide.append(" · ").append(block);
                        actual = wide.toString();
                        break;
                    case LANGUAGES: actual = "川港 · Côte · 나루 · Север · 港町"; break;
                    case COMBINING: actual = "Cafe\u0301 · A\u030A · 👩🏽‍🚀 · 🇯🇵"; break;
                    case CODES: actual = "§6" + t.apply("short") + "§r · §b§l" + t.apply("bridge") + "§r"; break;
                    case GLYPH: actual = t.apply("short") + " 𠀀 \uD884\uDF50 🏔"; break;
                    default: break;
                }
            }
            return new TitleContext.Node(actual, n, n == 1 ? null : name.apply(n - 1), surface,
                    leaf ? "#FFFFFF" : "#BFE1F4", sub, "#FFE0A3");
        };
        if (previewName == null && kind == Kind.BROKEN) {
            return TitleContext.create("", dimension.text, dimension.color, titleStyle, node.apply(level), key -> null);
        }
        TitleContext.Node current = node.apply(level);
        return TitleContext.example(current, dimension, titleStyle, n -> n == level ? current : node.apply(n));
    }
}
