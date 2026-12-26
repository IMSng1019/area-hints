package areahint.titleeditor;

import areahint.titleeditor.TitleSvgXml.Element;

import java.awt.BasicStroke;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static areahint.titleeditor.TitleSvgReader.*;

/** 静态 SVG 的可继承绘制属性。只解析可转成编辑器数据的颜色与本文件渐变，不执行 CSS。 */
final class TitleSvgStyle {
    private String fill = "black", stroke = "none", color = "black";
    private double opacity = 1, fillOpacity = 1, strokeOpacity = 1, width = 1;
    private int cap = BasicStroke.CAP_BUTT, join = BasicStroke.JOIN_MITER;
    boolean evenOdd;
    private static final String[] CAPS = {"butt", "round", "square"};
    private static final String[] JOINS = {"miter", "round", "bevel"};

    private static int index(String[] names, String value) {
        for (int i = 0; i < names.length; i++) if (names[i].equals(value)) return i;
        throw unsupported();
    }

    private static String inherit(Element row, String key, String fallback) {
        String value = row.attr(key, fallback);
        return "inherit".equals(value) ? fallback : value;
    }

    TitleSvgStyle child(Element row) {
        TitleSvgStyle next = new TitleSvgStyle();
        next.color = inherit(row, "color", color);
        next.fill = inherit(row, "fill", fill);
        next.stroke = inherit(row, "stroke", stroke);
        next.opacity = opacity * fraction(row.attr("opacity", "1"));
        next.fillOpacity = row.has("fill-opacity") ? fraction(inherit(row, "fill-opacity", String.valueOf(fillOpacity))) : fillOpacity;
        next.strokeOpacity = row.has("stroke-opacity") ? fraction(inherit(row, "stroke-opacity", String.valueOf(strokeOpacity))) : strokeOpacity;
        next.width = row.has("stroke-width") ? length(inherit(row, "stroke-width", String.valueOf(width)), 0) : width;
        if (next.width < 0) throw invalid();
        next.cap = index(CAPS, inherit(row, "stroke-linecap", CAPS[cap]));
        next.join = index(JOINS, inherit(row, "stroke-linejoin", JOINS[join]));
        String rule = inherit(row, "fill-rule", evenOdd ? "evenodd" : "nonzero");
        if (!rule.equals("evenodd") && !rule.equals("nonzero")) throw invalid();
        next.evenOdd = rule.equals("evenodd");
        return next;
    }

    private static int alpha(int value, double factor) {
        return (int) Math.round((value >>> 24) * factor) << 24 | (value & 0xffffff);
    }

    private int rgb(String value) {
        String name = ("currentColor".equalsIgnoreCase(value) ? color : value).toLowerCase(Locale.ROOT);
        if (name.startsWith("#")) {
            String hex = name.substring(1);
            if (!hex.matches("[0-9a-f]{3,8}")) throw invalid();
            if (hex.length() == 3 || hex.length() == 4) {
                StringBuilder expanded = new StringBuilder();
                for (char c : hex.toCharArray()) expanded.append(c).append(c);
                hex = expanded.toString();
            }
            // CSS 透明度写在尾部，编辑器色号写在开头。
            if (hex.length() == 8) hex = hex.substring(6) + hex.substring(0, 6);
            return TitleColor.parse(hex, true);
        }
        if ((name.startsWith("rgb(") || name.startsWith("rgba(")) && name.endsWith(")")) {
            String body = name.substring(name.indexOf('(') + 1, name.length() - 1).trim();
            if (body.length() > 150) throw invalid();
            String[] parts = body.split("[\\s,/]+");
            if (parts.length < 3 || parts.length > 4) throw invalid();
            int result = 0;
            for (int i = 0; i < 3; i++) {
                double unit = length(parts[i], 255);
                if (unit < 0 || unit > 255) throw invalid();
                result = result << 8 | (int) Math.round(unit);
            }
            return alpha(0xff000000 | result, parts.length == 4 ? fraction(parts[3]) : 1);
        }
        switch (name) {
            case "black": return 0xff000000;
            case "white": return 0xffffffff;
            case "red": return 0xffff0000;
            case "blue": return 0xff0000ff;
            case "green": return 0xff008000;
            case "lime": return 0xff00ff00;
            case "yellow": return 0xffffff00;
            case "magenta": case "fuchsia": return 0xffff00ff;
            case "cyan": case "aqua": return 0xff00ffff;
            case "orange": return 0xffffa500;
            case "purple": return 0xff800080;
            case "pink": return 0xffffc0cb;
            case "gold": return 0xffffd700;
            case "silver": return 0xffc0c0c0;
            case "gray": case "grey": return 0xff808080;
            case "navy": return 0xff000080;
            case "teal": return 0xff008080;
            case "olive": return 0xff808000;
            case "maroon": return 0xff800000;
            case "transparent": return 0;
            default: throw unsupported();
        }
    }

    private static double fraction(String text) {
        double value = length(text, 1);
        if (value < 0 || value > 1) throw invalid();
        return value;
    }

    void apply(TitlePath path, TitleSvgReader reader, AffineTransform transform, Rectangle2D bounds, boolean line) {
        path.fill = !line && !"none".equals(fill);
        if (path.fill) {
            if (fill.startsWith("url(") && fill.endsWith(")"))
                gradient(path, reader, reader.xml.resolve(fill.substring(4, fill.length() - 1)), transform, bounds);
            else path.color = alpha(rgb(fill), opacity * fillOpacity);
        }
        path.size = 0;
        if (!"none".equals(stroke) && width > 0) {
            double size = width * Math.sqrt(Math.abs(transform.getDeterminant()));
            path.strokeWidth(size);
            path.stroke = alpha(rgb(stroke), opacity * strokeOpacity);
            path.cap = cap;
            path.join = join;
        }
    }

    static String cap(int code) { return CAPS[code]; }
    static String join(int code) { return JOINS[code]; }

    private static String attribute(List<Element> chain, String key, String fallback) {
        for (Element row : chain) if (row.has(key)) return row.attr(key, fallback);
        return fallback;
    }

    private void gradient(TitlePath path, TitleSvgReader reader, Element gradient,
                          AffineTransform transform, Rectangle2D bounds) {
        List<Element> chain = new ArrayList<>();
        List<Element> stops = new ArrayList<>();
        Set<Element> seen = new HashSet<>();
        Element node = gradient;
        while (node != null) {
            if (!node.tag.equals("linearGradient") && !node.tag.equals("radialGradient")) throw unsupported();
            if (!seen.add(node) || seen.size() > 16) throw limit();
            chain.add(node);
            if (stops.isEmpty()) for (Element child : node.children) {
                if ("stop".equals(child.tag)) stops.add(child);
                else if (!"title".equals(child.tag) && !"desc".equals(child.tag)) throw unsupported();
            }
            node = node.has("href") ? reader.xml.resolve(node.attr("href", "")) : null;
        }
        if (stops.isEmpty()) throw invalid();
        if (stops.size() > TitleGradient.LIMIT + 2) throw limit();
        String units = attribute(chain, "gradientUnits", "objectBoundingBox");
        boolean relative = units.equals("objectBoundingBox");
        if (!relative && !units.equals("userSpaceOnUse")) throw unsupported();
        double w = relative ? 1 : reader.userWidth, h = relative ? 1 : reader.userHeight;
        AffineTransform axis = new AffineTransform(transform);
        if (relative) {
            axis.translate(bounds.getX(), bounds.getY());
            axis.scale(bounds.getWidth(), bounds.getHeight());
        }
        axis.concatenate(transform(attribute(chain, "gradientTransform", "")));
        if ("linearGradient".equals(gradient.tag)) {
            double x = length(attribute(chain, "x1", "0"), w);
            double y = length(attribute(chain, "y1", "0"), h);
            double dx = length(attribute(chain, "x2", "100%"), w) - x;
            double dy = length(attribute(chain, "y2", "0"), h) - y;
            axis.concatenate(new AffineTransform(dx, dy, -dy, dx, x, y));
        } else {
            String cx = attribute(chain, "cx", "50%"), cy = attribute(chain, "cy", "50%");
            double x = length(cx, w), y = length(cy, h);
            double radius = length(attribute(chain, "r", "50%"), Math.hypot(w, h) / Math.sqrt(2));
            if (radius <= 0 || x != length(attribute(chain, "fx", cx), w)
                    || y != length(attribute(chain, "fy", cy), h)) throw unsupported();
            axis.translate(x, y);
            axis.scale(radius, radius);
            path.ramp.geometry = TitleGradient.Geometry.RADIAL;
        }
        String spread = attribute(chain, "spreadMethod", "pad").toUpperCase(Locale.ROOT);
        path.axis = new TitleGradientAxis(axis, TitleGradientAxis.Spread.valueOf(spread));
        path.gradient = true;
        int previous = -1;
        boolean opacityStops = false;
        for (int i = 0; i < stops.size(); i++) {
            Element stop = stops.get(i);
            int at = (int) Math.round(fraction(stop.attr("offset", "0")) * TitleGradient.SCALE);
            if (at <= previous) throw unsupported();
            previous = at;
            int color = alpha(rgb(stop.attr("stop-color", "black")), opacity * fillOpacity);
            int percent = (int) Math.round(fraction(stop.attr("stop-opacity", "1")) * 100);
            opacityStops |= percent != 100;
            if (i == 0) { path.color = color; path.ramp.startAlpha = percent; }
            if (i == stops.size() - 1) { path.end = color; path.ramp.endAlpha = percent; }
            if (at != 0 && at != TitleGradient.SCALE) {
                if (path.ramp.add(at, color) < 0 || path.ramp.addAlpha(at, percent) < 0) throw limit();
            }
        }
        if (!opacityStops) path.ramp.opacity.clear();
    }
}
