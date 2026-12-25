package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Clip;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 图层时间参照。工程内使用对象身份，跨工程、组件和撤销快照时按对应关系重新链接。 */
final class TitleFollow {
    private TitleFollow() {}

    static boolean used(TitleProject project) {
        for (Style style : project.styles) {
            if (linked(style.layers) || audio(style)) return true;
        }
        for (List<Layer> rows : project.components) if (linked(rows)) return true;
        return false;
    }

    private static boolean linked(List<Layer> layers) {
        for (Layer layer : layers) for (Clip clip : layer.clips) if (clip.linked) return true;
        return false;
    }

    static boolean audio(Style style) {
        for (TitleAudio.Track track : style.audio)
            for (TitleAudio.Clip clip : track.clips) if (clip.time.linked) return true;
        return false;
    }

    static void remap(Clip clip, List<Layer> source, List<Layer> copies) {
        if (!clip.linked) return;
        int index = clip.target == null ? -1 : source.indexOf(clip.target);
        // 无对应层时保留绑定标志，断开的片段静默等待玩家重新选择，不能自动变成独立播放。
        clip.target = index < 0 ? null : copies.get(index);
    }

    static void remapAudio(List<Layer> source, Style copy) {
        for (TitleAudio.Track track : copy.audio)
            for (TitleAudio.Clip clip : track.clips) remap(clip.time, source, copy.layers);
    }

    static boolean same(List<Layer> first, List<Layer> second, Layer a, Layer b) {
        List<Layer> x = a.format.backdrop.targets, y = b.format.backdrop.targets;
        if (x.size() != y.size()) return false;
        for (int i = 0; i < x.size(); i++) if (first.indexOf(x.get(i)) != second.indexOf(y.get(i))) return false;
        for (int i = 0; i < a.clips.size(); i++) {
            Clip old = a.clips.get(i), next = b.clips.get(i);
            if (old.linked && first.indexOf(old.target) != second.indexOf(next.target)) return false;
        }
        return true;
    }

    // 在常规音轨内容比较成功后再比较局部引用，不能用不同快照之间的对象地址判断。
    static boolean sameAudio(Style first, Style second) {
        if (!TitleAudio.same(first.audio, second.audio)) return false;
        for (int i = 0; i < first.audio.size(); i++) {
            List<TitleAudio.Clip> a = first.audio.get(i).clips, b = second.audio.get(i).clips;
            for (int j = 0; j < a.size(); j++) {
                Clip old = a.get(j).time, next = b.get(j).time;
                if (old.linked && first.layers.indexOf(old.target) != second.layers.indexOf(next.target)) return false;
            }
        }
        return true;
    }

    // 排版父链和时间参照都要求目标可用，混合形成的环也要拒绝。
    static boolean accepts(List<Layer> layers, Layer owner, Layer target) {
        return target != null && layers.contains(target) && !reaches(layers, target, owner, new HashSet<Layer>());
    }

    private static boolean reaches(List<Layer> layers, Layer item, Layer owner, Set<Layer> seen) {
        if (item == null || !seen.add(item)) return false;
        if (item == owner || reaches(layers, TitleFormat.parent(layers, item), owner, seen)) return true;
        for (Layer target : item.format.backdrop.targets)
            if (reaches(layers, target, owner, seen)) return true;
        for (Clip clip : item.clips)
            if (clip.linked && reaches(layers, clip.target, owner, seen)) return true;
        return false;
    }

    // 跨片段引用以最先开始的一段取入场，以最后结束的一段取退场，裁切边界外的阶段压到切点。
    static final class Window {
        long start = Long.MAX_VALUE, enter, exit, end;

        long base(Clip clip) {
            switch (clip.anchor) {
                case FIXED: return 0;
                case ENTER: return enter;
                case EXIT: return exit;
                case END: return end;
                case RATIO: return start + Math.round((end - start) * clip.ratio);
                default: return start;
            }
        }
    }

    static Window window(Style style, Layer target, Map<Layer, Window> known) {
        if (known == null) known = new IdentityHashMap<>();
        Window existing = known.get(target);
        if (existing != null) return existing;
        Window result = new Window();
        known.put(target, result);
        if (target != null && style.layers.contains(target)) {
            for (Clip clip : target.clips) {
                long length = clip.length(style);
                if (length <= 0 || !clip.available(style)) continue;
                long a = clip.start(style, known), b = a + length;
                TitleTiming timing = clip.playTiming(style);
                if (a < result.start) {
                    result.start = a;
                    result.enter = Math.max(a, Math.min(b, clip.absolute(style, timing.enterMs(), a)));
                }
                if (b > result.end) {
                    result.end = b;
                    result.exit = Math.max(a, Math.min(b, clip.absolute(style, timing.exitStartMs(), a)));
                }
            }
        }
        if (result.start == Long.MAX_VALUE) result.start = 0;
        return result;
    }
}
