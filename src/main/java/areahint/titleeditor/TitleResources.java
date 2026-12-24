package areahint.titleeditor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 工程依赖仅来自明确引用，包含未激活的样式、静音片段、组件和附加原图。 */
final class TitleResources {
    private TitleResources() {}

    static List<String> files(TitleDocument doc) {
        Set<String> ids = new LinkedHashSet<>();
        font(ids, doc.font);
        for (TitleProject.Style style : doc.project.styles) {
            for (TitleProject.Layer layer : style.layers) font(ids, layer.format.font);
            for (TitleAudio.Track track : style.audio) {
                for (TitleAudio.Clip clip : track.clips) if (TitleMedia.validAudio(clip.id)) ids.add(clip.id);
            }
        }
        for (List<TitleProject.Layer> layers : doc.project.components) {
            for (TitleProject.Layer layer : layers) font(ids, layer.format.font);
        }
        ids.addAll(doc.images);
        return new ArrayList<>(ids);
    }

    private static void font(Set<String> ids, String id) {
        if (!id.isEmpty() && !"minecraft".equals(id)) ids.add(id);
    }

    static List<String> events(TitleDocument doc) {
        Set<String> ids = new LinkedHashSet<>();
        if (TitleSound.validEvent(doc.soundEvent)) ids.add(doc.soundEvent);
        for (TitleProject.Style style : doc.project.styles) {
            for (TitleAudio.Track track : style.audio) {
                for (TitleAudio.Clip clip : track.clips) if (TitleSound.validEvent(clip.id)) ids.add(clip.id);
            }
        }
        return new ArrayList<>(ids);
    }

    static String extension(String id) {
        return id.substring(id.length() - 4).toLowerCase(Locale.ROOT);
    }

    static void relink(TitleDocument doc, String from, String to) throws IOException {
        if (!TitleMedia.validId(from) || !TitleMedia.validId(to) || !extension(from).equals(extension(to))
                || !files(doc).contains(from)) throw new IOException("素材引用或类型不匹配");
        remap(doc, Collections.singletonMap(from, to));
    }

    // 一遍完成映射，防止 A → B、B → C 的两次不同重命名误把 A 也替换成 C。
    static void remap(TitleDocument doc, Map<String, String> ids) {
        doc.font = ids.getOrDefault(doc.font, doc.font);
        for (TitleProject.Style style : doc.project.styles) {
            remapFonts(style.layers, ids);
            for (TitleAudio.Track track : style.audio) {
                for (TitleAudio.Clip clip : track.clips) clip.id = ids.getOrDefault(clip.id, clip.id);
            }
        }
        for (List<TitleProject.Layer> layers : doc.project.components) remapFonts(layers, ids);
        Set<String> images = new LinkedHashSet<>();
        for (String id : doc.images) images.add(ids.getOrDefault(id, id));
        doc.images.clear();
        doc.images.addAll(images);
    }

    private static void remapFonts(List<TitleProject.Layer> layers, Map<String, String> ids) {
        for (TitleProject.Layer layer : layers) {
            TitleFormat format = layer.format;
            format.font = ids.getOrDefault(format.font, format.font);
        }
    }
}
