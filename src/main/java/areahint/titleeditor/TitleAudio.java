package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Style;
import java.util.ArrayList;
import java.util.List;

/** 只保存素材引用和剪辑参数。沿用视觉片段的锚点、源时间、裁切规则和关键帧求值器。 */
public final class TitleAudio {
    public static final int MAX_TRACKS = 32;
    public static final int MAX_SOURCE_MS = 60_000;
    private TitleAudio() {}

    public static final class Track {
        public final List<Clip> clips = new ArrayList<>();
        String label = "";
        public boolean muted, solo, locked;
        public float volume = 1;

        public Track copy() {
            Track next = new Track();
            next.label = label;
            next.muted = muted;
            next.solo = solo;
            next.locked = locked;
            next.volume = volume;
            for (Clip clip : clips) next.clips.add(clip.copy());
            return next;
        }

        private boolean sameAs(Track other) {
            if (!label.equals(other.label) || muted != other.muted || solo != other.solo || locked != other.locked
                    || volume != other.volume || clips.size() != other.clips.size()) return false;
            for (int i = 0; i < clips.size(); i++) if (!clips.get(i).sameAs(other.clips.get(i))) return false;
            return true;
        }
    }

    public static final class Clip {
        public TitleTimeline.Clip time = new TitleTimeline.Clip();
        public String id;
        public float volume = 1, pitch = 1;
        public boolean muted;
        public long fadeInMs, fadeOutMs;
        // 默认跟随当前裁切边界，分割时仅固定切点内侧的原包络，避免在切点二次淡化。
        long fadeFrom = -1, fadeTo = -1;
        private transient Clip previous, resolved;

        public Clip(String id, long durationMs) {
            if (durationMs < 1 || durationMs > MAX_SOURCE_MS) throw new IllegalArgumentException("音频长度越界");
            this.id = id;
            time.anchor = TitleTimeline.Anchor.FIXED;
            time.timing = new TitleTiming(0, durationMs, 0);
        }

        public Clip copy() {
            Clip next = new Clip(id, time.timing.totalMs());
            next.time = time.copy();
            next.volume = volume;
            next.pitch = pitch;
            next.muted = muted;
            next.fadeFrom = fadeFrom;
            next.fadeTo = fadeTo;
            next.fadeInMs = fadeInMs;
            next.fadeOutMs = fadeOutMs;
            return next;
        }

        boolean sameAs(Clip other) {
            return id.equals(other.id) && time.sameAs(other.time) && volume == other.volume && pitch == other.pitch
                    && muted == other.muted && fadeFrom == other.fadeFrom && fadeTo == other.fadeTo
                    && fadeInMs == other.fadeInMs && fadeOutMs == other.fadeOutMs;
        }

        // 混音线程不持有草稿图层引用。只在绑定时刻或剪辑参数发生变化时重新冻结播放参数。
        Clip playback(Style style) {
            if (!time.linked) return this;
            long start = time.start(style);
            if (previous == null || resolved.time.offsetMs != start || !sameAs(previous)) {
                previous = copy();
                previous.time.target = null;
                resolved = copy();
                resolved.time.follow(style, null);
            }
            return resolved;
        }

        // 淡化与音量线都跟随源时间。分割后切点不会重新淡入，母线调整也不改写控制点。
        public float gain(Style style, long ms) {
            if (muted || !time.available(style) || ms < time.start(style) || ms >= time.end(style)) return 0;
            long source = time.source(style, ms);
            float value = volume * time.animation.value(TitleAnimation.Property.OPACITY, source, time.timing);
            if (fadeInMs > 0) {
                long from = fadeFrom >= 0 ? fadeFrom : time.source(style, time.start(style));
                value *= Math.max(0, Math.min(1, (float) (source - from) / fadeInMs));
            }
            if (fadeOutMs > 0) {
                long to = fadeTo >= 0 ? fadeTo : time.source(style, time.end(style));
                value *= Math.max(0, Math.min(1, (float) (to - source) / fadeOutMs));
            }
            return value;
        }

        public double speed(Style style) {
            return time.timing.totalMs() / (time.length(style) + time.headMs + time.tailMs);
        }

        public void speed(Style style, double value) {
            if (!(value >= .25 && value <= 4)) throw new IllegalArgumentException("音频速度越界");
            long start = time.start(style);
            time.stretch(style, start, start + Math.max(1, Math.round(time.length(style) * speed(style) / value)));
        }
    }

    static boolean same(List<Track> a, List<Track> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!a.get(i).sameAs(b.get(i))) return false;
        return true;
    }

    static boolean soloing(Style style) {
        for (Track track : style.audio) if (track.solo && !track.muted) return true;
        return false;
    }

    static long end(Style style, boolean includeMuted) {
        boolean solo = !includeMuted && soloing(style);
        long end = 0;
        for (Track track : style.audio) {
            if (!includeMuted && (track.muted || track.volume <= 0 || solo && !track.solo)) continue;
            // 草稿允许继续编辑无声片段，实播队列只等待片段及其所在音轨均有增益的尾声。
            for (Clip clip : track.clips) {
                if (!includeMuted && !clip.time.available(style)) continue;
                if (includeMuted || !clip.muted && clip.volume > 0) end = Math.max(end, clip.time.end(style));
            }
        }
        return end;
    }

    public static Clip split(Style style, Track track, Clip clip, long ms) {
        int index = track.clips.indexOf(clip);
        if (track.locked || index < 0 || track.clips.size() >= TitleTimeline.MAX_CLIPS
                || ms <= clip.time.start(style) || ms >= clip.time.end(style)) return null;
        Clip right = clip.copy();
        if (clip.fadeInMs > 0 && right.fadeFrom < 0) right.fadeFrom = clip.time.source(style, clip.time.start(style));
        if (clip.fadeOutMs > 0 && clip.fadeTo < 0) clip.fadeTo = clip.time.source(style, clip.time.end(style));
        right.time.trim(style, ms, clip.time.end(style));
        clip.time.trim(style, clip.time.start(style), ms);
        track.clips.add(index + 1, right);
        return right;
    }
}
