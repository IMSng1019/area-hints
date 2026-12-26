package areahint.titleeditor;

import areahint.titleeditor.TitleArtwork.Plane;
import areahint.titleeditor.TitleSvgPath.Numbers;
import areahint.titleeditor.TitleSvgXml.Element;

import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Collections;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** SVG 视口、分组与局部复用。只构建路径数据，导入时不把文件放进 PNG 或声音素材目录。 */
final class TitleSvgReader {
    final TitleSvgXml xml;
    double userWidth, userHeight;
    private final TitleArtwork art;
    private final AffineTransform viewport;
    private final Set<Element> visiting = new HashSet<>();
    private int visits, paths, nodes;
    private Plane common;

    static IllegalArgumentException invalid() { return new IllegalArgumentException("svg_invalid"); }
    static IllegalArgumentException unsupported() { return new IllegalArgumentException("svg_unsupported"); }
    static IllegalArgumentException limit() { return new IllegalArgumentException("svg_limit"); }

    TitleSvgReader(TitleSvgXml xml, int targetWidth, int targetHeight) {
        this.xml = xml;
        Element svg = xml.root;
        double left = 0, top = 0, w = 300, h = 150;
        if (svg.has("viewBox")) {
            Numbers box = new Numbers(svg.attr("viewBox", ""));
            left = box.number();
            top = box.number();
            w = box.number();
            h = box.number();
            if (box.more() || w <= 0 || h <= 0) throw invalid();
        }
        double width = length(svg.attr("width", "100%"), w);
        double height = length(svg.attr("height", "100%"), h);
        if (width <= 0 || height <= 0) throw invalid();
        userWidth = svg.has("viewBox") ? w : width;
        userHeight = svg.has("viewBox") ? h : height;
        if (targetWidth == 0) {
            double scale = Math.min(1, TitleArtwork.MAX_SIZE / Math.max(width, height));
            targetWidth = Math.max(1, (int) Math.round(width * scale));
            targetHeight = Math.max(1, (int) Math.round(height * scale));
        }
        art = new TitleArtwork(targetWidth, targetHeight);
        viewport = fit(width, height, targetWidth, targetHeight);
        align(svg, viewport, left, top, width, height);
    }

    private void align(Element svg, AffineTransform viewport, double left, double top, double width, double height) {
        double sx = width / userWidth, sy = height / userHeight;
        String align = svg.attr("preserveAspectRatio", "xMidYMid meet").trim().replaceAll("\\s+", " ");
        if (!align.equals("none")) {
            if (!align.matches("x(Min|Mid|Max)Y(Min|Mid|Max)( meet)?")) throw unsupported();
            sx = sy = Math.min(sx, sy);
            double u = align.contains("xMin") ? 0 : align.contains("xMax") ? 1 : .5;
            double v = align.contains("YMin") ? 0 : align.contains("YMax") ? 1 : .5;
            viewport.translate((width - userWidth * sx) * u, (height - userHeight * sy) * v);
        }
        viewport.scale(sx, sy);
        viewport.translate(-left, -top);
    }

    static AffineTransform fit(double w, double h, int width, int height) {
        double scale = Math.min(width / w, height / h);
        return new AffineTransform(scale, 0, 0, scale, (width - w * scale) / 2, (height - h * scale) / 2);
    }

    static double length(String text, double extent) {
        Numbers numbers = new Numbers(text);
        double n = numbers.number();
        if (numbers.take('%')) {
            if (extent <= 0) throw unsupported();
            n *= extent / 100;
        } else if (numbers.take('p') && !numbers.take('x')) throw unsupported();
        if (numbers.more()) throw unsupported();
        if (!Double.isFinite(n) || Math.abs(n) > 1e7) throw invalid();
        return n;
    }

    static AffineTransform transform(String text) {
        Numbers input = new Numbers(text);
        AffineTransform result = new AffineTransform();
        int count = 0;
        while (input.more()) {
            if (++count > 32) throw limit();
            String operation = input.word();
            input.spaces();
            if (!input.take('(')) throw invalid();
            double[] args = new double[6];
            int n = 0;
            input.spaces();
            while (!input.take(')')) {
                if (n >= args.length) throw invalid();
                args[n++] = input.number();
                input.spaces();
            }
            if ("matrix".equals(operation) && n == 6) result.concatenate(new AffineTransform(args));
            else if ("translate".equals(operation) && (n == 1 || n == 2)) result.translate(args[0], args[1]);
            else if ("scale".equals(operation) && (n == 1 || n == 2)) result.scale(args[0], n == 1 ? args[0] : args[1]);
            else if ("rotate".equals(operation) && (n == 1 || n == 3))
                result.rotate(Math.toRadians(args[0]), args[1], args[2]);
            else if ("skewX".equals(operation) && n == 1) result.shear(Math.tan(Math.toRadians(args[0])), 0);
            else if ("skewY".equals(operation) && n == 1) result.shear(0, Math.tan(Math.toRadians(args[0])));
            else throw unsupported();
            input.spaces();
            input.take(',');
        }
        return result;
    }

    TitleArtwork read() {
        visit(xml.root, viewport, new TitleSvgStyle());
        if (art.layers.isEmpty()) throw new IllegalArgumentException("svg_empty");
        return art;
    }

    private void visit(Element node, AffineTransform parent, TitleSvgStyle inherited) {
        if (++visits > 2048 || visiting.size() >= 32) throw limit();
        if (!visiting.add(node)) throw invalid();
        try {
            if ("none".equals(node.attr("display", "")) || "hidden".equals(node.attr("visibility", ""))) return;
            if (node.has("color-interpolation")
                    && !"sRGB".equals(node.attr("color-interpolation", ""))) throw unsupported();
            TitleSvgStyle style = inherited.child(node);
            AffineTransform matrix = new AffineTransform(parent);
            matrix.concatenate(transform(node.attr("transform", "")));
            double determinant = matrix.getDeterminant();
            if (!Double.isFinite(determinant) || Math.abs(determinant) < 1e-14) throw invalid();
            String ref = node.attr("clip-path", "none");
            boolean luminance = !node.attr("mask", "none").equals("none");
            if (luminance) {
                if (!ref.equals("none")) throw unsupported();
                ref = node.attr("mask", "");
            }
            int first = art.layers.size();
            if (!ref.equals("none")) common = null;
            switch (node.tag) {
                case "svg": case "g":
                    for (Element child : node.children) visit(child, matrix, style);
                    break;
                case "defs": case "title": case "desc": case "metadata": case "linearGradient":
                case "radialGradient": case "clipPath": case "mask": case "style": case "symbol": return;
                case "use":
                    matrix.translate(x(node, "x"), y(node, "y"));
                    Element child = xml.resolve(node.attr("href", ""));
                    if (child.tag.equals("symbol")) symbol(node, child, matrix, style);
                    else visit(child, matrix, style);
                    break;
                default: shape(node, matrix, style);
            }
            if (!ref.equals("none")) {
                if (!ref.startsWith("url(#") || !ref.endsWith(")")) throw unsupported();
                clip(xml.resolve(ref.substring(4, ref.length() - 1)), matrix, first, luminance);
                common = null;
            }
        } finally { visiting.remove(node); }
    }

    private void symbol(Element use, Element symbol, AffineTransform parent, TitleSvgStyle inherited) {
        if (!visiting.add(symbol) || symbol.has("clip-path") || symbol.has("mask")) throw unsupported();
        double w = userWidth, h = userHeight;
        try {
            AffineTransform matrix = new AffineTransform(parent);
            if (symbol.has("viewBox")) {
                Numbers values = new Numbers(symbol.attr("viewBox", ""));
                double x = values.number(), y = values.number();
                userWidth = values.number();
                userHeight = values.number();
                if (values.more() || userWidth <= 0 || userHeight <= 0) throw invalid();
                double width = length(use.attr("width", "100%"), w), height = length(use.attr("height", "100%"), h);
                if (width <= 0 || height <= 0) throw invalid();
                align(symbol, matrix, x, y, width, height);
            }
            matrix.concatenate(transform(symbol.attr("transform", "")));
            TitleSvgStyle style = inherited.child(symbol);
            for (Element child : symbol.children) visit(child, matrix, style);
        } finally {
            userWidth = w;
            userHeight = h;
            visiting.remove(symbol);
        }
    }

    // 每次裁剪先隔离本组的图层，再添加可改节点的白色蒙版。多个兄弟轮廓按并集合成。
    private void clip(Element definition, AffineTransform parent, int first, boolean luminance) {
        if (!definition.tag.equals(luminance ? "mask" : "clipPath") || definition.has("clip-path") || definition.has("mask"))
            throw unsupported();
        String units = definition.attr(luminance ? "maskContentUnits" : "clipPathUnits", "userSpaceOnUse");
        if (luminance && (definition.has("x") || definition.has("y") || definition.has("width") || definition.has("height"))) {
            boolean user = definition.attr("maskUnits", "objectBoundingBox").equals("userSpaceOnUse");
            double width = user ? userWidth : 1, height = user ? userHeight : 1;
            double left = length(definition.attr("x", "-10%"), width);
            double top = length(definition.attr("y", "-10%"), height);
            if (left > 0 || top > 0 || left + length(definition.attr("width", "120%"), width) < width
                    || top + length(definition.attr("height", "120%"), height) < height) throw unsupported();
        }
        AffineTransform matrix = new AffineTransform(parent);
        double w = userWidth, h = userHeight;
        if (first == art.layers.size()) return;
        if (units.equals("objectBoundingBox")) {
            Rectangle2D bounds = null;
            for (Plane plane : art.layers.subList(first, art.layers.size())) for (int i = 0; i < plane.count(); i++) {
                Rectangle2D next = TitleSvgPath.bounds(plane.path(i).geometry());
                if (bounds == null) bounds = next;
                else bounds.add(next);
            }
            if (bounds == null || bounds.isEmpty()) throw invalid();
            matrix = new AffineTransform(bounds.getWidth(), 0, 0, bounds.getHeight(), bounds.getX(), bounds.getY());
            userWidth = userHeight = 1;
        } else if (!units.equals("userSpaceOnUse")) throw unsupported();
        List<TitlePath> mask = new ArrayList<>();
        TitleSvgStyle style = new TitleSvgStyle().child(definition);
        try {
            matrix.concatenate(transform(definition.attr("transform", "")));
            for (Element node : definition.children) {
                if (node.has("clip-path") || node.has("mask")) throw unsupported();
                AffineTransform transform = new AffineTransform(matrix);
                transform.concatenate(transform(node.attr("transform", "")));
                boolean odd = "evenodd".equals(node.attr("clip-rule", definition.attr("clip-rule", "nonzero")));
                List<Path2D.Double> shapes = geometry(node);
                if (!mask.isEmpty() && shapes.size() > 1) throw unsupported();
                if (shapes.size() > 1) sortContours(shapes);
                for (int i = 0; i < shapes.size(); i++) {
                    if (mask.size() == TitleArtwork.MAX_PATHS) throw limit();
                    TitlePath path = TitleSvgPath.map(shapes.get(i), transform, art);
                    if (luminance) {
                        // 只接受可无损表达的黑白形状，不把半透明或彩色蒙版误当成纯白。
                        style.child(node).apply(path, this, transform, TitleSvgPath.bounds(shapes.get(i)), node.tag.equals("line"));
                        if (path.gradient || !path.fill && path.closed || path.fill && path.size > 0 && path.color != path.stroke)
                            throw unsupported();
                        if (!path.fill && path.size == 0) continue;
                        int paint = path.fill ? path.color : path.stroke;
                        if (paint == 0xff000000) {
                            if (mask.isEmpty()) continue;
                            path.operation = TitlePath.Operation.SUBTRACT;
                        } else if (paint != 0xffffffff) throw unsupported();
                    } else {
                        path.size = 0;
                        path.closed = path.fill = true;
                    }
                    path.mode = TitlePath.Mode.MASK;
                    if (i > 0) path.operation = operation(shapes, i, odd);
                    mask.add(path);
                }
            }
        } finally {
            userWidth = w;
            userHeight = h;
        }
        if (mask.isEmpty()) throw unsupported();
        for (Plane layer : art.layers.subList(first, art.layers.size())) {
            if (layer.has(TitlePath.Mode.MASK)) throw unsupported();
            if (layer.count() + mask.size() > TitleArtwork.MAX_PATHS) throw limit();
            for (TitlePath shape : mask) {
                if (++paths > 256 || (nodes += shape.nodes.size()) > 8192) throw limit();
                layer.add(shape.copy());
            }
        }
    }

    private double x(Element node, String key) { return length(node.attr(key, "0"), userWidth); }
    private double y(Element node, String key) { return length(node.attr(key, "0"), userHeight); }

    private List<Path2D.Double> geometry(Element node) {
        Path2D.Double result = new Path2D.Double();
        switch (node.tag) {
            case "path": return TitleSvgPath.parse(node.attr("d", ""));
            case "polygon": case "polyline":
                return Collections.singletonList(TitleSvgPath.points(node.attr("points", ""), node.tag.equals("polygon")));
            case "line":
                result.moveTo(x(node, "x1"), y(node, "y1"));
                result.lineTo(x(node, "x2"), y(node, "y2"));
                break;
            case "rect": {
                double w = x(node, "width"), h = y(node, "height");
                double rx = node.has("rx") ? x(node, "rx") : y(node, "ry");
                double ry = node.has("ry") ? y(node, "ry") : rx;
                if (w < 0 || h < 0 || rx < 0 || ry < 0) throw invalid();
                if (w == 0 || h == 0) return Collections.emptyList();
                double a = x(node, "x"), b = y(node, "y");
                if (rx > 0 && ry > 0)
                    result.append(new RoundRectangle2D.Double(a, b, w, h, Math.min(w, 2 * rx), Math.min(h, 2 * ry)), false);
                else result.append(new Rectangle2D.Double(a, b, w, h), false);
                break;
            }
            case "circle": case "ellipse": {
                boolean circle = node.tag.equals("circle");
                double rx = circle ? length(node.attr("r", "0"), Math.hypot(userWidth, userHeight) / Math.sqrt(2))
                        : x(node, "rx");
                double ry = circle ? rx : y(node, "ry");
                if (rx < 0 || ry < 0) throw invalid();
                if (rx == 0 || ry == 0) return Collections.emptyList();
                result.append(new Ellipse2D.Double(x(node, "cx") - rx, y(node, "cy") - ry, 2 * rx, 2 * ry), false);
                break;
            }
            default: throw unsupported();
        }
        return Collections.singletonList(result);
    }

    private Plane layer() {
        if (art.layers.size() >= TitleArtwork.MAX_LAYERS) throw limit();
        Plane plane = new Plane();
        art.layers.add(plane);
        return plane;
    }

    private void shape(Element node, AffineTransform matrix, TitleSvgStyle style) {
        List<Path2D.Double> contours = geometry(node);
        if (contours.isEmpty()) return;
        Rectangle2D bounds = TitleSvgPath.bounds(contours.get(0));
        for (int i = 1; i < contours.size(); i++) bounds.add(TitleSvgPath.bounds(contours.get(i)));
        // 复合路径单独成层，孔洞不会影响同一 SVG 中先画的其它形状。
        boolean compound = contours.size() > 1;
        if (compound) {
            common = null;
            sortContours(contours);
        }
        for (int i = 0; i < contours.size(); i++) {
            if (++paths > 256) throw limit();
            Path2D.Double contour = contours.get(i);
            TitlePath path = TitleSvgPath.map(contour, matrix, art);
            if ((nodes += path.nodes.size()) > 8192) throw limit();
            style.apply(path, this, matrix, bounds, node.tag.equals("line"));
            if (!path.fill && path.size == 0) continue;
            if (path.fill && i > 0) path.operation = operation(contours, i, style.evenOdd);
            if (common == null || common.count() == TitleArtwork.MAX_PATHS) common = layer();
            common.add(path);
        }
        if (compound) common = null;
    }

    private static void sortContours(List<Path2D.Double> contours) {
        contours.sort(Comparator.comparingDouble(shape -> {
            Rectangle2D b = TitleSvgPath.bounds(shape);
            return -b.getWidth() * b.getHeight();
        }));
    }

    // 非零环绕按外到内的累计绕数判定，先写在路径中的内岛不能被后面的洞盖掉。
    private static TitlePath.Operation operation(List<Path2D.Double> contours, int i, boolean odd) {
        if (odd) return TitlePath.Operation.EXCLUDE;
        Path2D.Double current = contours.get(i);
        double[] position = new double[6];
        current.getPathIterator(null).currentSegment(position);
        int winding = clockwise(current) ? 1 : -1;
        for (int j = 0; j < i; j++) {
            Path2D.Double outer = contours.get(j);
            if (outer.contains(position[0], position[1])) winding += clockwise(outer) ? 1 : -1;
        }
        return winding == 0 ? TitlePath.Operation.SUBTRACT : TitlePath.Operation.ADD;
    }

    private static boolean clockwise(Path2D path) {
        double[] pair = new double[6];
        double ax = 0, ay = 0, x = 0, y = 0, area = 0;
        for (PathIterator it = new java.awt.geom.FlatteningPathIterator(path.getPathIterator(null), .25, 6); !it.isDone(); it.next()) {
            int op = it.currentSegment(pair);
            if (op == PathIterator.SEG_MOVETO) { ax = pair[0]; ay = pair[1]; }
            else if (op != PathIterator.SEG_CLOSE) area += x * pair[1] - pair[0] * y;
            x = pair[0]; y = pair[1];
        }
        return area + x * ay - y * ax > 0;
    }
}
