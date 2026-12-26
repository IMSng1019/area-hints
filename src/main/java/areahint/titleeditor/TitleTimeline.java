package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;

/** 工程时间轴统一用毫秒，定位与剪辑均以触发瞬间为原点，与渲染帧率无关。 */
public final class TitleTimeline {
    public static final int MAX_CLIPS = 128, MAX_MARKERS = 256, MAX_MS = 3_600_000;
    // 样式最多延迟一小时，片段最多拉伸至一小时，尾段仍须允许完整裁切和分割。
    public static final int MAX_END_MS = 2 * MAX_MS;

    public enum Anchor { FIXED, START, ENTER, EXIT, END, RATIO }

    private TitleTimeline() {}

    public static final class Clip {
        private static final double EPSILON = 1e-7;
        public Anchor anchor = Anchor.START;
        public boolean linked;
        public Layer target;
        public long offsetMs;
        public double ratio;
        public TitleTiming timing;
        public TitleAnimation animation = new TitleAnimation();

        // 测量结果只属于本次内容，不写入工程。裁切、分割和变速保留用户指定的播放长度。
        transient Style nested;
        private transient TitleUnits.Plan plan;
        private transient TitleUnits selector;
        private transient List<TitleUnits.Glyph> glyphs;
        private transient int[] lines;
        private transient long enter;

        TitleUnits.Plan plan(Style style, List<TitleUnits.Glyph> text, int[] lineNumbers) {
            TitleUnits units = animation.units;
            long base = timing(style).enterMs();
            if (selector == null || glyphs != text || lines != lineNumbers || enter != base || !units.sameAs(selector)) {
                glyphs = text;
                lines = lineNumbers;
                enter = base;
                selector = units.copy();
                plan = units.plan(text, lines, base);
            }
            return plan;
        }

        long unitDurationMs() { return plan == null ? 0 : plan.totalMs; }

        void clearPlan() {
            glyphs = null;
            lines = null;
            plan = null;
            selector = null;
        }

        public TitleTiming playTiming(Style style) {
            TitleTiming base = timing(style);
            if (plan == null || animation.units.pace != TitleUnits.Pace.INTERVAL || !animation.units.enabled()
                    || enter != base.enterMs() || plan.totalMs <= enter || !animation.units.sameAs(selector)) return base;
            return new TitleTiming(plan.totalMs, base.holdMs(), base.exitMs());
        }

        // 播放长度为整数毫秒，左右裁掉的素材保留变速后的小数余量，避免压缩再展开时改变源区间。
        long durationMs;
        double headMs, tailMs;

        public Clip copy() {
            Clip copy = new Clip();
            copy.restore(this);
            copy.animation = animation.copy();
            return copy;
        }

        // 反向拖动从按下时的快照重算，避免多次吸附、取整产生累计误差。
        public void restore(Clip snapshot) {
            anchor = snapshot.anchor;
            linked = snapshot.linked;
            target = snapshot.target;
            offsetMs = snapshot.offsetMs;
            ratio = snapshot.ratio;
            timing = snapshot.timing;
            durationMs = snapshot.durationMs;
            headMs = snapshot.headMs;
            tailMs = snapshot.tailMs;
        }

        boolean sameAs(Clip other) {
            return linked == other.linked && anchor == other.anchor && offsetMs == other.offsetMs && ratio == other.ratio
                    && (timing == null ? other.timing == null : timing.sameAs(other.timing))
                    && durationMs == other.durationMs && headMs == other.headMs && tailMs == other.tailMs
                    && animation.sameAs(other.animation);
        }

        boolean inherited() {
            return !linked && anchor == Anchor.START && offsetMs == 0 && timing == null && animation.empty();
        }

        public TitleTiming timing(Style style) { return timing == null ? style.timing : timing; }

        // 直接编辑三段时长表示重新定义整段动画，传 null 则回到跟随样式的默认状态。
        public void timing(TitleTiming value) {
            timing = value;
            durationMs = 0;
            headMs = tailMs = 0;
        }

        public void inherit() { timing((TitleTiming) null); }

        boolean available(Style style) {
            return !linked || target != null && !target.absent && style.layers.contains(target)
                    && style.visible(target) && !target.clips.isEmpty();
        }

        public void follow(Style style, Layer layer) {
            if (layer != null) {
                for (Layer owner : style.layers) {
                    if (owner.clips.contains(this) && !TitleFollow.accepts(style.layers, owner, layer))
                        throw new IllegalArgumentException("循环时间参照");
                }
            }
            long position = start(style);
            linked = layer != null;
            target = layer;
            anchor = linked ? Anchor.START : Anchor.FIXED;
            offsetMs = linked ? 0 : position;
            ratio = 0;
        }

        private long base(Style style) { return base(style, null); }

        private long base(Style style, Map<Layer, TitleFollow.Window> known) {
            if (linked) return TitleFollow.window(style, target, known).base(this);
            switch (anchor) {
                case FIXED: return 0;
                case ENTER: return style.startMs + style.timing.enterMs();
                case EXIT: return style.startMs + style.timing.exitStartMs();
                case END: return style.startMs + style.timing.totalMs();
                case RATIO: return style.startMs + Math.round(ratio * style.timing.totalMs());
                default: return style.startMs;
            }
        }

        public long latestStart(Style style) { return MAX_END_MS - length(style); }
        public long start(Style style) { return start(style, null); }
        long start(Style style, Map<Layer, TitleFollow.Window> known) {
            return bound(base(style, known) + offsetMs, 0, latestStart(style));
        }
        public long end(Style style) { return start(style) + length(style); }
        private double full(Style style) { return length(style) + headMs + tailMs; }
        public long length(Style style) { return durationMs > 0 ? durationMs : playTiming(style).totalMs(); }

        public void move(Style style, long targetStart) {
            long target = bound(targetStart, 0, latestStart(style));
            if (anchor == Anchor.RATIO && linked) {
                TitleFollow.Window range = TitleFollow.window(style, this.target, null);
                ratio = (double) (bound(target, range.start, range.end) - range.start) / Math.max(1, range.end - range.start);
            } else if (anchor == Anchor.RATIO && style.timing.totalMs() > 0) {
                ratio = (double) bound(target - style.startMs, 0, style.timing.totalMs()) / style.timing.totalMs();
            }
            offsetMs = target - base(style);
        }

        public void bind(Style style, Anchor next) {
            long position = start(style);
            anchor = next;
            ratio = 0;
            move(style, position);
        }

        // 左闭右开，右端点仅供编辑器绘制。整段拉伸之后分割也保留毫秒级采样位置。
        public long source(Style style, long absoluteMs) {
            double local = absoluteMs - start(style) + headMs;
            return (long) Math.floor(local * playTiming(style).totalMs() / Math.max(1, full(style)) + EPSILON);
        }

        public long absolute(Style style, long localMs) {
            return absolute(style, localMs, start(style));
        }

        long absolute(Style style, long localMs, long start) {
            long total = Math.max(1, playTiming(style).totalMs());
            return start + (long) Math.ceil(localMs * full(style) / total - headMs - EPSILON);
        }

        // 片段两端都允许编辑。先比较源区间，避免压缩时将切口外的点取整到切口上。
        boolean containsSource(Style style, long ms) {
            return ms >= source(style, start(style)) && ms <= source(style, end(style));
        }

        // 拉伸后首毫秒可能与前一毫秒共用源采样，边界点仍需落在当前片段内。负值表示仅参与插值。
        long keyTime(Style style, TitleAnimation.Key key) {
            long ms = key.source(playTiming(style));
            if (!containsSource(style, ms)) return -1;
            return bound(absolute(style, ms), start(style), end(style));
        }

        public void trim(Style style, long left, long right) {
            if (length(style) <= 0) return;
            long a = start(style), b = end(style);
            long min = Math.max(0, a - (long) (headMs + EPSILON));
            long max = Math.min(MAX_END_MS, b + (long) (tailMs + EPSILON));
            long first = bound(left, min, (right == b ? b : max) - 1);
            long last = bound(right, first + 1, max);
            if (first == a && last == b) return;
            // 将当下素材长度固定，后续改样式时长不会使已分割的两段重叠。
            timing = timing(style);
            headMs = Math.max(0, headMs + (first - a));
            tailMs = Math.max(0, tailMs + (b - last));
            durationMs = last - first;
            // 比例绑定下分割出来的两段保留相同比例，否则改整体停留后切点会分离。
            offsetMs = first - base(style);
        }

        public void stretch(Style style, long left, long right) {
            long length = length(style);
            if (length <= 0) return;
            long first = bound(left, 0, MAX_END_MS - 1);
            long limit = (long) (MAX_MS * length / full(style) + EPSILON);
            long target = bound(bound(right, 0, MAX_END_MS) - first, 1, limit);
            if (right == end(style)) first = right - target;
            if (length != target) {
                timing = timing(style);
                durationMs = target;
                headMs = headMs * target / length;
                tailMs = tailMs * target / length;
            }
            offsetMs = first - base(style);
        }
    }

    private static long bound(long value, long min, long max) { return Math.max(min, Math.min(value, max)); }

    public static Clip split(Style style, Layer layer, Clip clip, long ms) {
        int index = layer.clips.indexOf(clip);
        if (layer.locked || index < 0 || layer.clips.size() >= MAX_CLIPS
                || ms <= clip.start(style) || ms >= clip.end(style)) return null;
        Clip right = clip.copy();
        if (clip.plan != null) right.plan(style, clip.glyphs, clip.lines);
        right.trim(style, ms, clip.end(style));
        clip.trim(style, clip.start(style), ms);
        layer.clips.add(index + 1, right);
        return right;
    }

    // 波纹移动所有可编辑轨的后续片段，用统一位移保护各片段间距。
    public static void ripple(Style style, Clip except, long from, long delta) {
        Map<Clip, Long> later = new LinkedHashMap<>();
        for (Layer layer : style.layers) {
            if (!layer.locked) for (Clip item : layer.clips) {
                long start = item.start(style);
                if (item != except && start >= from) later.put(item, start);
            }
        }
        for (TitleAudio.Track track : style.audio) {
            if (!track.locked) for (TitleAudio.Clip item : track.clips) {
                long start = item.time.start(style);
                if (item.time != except && start >= from) later.put(item.time, start);
            }
        }
        moveTogether(style, later, delta);
    }

    // 以手势开始时的绝对位置为准，先移动被引用的图层，再补偿联动片段尚未获得的位移。
    static void moveTogether(Style style, Map<Clip, Long> origins, long delta) {
        for (Map.Entry<Clip, Long> entry : origins.entrySet()) {
            long start = entry.getValue();
            delta = bound(delta, -start, entry.getKey().latestStart(style) - start);
        }
        Set<Layer> visited = new HashSet<>();
        Set<Clip> moved = new HashSet<>();
        for (Clip clip : origins.keySet()) moveAfterTarget(style, clip, origins, delta, visited, moved);
    }

    private static void moveAfterTarget(Style style, Clip clip, Map<Clip, Long> origins, long delta,
                                        Set<Layer> visited, Set<Clip> moved) {
        if (!moved.add(clip)) return;
        if (clip.linked && clip.target != null && visited.add(clip.target)) {
            for (Clip earlier : clip.target.clips) moveAfterTarget(style, earlier, origins, delta, visited, moved);
        }
        Long before = origins.get(clip);
        if (before != null && clip.start(style) != before + delta) clip.move(style, before + delta);
    }

    // 滚动只移动相邻片段的公共切点，外侧边界保持不变，不能超过任一侧原素材。
    public static void roll(Style style, Clip left, Clip right, long cut) {
        long join = left.end(style);
        if (join != right.start(style) || left.length(style) <= 0 || right.length(style) <= 0) return;
        long first = Math.max(left.start(style) + 1, join - (long) (right.headMs + Clip.EPSILON));
        long last = Math.min(right.end(style) - 1, join + (long) (left.tailMs + Clip.EPSILON));
        long target = bound(cut, first, last);
        left.trim(style, left.start(style), target);
        right.trim(style, target, right.end(style));
    }
}
