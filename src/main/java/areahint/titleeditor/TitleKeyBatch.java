package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleAudio.Track;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Anchor;
import areahint.titleeditor.TitleTimeline.Clip;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 一次联合选择按片段拆分，跨轨的起点、跨度和剪贴偏移都使用工程毫秒。 */
final class TitleKeyBatch {
    static final class Lane {
        final Layer layer;
        final Track track;
        final Clip clip;
        final Property property;

        Lane(Layer layer, Track track, Clip clip, Property property) {
            this.layer = layer;
            this.track = track;
            this.clip = clip;
            this.property = property;
        }

        boolean locked() { return layer == null ? track.locked : layer.locked; }
        List<Key> keys() { return clip.animation.channel(property); }
        long time(Style style, Key key) { return clip.keyTime(style, key); }
        int owner(Style style) { return layer == null ? -1 - style.audio.indexOf(track) : style.layers.indexOf(layer); }
        int count() { return layer == null ? track.clips.size() : layer.clips.size(); }
        Clip item(int i) { return layer == null ? track.clips.get(i).time : layer.clips.get(i); }

        int index() {
            for (int i = 0; i < count(); i++) if (item(i) == clip) return i;
            return -1;
        }

        boolean usable(Style style) {
            return !locked() && (layer == null ? style.audio.contains(track)
                    : style.layers.contains(layer) && TitleKeyPanel.supports(layer.source, property)) && index() >= 0;
        }

        // 仍在原片段内的点优先回原片段。跨过剪辑点时，只允许唯一且完整覆盖目标时间的片段。
        Clip destination(Style style, long left, long right) {
            if (!usable(style)) return null;
            if (clip.start(style) <= left && right <= clip.end(style)) return clip;
            Clip match = null;
            for (int i = 0; i < count(); i++) {
                Clip candidate = item(i);
                if (candidate.start(style) > left || candidate.end(style) < right) continue;
                if (match != null) return null;
                match = candidate;
            }
            return match;
        }
    }

    private final List<TitleKeyGroup> groups = new ArrayList<>();
    final long first, last, minDelta, maxDelta;

    TitleKeyBatch(Style style, Map<Key, Lane> selected) {
        Map<Clip, Map<Key, Property>> parts = new LinkedHashMap<>();
        selected.forEach((key, lane) -> parts.computeIfAbsent(lane.clip, c -> new LinkedHashMap<>()).put(key, lane.property));
        long from = Long.MAX_VALUE, to = 0, low = Long.MIN_VALUE, high = Long.MAX_VALUE;
        for (Map.Entry<Clip, Map<Key, Property>> item : parts.entrySet()) {
            Clip clip = item.getKey();
            TitleKeyGroup group = new TitleKeyGroup(style, clip, item.getValue());
            groups.add(group);
            from = Math.min(from, group.first);
            to = Math.max(to, group.last);
            low = Math.max(low, clip.start(style) - group.first);
            high = Math.min(high, clip.end(style) - group.last);
        }
        first = from;
        last = to;
        minDelta = low;
        maxDelta = high;
    }

    boolean setTime(long value, boolean span) {
        if (value < 0 || value > TitleTimeline.MAX_END_MS) return false;
        if (span) return first < last && apply(first, first + value);
        return apply(value, value + last - first);
    }

    boolean drag(long origin, long target, boolean stretch) {
        if (stretch && last > first) {
            if (origin == first) return apply(target, last);
            if (origin == last) return apply(first, target);
        }
        long delta = Math.max(minDelta, Math.min(maxDelta, target - origin));
        return apply(first + delta, last + delta);
    }

    // 先为所有片段校验目标和冲突，再统一写回，不让前几轨先行移动。
    private boolean apply(long left, long right) {
        if (left < 0 || right > TitleTimeline.MAX_END_MS || left > right || first < last && left == right) return false;
        List<Runnable> changes = new ArrayList<>();
        for (TitleKeyGroup group : groups) if (!group.plan(first, last, left, right, changes)) return false;
        changes.forEach(Runnable::run);
        return true;
    }

    boolean bind(Anchor anchor) {
        List<Runnable> changes = new ArrayList<>();
        for (TitleKeyGroup group : groups) if (!group.bind(anchor, changes)) return false;
        changes.forEach(Runnable::run);
        return true;
    }

    /** 在当前样式内按轨道粘贴。一个源片段的不同通道须进入同一目标，合并后再检查容量。 */
    static final class Clipboard {
        private static final class Copy {
            final Lane lane;
            final Key key;
            final long offset;
            Copy(Lane lane, Key key, long offset) {
                this.lane = lane;
                this.key = key.copy();
                this.offset = offset;
            }
        }
        private final Map<Clip, List<Copy>> copies = new LinkedHashMap<>();

        Clipboard(Style style, Map<Key, Lane> selected, long first) {
            selected.forEach((key, lane) -> copies.computeIfAbsent(lane.clip, id -> new ArrayList<>())
                    .add(new Copy(lane, key, lane.time(style, key) - first)));
        }

        boolean matches(java.util.function.Predicate<Layer> includes) {
            for (List<Copy> part : copies.values()) if (!includes.test(part.get(0).lane.layer)) return false;
            return true;
        }

        Map<Key, Lane> paste(Style style, long head) {
            if (head < 0 || head > TitleTimeline.MAX_END_MS) return null;
            Map<Clip, TitleKeyGroup.Clipboard> destinations = new LinkedHashMap<>();
            Map<Clip, Lane> owners = new LinkedHashMap<>();
            for (List<Copy> part : copies.values()) {
                long first = Long.MAX_VALUE, last = 0;
                for (Copy point : part) {
                    first = Math.min(first, head + point.offset);
                    last = Math.max(last, head + point.offset);
                }
                Lane lane = part.get(0).lane;
                Clip target = lane.destination(style, first, last);
                if (target == null) return null;
                owners.put(target, lane);
                TitleKeyGroup.Clipboard group = destinations.computeIfAbsent(target, c -> new TitleKeyGroup.Clipboard());
                for (Copy point : part) group.add(point.key, point.lane.property, point.offset);
                if (lane.layer != null && !group.supports(lane.layer.source)) return null;
            }
            Map<Key, Lane> result = new LinkedHashMap<>();
            for (Map.Entry<Clip, TitleKeyGroup.Clipboard> item : destinations.entrySet()) {
                Clip target = item.getKey();
                Map<Key, Property> keys = item.getValue().prepare(style, target, head);
                if (keys == null) return null;
                Lane owner = owners.get(target);
                keys.forEach((key, p) -> result.put(key, new Lane(owner.layer, owner.track, target, p)));
            }
            result.forEach((key, lane) -> lane.clip.animation.put(lane.property, key));
            return result;
        }
    }
}
