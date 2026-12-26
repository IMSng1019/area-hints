package areahint.titleeditor;

import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/** 先在 SVG 用户坐标内求完相对指令和控制柄，再一次性映射到画稿网格。 */
final class TitleSvgPath {
    private static final double EPS = 1e-8;

    /** 路径、变换和点列共用的有界数字读取器，支持省略分隔符的负数及科学计数法。 */
    static final class Numbers {
        private final String text;
        private int pos;

        Numbers(String text) { this.text = text; }

        private boolean digit() {
            return pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9';
        }

        void spaces() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) pos++;
        }

        boolean take(char ch) {
            if (pos >= text.length() || text.charAt(pos) != ch) return false;
            pos++;
            return true;
        }

        boolean more() { spaces(); return pos < text.length(); }

        private void separator() {
            spaces();
            if (take(',')) spaces();
        }

        boolean flag() {
            separator();
            if (take('1')) return true;
            if (take('0')) return false;
            throw invalid();
        }

        String word() {
            int start = pos;
            while (pos < text.length() && Character.isLetter(text.charAt(pos))) pos++;
            if (start == pos) throw invalid();
            return text.substring(start, pos);
        }

        char command(char last) {
            if (Character.isLetter(text.charAt(pos))) return text.charAt(pos++);
            if (last == 0) throw invalid();
            return last;
        }

        double number() {
            separator();
            int start = pos;
            if (!take('+')) take('-');
            int first = pos;
            while (digit()) pos++;
            boolean seen = pos > first;
            if (take('.')) {
                int dot = pos;
                while (digit()) pos++;
                seen |= pos > dot;
            }
            if (!seen) throw invalid();
            if (take('e') || take('E')) {
                if (!take('+')) take('-');
                if (!digit()) throw invalid();
                while (digit()) pos++;
            }
            if (pos - start > 36) throw invalid();
            double result = Double.parseDouble(text.substring(start, pos));
            if (!Double.isFinite(result) || Math.abs(result) > 1e7) throw invalid();
            return result;
        }
    }

    private final Numbers input;
    private final List<Path2D.Double> contours = new ArrayList<>();
    private Path2D.Double path;
    private double x, y, firstX, firstY, controlX, controlY;
    private int segments, operations;
    private char previous;

    private TitleSvgPath(String commands) { input = new Numbers(commands); }

    private static IllegalArgumentException invalid() { return new IllegalArgumentException("svg_invalid"); }
    private static IllegalArgumentException limit() { return new IllegalArgumentException("svg_limit"); }

    static List<Path2D.Double> parse(String commands) {
        return new TitleSvgPath(commands).parse();
    }

    private void start(double u, double v) {
        if (contours.size() >= TitleArtwork.MAX_PATHS) throw limit();
        path = new Path2D.Double();
        contours.add(path);
        path.moveTo(u, v);
        firstX = x = u;
        firstY = y = v;
        segments = 0;
    }

    private void line(double u, double v) {
        if (++segments > TitlePath.LIMIT) throw limit();
        path.lineTo(u, v);
        x = u;
        y = v;
    }

    private void cubic(double a, double b, double c, double d, double u, double v) {
        if (++segments > TitlePath.LIMIT) throw limit();
        path.curveTo(a, b, c, d, u, v);
        controlX = c;
        controlY = d;
        x = u;
        y = v;
    }

    private void quadratic(double a, double b, double u, double v) {
        cubic(x + (a - x) * 2 / 3, y + (b - y) * 2 / 3, u + (a - u) * 2 / 3, v + (b - v) * 2 / 3, u, v);
        controlX = a;
        controlY = b;
    }

    private List<Path2D.Double> parse() {
        char repeat = 0;
        while (input.more()) {
            if (++operations > TitleArtwork.MAX_PATHS * (TitlePath.LIMIT + 2)) throw limit();
            char command = input.command(repeat);
            char kind = Character.toUpperCase(command);
            boolean relative = command != kind;
            double dx = relative ? x : 0, dy = relative ? y : 0;
            repeat = command;
            if (kind != 'M' && path == null) {
                if (previous != 'Z') throw invalid();
                start(x, y);
            }
            switch (kind) {
                case 'M':
                    start(input.number() + dx, input.number() + dy);
                    repeat = relative ? 'l' : 'L';
                    break;
                case 'L': line(input.number() + dx, input.number() + dy); break;
                case 'H': line(input.number() + dx, y); break;
                case 'V': line(x, input.number() + dy); break;
                case 'C':
                    cubic(input.number() + dx, input.number() + dy, input.number() + dx, input.number() + dy,
                            input.number() + dx, input.number() + dy);
                    break;
                case 'S':
                    boolean reflect = previous == 'C' || previous == 'S';
                    cubic(reflect ? 2 * x - controlX : x, reflect ? 2 * y - controlY : y,
                            input.number() + dx, input.number() + dy, input.number() + dx, input.number() + dy);
                    break;
                case 'Q':
                    quadratic(input.number() + dx, input.number() + dy, input.number() + dx, input.number() + dy);
                    break;
                case 'T':
                    boolean smooth = previous == 'Q' || previous == 'T';
                    quadratic(smooth ? 2 * x - controlX : x, smooth ? 2 * y - controlY : y,
                            input.number() + dx, input.number() + dy);
                    break;
                case 'A':
                    arc(input.number(), input.number(), input.number(), input.flag(), input.flag(),
                            input.number() + dx, input.number() + dy);
                    break;
                case 'Z':
                    path.closePath();
                    x = firstX;
                    y = firstY;
                    repeat = 0;
                    path = null;
                    break;
                default: throw invalid();
            }
            previous = kind;
        }
        if (contours.isEmpty()) throw invalid();
        return contours;
    }

    // 根据端点、半径和方向求椭圆中心，每段至多四分之一圆，转换为可继续编辑的三次贝塞尔。
    private void arc(double rx, double ry, double degrees, boolean large, boolean forward, double u, double v) {
        if (x == u && y == v) return;
        if (rx < 0 || ry < 0) throw invalid();
        if (rx == 0 || ry == 0) { line(u, v); return; }
        double rotation = Math.toRadians(degrees % 360), cos = Math.cos(rotation), sin = Math.sin(rotation);
        double px = ((x - u) * cos + (y - v) * sin) * .5, py = ((y - v) * cos - (x - u) * sin) * .5;
        double correction = Math.max(1, Math.hypot(px / rx, py / ry));
        rx *= correction;
        ry *= correction;
        double a = px / rx, b = py / ry;
        double k = (large == forward ? -1 : 1) * Math.sqrt(Math.max(0, 1 / (a * a + b * b) - 1));
        double cx = k * b, cy = -k * a;
        double centerX = (x + u) * .5 + cos * rx * cx - sin * ry * cy;
        double centerY = (y + v) * .5 + sin * rx * cx + cos * ry * cy;
        double start = Math.atan2(b - cy, a - cx);
        double delta = Math.atan2(-b - cy, -a - cx) - start;
        if (forward && delta < 0) delta += 2 * Math.PI;
        if (!forward && delta > 0) delta -= 2 * Math.PI;
        if (!Double.isFinite(delta) || !Double.isFinite(centerX) || !Double.isFinite(centerY)) throw invalid();
        int count = Math.max(1, (int) Math.ceil(Math.abs(delta) / (Math.PI / 2) - EPS));
        double step = delta / count, tangent = 4 * Math.tan(step / 4) / 3;
        for (int i = 0; i < count; i++) {
            double t = start + i * step, q = t + step;
            double c1 = Math.cos(t) - tangent * Math.sin(t), s1 = Math.sin(t) + tangent * Math.cos(t);
            double c2 = Math.cos(q) + tangent * Math.sin(q), s2 = Math.sin(q) - tangent * Math.cos(q);
            cubic(centerX + rx * cos * c1 - ry * sin * s1, centerY + rx * sin * c1 + ry * cos * s1,
                    centerX + rx * cos * c2 - ry * sin * s2, centerY + rx * sin * c2 + ry * cos * s2,
                    i + 1 == count ? u : centerX + rx * cos * Math.cos(q) - ry * sin * Math.sin(q),
                    i + 1 == count ? v : centerY + rx * sin * Math.cos(q) + ry * cos * Math.sin(q));
        }
    }

    static Path2D.Double points(String pairs, boolean closed) {
        Numbers numbers = new Numbers(pairs);
        Path2D.Double path = new Path2D.Double();
        int total = 0;
        while (numbers.more()) {
            if (++total > TitlePath.LIMIT) throw limit();
            if (total == 1) path.moveTo(numbers.number(), numbers.number());
            else path.lineTo(numbers.number(), numbers.number());
        }
        if (total < 2) throw invalid();
        if (closed) path.closePath();
        return path;
    }

    // 不同 JDK 的 getBounds2D 可能把控制柄计入外框。SVG 渐变采用真实曲线的极值，与宿主版本无关。
    static Rectangle2D bounds(Path2D.Double path) {
        Rectangle2D.Double bounds = new Rectangle2D.Double();
        double[] points = new double[6];
        double x = 0, y = 0;
        for (PathIterator it = path.getPathIterator(null); !it.isDone(); it.next()) {
            int kind = it.currentSegment(points);
            if (kind == PathIterator.SEG_CLOSE) continue;
            if (kind == PathIterator.SEG_CUBICTO) {
                extrema(bounds, x, y, points, 0);
                extrema(bounds, x, y, points, 1);
                x = points[4]; y = points[5];
            } else {
                x = points[0]; y = points[1];
            }
            if (kind == PathIterator.SEG_MOVETO) bounds.setRect(x, y, 0, 0);
            else bounds.add(x, y);
        }
        return bounds;
    }

    private static void extrema(Rectangle2D bounds, double x, double y, double[] p, int axis) {
        double start = axis == 0 ? x : y;
        double a = -start + 3 * p[axis] - 3 * p[axis + 2] + p[axis + 4];
        double b = 2 * (start - 2 * p[axis] + p[axis + 2]);
        double c = p[axis] - start;
        if (Math.abs(a) < 1e-12) {
            if (Math.abs(b) >= 1e-12) evaluate(bounds, x, y, p, -c / b);
            return;
        }
        double disc = b * b - 4 * a * c;
        if (disc < 0) return;
        double q = -.5 * (b + Math.copySign(Math.sqrt(disc), b));
        evaluate(bounds, x, y, p, q / a);
        if (q != 0) evaluate(bounds, x, y, p, c / q);
    }

    private static void evaluate(Rectangle2D bounds, double x, double y, double[] p, double t) {
        if (!(t > 0 && t < 1)) return;
        double s = 1 - t;
        bounds.add(s * s * s * x + 3 * s * s * t * p[0] + 3 * s * t * t * p[2] + t * t * t * p[4],
                s * s * s * y + 3 * s * s * t * p[1] + 3 * s * t * t * p[3] + t * t * t * p[5]);
    }

    static TitlePath map(Path2D.Double shape, AffineTransform transform, TitleArtwork art) {
        TitlePath result = new TitlePath();
        double[] item = new double[6];
        double x = 0, y = 0, sx = 0, sy = 0;
        for (PathIterator it = shape.getPathIterator(transform); !it.isDone(); it.next()) {
            int op = it.currentSegment(item);
            if (op == PathIterator.SEG_CLOSE) {
                result.closed = true;
                if (result.nodes.size() > 1 && Math.abs(x - sx) < EPS && Math.abs(y - sy) < EPS) {
                    TitlePath.Node last = result.nodes.remove(result.nodes.size() - 1);
                    result.nodes.get(0).closeWith(last);
                }
                continue;
            }
            boolean cubic = op == PathIterator.SEG_CUBICTO;
            if (!cubic && op != PathIterator.SEG_MOVETO && op != PathIterator.SEG_LINETO) throw invalid();
            double u = item[cubic ? 4 : 0], v = item[cubic ? 5 : 1];
            TitlePath.Node next = new TitlePath.Node(pixel(u, art.width), pixel(v, art.height));
            next.offset(0, u - next.x - .5);
            next.offset(1, v - next.y - .5);
            if (op == PathIterator.SEG_MOVETO) { sx = u; sy = v; }
            if (cubic) {
                TitlePath.Node previous = result.nodes.get(result.nodes.size() - 1);
                previous.outX = handle(item[0] - x, art.width);
                previous.outY = handle(item[1] - y, art.height);
                next.inX = handle(item[2] - u, art.width);
                next.inY = handle(item[3] - v, art.height);
                previous.offset(4, item[0] - x - previous.outX);
                previous.offset(5, item[1] - y - previous.outY);
                next.offset(2, item[2] - u - next.inX);
                next.offset(3, item[3] - v - next.inY);
            }
            result.nodes.add(next);
            x = u;
            y = v;
        }
        if (result.nodes.size() > TitlePath.LIMIT) throw limit();
        if (result.nodes.isEmpty()) throw invalid();
        return result;
    }

    private static int pixel(double value, int extent) {
        if (!Double.isFinite(value) || value < -EPS || value > extent + EPS)
            throw new IllegalArgumentException("svg_bounds");
        return Math.min(extent - 1, (int) Math.floor(value + EPS));
    }

    private static int handle(double value, int extent) {
        if (!Double.isFinite(value) || Math.abs(value) > extent + .5) throw new IllegalArgumentException("svg_bounds");
        return (int) Math.round(value);
    }
}
