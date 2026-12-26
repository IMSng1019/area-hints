package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Clip;

/** 单次绘制或拖动的时间视口。拖长片段改变工程总长时，鼠标下的时间保持稳定。 */
final class TitleTrackAxis {
    final int x, right;
    final long start, span;
    private final Style style;
    private final java.util.function.BooleanSupplier snap;

    TitleTrackAxis(int x, int right, long start, long span, Style style, boolean snap) {
        this(x, right, start, span, style, () -> snap);
    }

    TitleTrackAxis(int x, int right, long start, long span, Style style, java.util.function.BooleanSupplier snap) {
        this.x = x;
        this.right = right;
        this.start = start;
        this.span = span;
        this.style = style;
        this.snap = snap;
    }

    int pixel(long ms) {
        // 极短视口下远端点可能超出 int 范围，画布外仅需保留方向。
        if (ms < start - span) return x - (right - x);
        if (ms > start + span * 2) return right + (right - x);
        return x + (int) Math.round((ms - start) * (double) (right - x) / span);
    }

    boolean visible(long ms) {
        return ms >= start && ms <= start + span;
    }

    long delta(int pixels) {
        return Math.round(pixels * (double) span / (right - x));
    }

    long time(int px) {
        return start + delta(px - x);
    }

    // 先找附近的精确边界，再按刻取整。关掉吸附后保留毫秒精度。
    long snap(long ms, Clip exclude, boolean clips) {
        if (!snap.getAsBoolean()) return Math.max(0, ms);
        long best = Math.round(ms / (double) TitleTiming.TICK_MS) * TitleTiming.TICK_MS;
        long distance = Math.max(1, delta(4)) + 1;
        long origin = style.startMs;
        for (long point : new long[]{0, origin, origin + style.timing.enterMs(),
                origin + style.timing.exitStartMs(), origin + style.timing.totalMs()}) {
            if (Math.abs(point - ms) < distance) {
                distance = Math.abs(point - ms);
                best = point;
            }
        }
        if (clips) {
            for (TitleAudio.Track track : style.audio) {
                for (TitleAudio.Clip item : track.clips) {
                    if (item.time == exclude) continue;
                    long a = item.time.start(style), b = item.time.end(style);
                    long point = Math.abs(a - ms) < Math.abs(b - ms) ? a : b;
                    if (Math.abs(point - ms) < distance) {
                        distance = Math.abs(point - ms);
                        best = point;
                    }
                }
            }
            for (Layer layer : style.layers) {
                for (Clip clip : layer.clips) {
                    if (clip == exclude) continue;
                    long a = clip.start(style), b = clip.end(style);
                    long point = Math.abs(a - ms) < Math.abs(b - ms) ? a : b;
                    if (Math.abs(point - ms) < distance) {
                        distance = Math.abs(point - ms);
                        best = point;
                    }
                }
            }
        }
        for (long marker : style.markers) {
            if (Math.abs(marker - ms) < distance) {
                distance = Math.abs(marker - ms);
                best = marker;
            }
        }
        return Math.max(0, best);
    }
}
