package areahint.titleeditor;

import areahint.titleeditor.TitleArtwork.Plane;
import areahint.titleeditor.TitlePath.Mode;
import areahint.titleeditor.TitlePath.Node;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** 输出可独立显示的 SVG 几何。颜色曲线采样成标准色标，布尔操作由亮度蒙版表达。 */
final class TitleSvgWriter {
    private final StringBuilder definitions = new StringBuilder(), content = new StringBuilder();
    private final TitleArtwork art;
    private int serial, elements;

    private TitleSvgWriter(TitleArtwork art) { this.art = art; }

    // 只接受当前选定范围的矢量数据，绝不导出素材路径、隐藏项、非当前帧或原稿历史。
    static TitleArtwork visible(TitleArtwork original, int frame, int selected, int path) {
        TitleArtwork clean = new TitleArtwork(original.width, original.height);
        for (int index = 0; index < original.layers.size(); index++) {
            if (selected >= 0 && selected != index) continue;
            Plane source = original.layers.get(index);
            if (source.hidden || source.frame >= 0 && source.frame != frame) continue;
            Plane plane;
            if (path >= 0) {
                if (selected < 0 || path >= source.count() || source.path(path).hidden) throw empty();
                plane = new Plane();
                plane.add(source.path(path).copy());
            } else {
                requireVector(source);
                plane = source.copy();
                plane.frame = -1;
                plane.group = 0;
                for (int i = plane.count() - 1; i >= 0; i--) {
                    TitlePath item = plane.path(i);
                    if (item.hidden || item.mode == Mode.MOTION) plane.removePath(i);
                }
                if (!plane.has(Mode.DRAW)) continue;
            }
            clean.layers.add(plane);
        }
        if (clean.layers.isEmpty()) throw empty();
        return clean;
    }

    private static IllegalArgumentException empty() { return new IllegalArgumentException("svg_empty"); }

    private static void requireVector(Plane p) {
        if (!p.source.isEmpty() || !p.ink.isEmpty() || !p.mask.isEmpty() || p.adjustment || p.clip || p.blend != 0
                || p.perspective != 0 || p.brightness != 0 || p.contrast != 0 || p.blur != 0 || p.outline != 0 || p.shadow != 0)
            throw new IllegalArgumentException("svg_mixed");
    }

    static String encode(TitleArtwork art) {
        if (!art.history.isEmpty() || art.frames != 1 || art.layers.isEmpty()) throw empty();
        TitleSvgWriter writer = new TitleSvgWriter(art);
        int nodes = 0, paths = 0;
        for (Plane plane : art.layers) {
            requireVector(plane);
            if (plane.hidden || plane.frame != -1 || plane.count() == 0) throw empty();
            for (int i = 0; i < plane.count(); i++) {
                TitlePath path = plane.path(i);
                if (path.hidden || path.nodes.isEmpty()) throw empty();
                if (++paths > 256 || (nodes += path.nodes.size()) > 8192) throw TitleSvgReader.limit();
            }
            writer.layer(plane);
            if (writer.definitions.length() + writer.content.length() > TitleSvg.MAX_BYTES || writer.elements > 3800)
                throw TitleSvgReader.limit();
        }
        // 这份元数据完全由已验证的数值与枚举组成，外部改过图形后只读标准节点。
        String data = art.json().toString();
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<svg xmlns=\"" + TitleSvgXml.NAMESPACE + "\" width=\"" + art.width + "\" height=\"" + art.height
                + "\" viewBox=\"0 0 " + art.width + " " + art.height + "\">\n"
                + "<metadata id=\"" + TitleSvgXml.META + "\">" + data + "</metadata>\n"
                + (writer.definitions.length() == 0 ? "" : "<defs>\n" + writer.definitions + "</defs>\n")
                + writer.content + "</svg>\n";
        if (xml.length() > TitleSvg.MAX_BYTES) throw TitleSvgReader.limit();
        return xml;
    }

    private static String number(double value) {
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private void layer(Plane plane) {
        String shapes = combine(plane, Mode.DRAW);
        String mask = combine(plane, Mode.MASK);
        if (shapes.isEmpty()) {
            if (!mask.isEmpty()) shapes = mask;
            else if (plane.count() == 1 && plane.path.mode == Mode.MOTION) shapes = shape(plane.path, 0);
            else throw empty();
        } else if (!mask.isEmpty()) shapes = apply(shapes, mask(mask, false));
        content.append("<g");
        if (plane.opacity != 100) content.append(" opacity=\"").append(number(plane.opacity / 100.0)).append("\"");
        if (plane.flipX || plane.flipY || plane.rotation != 0 || plane.x != 0 || plane.y != 0 || plane.scaleX != 100 || plane.scaleY != 100) {
            double w = art.width / 2.0, h = art.height / 2.0;
            content.append(" transform=\"translate(").append(number(w + plane.x)).append(' ').append(number(h + plane.y))
                    .append(") rotate(").append(plane.rotation).append(") scale(")
                    .append(number(plane.scaleX * (plane.flipX ? -1 : 1) / 100.0)).append(' ')
                    .append(number(plane.scaleY * (plane.flipY ? -1 : 1) / 100.0))
                    .append(") translate(").append(number(-w)).append(' ').append(number(-h)).append(")\"");
        }
        content.append(">\n").append(shapes).append("</g>\n");
        elements++;
    }

    private String mask(String body, boolean inverse) {
        String name = "m" + ++serial;
        definitions.append("<mask id=\"").append(name).append("\" maskUnits=\"userSpaceOnUse\" x=\"0\" y=\"0\" width=\"")
                .append(art.width).append("\" height=\"").append(art.height).append("\">\n");
        if (inverse) definitions.append("<rect width=\"100%\" height=\"100%\" fill=\"white\"/>\n");
        definitions.append(body).append("</mask>\n");
        elements += 2;
        return name;
    }

    private String apply(String body, String name) {
        elements++;
        return "<g mask=\"url(#" + name + ")\">\n" + body + "</g>\n";
    }

    private String combine(Plane plane, Mode type) {
        String result = "", dark = "";
        int lastXor = -1;
        for (int i = 0; i < plane.count(); i++)
            if (plane.path(i).mode == type && plane.path(i).operation == TitlePath.Operation.EXCLUDE) lastXor = i;
        for (int i = 0; i < plane.count(); i++) {
            TitlePath item = plane.path(i);
            if (item.mode != type) continue;
            TitlePath.Operation op = result.isEmpty() ? TitlePath.Operation.ADD : item.operation;
            if (op == TitlePath.Operation.ADD) {
                result += shape(item, type == Mode.MASK ? 1 : 0);
                if (i < lastXor) dark += shape(item, -1);
                continue;
            }
            boolean cut = op != TitlePath.Operation.INTERSECT;
            String key = mask(shape(item, cut ? -1 : 1), cut);
            result = apply(result, key);
            if (op == TitlePath.Operation.EXCLUDE) {
                String keep = mask(dark, true);
                result += apply(shape(item, type == Mode.MASK ? 1 : 0), keep);
                if (i < lastXor) dark = apply(dark, key) + apply(shape(item, -1), keep);
            } else if (i < lastXor) dark = apply(dark, key);
        }
        return result;
    }

    private static String tint(int argb, int tone) {
        return tone == 0 ? TitleColor.hex(argb, false) : tone < 0 ? "#000000" : "#FFFFFF";
    }

    private static void paint(StringBuilder xml, String name, int argb, int tone) {
        xml.append(' ').append(name).append("=\"").append(tint(argb, tone)).append("\"");
        if ((argb >>> 24) != 255)
            xml.append(' ').append(name).append("-opacity=\"").append(number((argb >>> 24) / 255.0)).append("\"");
    }

    private String shape(TitlePath path, int tone) {
        StringBuilder cmd = new StringBuilder("<path d=\"");
        Node first = path.nodes.get(0), from = first;
        coordinate(cmd.append('M'), first.px(), first.py());
        for (int i = 1; i < path.nodes.size() + (path.closed ? 1 : 0); i++) {
            Node next = path.nodes.get(i % path.nodes.size());
            if (from.ox() != 0 || from.oy() != 0 || next.ix() != 0 || next.iy() != 0) {
                coordinate(cmd.append('C'), from.px() + from.ox(), from.py() + from.oy());
                coordinate(cmd.append(' '), next.px() + next.ix(), next.py() + next.iy());
                coordinate(cmd.append(' '), next.px(), next.py());
            } else if (next != first) coordinate(cmd.append('L'), next.px(), next.py());
            from = next;
        }
        if (path.closed) cmd.append('Z');
        cmd.append('"');
        boolean mask = path.mode == Mode.MASK;
        boolean motion = path.mode == Mode.MOTION;
        if (motion || !(path.fill || mask && path.closed)) cmd.append(" fill=\"none\"");
        else if (mask) paint(cmd, "fill", -1, tone);
        else if (path.gradient) cmd.append(" fill=\"url(#").append(gradient(path, tone)).append(")\"");
        else paint(cmd, "fill", path.color, tone);
        if (path.size > 0 || motion || mask && !path.closed) {
            paint(cmd, "stroke", mask ? -1 : motion ? 0xff269eab : path.stroke, tone);
            cmd.append(" stroke-width=\"").append(number(path.size == 0 ? 1 : path.strokeWidth()))
                    .append("\" stroke-linecap=\"").append(TitleSvgStyle.cap(path.cap))
                    .append("\" stroke-linejoin=\"").append(TitleSvgStyle.join(path.join)).append('"');
        }
        String result = cmd.append("/>\n").toString();
        elements++;
        if (path.mirrorX) result += "<g transform=\"translate(" + art.width + " 0) scale(-1 1)\">" + result + "</g>\n";
        if (path.mirrorY) result += "<g transform=\"translate(0 " + art.height + ") scale(1 -1)\">" + result + "</g>\n";
        if (path.mirrorX || path.mirrorY) elements += 8;
        return result;
    }

    private static void coordinate(StringBuilder path, double x, double y) {
        path.append(number(Math.rint((x + .5) * 1e6) / 1e6)).append(' ')
                .append(number(Math.rint((y + .5) * 1e6) / 1e6));
    }

    private static void intervals(Set<Integer> positions, List<? extends TitleGradient.Point> points,
                                  int mid, TitleGradient.Curve curve) {
        int a = 0;
        for (int i = 0; i <= points.size(); i++) {
            int b = i == points.size() ? TitleGradient.SCALE : points.get(i).at;
            positions.add(b);
            if (curve == TitleGradient.Curve.HOLD) positions.add(b - 1);
            else {
                if (mid != 50) positions.add(a + (int) Math.round((b - a) * mid / 100.0));
                if (curve == TitleGradient.Curve.SMOOTH)
                    for (int j = 1; j < 8; j++) positions.add(a + (b - a) * j / 8);
            }
            if (i < points.size()) mid = points.get(i).midpoint;
            a = b;
        }
    }

    private String gradient(TitlePath path, int tone) {
        TitleGradient ramp = path.ramp;
        boolean radial = ramp.geometry == TitleGradient.Geometry.RADIAL;
        boolean reflected = ramp.geometry == TitleGradient.Geometry.REFLECTED;
        TitleGradientAxis axis = path.axis == null ? TitleGradientAxis.automatic(ramp, path.geometry()) : path.axis;
        String spread = reflected ? "reflect" : axis.spread.name().toLowerCase(Locale.ROOT);
        String id = "g" + ++serial;
        String tag = radial ? "radialGradient" : "linearGradient";
        definitions.append('<').append(tag).append(" id=\"").append(id)
                .append("\" gradientUnits=\"userSpaceOnUse\" spreadMethod=\"").append(spread).append("\" ")
                .append(radial ? "cx=\"0\" cy=\"0\" r=\"1\"" : "x1=\"0\" y1=\"0\" x2=\"1\" y2=\"0\"")
                .append(" gradientTransform=\"matrix(").append(number(axis.a)).append(' ').append(number(axis.b)).append(' ')
                .append(number(axis.c)).append(' ').append(number(axis.d)).append(' ')
                .append(number(axis.x)).append(' ').append(number(axis.y)).append(")\">\n");
        TreeSet<Integer> positions = new TreeSet<>();
        positions.add(0);
        intervals(positions, ramp.stops, ramp.midpoint, ramp.curve);
        if (ramp.usesOpacity()) intervals(positions, ramp.opacity, ramp.alphaMidpoint, ramp.alphaCurve);
        elements += positions.size() + 1;
        if (elements > 3800) throw TitleSvgReader.limit();
        for (int at : ramp.reverse ? positions.descendingSet() : positions) {
            double offset = (ramp.reverse ? TitleGradient.SCALE - at : at) / (double) TitleGradient.SCALE;
            int argb = ramp.sample(path.color, path.end, offset);
            definitions.append("<stop offset=\"").append(number(offset)).append('"');
            paint(definitions, "stop-color", argb | 0xff000000, tone);
            if ((argb >>> 24) != 255) definitions.append(" stop-opacity=\"").append(number((argb >>> 24) / 255.0)).append('"');
            definitions.append("/>\n");
        }
        definitions.append("</").append(tag).append(">\n");
        return id;
    }
}
