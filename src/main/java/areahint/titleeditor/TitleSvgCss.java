package areahint.titleeditor;

import areahint.titleeditor.TitleSvgXml.Element;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** 只匹配 SVG 图形本身的标签、ID 和类名，没有脚本、远程样式表或运行时 CSS 解释器。 */
final class TitleSvgCss {
    private final List<Rule> rules = new ArrayList<>();

    private static final class Rule {
        final String tag, id, name;
        final Map<String, String> values;
        final int weight;

        Rule(String selector, Map<String, String> values) {
            if (selector.length() > 255 || !selector.matches("(?:[a-zA-Z]+|\\*)?([.#][\\p{L}\\p{N}_-]+)?")
                    || selector.isEmpty()) throw TitleSvgReader.unsupported();
            int split = Math.max(selector.indexOf('#'), selector.indexOf('.'));
            tag = split == -1 ? selector : selector.substring(0, split);
            id = selector.indexOf('#') >= 0 ? selector.substring(split + 1) : null;
            name = selector.indexOf('.') >= 0 ? selector.substring(split + 1) : null;
            this.values = values;
            weight = (id != null ? 100 : name != null ? 10 : 0) + (tag.isEmpty() || tag.equals("*") ? 0 : 1);
        }

        boolean matches(Element element, String classes) {
            if (!tag.isEmpty() && !tag.equals("*") && !tag.equals(element.tag)) return false;
            if (id != null && !id.equals(element.attr("id", ""))) return false;
            return name == null || classes.contains(" " + name + " ");
        }
    }

    TitleSvgCss(String text) {
        StringBuilder clean = new StringBuilder();
        int from = 0;
        while (from < text.length()) {
            int start = text.indexOf("/*", from);
            if (start < 0) { clean.append(text, from, text.length()); break; }
            int end = text.indexOf("*/", start + 2);
            if (end < 0) throw TitleSvgReader.invalid();
            clean.append(text, from, start);
            from = end + 2;
        }
        text = clean.toString();
        if (text.indexOf('@') >= 0 || text.indexOf('\\') >= 0) throw TitleSvgReader.unsupported();
        from = 0;
        while (from < text.length()) {
            int start = text.indexOf('{', from);
            if (start < 0 && text.substring(from).trim().isEmpty()) break;
            int end = text.indexOf('}', start + 1);
            if (start < 0 || end < 0) throw TitleSvgReader.invalid();
            Map<String, String> declarations = declarations(text.substring(start + 1, end));
            for (String selector : text.substring(from, start).split(",")) {
                if (rules.size() >= 256) throw TitleSvgReader.limit();
                rules.add(new Rule(selector.trim(), declarations));
            }
            from = end + 1;
        }
        rules.sort(Comparator.comparingInt(rule -> rule.weight));
    }

    static Map<String, String> declarations(String style) {
        if (style.length() > 8192) throw TitleSvgReader.limit();
        Element target = new Element("style");
        for (String rule : style.split(";")) {
            if (rule.trim().isEmpty()) continue;
            int colon = rule.indexOf(':');
            if (colon <= 0) throw TitleSvgReader.invalid();
            String key = rule.substring(0, colon).trim().toLowerCase(java.util.Locale.ROOT);
            if (!TitleSvgXml.property(key) && !"clip-path".equals(key)) throw TitleSvgReader.unsupported();
            TitleSvgXml.attribute(target, key, rule.substring(colon + 1).trim());
        }
        return target.attributes;
    }

    void apply(Element node) {
        String classes = " " + node.attr("class", "").replaceAll("\\s+", " ") + " ";
        for (Rule rule : rules) if (rule.matches(node, classes)) node.attributes.putAll(rule.values);
        if (node.inline != null) node.attributes.putAll(declarations(node.inline));
        for (Element child : node.children) apply(child);
    }
}
