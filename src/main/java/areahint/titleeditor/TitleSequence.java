package areahint.titleeditor;

import areahint.titleeditor.TitleProject.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 独立于游戏刻的播放队列。每个 HUD 后端和编辑器各自持有，不承担检测与播放提示音。 */
public final class TitleSequence {
    static final class Row {
        final int index;
        final Layer layer;
        final List<TitleContext.Part> parts;
        final List<TitleAnimation.Pose> poses = new ArrayList<>();

        Row(int index, Layer layer, List<TitleContext.Part> parts) {
            this.index = index;
            this.layer = layer;
            this.parts = parts;
        }

        // 行的位置只依赖最终排版，间歇性片段开关时不挤动相邻行。
        Row sample(Style style, long elapsed, float opacity) {
            Row result = new Row(index, layer, parts);
            for (TitleTimeline.Clip clip : layer.clips) {
                if (elapsed < clip.start(style) || elapsed >= clip.end(style)) continue;
                result.poses.add(clip.animation.pose(layer, clip.timing(style), clip.source(style, elapsed), opacity));
            }
            return result;
        }
    }

    // 一次触发占用一个播放项，其中可包含多个图层和时间轴片段。
    private static final class Entry {
        final Style style;
        final int index;
        final List<Row> rows = new ArrayList<>();
        long start, fadeAt, fadeMs, duration;

        Entry(Style style, TitleContext context, int index, long start) {
            this.style = style;
            this.index = index;
            this.start = start;
            boolean solo = style.soloing();
            for (int i = 0; i < style.layers.size(); i++) {
                Layer layer = style.layers.get(i);
                if (layer.hidden || solo && !layer.solo || layer.clips.isEmpty()) continue;
                List<TitleContext.Part> parts = context.parts(layer);
                if (parts.isEmpty()) continue;
                long end = 0;
                for (TitleTimeline.Clip item : layer.clips) {
                    if (item.length(style) > 0) end = Math.max(end, item.end(style));
                }
                if (end == 0) continue;
                rows.add(new Row(i, layer, parts));
                duration = Math.max(duration, end);
            }
            // 缺失数据不延长队列；有内容时保留样式定义的整体节奏。
            if (!rows.isEmpty()) duration = Math.max(duration, style.startMs + style.timing.totalMs());
        }

        long end() {
            long normal = start + duration;
            return fadeMs == 0 ? normal : Math.min(normal, fadeAt + fadeMs);
        }

        boolean compatible(Entry next) {
            return index == next.index && style.startMs == next.style.startMs
                    && style.timing.sameAs(next.style.timing) && style.sameLayout(next.style);
        }
    }

    public static final class Frame {
        final List<Row> rows;
        final TitleTiming.Frame phase;
        final long elapsed;
        final float opacity;
        final int gap;
        final boolean columns;

        private Frame(Entry clip, long now, int gap, boolean columns) {
            rows = new ArrayList<>(clip.rows.size());
            elapsed = now - clip.start;
            phase = clip.style.timing.at(elapsed - clip.style.startMs);
            opacity = clip.fadeMs == 0 ? 1 : Math.max(0, 1 - (float) (now - clip.fadeAt) / clip.fadeMs);
            for (Row row : clip.rows) rows.add(row.sample(clip.style, elapsed, opacity));
            this.gap = gap;
            this.columns = columns;
        }
    }

    private final List<Entry> clips = new ArrayList<>();
    private Mode mode;
    private int gap;
    private boolean columns;

    public void clear() { clips.clear(); }
    public boolean active() { return !clips.isEmpty(); }

    // 直接定位与实播共用取值和帧求值，不重放触发历史。
    public static List<Frame> preview(Style style, TitleContext context, long elapsedMs) {
        if (elapsedMs < 0 || elapsedMs >= style.totalMs()) return Collections.emptyList();
        Entry clip = new Entry(style, context, 0, 0);
        return Collections.singletonList(new Frame(clip, elapsedMs, -1, false));
    }

    public void trigger(TitleProject project, TitleContext context, Visit visit, long now) {
        if (visit == null) return;
        int rule = project.match(context, visit);
        int index = rule < 0 ? 0 : project.rules.get(rule).style;
        Entry next = new Entry(project.effectiveStyle(index).copy(), context, index, now);
        if (mode != project.mode) clear();
        mode = project.mode;
        advance(now);
        gap = mode == Mode.PARALLEL ? project.gap : -1;
        columns = project.columns;
        boolean empty = next.rows.isEmpty();
        if (!clips.isEmpty()) {
            Entry last = clips.get(clips.size() - 1);
            switch (mode) {
                case REPLACE: clear(); break;
                case TEXT:
                    // 同一可复用样式延续背景、饰线与闪烁时钟，重新绑定全部内容；不兼容则从零入场。
                    // 若旧段只剩新内容没有的副字幕尾声，则重新入场，不能继承已过期的位置。
                    if (last.compatible(next) && now - last.start < next.duration) next.start = last.start;
                    clear();
                    break;
                case CROSSFADE:
                    // 高频切换最多同时保留新旧两段，旧段沿当前透明度提前退场。
                    clear();
                    if (project.overlapMs > 0) {
                        if (last.fadeMs == 0) {
                            last.fadeAt = now;
                            last.fadeMs = project.overlapMs;
                        }
                        clips.add(last);
                    }
                    break;
                case QUEUE:
                    if (empty) return;
                    // 保留正在播放的一段，队满时淘汰最旧的等待项，并压紧后续时间。
                    if (clips.size() > project.limit) {
                        while (clips.size() > project.limit) clips.remove(1);
                        for (int i = 1; i < clips.size(); i++) clips.get(i).start = clips.get(i - 1).end();
                    }
                    next.start = clips.get(clips.size() - 1).end();
                    break;
                case PARALLEL:
                    if (empty) return;
                    while (clips.size() >= project.limit) clips.remove(0);
                    break;
            }
        }
        if (!empty) clips.add(next);
    }

    public void advance(long now) {
        // 跳帧时按到达时间连续推进，隐藏 HUD 也不会积压过期内容。
        clips.removeIf(clip -> now >= clip.end());
    }

    public List<Frame> frames(long now) {
        advance(now);
        List<Frame> frames = new ArrayList<>(clips.size());
        for (Entry clip : clips) {
            if (now >= clip.start) frames.add(new Frame(clip, now, gap, columns));
        }
        return frames;
    }
}
