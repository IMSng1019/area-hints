package areahint.titleeditor;

/** 跳字片段的三段时长。以毫秒保存，播放时只看相对触发瞬间的时间。 */
public final class TitleTiming {
    public static final int TICK_MS = 50;
    public static final TitleTiming DEFAULT = new TitleTiming(500, 3000, 300);
    public static final long MAX_PHASE_MS = 9999 * TICK_MS;
    private final long enter, hold, exit;

    public TitleTiming(long enterMs, long holdMs, long exitMs) {
        enter = checked(enterMs);
        hold = checked(holdMs);
        exit = checked(exitMs);
    }

    private static long checked(long value) {
        if (value < 0 || value > MAX_PHASE_MS) throw new IllegalArgumentException("跳字阶段时长越界");
        return value;
    }

    public long enterMs() { return enter; }
    public long holdMs() { return hold; }
    public long exitMs() { return exit; }
    public long exitStartMs() { return enter + hold; }
    public long totalMs() { return exitStartMs() + exit; }

    boolean sameAs(TitleTiming other) {
        return other != null && enter == other.enter && hold == other.hold && exit == other.exit;
    }

    // 区间左闭右开，跳过时长为零的阶段，拖到结尾与自然播完一致。
    public Frame at(long elapsedMs) {
        if (elapsedMs < 0) return new Frame(0, 0, false);
        if (elapsedMs >= totalMs()) return new Frame(0, -15, true);
        if (elapsedMs < enter) {
            float remaining = 1 - (float) elapsedMs / enter;
            return new Frame(1 - remaining * remaining * remaining, 0, false);
        }
        if (elapsedMs <= exitStartMs()) return new Frame(1, 0, false);
        float t = (float) (elapsedMs - exitStartMs()) / exit;
        float progress = t * t * t;
        return new Frame(1 - progress, -15 * progress, false);
    }

    public static final class Frame {
        public final float alpha, offsetY;
        public final boolean finished;

        private Frame(float alpha, float offsetY, boolean finished) {
            this.alpha = alpha;
            this.offsetY = offsetY;
            this.finished = finished;
        }
    }
}
