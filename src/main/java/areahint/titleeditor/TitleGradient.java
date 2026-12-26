package areahint.titleeditor;

import java.util.ArrayList;
import java.util.List;

/** 只保存中间色标。两端从域名、动画、前后景或矢量原稿取得，切换文字长度后重新取样。 */
final class TitleGradient {
    static final int SCALE = 10000, LIMIT = 14;
    enum Curve { LINEAR, SMOOTH, HOLD }
    enum Geometry { LINEAR, RADIAL, REFLECTED }

    static final class Stop {
        int at, argb;
        Stop(int at, int argb) { this.at = at; this.argb = argb; }
    }

    final List<Stop> stops = new ArrayList<>();
    Curve curve = Curve.LINEAR;
    Geometry geometry = Geometry.LINEAR;
    boolean reverse;

    boolean used() { return !stops.isEmpty() || reverse || curve != Curve.LINEAR || geometry != Geometry.LINEAR; }

    TitleGradient copy() {
        TitleGradient result = new TitleGradient();
        for (Stop stop : stops) result.stops.add(new Stop(stop.at, stop.argb));
        result.curve = curve;
        result.geometry = geometry;
        result.reverse = reverse;
        return result;
    }

    boolean sameAs(TitleGradient other) {
        if (curve != other.curve || geometry != other.geometry || reverse != other.reverse
                || stops.size() != other.stops.size()) return false;
        for (int i = 0; i < stops.size(); i++) {
            Stop a = stops.get(i), b = other.stops.get(i);
            if (a.at != b.at || a.argb != b.argb) return false;
        }
        return true;
    }

    int at(int index) {
        return index == 0 ? 0 : index > stops.size() ? SCALE : stops.get(index - 1).at;
    }

    // 强制严格递增，端点不占中间色标配额。返回的是包含首端点的显示序号。
    int add(int position, int argb) {
        if (position <= 0 || position >= SCALE || stops.size() >= LIMIT) return -1;
        int i = 0;
        while (i < stops.size() && stops.get(i).at < position) i++;
        if (i < stops.size() && stops.get(i).at == position) return -1;
        stops.add(i, new Stop(position, argb));
        return i + 1;
    }

    double projection(double x, double y, double dx, double dy) {
        double norm = Math.max(1, dx * dx + dy * dy);
        if (geometry == Geometry.RADIAL) return Math.sqrt((x * x + y * y) / norm);
        double t = (x * dx + y * dy) / norm;
        return geometry == Geometry.REFLECTED ? Math.abs(t) : t;
    }

    int sample(int start, int end, double fraction) {
        int at = Math.max(0, Math.min(SCALE, (int) Math.round(fraction * SCALE)));
        return color(start, end, reverse ? SCALE - at : at);
    }

    int color(int start, int end, int position) {
        int from = 0, to = SCALE, a = start, b = end;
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
        }
        if (position <= from) return a;
        if (position >= to) return b;
        if (curve == Curve.HOLD) return a;
        double t = (position - from) / (double) (to - from);
        if (curve == Curve.SMOOTH) t = t * t * (3 - 2 * t);
        int alpha = (int) Math.round((a >>> 24) * (1 - t) + (b >>> 24) * t);
        return alpha << 24 | TitleColor.mix(a, b, t);
    }
}
