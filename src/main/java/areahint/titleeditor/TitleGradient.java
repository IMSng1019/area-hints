package areahint.titleeditor;

import java.util.ArrayList;
import java.util.List;

/** 只保存中间色标。两端从域名、动画、前后景或矢量原稿取得，切换文字长度后重新取样。 */
final class TitleGradient {
    static final int SCALE = 10000, LIMIT = 14;
    enum Curve { LINEAR, SMOOTH, HOLD }
    enum Geometry { LINEAR, RADIAL, REFLECTED }

    // 中点是从当前点到下一点的局部百分比。颜色、不透明度可以有不同的点数和位置。
    static class Point {
        int at, midpoint = 50;
        Point(int at) { this.at = at; }
    }

    static final class Stop extends Point {
        int argb;
        Stop(int at, int argb) { super(at); this.argb = argb; }
    }

    static final class Alpha extends Point {
        int value;
        Alpha(int at, int value) { super(at); this.value = value; }
    }

    final List<Stop> stops = new ArrayList<>();
    final List<Alpha> opacity = new ArrayList<>();
    int startAlpha = 100, endAlpha = 100, midpoint = 50, alphaMidpoint = 50;
    Curve alphaCurve = Curve.LINEAR;
    Curve curve = Curve.LINEAR;
    Geometry geometry = Geometry.LINEAR;
    boolean reverse;

    boolean usesOpacity() {
        return !opacity.isEmpty() || startAlpha != 100 || endAlpha != 100 || alphaMidpoint != 50 || alphaCurve != Curve.LINEAR;
    }

    boolean advanced() {
        if (usesOpacity() || midpoint != 50) return true;
        for (Stop stop : stops) if (stop.midpoint != 50) return true;
        return false;
    }

    boolean used() {
        return !stops.isEmpty() || reverse || curve != Curve.LINEAR || geometry != Geometry.LINEAR
                || midpoint != 50 || usesOpacity();
    }

    TitleGradient copy() {
        TitleGradient result = new TitleGradient();
        for (Stop stop : stops) {
            Stop copy = new Stop(stop.at, stop.argb);
            copy.midpoint = stop.midpoint;
            result.stops.add(copy);
        }
        for (Alpha alpha : opacity) {
            Alpha copy = new Alpha(alpha.at, alpha.value);
            copy.midpoint = alpha.midpoint;
            result.opacity.add(copy);
        }
        result.midpoint = midpoint;
        result.alphaMidpoint = alphaMidpoint;
        result.alphaCurve = alphaCurve;
        result.startAlpha = startAlpha;
        result.endAlpha = endAlpha;
        result.curve = curve;
        result.geometry = geometry;
        result.reverse = reverse;
        return result;
    }

    boolean sameAs(TitleGradient other) {
        if (curve != other.curve || geometry != other.geometry || reverse != other.reverse
                || midpoint != other.midpoint || alphaMidpoint != other.alphaMidpoint || alphaCurve != other.alphaCurve
                || startAlpha != other.startAlpha || endAlpha != other.endAlpha
                || opacity.size() != other.opacity.size() || stops.size() != other.stops.size()) return false;
        for (int i = 0; i < stops.size(); i++) {
            Stop a = stops.get(i), b = other.stops.get(i);
            if (a.at != b.at || a.argb != b.argb || a.midpoint != b.midpoint) return false;
        }
        for (int i = 0; i < opacity.size(); i++) {
            Alpha a = opacity.get(i), b = other.opacity.get(i);
            if (a.at != b.at || a.value != b.value || a.midpoint != b.midpoint) return false;
        }
        return true;
    }

    int at(int index) {
        return index == 0 ? 0 : index > stops.size() ? SCALE : stops.get(index - 1).at;
    }

    int alpha(int index) {
        return index == 0 ? startAlpha : index > opacity.size() ? endAlpha : opacity.get(index - 1).value;
    }

    void alpha(int index, int value) {
        if (value < 0 || value > 100) throw new IllegalArgumentException("opacity");
        if (index == 0) startAlpha = value;
        else if (index > opacity.size()) endAlpha = value;
        else opacity.get(index - 1).value = value;
    }

    // 强制严格递增，端点不占中间色标配额。返回的是包含首端点的显示序号。
    int add(int position, int argb) {
        return add(stops, new Stop(position, argb));
    }

    int addAlpha(int position, int value) {
        if (value < 0 || value > 100) return -1;
        return add(opacity, new Alpha(position, value));
    }

    private static <T extends Point> int add(List<T> points, T point) {
        if (point.at <= 0 || point.at >= SCALE || points.size() >= LIMIT) return -1;
        int i = 0;
        while (i < points.size() && points.get(i).at < point.at) i++;
        if (i < points.size() && points.get(i).at == point.at) return -1;
        points.add(i, point);
        return i + 1;
    }

    double projection(double x, double y, double dx, double dy) {
        double norm = Math.max(1, dx * dx + dy * dy);
        if (geometry == Geometry.RADIAL) return Math.sqrt((x * x + y * y) / norm);
        double t = (x * dx + y * dy) / norm;
        return geometry == Geometry.REFLECTED ? Math.abs(t) : t;
    }

    int position(double fraction) {
        int at = (int) Math.round(Math.max(0, Math.min(1, fraction)) * SCALE);
        return reverse ? SCALE - at : at;
    }

    int sample(int start, int end, double fraction) {
        int at = position(fraction);
        int argb = color(start, end, at);
        if (!usesOpacity()) return argb;
        int alpha = (int) Math.round((argb >>> 24) * opacityAt(at));
        return (argb & 0xffffff) | alpha << 24;
    }

    // 不透明度单独取样，保留画稿色标本身的 A 通道及文字层的时间动画。
    double opacityAt(int at) {
        int from = 0, a = startAlpha, mid = alphaMidpoint;
        for (int i = 0; i <= opacity.size(); i++) {
            Alpha next = i == opacity.size() ? null : opacity.get(i);
            int to = next == null ? SCALE : next.at;
            int b = next == null ? endAlpha : next.value;
            if (at == to) return b / 100.0;
            if (at < to) {
                double f = blend((at - from) / (double) (to - from), mid, alphaCurve);
                return (a + (b - a) * f) / 100;
            }
            from = to;
            a = b;
            if (next != null) mid = next.midpoint;
        }
        return endAlpha / 100.0;
    }

    private static double blend(double t, int midpoint, Curve curve) {
        if (curve == Curve.HOLD) return 0;
        if (midpoint != 50) {
            double mid = midpoint / 100.0;
            t = t <= mid ? .5 * t / mid : .5 + .5 * (t - mid) / (1 - mid);
        }
        return curve == Curve.SMOOTH ? t * t * (3 - 2 * t) : t;
    }

    int color(int start, int end, int position) {
        int from = 0, to = SCALE, a = start, b = end, mid = midpoint;
        for (int i = 0; i < stops.size(); i++) {
            Stop stop = stops.get(i);
            if (stop.at == position) return stop.argb;
            if (stop.at > position) {
                to = stop.at;
                b = stop.argb;
                break;
            }
            from = stop.at;
            a = stop.argb;
            mid = stop.midpoint;
        }
        if (position <= from) return a;
        if (position >= to) return b;
        double t = blend((position - from) / (double) (to - from), mid, curve);
        int alpha = (int) Math.round((a >>> 24) * (1 - t) + (b >>> 24) * t);
        return alpha << 24 | TitleColor.mix(a, b, t);
    }
}
