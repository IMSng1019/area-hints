package areahint.titleeditor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static areahint.titleeditor.TitleProjectCodec.*;

/** 原稿坐标中的可编辑三次曲线。节点存绝对位置，两个控制柄存相对位移。 */
final class TitlePath {
    enum Mode { DRAW, MASK, MOTION }
    enum Operation { ADD, SUBTRACT, INTERSECT, EXCLUDE }
    static final int LIMIT = 128;
    private static final int PRECISION = 1000000;
    static final class Node {
        int x, y, inX, inY, outX, outY;
        // 手绘仍以整像素为单位。只给导入的非网格节点保存六个微小偏移，移动时保持原有精度。
        private int[] fine;

        Node(int x, int y) { this.x = x; this.y = y; }

        Node handles(int ix, int iy, int ox, int oy) {
            inX = ix;
            inY = iy;
            outX = ox;
            outY = oy;
            clearPair(2);
            clearPair(4);
            return this;
        }

        Node copy() {
            Node result = new Node(x, y).handles(inX, inY, outX, outY);
            if (fine != null) result.fine = fine.clone();
            return result;
        }

        void offset(int index, double delta) {
            if (!Double.isFinite(delta) || Math.abs(delta) > .500001) throw new IllegalArgumentException("precision");
            int n = (int) Math.round(delta * PRECISION);
            if (n == 0 && fine == null) return;
            if (fine == null) fine = new int[6];
            fine[index] = n;
        }

        void clearPair(int index) {
            if (fine == null) return;
            fine[index] = fine[index + 1] = 0;
            for (int value : fine) if (value != 0) return;
            fine = null;
        }

        private double offset(int index) { return fine == null ? 0 : fine[index] / (double) PRECISION; }
        double px() { return x + offset(0); }
        double py() { return y + offset(1); }
        double ix() { return inX + offset(2); }
        double iy() { return inY + offset(3); }
        double ox() { return outX + offset(4); }
        double oy() { return outY + offset(5); }

        void closeWith(Node other) {
            inX = other.inX;
            inY = other.inY;
            offset(2, other.offset(2));
            offset(3, other.offset(3));
        }

        void reverse() {
            int oldX = inX, oldY = inY;
            inX = outX; inY = outY; outX = oldX; outY = oldY;
            if (fine != null) for (int i = 2; i < 4; i++) {
                int old = fine[i];
                fine[i] = fine[i + 2];
                fine[i + 2] = old;
            }
        }

        boolean same(Node other) {
            return x == other.x && y == other.y && inX == other.inX && inY == other.inY
                    && outX == other.outX && outY == other.outY && Arrays.equals(fine, other.fine);
        }
    }

    final List<Node> nodes = new ArrayList<>();
    TitleGradient ramp = new TitleGradient();
    TitleGradientAxis axis;
    int cap = BasicStroke.CAP_ROUND, join = BasicStroke.JOIN_ROUND;
    Mode mode = Mode.DRAW;
    Operation operation = Operation.ADD;
    boolean hidden;
    boolean closed, fill, gradient, mirrorX, mirrorY;
    int stroke = -1, size = 1, color = -1, end = -1;
    private int strokeMicros;

    double strokeWidth() { return strokeMicros == 0 ? size : strokeMicros / (double) PRECISION; }

    void strokeWidth(double value) {
        if (!Double.isFinite(value) || value < 0 || value > 12) throw new IllegalArgumentException("svg_limit");
        int width = (int) Math.round(value * PRECISION);
        size = width == 0 ? 0 : Math.max(1, (int) Math.round(width / (double) PRECISION));
        strokeMicros = width == size * PRECISION ? 0 : width;
    }

    TitlePath copy() {
        TitlePath result = new TitlePath();
        result.mode = mode;
        result.operation = operation;
        result.hidden = hidden;
        result.ramp = ramp.copy();
        result.axis = axis;
        result.cap = cap;
        result.join = join;
        result.closed = closed;
        result.fill = fill;
        result.gradient = gradient;
        result.mirrorX = mirrorX;
        result.mirrorY = mirrorY;
        result.stroke = stroke;
        result.size = size;
        result.strokeMicros = strokeMicros;
        result.color = color;
        result.end = end;
        for (Node n : nodes) result.nodes.add(n.copy());
        return result;
    }

    static boolean same(TitlePath a, TitlePath b) {
        if (a == b) return true;
        if (a == null || b == null || a.mode != b.mode || a.operation != b.operation || a.hidden != b.hidden
                || a.closed != b.closed || a.fill != b.fill || a.cap != b.cap || a.join != b.join
                || !TitleGradientAxis.same(a.axis, b.axis)
                || a.gradient != b.gradient || !a.ramp.sameAs(b.ramp) || a.mirrorX != b.mirrorX || a.mirrorY != b.mirrorY
                || a.stroke != b.stroke || a.size != b.size || a.strokeMicros != b.strokeMicros || a.color != b.color || a.end != b.end
                || a.nodes.size() != b.nodes.size()) return false;
        for (int i = 0; i < a.nodes.size(); i++) if (!a.nodes.get(i).same(b.nodes.get(i))) return false;
        return true;
    }

    // 反向遍历时每个节点上的入、出控制柄也要交换，保持曲线几何不变。
    void reverse() {
        java.util.Collections.reverse(nodes);
        for (Node node : nodes) node.reverse();
    }

    boolean advanced() { return hidden || operation != Operation.ADD; }

    boolean customGeometry() {
        if (axis != null || strokeMicros != 0 || cap != BasicStroke.CAP_ROUND || join != BasicStroke.JOIN_ROUND) return true;
        for (Node node : nodes) if (node.fine != null) return true;
        return false;
    }

    // 基本图形在松开时仍是节点，可随时改成自由曲线。
    void shape(int x, int y, int u, int v, boolean line, boolean ellipse) {
        nodes.clear();
        closed = !line;
        if (ellipse) {
            int cx = (x + u) / 2, cy = (y + v) / 2;
            int dx = (int) Math.round((u - x) * .276142375), dy = (int) Math.round((v - y) * .276142375);
            nodes.add(new Node(cx, y).handles(-dx, 0, dx, 0));
            nodes.add(new Node(u, cy).handles(0, -dy, 0, dy));
            nodes.add(new Node(cx, v).handles(dx, 0, -dx, 0));
            nodes.add(new Node(x, cy).handles(0, dy, 0, -dy));
        } else {
            nodes.add(new Node(x, y));
            if (!line) nodes.add(new Node(u, y));
            nodes.add(new Node(u, v));
            if (!line) nodes.add(new Node(x, v));
        }
    }

    // 运动路径按源时长均分各段，直线保持匀速，曲线使用作者设置的两个控制柄。
    double point(double progress, boolean vertical) {
        Node first = nodes.get(0);
        if (nodes.size() < 2) return vertical ? first.py() : first.px();
        int count = nodes.size() - (closed ? 0 : 1);
        double phase = Math.max(0, Math.min(1, progress)) * count;
        int i = Math.min(count - 1, (int) phase);
        Node a = nodes.get(i), b = nodes.get((i + 1) % nodes.size());
        double t = phase - i, s = 1 - t;
        double start = vertical ? a.py() : a.px(), end = vertical ? b.py() : b.px();
        if (a.ox() == 0 && a.oy() == 0 && b.ix() == 0 && b.iy() == 0) return start * s + end * t;
        double c1 = start + (vertical ? a.oy() : a.ox()), c2 = end + (vertical ? b.iy() : b.ix());
        return s * s * s * start + 3 * s * s * t * c1 + 3 * s * t * t * c2 + t * t * t * end;
    }

    Path2D.Double geometry() {
        Path2D.Double curve = new Path2D.Double();
        Node a = nodes.get(0);
        curve.moveTo(a.px() + .5, a.py() + .5);
        for (int i = 1; i < nodes.size() + (closed ? 1 : 0); i++) {
            Node b = nodes.get(i % nodes.size());
            curve.curveTo(a.px() + a.ox() + .5, a.py() + a.oy() + .5, b.px() + b.ix() + .5, b.py() + b.iy() + .5,
                    b.px() + .5, b.py() + .5);
            a = b;
        }
        if (closed) curve.closePath();
        return curve;
    }

    // 临时像素供现有混合、剪贴与滤镜使用，只有主动栅格化才用像素替换路径数据。
    int[] raster(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Path2D.Double curve = geometry();
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (fill || mode == Mode.MASK && closed) {
                TitleGradientAxis projection = gradient && axis == null ? TitleGradientAxis.automatic(ramp, curve) : axis;
                boolean sample = gradient && (ramp.used() || axis != null);
                if (mode == Mode.MASK || sample) g.setColor(Color.WHITE);
                else if (gradient) g.setPaint(new GradientPaint((float) projection.x, (float) projection.y, new Color(color, true),
                        (float) (projection.x + projection.a), (float) (projection.y + projection.b), new Color(end, true)));
                else g.setColor(new Color(color, true));
                g.fill(curve);
                if (sample && mode == Mode.DRAW) {
                    // 先取得形状的抗锯齿覆盖率，再采样与画笔一致的色标，描边最后叠加。
                    int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
                    for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                        int i = y * width + x;
                        if (pixels[i] == 0) continue;
                        double t = projection.project(x + .5, y + .5, ramp.geometry);
                        pixels[i] = TitlePaintComposite.alpha(ramp.sample(color, end, t), pixels[i] >>> 24);
                    }
                    image.setRGB(0, 0, width, height, pixels, 0, width);
                }
            }
            if (size > 0 || mode == Mode.MASK && !closed) {
                g.setColor(mode == Mode.MASK ? Color.WHITE : new Color(stroke, true));
                g.setStroke(new BasicStroke(size == 0 ? 1 : (float) strokeWidth(), cap, join));
                g.draw(curve);
            }
        } finally { g.dispose(); }
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        // 对称轴上的半透明笔画只叠一次，与像素画笔的对称规则一致。
        if (mirrorX) for (int y = 0; y < height; y++) for (int x = 0; x < width / 2; x++) {
            reflect(pixels, y * width + x, (y + 1) * width - x - 1);
        }
        if (mirrorY) for (int y = 0; y < height / 2; y++) for (int x = 0; x < width; x++) {
            reflect(pixels, y * width + x, (height - y - 1) * width + x);
        }
        return pixels;
    }

    private static void reflect(int[] pixels, int a, int b) {
        if ((pixels[a] >>> 24) > (pixels[b] >>> 24)) pixels[b] = pixels[a];
        else if ((pixels[b] >>> 24) > (pixels[a] >>> 24)) pixels[a] = pixels[b];
    }

    JsonObject json() {
        JsonObject data = new JsonObject();
        data.addProperty("mode", mode.name());
        if (hidden) data.addProperty("hidden", true);
        if (operation != Operation.ADD) data.addProperty("operation", operation.name());
        data.addProperty("closed", closed);
        data.addProperty("fill", fill);
        data.addProperty("gradient", gradient);
        if (axis != null) data.add("axis", axis.json());
        if (cap != BasicStroke.CAP_ROUND) data.addProperty("cap", cap);
        if (join != BasicStroke.JOIN_ROUND) data.addProperty("join", join);
        if (ramp.used()) data.add("ramp", TitleGradientCodec.write(ramp, true));
        data.addProperty("mirrorX", mirrorX);
        data.addProperty("mirrorY", mirrorY);
        data.addProperty("size", size);
        if (strokeMicros != 0) data.addProperty("strokeMicros", strokeMicros);
        data.addProperty("stroke", stroke);
        data.addProperty("color", color);
        data.addProperty("end", end);
        JsonArray points = new JsonArray();
        for (Node node : nodes) {
            JsonObject p = new JsonObject();
            p.addProperty("x", node.x);
            p.addProperty("y", node.y);
            p.addProperty("inX", node.inX);
            p.addProperty("inY", node.inY);
            p.addProperty("outX", node.outX);
            p.addProperty("outY", node.outY);
            if (node.fine != null) {
                JsonArray fine = new JsonArray();
                for (int value : node.fine) fine.add(new com.google.gson.JsonPrimitive(value));
                p.add("fine", fine);
            }
            points.add(p);
        }
        data.add("nodes", points);
        return data;
    }

    static TitlePath read(JsonObject data, int width, int height) {
        TitlePath path = new TitlePath();
        path.mode = Mode.valueOf(string(data, "mode"));
        if (data.has("hidden")) path.hidden = flag(data, "hidden");
        if (data.has("operation")) path.operation = Operation.valueOf(string(data, "operation"));
        path.closed = flag(data, "closed");
        path.fill = flag(data, "fill");
        path.gradient = flag(data, "gradient");
        if (data.has("axis")) path.axis = TitleGradientAxis.read(data.get("axis").getAsJsonObject());
        if (data.has("cap")) path.cap = integer(data, "cap", 0, 2);
        if (data.has("join")) path.join = integer(data, "join", 0, 2);
        if (data.has("ramp")) path.ramp = TitleGradientCodec.read(data.getAsJsonObject("ramp"), true);
        path.mirrorX = flag(data, "mirrorX");
        path.mirrorY = flag(data, "mirrorY");
        path.size = integer(data, "size", 0, 12);
        if (data.has("strokeMicros")) {
            int expected = path.size;
            path.strokeWidth(integer(data, "strokeMicros", 1, PRECISION * 12) / (double) PRECISION);
            if (path.size != expected || path.strokeMicros == 0) throw new IllegalArgumentException("strokeMicros");
        }
        path.stroke = integer(data, "stroke", Integer.MIN_VALUE, Integer.MAX_VALUE);
        path.color = integer(data, "color", Integer.MIN_VALUE, Integer.MAX_VALUE);
        path.end = integer(data, "end", Integer.MIN_VALUE, Integer.MAX_VALUE);
        for (JsonElement item : array(data, "nodes", LIMIT)) {
            JsonObject p = item.getAsJsonObject();
            Node node = new Node(integer(p, "x", 0, width - 1), integer(p, "y", 0, height - 1)).handles(
                    integer(p, "inX", -width, width), integer(p, "inY", -height, height),
                    integer(p, "outX", -width, width), integer(p, "outY", -height, height));
            if (p.has("fine")) {
                JsonArray values = array(p, "fine", 6);
                if (values.size() != 6) throw new IllegalArgumentException("fine");
                for (int i = 0; i < 6; i++) {
                    JsonElement v = values.get(i);
                    if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("fine");
                    int n = Integer.parseInt(v.getAsString());
                    if (n < -PRECISION / 2 || n > PRECISION / 2) throw new IllegalArgumentException("fine");
                    node.offset(i, n / (double) PRECISION);
                }
                if (node.fine == null) throw new IllegalArgumentException("fine");
            }
            path.nodes.add(node);
        }
        if (path.nodes.isEmpty()) throw new IllegalArgumentException("nodes");
        return path;
    }
}
