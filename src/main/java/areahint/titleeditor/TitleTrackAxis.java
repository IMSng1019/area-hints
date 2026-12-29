package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Clip;
import java.util.Collection;
import java.util.Collections;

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

    // 整段移动时两头竞争同一条辅助线。只有没有命中精确目标时才把左端按刻取整。
    static final class Alignment {
        private final long raw, length;
        private long distance;
        long time, guide = -1;

        Alignment(long raw, long length, long distance, boolean snap) {
            this.raw = raw;
            this.length = length;
            this.distance = distance;
            time = Math.max(0, snap ? Math.round(raw / (double) TitleTiming.TICK_MS) * TitleTiming.TICK_MS : raw);
        }

        void consider(long point) {
            long left = Math.abs(point - raw);
            long right = Math.abs(point - (raw + length));
            boolean tail = right < left && point >= length;
            long delta = tail ? right : left;
            if (delta >= distance) return;
            distance = delta;
            time = tail ? point - length : point;
            guide = point;
        }
    }

    long snap(long ms, Clip exclude, boolean clips) {
        return align(ms, 0, -1, clips ? Collections.singleton(exclude) : null, -1).time;
    }

    // 拖动标记时排除自身，移动一组片段时排除全部随行片段，避免吸回上一帧的位置。
    Alignment align(long ms, long length, long head, Collection<Clip> moving, long movingMarker) {
        boolean active = snap.getAsBoolean();
        Alignment result = new Alignment(ms, length, Math.max(1, delta(4)) + 1, active);
        if (!active) return result;
        if (head >= 0) result.consider(head);
        long origin = style.startMs;
        result.consider(0);
        result.consider(origin);
        result.consider(origin + style.timing.enterMs());
        result.consider(origin + style.timing.exitStartMs());
        result.consider(origin + style.timing.totalMs());
        if (moving != null) {
            for (TitleAudio.Track track : style.audio) {
                for (TitleAudio.Clip item : track.clips) {
                    if (moving.contains(item.time)) continue;
                    long start = item.time.start(style);
                    result.consider(start);
                    result.consider(start + item.time.length(style));
                }
            }
            for (Layer layer : style.layers) {
                for (Clip clip : layer.clips) {
                    if (moving.contains(clip)) continue;
                    long start = clip.start(style);
                    result.consider(start);
                    result.consider(start + clip.length(style));
                }
            }
        }
        for (long marker : style.markers) if (marker != movingMarker) result.consider(marker);
        return result;
    }
}
