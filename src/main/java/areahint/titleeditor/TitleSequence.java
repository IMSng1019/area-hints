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
        private List<Entry> sources;
        List<Frame> children;

        Row(int index, Layer layer, List<TitleContext.Part> parts) {
            this.index = index;
            this.layer = layer;
            this.parts = parts;
        }

        // 行的位置只依赖最终排版，间歇性片段开关时不挤动相邻行。
        Row sample(Style style, long elapsed, float opacity) {
            Row result = new Row(index, layer, parts);
            result.sources = sources;
            result.resample(style, elapsed, opacity);
            return result;
        }

        void resample(Style style, long elapsed, float opacity) {
            poses.clear();
            if (sources != null) children = new ArrayList<>();
            for (int i = 0; i < layer.clips.size(); i++) {
                TitleTimeline.Clip clip = layer.clips.get(i);
                if (!clip.available(style) || elapsed < clip.start(style) || elapsed >= clip.end(style)) continue;
                TitleAnimation.Pose pose = clip.animation.pose(layer, clip.playTiming(style), clip.source(style, elapsed), opacity);
                if (pose.units.enabled() && layer.glyphs != null)
                    pose.plan = clip.plan(style, layer.glyphs, layer.measured == null ? null : layer.measured.lines);
                if (sources != null) {
                    Entry child = sources.get(i);
                    if (child.rows.isEmpty()) continue;
                    children.add(new Frame(child, pose.ms, -1, false, false, pose.alpha));
                }
                poses.add(pose);
            }
            // 容器不在播放区间时只测量一次静态排版，避免其他自动排布的行来回跳动。
            if (children != null && children.isEmpty()) {
                for (Entry source : sources) if (!source.rows.isEmpty()) {
                    children.add(new Frame(source, 0, -1, false, false, 0));
                    break;
                }
            }
        }
    }

    // 一次触发占用一个播放项，其中可包含多个图层和时间轴片段。
    private static final class Entry {
        final Style style;
        Style soundStyle;
        final int index;
        final boolean legacyFont, typography;
        final List<Row> rows = new ArrayList<>();
        long start, fadeAt, fadeMs, duration, visualEnd, textEnd;

        Entry(Style style, TitleContext context, int index, long start, boolean legacyFont) {
            this(style, context, index, start, legacyFont, 0);
        }

        private Entry(Style style, TitleContext context, int index, long start, boolean legacyFont, int depth) {
            this.style = style;
            soundStyle = style;
            this.legacyFont = legacyFont;
            this.index = index;
            this.start = start;
            boolean solo = style.soloing();
            typography = style.typeset(solo);
            for (int i = 0; i < style.layers.size(); i++) {
                Layer layer = style.layers.get(i);
                layer.absent = true;
                if (layer.hidden || solo && !layer.solo || layer.clips.isEmpty()) {
                    layer.bind(style, Collections.emptyList(), false);
                    continue;
                }
                if (layer.source == Source.COMPONENT) {
                    if (depth >= TitleComponents.MAX_DEPTH || layer.definition == null) continue;
                    Row row = new Row(i, layer, Collections.emptyList());
                    row.sources = new ArrayList<>();
                    boolean any = false;
                    for (TitleTimeline.Clip clip : layer.clips) {
                        Entry child = new Entry(TitleComponents.local(clip, layer, style), context, index, 0,
                                legacyFont, depth + 1);
                        row.sources.add(child);
                        if (!child.rows.isEmpty() && clip.length(style) > 0) any = true;
                    }
                    if (any) rows.add(row);
                    continue;
                }
                // 图片没有文字占位。切换来源时也要清掉上一次的字素计划，避免沿用旧时长。
                boolean image = layer.source == Source.IMAGE;
                List<TitleContext.Part> parts = image ? Collections.emptyList() : context.parts(layer);
                // 只有旧版标准主副行沿用平台的整行排版。自定义来源即使未调整外观也要按字素实测。
                boolean standard = layer.source == Source.TITLE || layer.source == Source.SUBTITLE;
                boolean visible = layer.bind(style, parts, typography || !standard);
                if (image ? layer.art == null : !visible) continue;
                for (TitleTimeline.Clip clip : layer.clips) {
                    if (clip.length(style) <= 0) continue;
                    rows.add(new Row(i, layer, parts));
                    break;
                }
            }
            // 每层只检查一次父链。0 表示缺失或正在检查，1 表示待查，2 表示整条链均可用。
            byte[] status = new byte[style.layers.size()];
            for (Row row : rows) status[row.index] = 1;
            rows.removeIf(row -> !available(row.index, status));
            // 内容存在与否只看绑定和显隐，动画某帧的透明度为零不能重启提示音。
            for (Row row : rows) row.layer.absent = false;
            retime();
        }

        // 旧提示音只在播放快照里成为片头音，不给草稿添加音轨，也不延长原样式的排队时长。
        void prompt(TitleAudio.Clip clip) {
            if (clip == null || !style.audio.isEmpty()) return;
            soundStyle = new Style();
            soundStyle.timing = style.timing;
            soundStyle.startMs = style.startMs;
            TitleAudio.Track track = new TitleAudio.Track();
            track.clips.add(clip.copy());
            soundStyle.audio.add(track);
        }

        private boolean available(int index, byte[] status) {
            if (index < 0 || status[index] == 0) return false;
            if (status[index] == 2) return true;
            // 沿父引用递归最多经过 128 层。先暂标为不可用，遇到环时整条依赖链一起收起。
            status[index] = 0;
            Layer layer = style.layers.get(index);
            Layer parent = TitleFormat.parent(style.layers, layer);
            if (layer.format.backdrop.union) {
                // 空副字幕不占间距，只有所有参照都为空才收起联合底纹。
                boolean any = false;
                for (Layer target : layer.format.backdrop.targets) {
                    if (available(style.layers.indexOf(target), status)) { any = true; break; }
                }
                if (!any) return false;
            } else if (parent == null ? layer.format.anchor == TitleFormat.Anchor.LAYER
                    : !available(style.layers.indexOf(parent), status)) return false;
            for (TitleTimeline.Clip clip : layer.clips) {
                if (clip.length(style) <= 0) continue;
                if (clip.linked && !available(style.layers.indexOf(clip.target), status)) continue;
                status[index] = 2;
                return true;
            }
            return false;
        }

        void retime() {
            visualEnd = textEnd = 0;
            long subtitleEnd = 0;
            for (Row row : rows) {
                Source source = row.layer.source;
                for (TitleTimeline.Clip item : row.layer.clips) {
                    if (!item.available(style) || item.length(style) <= 0) continue;
                    long end = item.end(style);
                    visualEnd = Math.max(visualEnd, end);
                    if (source == Source.SUBTITLE) subtitleEnd = Math.max(subtitleEnd, end);
                    else if (source != Source.IMAGE && source != Source.TEXT) textEnd = Math.max(textEnd, end);
                }
            }
            // 纯副字幕样式也能延续换字，但副字幕比地名更长时不能让新地名跳过入场。
            if (textEnd == 0) textEnd = subtitleEnd;
            // 排队保留整段时长及可听尾声，换字和并行布局只沿用仍有效的画面。
            duration = Math.max(TitleAudio.end(style, false), rows.isEmpty() ? 0 : style.startMs + style.timing.totalMs());
            duration = Math.max(duration, visualEnd);
        }

        long reusableUntil() {
            if (textEnd > 0) return textEnd;
            return visualEnd > 0 ? visualEnd : duration;
        }

        // 刚打开工程就定位到自动换行产生的尾段时，须先让绘制端实测，不能按未分行的长度截断。
        boolean needsMeasurement(long ms, boolean preview) {
            for (Row row : rows) {
                // 编辑器允许重新定位到改变字号或窗口后增长的尾段，此时上一次的测量可能已经失效。
                if (row.layer.glyphs == null || !preview && row.layer.measured != null) continue;
                for (TitleTimeline.Clip clip : row.layer.clips) {
                    TitleUnits u = clip.animation.units;
                    TitleTiming timing = clip.timing(style);
                    if (u.target == TitleUnits.Target.LINE && u.pace == TitleUnits.Pace.INTERVAL
                            && clip.durationMs == 0 && timing.enterMs() > 0
                            && ms < clip.start(style) + TitleTiming.MAX_PHASE_MS + timing.holdMs() + timing.exitMs())
                        return true;
                }
            }
            return false;
        }

        long end() {
            long normal = start + duration;
            return fadeMs == 0 ? normal : Math.min(normal, fadeAt + fadeMs);
        }

        boolean compatible(Entry next) {
            return index == next.index && legacyFont == next.legacyFont && style.startMs == next.style.startMs
                    && style.timing.sameAs(next.style.timing) && style.sameLayout(next.style)
                    && TitleFollow.sameAudio(soundStyle, next.soundStyle);
        }
    }

    public static final class Frame {
        private final Entry entry;
        final Style style;
        final boolean legacyFont;
        final List<Row> rows;
        final TitleTiming.Frame phase;
        final long elapsed;
        final float opacity;
        final int gap;
        final boolean columns;

        private Frame(Entry clip, long now, int gap, boolean columns, boolean preview) {
            this(clip, now, gap, columns, preview, 1);
        }

        private Frame(Entry clip, long now, int gap, boolean columns, boolean preview, float parentAlpha) {
            entry = clip;
            style = clip.style;
            legacyFont = clip.legacyFont;
            // 定位预览的播放项只使用一次，可就地采样。连续播放保留各帧互不影响的姿态快照。
            rows = preview ? clip.rows : new ArrayList<>(clip.rows.size());
            elapsed = now - clip.start;
            phase = clip.style.timing.at(elapsed - clip.style.startMs);
            opacity = parentAlpha * (clip.fadeMs == 0 ? 1 : Math.max(0, 1 - (float) (now - clip.fadeAt) / clip.fadeMs));
            for (Row row : clip.rows) {
                if (preview) row.resample(style, elapsed, opacity);
                else rows.add(row.sample(style, elapsed, opacity));
            }
            this.gap = gap;
            this.columns = columns;
        }

        boolean typography() { return entry.typography; }

        // 自动换行可能改变按行固定间隔的真实入场时长，首帧就用新时钟重新采样。
        void reflow() {
            entry.retime();
            for (Row row : rows) row.resample(style, elapsed, opacity);
        }
    }

    private final List<Entry> clips = new ArrayList<>();
    private Mode mode;
    private int gap;
    private boolean columns;

    public void clear() { clips.clear(); }
    public boolean active() { return !clips.isEmpty(); }

    // 编辑器第一帧先提交声音再绘制，需在此绑定本次样本文字，避免沿用上个样本的副字幕状态。
    static void prepareAudio(Style style, TitleContext context) {
        if (TitleFollow.audio(style)) new Entry(style, context, 0, 0, false);
    }

    // 直接定位与实播共用取值和帧求值，不重放触发历史。
    public static List<Frame> preview(Style style, TitleContext context, long elapsedMs) {
        return preview(style, context, elapsedMs, false);
    }

    public static List<Frame> preview(Style style, TitleContext context, long elapsedMs, boolean legacyFont) {
        Entry clip = new Entry(style, context, 0, 0, legacyFont);
        if (elapsedMs < 0 || elapsedMs >= style.totalMs() && !clip.needsMeasurement(elapsedMs, true)) return Collections.emptyList();
        return Collections.singletonList(new Frame(clip, elapsedMs, -1, false, true));
    }

    public void trigger(TitleProject project, TitleContext context, Visit visit, long now) {
        trigger(project, context, visit, now, null);
    }

    public void trigger(TitleProject project, TitleContext context, Visit visit, long now, TitleAudio.Clip prompt) {
        if (visit == null) return;
        int rule = project.match(context, visit);
        int index = rule < 0 ? 0 : project.rules.get(rule).style;
        Entry next = new Entry(project.effectiveStyle(index).copy(), context, index, now, project.legacyFont);
        next.prompt(prompt);
        if (mode != project.mode) clear();
        mode = project.mode;
        advance(now);
        gap = mode == Mode.PARALLEL ? project.gap : -1;
        columns = project.columns;
        boolean empty = next.rows.isEmpty() && next.duration == 0;
        if (!clips.isEmpty()) {
            Entry last = clips.get(clips.size() - 1);
            switch (mode) {
                case REPLACE: clear(); break;
                case TEXT:
                    // 同一可复用样式延续背景、饰线与闪烁时钟，重新绑定全部内容；不兼容则从零入场。
                    // 仅剩音频、装饰或新域名缺失的副字幕时重新入场，防止整段新标题被跳过。
                    if (now - last.start < Math.min(last.reusableUntil(), next.reusableUntil()) && last.compatible(next)) {
                        next.start = last.start;
                        // 复用同一播放实例，换字时不重启正在响的片段。
                        next.soundStyle.audio.clear();
                        next.soundStyle.audio.addAll(last.soundStyle.audio);
                        TitleFollow.remapAudio(last.soundStyle.layers, next.soundStyle);
                    }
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

    public void advance(long now) { advance(now, false); }

    private void advance(long now, boolean drawing) {
        if (mode == Mode.QUEUE) {
            for (int i = 1; i < clips.size(); i++) clips.get(i).start = clips.get(i - 1).end();
        }
        // 首次绘制若直接落在自动换行延长的尾段，先实测一次。隐藏、淡出截止和已排队的交接仍按时回收。
        boolean probe = drawing && (mode != Mode.QUEUE || clips.size() == 1);
        clips.removeIf(clip -> now >= clip.end() && !(probe && clip.fadeMs == 0 && clip.needsMeasurement(now - clip.start, false)));
    }

    interface AudioConsumer {
        void sample(Style style, long elapsedMs, float opacity);
    }

    // 独立采样声音，无需创建画面、测字或重新匹配规则。
    void audio(long now, AudioConsumer consumer) {
        advance(now);
        // 新地点先分配音轨额度，避免交叠或并行时旧地点的尾声挤掉本次提示音。
        for (int i = clips.size() - 1; i >= 0; i--) {
            Entry item = clips.get(i);
            if (now < item.start || item.soundStyle.audio.isEmpty()) continue;
            float opacity = item.fadeMs == 0 ? 1 : Math.max(0, 1 - (float) (now - item.fadeAt) / item.fadeMs);
            consumer.sample(item.soundStyle, now - item.start, opacity);
        }
    }

    public List<Frame> frames(long now) {
        advance(now, true);
        List<Frame> frames = new ArrayList<>(clips.size());
        for (Entry clip : clips) {
            if (now < clip.start) continue;
            // 音轨继续按原时钟播放，但画面结束后不再挤占其它域名的堆叠或分栏空间。
            if (mode == Mode.PARALLEL && now - clip.start >= clip.visualEnd && !clip.needsMeasurement(now - clip.start, false)) continue;
            frames.add(new Frame(clip, now, gap, columns, false));
        }
        return frames;
    }
}
