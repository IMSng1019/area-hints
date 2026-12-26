package areahint.titleeditor;

import com.google.gson.JsonObject;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;

/** 从单位渐变空间到原稿像素的仿射变换。缓存逆矩阵系数，逐像素取样时不分配对象。 */
final class TitleGradientAxis {
    enum Spread { PAD, REFLECT, REPEAT }

    final double a, b, c, d, x, y;
    private final double ua, ub, va, vb;
    final Spread spread;

    TitleGradientAxis(AffineTransform matrix, Spread spread) {
        this(matrix.getScaleX(), matrix.getShearY(), matrix.getShearX(), matrix.getScaleY(),
                matrix.getTranslateX(), matrix.getTranslateY(), spread);
    }

    TitleGradientAxis(double a, double b, double c, double d, double x, double y, Spread spread) {
        for (double n : new double[]{a, b, c, d, x, y})
            if (!Double.isFinite(n) || Math.abs(n) > 1e7) throw new IllegalArgumentException("axis");
        double det = a * d - b * c;
        if (Math.abs(det) < 1e-10) throw new IllegalArgumentException("axis");
        this.a = a; this.b = b; this.c = c; this.d = d; this.x = x; this.y = y;
        this.spread = spread;
        ua = d / det; ub = -c / det;
        va = -b / det; vb = a / det;
    }

    static TitleGradientAxis line(double x, double y, double dx, double dy) {
        return new TitleGradientAxis(dx, dy, -dy, dx, x, y, Spread.PAD);
    }

    // 画稿和 SVG 导出共用一组映射。控制柄带小数时忽略一个微像素内的取整误差。
    static TitleGradientAxis automatic(TitleGradient ramp, Path2D.Double shape) {
        Rectangle2D bounds = TitleSvgPath.bounds(shape);
        double x = Math.floor(bounds.getMinX() + 1e-6), y = Math.floor(bounds.getMinY() + 1e-6);
        double w = Math.max(1, Math.ceil(bounds.getMaxX() - 1e-6) - x);
        double h = Math.max(1, Math.ceil(bounds.getMaxY() - 1e-6) - y);
        if (!ramp.used()) return line(x, y, w, h);
        if (ramp.geometry == TitleGradient.Geometry.RADIAL)
            return new TitleGradientAxis(w / 2, 0, 0, h / 2, x + w / 2, y + h / 2, Spread.PAD);
        if (ramp.geometry == TitleGradient.Geometry.REFLECTED)
            return new TitleGradientAxis(w / 2, h / 2, -w / 2, h / 2, x + w / 2, y + h / 2, Spread.PAD);
        return new TitleGradientAxis(w, h, -w, h, x, y, Spread.PAD);
    }

    TitleGradientAxis translate(int dx, int dy) {
        return new TitleGradientAxis(a, b, c, d, x + dx, y + dy, spread);
    }

    double project(double px, double py, TitleGradient.Geometry geometry) {
        double dx = px - x, dy = py - y;
        double u = ua * dx + ub * dy;
        if (geometry == TitleGradient.Geometry.RADIAL) u = Math.hypot(u, va * dx + vb * dy);
        else if (geometry == TitleGradient.Geometry.REFLECTED) u = Math.abs(u);
        if (spread == Spread.REFLECT) return 1 - Math.abs(u - 2 * Math.floor(u / 2) - 1);
        if (spread == Spread.REPEAT) return u - Math.floor(u);
        return u;
    }

    static boolean same(TitleGradientAxis a, TitleGradientAxis b) {
        return a == b || a != null && b != null && a.a == b.a && a.b == b.b && a.c == b.c
                && a.d == b.d && a.x == b.x && a.y == b.y && a.spread == b.spread;
    }

    JsonObject json() {
        JsonObject data = new JsonObject();
        data.addProperty("a", a);
        data.addProperty("b", b);
        data.addProperty("c", c);
        data.addProperty("d", d);
        data.addProperty("x", x);
        data.addProperty("y", y);
        data.addProperty("spread", spread.name());
        return data;
    }

    private static double number(JsonObject row, String key) {
        if (!row.has(key) || !row.get(key).isJsonPrimitive() || !row.getAsJsonPrimitive(key).isNumber())
            throw new IllegalArgumentException("axis");
        return row.get(key).getAsDouble();
    }

    static TitleGradientAxis read(JsonObject row) {
        return new TitleGradientAxis(number(row, "a"), number(row, "b"), number(row, "c"), number(row, "d"),
                number(row, "x"), number(row, "y"), Spread.valueOf(TitleProjectCodec.string(row, "spread")));
    }
}
