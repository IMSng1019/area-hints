package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleTimeline.Clip;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 组件实例在源列表中用从 1 开始的序号引用。序号与域名层级无关，复制工程时重建本地引用。 */
final class TitleComponents {
    static final int MAX_DEPTH = 8, MAX_EXPANDED = 512;
    private static final int MAX_WORK = 131072;

    private TitleComponents() {}

    static boolean used(TitleProject project) {
        for (Style style : project.styles) if (linked(style.layers)) return true;
        for (List<Layer> template : project.components) if (linked(template)) return true;
        return false;
    }

    static boolean linked(List<Layer> layers) {
        for (Layer layer : layers) if (layer.source == Source.COMPONENT) return true;
        return false;
    }

    static Layer instance(TitleProject project, int index) {
        Layer link = new Layer(Source.COMPONENT);
        link.n = index + 1;
        link.definition = project.components.get(index);
        // 默认只播放内部图层的入退场，显式添加的外层动画再作用于整个组件。
        link.motion = TitleProject.Motion.STATIC;
        link.floating = true;
        return link;
    }

    // 更新源、改序和撤销后，所有祖先实例也必须放弃上次的排版和局部时钟。
    static void wire(TitleProject project) {
        project.eachLayer(layer -> {
            if (layer.source != Source.COMPONENT) return;
            layer.definition = layer.n > 0 && layer.n <= project.components.size()
                    ? project.components.get(layer.n - 1) : null;
            for (Clip clip : layer.clips) clip.nested = null;
        });
    }

    static boolean references(TitleProject project, int index) {
        for (Style style : project.styles) if (contains(style.layers, index)) return true;
        for (List<Layer> template : project.components) if (contains(template, index)) return true;
        return false;
    }

    private static boolean contains(List<Layer> layers, int index) {
        for (Layer layer : layers) if (layer.source == Source.COMPONENT && layer.n == index + 1) return true;
        return false;
    }

    static boolean remove(TitleProject project, int index) {
        if (references(project, index)) return false;
        project.components.remove(index);
        project.eachLayer(layer -> {
            if (layer.source == Source.COMPONENT && layer.n > index + 1) layer.n--;
        });
        wire(project);
        return true;
    }

    // 深复制被选实例所能到达的定义。同一子组件在新分支中仍只保留一份。
    static boolean fork(TitleProject project, Layer instance) {
        if (instance == null || instance.locked || instance.source != Source.COMPONENT) return false;
        List<List<Layer>> extra = new ArrayList<>();
        int next = fork(project, instance.n - 1, extra, new HashMap<>());
        if (project.components.size() + extra.size() > TitleProject.MAX_LIBRARY) return false;
        project.components.addAll(extra);
        instance.n = next + 1;
        wire(project);
        return true;
    }

    private static int fork(TitleProject project, int index, List<List<Layer>> extra, Map<Integer, Integer> indices) {
        Integer existing = indices.get(index);
        if (existing != null) return existing;
        int next = project.components.size() + extra.size();
        indices.put(index, next);
        List<Layer> copy = TitleFormat.copies(project.components.get(index));
        extra.add(copy);
        for (Layer layer : copy) if (layer.source == Source.COMPONENT)
            layer.n = fork(project, layer.n - 1, extra, indices) + 1;
        return next;
    }

    // 先校验整张图再构建播放快照，包含未插入、已隐藏的组件，防止间接自引用和指数展开。
    static boolean valid(TitleProject project) {
        if (project.components.size() > TitleProject.MAX_LIBRARY) return false;
        Cost[] costs = new Cost[project.components.size()];
        for (int i = 0; i < costs.length; i++) if (!cost(project, i, costs)) return false;
        for (Style style : project.styles) if (linked(style.layers)
                && measure(project, style.layers, costs) == null) return false;
        return true;
    }

    private static final class Cost {
        int depth, layers, work;
    }

    private static boolean cost(TitleProject project, int id, Cost[] costs) {
        if (id < 0 || id >= costs.length) return false;
        if (costs[id] != null) return costs[id].depth >= 0;
        Cost pending = new Cost();
        pending.depth = -1;
        costs[id] = pending;
        Cost result = measure(project, project.components.get(id), costs);
        if (result == null) return false;
        costs[id] = result;
        return true;
    }

    private static Cost measure(TitleProject project, List<Layer> layers, Cost[] costs) {
        if (layers.size() > TitleProject.MAX_LAYERS) return null;
        Cost total = new Cost();
        total.layers = layers.size();
        for (Layer layer : layers) {
            if (layer.source != Source.COMPONENT) {
                for (Clip clip : layer.clips) total.work += clip.animation.pointCount() + 1;
                continue;
            }
            int id = layer.n - 1;
            if (layer.art != null || !layer.text.isEmpty() || !cost(project, id, costs)) return null;
            Cost child = costs[id];
            int repeats = Math.max(1, layer.clips.size());
            total.depth = Math.max(total.depth, 1 + child.depth);
            total.layers += repeats * child.layers;
            // 对未使用链接的旧工程保留原有上限，仅限制新增引用反复展开的代价。
            if (child.work > MAX_WORK / repeats || total.layers > MAX_EXPANDED || total.depth > MAX_DEPTH) return null;
            total.work += repeats * child.work;
            for (Clip clip : layer.clips) total.work += clip.animation.pointCount() + 1;
        }
        return total.depth > 0 && total.work > MAX_WORK ? null : total;
    }

    // 每个实例片段都有自己的子层、排版缓存和播放计划。模板的时间原点固定为零。
    static Style local(Clip clip, Layer layer, Style parent) {
        if (clip.nested == null) {
            clip.nested = new Style(TitleFormat.copies(layer.definition));
        }
        clip.nested.timing = clip.timing(parent);
        return clip.nested;
    }
}
