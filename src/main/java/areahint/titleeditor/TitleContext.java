package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntFunction;

/** 一次进入的只读数据。只沿实际命中链取值，不保留世界、检测器和整个索引。 */
public final class TitleContext {
    public static final class Node {
        private final String name, base, surface, color, subtitle, subtitleColor;
        private final int level;

        public Node(String name, int level, String base, String surface, String color,
                    String subtitle, String subtitleColor) {
            this.name = name;
            this.level = level;
            this.base = base;
            this.surface = blank(surface) ? null : surface;
            this.color = color;
            this.subtitle = TitlePlayback.normalizeSubtitle(subtitle);
            this.subtitleColor = subtitleColor;
        }
    }

    /** 保持路径各段各自的颜色，分隔符也独立测宽。 */
    public static final class Part {
        public final String text, color;

        public Part(String text, String color) {
            this.text = text == null ? "" : text;
            this.color = color == null ? "#FFFFFF" : color;
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Part)) return false;
            Part part = (Part) other;
            return text.equals(part.text) && color.equals(part.color);
        }

        @Override public int hashCode() { return Objects.hash(text, color); }
    }

    private final List<Node> chain;
    private final Part dimension;
    private final boolean full;
    private final IntFunction<Node> example;

    // 试播按需取值，不按输入等级分配数组。
    static TitleContext example(Node current, Part dimension, String titleStyle, IntFunction<Node> lookup) {
        return new TitleContext(Collections.singletonList(current), dimension, titleStyle, lookup);
    }

    private TitleContext(List<Node> chain, Part dimension, String titleStyle) {
        this(chain, dimension, titleStyle, null);
    }

    // 切换工程只改变标题路径的展示策略，真实域名链仍取自本机。
    TitleContext withStyle(String style) { return new TitleContext(chain, dimension, style, example); }

    private TitleContext(List<Node> chain, Part dimension, String titleStyle, IntFunction<Node> example) {
        this.example = example;
        this.chain = chain;
        this.dimension = dimension;
        full = "full".equals(titleStyle) || ("mixed".equals(titleStyle) && level() == 2);
    }

    public static TitleContext create(String dimensionId, String dimensionName, String dimensionColor,
                                      String titleStyle, Node current, Function<String, Node> lookup) {
        List<Node> chain = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        // 等级再大也只按找到的父节点分配空间。重复名、错级和缺失都不能跨过去继续查。
        while (current != null && current.level > 0 && !blank(current.name) && seen.add(current.name)) {
            chain.add(current);
            if (current.level == 1 || blank(current.base) || seen.contains(current.base)) break;
            Node parent = lookup.apply(current.base);
            if (parent == null || parent.level != current.level - 1 || !current.base.equals(parent.name)) break;
            current = parent;
        }
        return new TitleContext(chain, new Part(blank(dimensionName) ? dimensionId : dimensionName, dimensionColor), titleStyle);
    }

    private static boolean blank(String value) {
        if (value == null) return true;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!Character.isWhitespace(c) && !Character.isSpaceChar(c)) return false;
        }
        return true;
    }

    // 普通域名等级仅为正整数，规则用 0 单独表示 0.5 级维度域名。
    public int level() { return chain.isEmpty() ? 0 : chain.get(0).level; }
    public boolean hasSubtitle() { return !chain.isEmpty() && chain.get(0).subtitle != null; }
    public boolean hasSurface() { return !chain.isEmpty() && chain.get(0).surface != null; }

    public String value(Layer layer) {
        List<Part> parts = parts(layer);
        if (parts.isEmpty()) return null;
        StringBuilder text = new StringBuilder();
        for (Part part : parts) text.append(part.text);
        return text.toString();
    }

    public List<Part> parts(Layer layer) {
        if ((layer.source == Source.LEVEL || layer.source == Source.UP) && layer.n < 1) return Collections.emptyList();
        if (layer.source == Source.TEXT) return single(layer, layer.text, null);
        if (layer.source == Source.DIMENSION || (chain.isEmpty() && layer.source == Source.TITLE)) {
            return single(layer, dimension.text, dimension.color);
        }
        if (chain.isEmpty()) return Collections.emptyList();
        Node current = chain.get(0);
        switch (layer.source) {
            case SUBTITLE: return single(layer, current.subtitle, current.subtitleColor);
            case UP: return at(layer, layer.n);
            case LEVEL: return at(layer, current.level - layer.n);
            case TOP: return at(layer, current.level - 1);
            case CURRENT: return at(layer, 0);
            case TITLE:
                if (!full) return at(layer, 0);
                break;
            case PATH:
                // 缺少祖先时不能把局部链标成完整路径。
                if (example == null && chain.size() != current.level) return Collections.emptyList();
                break;
            default: return Collections.emptyList();
        }
        List<Part> path = new ArrayList<>();
        for (int i = (example == null ? chain.size() : level()) - 1; i >= 0; i--) {
            if (example != null && level() > 64 && i == level() - 5) {
                // 极深的模拟路径略去中段，按级取值和实际检测链不受限制。
                path.add(new Part("…", layer.color));
                i = 3;
            }
            if (!path.isEmpty()) path.add(new Part("·", layer.color));
            path.add(part(layer, example == null ? chain.get(i) : example.apply(level() - i)));
        }
        return path;
    }

    private List<Part> at(Layer layer, int offset) {
        if (example != null && offset >= 0 && offset < level()) {
            return Collections.singletonList(part(layer, example.apply(level() - offset)));
        }
        if (offset < 0 || offset >= chain.size()) return Collections.emptyList();
        return Collections.singletonList(part(layer, chain.get(offset)));
    }

    private static Part part(Layer layer, Node node) {
        return new Part(layer.real || node.surface == null ? node.name : node.surface,
                layer.color == null ? node.color : layer.color);
    }

    private static List<Part> single(Layer layer, String value, String color) {
        if (blank(value)) return Collections.emptyList();
        return Collections.singletonList(new Part(value, layer.color == null ? color : layer.color));
    }
}
