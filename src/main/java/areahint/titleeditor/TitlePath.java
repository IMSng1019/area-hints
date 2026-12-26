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
import java.util.List;

import static areahint.titleeditor.TitleProjectCodec.*;

/** 原稿坐标中的可编辑三次曲线。节点存绝对位置，两个控制柄存相对位移。 */
final class TitlePath {
    enum Mode { DRAW, MASK, MOTION }
    enum Operation { ADD, SUBTRACT, INTERSECT, EXCLUDE }
    static final int LIMIT = 128;
    static final class Node {
        int x, y, inX, inY, outX, outY;

        Node(int x, int y) { this.x = x; this.y = y; }

        Node handles(int ix, int iy, int ox, int oy) {
            inX = ix;
            inY = iy;
            outX = ox;
            outY = oy;
            return this;
        }

        boolean same(Node other) {
            return x == other.x && y == other.y && inX == other.inX && inY == other.inY
                    && outX == other.outX && outY == other.outY;
        }
    }

    final List<Node> nodes = new ArrayList<>();
    TitleGradient ramp = new TitleGradient();
    Mode mode = Mode.DRAW;
    Operation operation = Operation.ADD;
    boolean hidden;
    boolean closed, fill, gradient, mirrorX, mirrorY;
    int stroke = -1, size = 1, color = -1, end = -1;

    TitlePath copy() {
        TitlePath result = new TitlePath();
        result.mode = mode;
        result.operation = operation;
        result.hidden = hidden;
        result.ramp = ramp.copy();
        result.closed = closed;
        result.fill = fill;
        result.gradient = gradient;
        result.mirrorX = mirrorX;
        result.mirrorY = mirrorY;
        result.stroke = stroke;
        result.size = size;
        result.color = color;
        result.end = end;
        for (Node n : nodes) result.nodes.add(new Node(n.x, n.y).handles(n.inX, n.inY, n.outX, n.outY));
        return result;
    }

    static boolean same(TitlePath a, TitlePath b) {
        if (a == b) return true;
        if (a == null || b == null || a.mode != b.mode || a.operation != b.operation || a.hidden != b.hidden
                || a.closed != b.closed || a.fill != b.fill
                || a.gradient != b.gradient || !a.ramp.sameAs(b.ramp) || a.mirrorX != b.mirrorX || a.mirrorY != b.mirrorY
                || a.stroke != b.stroke || a.size != b.size || a.color != b.color || a.end != b.end
                || a.nodes.size() != b.nodes.size()) return false;
        for (int i = 0; i < a.nodes.size(); i++) if (!a.nodes.get(i).same(b.nodes.get(i))) return false;
        return true;
    }

    // 反向遍历时每个节点上的入、出控制柄也要交换，保持曲线几何不变。
    void reverse() {
        java.util.Collections.reverse(nodes);
        for (Node node : nodes) node.handles(node.outX, node.outY, node.inX, node.inY);
    }

    boolean advanced() { return hidden || operation != Operation.ADD; }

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
        if (nodes.size() < 2) return vertical ? first.y : first.x;
        int count = nodes.size() - (closed ? 0 : 1);
        double phase = Math.max(0, Math.min(1, progress)) * count;
        int i = Math.min(count - 1, (int) phase);
        Node a = nodes.get(i), b = nodes.get((i + 1) % nodes.size());
        double t = phase - i, s = 1 - t;
        int start = vertical ? a.y : a.x, end = vertical ? b.y : b.x;
        if (a.outX == 0 && a.outY == 0 && b.inX == 0 && b.inY == 0) return start * s + end * t;
        int c1 = start + (vertical ? a.outY : a.outX), c2 = end + (vertical ? b.inY : b.inX);
        return s * s * s * start + 3 * s * s * t * c1 + 3 * s * t * t * c2 + t * t * t * end;
    }

    private Path2D.Double geometry() {
        Path2D.Double curve = new Path2D.Double();
        Node a = nodes.get(0);
        curve.moveTo(a.x + .5, a.y + .5);
        for (int i = 1; i < nodes.size() + (closed ? 1 : 0); i++) {
            Node b = nodes.get(i % nodes.size());
            curve.curveTo(a.x + a.outX + .5, a.y + a.outY + .5, b.x + b.inX + .5, b.y + b.inY + .5,
                    b.x + .5, b.y + .5);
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
                java.awt.Rectangle b = curve.getBounds();
                if (mode == Mode.MASK || gradient && ramp.used()) g.setColor(Color.WHITE);
                else if (gradient) g.setPaint(new GradientPaint(b.x, b.y, new Color(color, true),
                        b.x + Math.max(1, b.width), b.y + b.height, new Color(end, true)));
                else g.setColor(new Color(color, true));
                g.fill(curve);
                if (gradient && ramp.used() && mode == Mode.DRAW) {
                    // 先取得形状的抗锯齿覆盖率，再采样与画笔一致的色标，描边最后叠加。
                    int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
                    for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                        int i = y * width + x;
                        if (pixels[i] == 0) continue;
                        double u = (x + .5 - b.x) / Math.max(1, b.width), v = (y + .5 - b.y) / Math.max(1, b.height);
                        double t = ramp.geometry == TitleGradient.Geometry.RADIAL ? Math.hypot(2 * u - 1, 2 * v - 1)
                                : ramp.geometry == TitleGradient.Geometry.REFLECTED ? Math.abs(u + v - 1) : (u + v) / 2;
                        pixels[i] = TitlePaintComposite.alpha(ramp.sample(color, end, t), pixels[i] >>> 24);
                    }
                    image.setRGB(0, 0, width, height, pixels, 0, width);
                }
            }
            if (size > 0 || mode == Mode.MASK && !closed) {
                g.setColor(mode == Mode.MASK ? Color.WHITE : new Color(stroke, true));
                g.setStroke(new BasicStroke(Math.max(1, size), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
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
        if (ramp.used()) data.add("ramp", TitleGradientCodec.write(ramp, true));
        data.addProperty("mirrorX", mirrorX);
        data.addProperty("mirrorY", mirrorY);
        data.addProperty("size", size);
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
        if (data.has("ramp")) path.ramp = TitleGradientCodec.read(data.getAsJsonObject("ramp"), true);
        path.mirrorX = flag(data, "mirrorX");
        path.mirrorY = flag(data, "mirrorY");
        path.size = integer(data, "size", 0, 12);
        path.stroke = integer(data, "stroke", Integer.MIN_VALUE, Integer.MAX_VALUE);
        path.color = integer(data, "color", Integer.MIN_VALUE, Integer.MAX_VALUE);
        path.end = integer(data, "end", Integer.MIN_VALUE, Integer.MAX_VALUE);
        for (JsonElement item : array(data, "nodes", LIMIT)) {
            JsonObject p = item.getAsJsonObject();
            path.nodes.add(new Node(integer(p, "x", 0, width - 1), integer(p, "y", 0, height - 1)).handles(
                    integer(p, "inX", -width, width), integer(p, "inY", -height, height),
                    integer(p, "outX", -width, width), integer(p, "outY", -height, height)));
        }
        if (path.nodes.isEmpty()) throw new IllegalArgumentException("nodes");
        return path;
    }
}
