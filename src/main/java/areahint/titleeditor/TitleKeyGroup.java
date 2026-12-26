package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Anchor;
import areahint.titleeditor.TitleTimeline.Clip;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 一次多点手势的不可变起点。计算采用源时间，落点校验通过后才写回各通道。 */
final class TitleKeyGroup {
    private static final class Point {
        final Property property;
        final Key live, initial;
        final long source, absolute;

        Point(Property property, Key key, TitleTiming timing, long absolute) {
            this.property = property;
            this.live = key;
            this.initial = key.copy();
            this.source = key.source(timing);
            this.absolute = absolute;
        }
    }

    private final Style style;
    private final Clip clip;
    private final TitleTiming timing;
    private final Map<Key, Point> points = new LinkedHashMap<>();
    private final Map<Property, List<Key>> order = new EnumMap<>(Property.class);
    private final Map<Property, Set<Long>> occupied = new EnumMap<>(Property.class);
    private final long min, max;
    final long first, last;
    private final long earliest, latest;
    private float down = 1, up = 1;

    TitleKeyGroup(Style style, Clip clip, Map<Key, Property> chosen) {
        this.style = style;
        this.clip = clip;
        timing = clip.playTiming(style);
        min = clip.source(style, clip.start(style));
        max = clip.source(style, clip.end(style));
        long left = Long.MAX_VALUE, right = 0, start = Long.MAX_VALUE, end = 0;
        for (Map.Entry<Key, Property> entry : chosen.entrySet()) {
            Key key = entry.getKey();
            Property property = entry.getValue();
            Point point = new Point(property, key, timing, clip.keyTime(style, key));
            points.put(key, point);
            order.computeIfAbsent(property, p -> new ArrayList<>(clip.animation.channel(p)));
            left = Math.min(left, point.source);
            right = Math.max(right, point.source);
            start = Math.min(start, point.absolute);
            end = Math.max(end, point.absolute);
            if (property == Property.OPACITY) {
                down = Math.min(down, point.initial.value);
                up = Math.min(up, 1 - point.initial.value);
            }
        }
        first = start;
        last = end;
        earliest = left;
        latest = right;
        for (Map.Entry<Property, List<Key>> row : order.entrySet()) {
            Set<Long> times = new HashSet<>();
            for (Key key : row.getValue()) if (!points.containsKey(key)) times.add(key.source(timing));
            occupied.put(row.getKey(), times);
        }
    }

    long absolute(Key key) { return points.get(key).absolute; }

    boolean drag(Key pivot, long target, boolean stretch) {
        Point anchor = points.get(pivot);
        if (stretch && earliest < latest && (anchor.source == earliest || anchor.source == latest)) {
            long bound = Math.max(min, Math.min(max, clip.source(style, target)));
            return anchor.source == earliest ? retime(bound, latest) : retime(earliest, bound);
        }
        long delta = target == anchor.absolute ? 0 : clip.source(style, target) - anchor.source;
        delta = Math.max(min - earliest, Math.min(max - latest, delta));
        return retime(earliest + delta, latest + delta);
    }

    boolean setTime(long start, boolean span) {
        if (span) {
            if (start <= 0 || first == last || start > clip.end(style) - first) return false;
            return retime(earliest, first + start == last ? latest : clip.source(style, first + start));
        }
        if (start < clip.start(style) || start > clip.end(style) - (last - first)) return false;
        long delta = first == start ? 0 : clip.source(style, start) - earliest;
        return retime(earliest + delta, latest + delta);
    }

    // 不同属性允许在同一毫秒打点，同一属性中原来分开的点不能被四舍五入合并。
    private boolean retime(long left, long right) {
        if (left < min || right > max || left > right || left == right && earliest != latest) return false;
        boolean reset = left == earliest && right == latest;
        Map<Property, Map<Long, Long>> used = new EnumMap<>(Property.class);
        Map<Key, Key> next = new LinkedHashMap<>();
        for (Point point : points.values()) {
            long offset = earliest == latest ? 0 : Math.round((point.source - earliest)
                    * (double) (right - left) / (latest - earliest));
            long target = left + offset;
            if (target != point.source && occupied.get(point.property).contains(target)) return false;
            Map<Long, Long> placed = used.computeIfAbsent(point.property, p -> new HashMap<>());
            Long previous = placed.put(target, point.source);
            if (previous != null && previous != point.source) return false;
            Key copy = point.initial.copy();
            if (target != point.source) copy.move(timing, target);
            next.put(point.live, copy);
        }
        return commit(next, reset);
    }

    boolean bind(Anchor anchor) {
        Map<Key, Key> next = new LinkedHashMap<>();
        for (Point point : points.values()) {
            Key copy = point.initial.copy();
            copy.bind(timing, anchor);
            next.put(point.live, copy);
        }
        return commit(next, false);
    }

    private boolean commit(Map<Key, Key> next, boolean reset) {
        for (List<Key> row : order.values()) {
            List<Key> candidates = new ArrayList<>(row.size());
            for (Key key : row) candidates.add(next.getOrDefault(key, key));
            candidates.sort(Comparator.comparingLong(k -> k.ms));
            for (int i = 0; i < candidates.size(); i++) {
                Key key = candidates.get(i);
                for (int j = i - 1; j >= 0 && candidates.get(j).ms == key.ms; j--)
                    if (key.sameTime(candidates.get(j))) return false;
            }
        }
        next.forEach(Key::restoreTime);
        order.forEach((property, original) -> {
            List<Key> row = clip.animation.keys(property);
            row.clear();
            row.addAll(original);
            if (!reset) row.sort(Comparator.comparingLong(k -> k.ms));
        });
        return true;
    }

    void gain(float amount) {
        float delta = Math.max(-down, Math.min(up, amount));
        for (Point point : points.values()) point.live.value = point.initial.value + delta;
    }

    /** 剪贴板只保留键值和相对时间，源图层与素材不随剪贴板长期存活。 */
    static final class Clipboard {
        private final Map<Key, Property> copies = new LinkedHashMap<>();
        private final Map<Key, Long> offsets = new HashMap<>();
        private long duration;

        Clipboard(TitleKeyGroup group) {
            for (Point point : group.points.values()) {
                Key copy = point.initial;
                copies.put(copy, point.property);
                offsets.put(copy, point.absolute - group.first);
                duration = Math.max(duration, point.absolute - group.first);
            }
        }

        boolean supports(TitleProject.Source source) {
            for (Property property : copies.values()) if (!TitleKeyPanel.supports(source, property)) return false;
            return true;
        }

        Map<Key, Property> paste(Style style, Clip target, long head) {
            if (head < target.start(style) || head > target.end(style) - duration) return null;
            TitleTiming timing = target.playTiming(style);
            Map<Key, Property> result = new LinkedHashMap<>();
            Map<Property, Set<Long>> times = new EnumMap<>(Property.class);
            Map<Property, Integer> count = new EnumMap<>(Property.class);
            for (Map.Entry<Key, Property> entry : copies.entrySet()) {
                Property property = entry.getValue();
                List<Key> existing = target.animation.channel(property);
                if (existing.size() + count.merge(property, 1, Integer::sum) > TitleAnimation.MAX_KEYS) return null;
                Set<Long> used = times.computeIfAbsent(property, p -> {
                    Set<Long> values = new HashSet<>();
                    for (Key key : existing) values.add(key.source(timing));
                    return values;
                });
                long ms = target.source(style, head + offsets.get(entry.getKey()));
                if (!used.add(ms) || !target.containsSource(style, ms)) return null;
                Key next = entry.getKey().copy();
                next.move(timing, ms);
                result.put(next, property);
            }
            result.forEach((key, property) -> target.animation.put(property, key));
            return result;
        }
    }
}
