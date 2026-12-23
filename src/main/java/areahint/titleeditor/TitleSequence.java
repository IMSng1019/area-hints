package areahint.titleeditor;

import areahint.titleeditor.TitleProject.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 独立于游戏刻的播放队列。每个 HUD 后端和编辑器各自持有，不承担检测与播放提示音。 */
public final class TitleSequence {
    static final class Row {
        final Layer layer;
        final List<TitleContext.Part> parts;

        Row(Layer layer, List<TitleContext.Part> parts) {
            this.layer = layer;
            this.parts = parts;
        }
    }

    private static final class Clip {
        final Style style;
        final int index;
        final List<Row> rows = new ArrayList<>();
        long start, fadeAt, fadeMs;

        Clip(Style style, TitleContext context, int index, long start) {
            this.style = style;
            this.index = index;
            this.start = start;
            for (Layer layer : style.layers) {
                List<TitleContext.Part> parts = context.parts(layer);
                if (!parts.isEmpty()) rows.add(new Row(layer, parts));
            }
        }

        long end() {
            long normal = start + style.timing.totalMs();
            return fadeMs == 0 ? normal : Math.min(normal, fadeAt + fadeMs);
        }

        boolean compatible(Clip next) {
            TitleTiming a = style.timing, b = next.style.timing;
            return index == next.index && style.sameLayout(next.style) && a.enterMs() == b.enterMs()
                    && a.holdMs() == b.holdMs() && a.exitMs() == b.exitMs();
        }
    }

    public static final class Frame {
        final List<Row> rows;
        final TitleTiming.Frame phase;
        final long elapsed;
        final float opacity;
        final int gap;
        final boolean columns;

        private Frame(Clip clip, long now, int gap, boolean columns) {
            rows = clip.rows;
            elapsed = now - clip.start;
            phase = clip.style.timing.at(elapsed);
            opacity = clip.fadeMs == 0 ? 1 : Math.max(0, 1 - (float) (now - clip.fadeAt) / clip.fadeMs);
            this.gap = gap;
            this.columns = columns;
        }
    }

    private final List<Clip> clips = new ArrayList<>();
    private Mode mode;
    private int gap;
    private boolean columns;

    public void clear() { clips.clear(); }
    public boolean active() { return !clips.isEmpty(); }

    // 直接定位与实播共用取值和帧求值，不重放触发历史。
    public static List<Frame> preview(Style style, TitleContext context, long elapsedMs) {
        if (elapsedMs < 0 || elapsedMs >= style.timing.totalMs()) return Collections.emptyList();
        return Collections.singletonList(new Frame(new Clip(style, context, 0, 0), elapsedMs, -1, false));
    }

    public void trigger(TitleProject project, TitleContext context, Visit visit, long now) {
        if (visit == null) return;
        int rule = project.match(context, visit);
        int index = rule < 0 ? 0 : project.rules.get(rule).style;
        Clip next = new Clip(project.effectiveStyle(index).copy(), context, index, now);
        if (mode != project.mode) clear();
        mode = project.mode;
        advance(now);
        gap = mode == Mode.PARALLEL ? project.gap : -1;
        columns = project.columns;
        boolean empty = next.rows.isEmpty() || next.style.timing.totalMs() == 0;
        if (!clips.isEmpty()) {
            Clip last = clips.get(clips.size() - 1);
            switch (mode) {
                case REPLACE: clear(); break;
                case TEXT:
                    // 同一可复用样式延续背景、饰线与闪烁时钟，重新绑定全部内容；不兼容则从零入场。
                    if (last.compatible(next)) next.start = last.start;
                    clear();
                    break;
                case CROSSFADE:
                    // 高频切换最多同时保留新旧两段，旧段沿当前透明度提前退场。
                    clear();
                    if (project.overlapMs > 0) {
                        last.fadeAt = now;
                        last.fadeMs = project.overlapMs;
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
        for (Clip clip : clips) {
            if (now >= clip.start) frames.add(new Frame(clip, now, gap, columns));
        }
        return frames;
    }
}
