package areahint.titleeditor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** 工程只含创作数据。规则引用样式表，多个条件可共用同一套图层与时间轴。 */
public final class TitleProject {
    public static final int MAX_STYLES = 128, MAX_RULES = 512, MAX_LAYERS = 128, MAX_LIBRARY = 64;
    static final int MAX_TRACK_LABEL = 48;

    // 轨道名是可分享的单行编辑备注，不允许格式代码、换行或不完整的代理对。
    static boolean validTrackLabel(String value) {
        if (value.codePointCount(0, value.length()) > MAX_TRACK_LABEL) return false;
        for (int i = 0; i < value.length();) {
            int cp = value.codePointAt(i);
            if (cp == '§' || cp == 0x2028 || cp == 0x2029 || Character.isISOControl(cp)
                    || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE) return false;
            i += Character.charCount(cp);
        }
        return true;
    }
    public enum Mode { REPLACE, CROSSFADE, QUEUE, TEXT, PARALLEL }
    public enum Source { TITLE, CURRENT, UP, LEVEL, TOP, PATH, DIMENSION, SUBTITLE, TEXT, IMAGE, COMPONENT }
    public enum Motion { INHERIT, FADE, RISE, STATIC }
    public enum Visit { ANY, FIRST, RETURN }
    public enum Filter {
        ANY, YES, NO;
        boolean accepts(boolean present) { return this == ANY || (this == YES) == present; }
    }

    public static final class Layer {
        public Source source;
        transient List<Layer> definition;
        public int n = 1, x, y;
        public boolean real, decoration;
        public float scale = 1;
        public String color, text = "";
        String label = "";
        public Motion motion = Motion.INHERIT;
        public int group;
        public boolean locked, hidden, solo, floating;
        public float rotation, opacity = 1, stretch = 1;
        public TitleFormat format = new TitleFormat();
        // 原稿一经提交即只读。复制层复用同一原稿，独立编辑时再替换引用。
        public TitleArtwork art;
        public float textureSpeed;
        public final List<TitleTimeline.Clip> clips = new ArrayList<>();
        // 排版缓存随草稿或 HUD 快照释放，不跟随工程复制、撤销与导出。
        transient TitleTypeset measured;
        transient boolean absent;
        transient List<TitleContext.Part> bound;
        transient List<TitleUnits.Glyph> glyphs;

        boolean typeset() {
            if (art != null && source != Source.IMAGE) return true;
            if (!format.standard()) return true;
            for (TitleTimeline.Clip clip : clips) if (clip.animation.typeset()) return true;
            return false;
        }

        boolean bind(Style style, List<TitleContext.Part> parts, boolean typography) {
            if (!typography || parts.isEmpty()) {
                if (bound != null) {
                    measured = null;
                    bound = null;
                    glyphs = null;
                    for (TitleTimeline.Clip clip : clips) clip.clearPlan();
                }
                return !parts.isEmpty();
            }
            if (!parts.equals(bound)) {
                bound = parts;
                glyphs = TitleUnits.split(parts);
                measured = null;
            }
            boolean visible = false;
            for (TitleUnits.Glyph glyph : glyphs) {
                if (!glyph.newline && !glyph.space) { visible = true; break; }
            }
            for (TitleTimeline.Clip clip : clips) {
                if (!visible || !clip.animation.units.enabled()) clip.clearPlan();
                else clip.plan(style, glyphs, measured == null ? null : measured.lines);
            }
            return visible;
        }

        public Layer(Source source) {
            this.source = Objects.requireNonNull(source);
            clips.add(new TitleTimeline.Clip());
        }

        public Layer copy() {
            Layer copy = new Layer(source);
            copy.n = n;
            copy.definition = definition;
            copy.x = x;
            copy.y = y;
            copy.real = real;
            copy.decoration = decoration;
            copy.scale = scale;
            copy.color = color;
            copy.text = text;
            copy.label = label;
            copy.motion = motion;
            copy.group = group;
            copy.locked = locked;
            copy.hidden = hidden;
            copy.solo = solo;
            copy.floating = floating;
            copy.rotation = rotation;
            copy.opacity = opacity;
            copy.stretch = stretch;
            copy.format = format.copy();
            copy.art = art;
            copy.textureSpeed = textureSpeed;
            copy.clips.clear();
            for (TitleTimeline.Clip clip : clips) copy.clips.add(clip.copy());
            return copy;
        }

        boolean usesTimeline() {
            return !label.isEmpty() || !format.standard() || group != 0 || locked || hidden || solo || floating || rotation != 0 || opacity != 1
                    || stretch != 1 || clips.size() != 1 || !clips.get(0).inherited();
        }

        // 锁定和组合不改变画面，不应让旧指令误报“自定义”或重启连续播放。
        private boolean sameAppearance(Layer other) {
            if (clips.size() != other.clips.size()) return false;
            for (int i = 0; i < clips.size(); i++) {
                if (!clips.get(i).sameAs(other.clips.get(i))) return false;
            }
            return textureSpeed == other.textureSpeed && TitleArtwork.same(art, other.art)
                    && format.sameAs(other.format) && source == other.source && n == other.n && x == other.x && y == other.y
                    && real == other.real && decoration == other.decoration && scale == other.scale
                    && hidden == other.hidden && solo == other.solo && floating == other.floating
                    && rotation == other.rotation && opacity == other.opacity && stretch == other.stretch
                    && Objects.equals(color, other.color) && text.equals(other.text) && motion == other.motion;
        }

        boolean sameAs(Layer other) {
            return label.equals(other.label) && group == other.group && locked == other.locked && format.font.equals(other.format.font)
                    && sameAppearance(other);
        }
    }

    public static final class Style {
        public TitleTiming timing = TitleTiming.DEFAULT;
        public boolean scaleToScreen;
        public final List<Layer> layers;
        public final List<TitleAudio.Track> audio = new ArrayList<>();
        public final List<Long> markers = new ArrayList<>();
        public long startMs;

        Style(List<Layer> layers) { this.layers = layers; }

        public Style() {
            this(new ArrayList<>());
            layers.add(new Layer(Source.TITLE));
            layers.add(new Layer(Source.SUBTITLE));
        }

        public Style copy() {
            Style copy = new Style();
            copy.timing = timing;
            copy.scaleToScreen = scaleToScreen;
            copy.startMs = startMs;
            copy.markers.addAll(markers);
            for (TitleAudio.Track track : audio) copy.audio.add(track.copy());
            copy.layers.clear();
            copy.layers.addAll(TitleFormat.copies(layers));
            TitleFollow.remapAudio(layers, copy);
            return copy;
        }

        boolean sameLayout(Style other) {
            return sameLayout(other, true);
        }

        private boolean sameLayout(Style other, boolean compareFonts) {
            if (scaleToScreen != other.scaleToScreen || layers.size() != other.layers.size()) return false;
            for (int i = 0; i < layers.size(); i++) {
                Layer a = layers.get(i), b = other.layers.get(i);
                if (!a.sameAppearance(b) || !TitleFollow.same(layers, other.layers, a, b)
                        || compareFonts && !a.format.font.equals(b.format.font)
                        || layers.indexOf(TitleFormat.parent(layers, a))
                        != other.layers.indexOf(TitleFormat.parent(other.layers, b))) return false;
            }
            return true;
        }

        boolean soloing() {
            for (Layer layer : layers) if (layer.solo && !layer.hidden) return true;
            return false;
        }

        public boolean visible(Layer layer) { return !layer.hidden && (layer.solo || !soloing()); }

        boolean typeset(boolean solo) {
            // 没有参与排版的轨道不能让标准主副行改用逐字绘制。
            for (Layer layer : layers) {
                if (!layer.hidden && (!solo || layer.solo) && !layer.clips.isEmpty() && layer.typeset()) return true;
            }
            return false;
        }

        // 整体三段时长定义绑定基准，延迟或独立定时的片段可在退场后继续播放。
        public long totalMs() {
            long end = startMs + timing.totalMs();
            boolean solo = soloing();
            for (Layer layer : layers) {
                if (layer.hidden || solo && !layer.solo) continue;
                for (TitleTimeline.Clip clip : layer.clips) {
                    if (clip.length(this) > 0) end = Math.max(end, clip.end(this));
                }
            }
            return Math.max(end, TitleAudio.end(this, true));
        }
    }

    public static final class Rule {
        public int level = -1, style;
        public Visit visit = Visit.ANY;
        public Filter subtitle = Filter.ANY, surface = Filter.ANY;

        boolean matches(TitleContext context, Visit actual) {
            return (level == -1 || level == context.level()) && (visit == Visit.ANY || visit == actual)
                    && subtitle.accepts(context.hasSubtitle()) && surface.accepts(context.hasSurface());
        }
    }

    public final List<Style> styles = new ArrayList<>();
    public final List<Rule> rules = new ArrayList<>();
    public final List<List<Layer>> components = new ArrayList<>();
    public final List<TitleAnimation> animations = new ArrayList<>();
    public Mode mode = Mode.REPLACE;
    public int overlapMs = 300, limit = 4, gap = 8;
    public boolean columns, legacyLayout, legacyFont, legacySound;

    public TitleProject(TitleTiming timing) {
        Style base = new Style();
        base.timing = Objects.requireNonNull(timing);
        styles.add(base);
    }

    public TitleTiming timing() { return styles.get(0).timing; }

    // 回滚输入与后续撤销操作使用独立副本，无需经过 JSON 编解码。
    TitleProject copy() {
        TitleProject next = new TitleProject(timing());
        next.styles.clear();
        for (Style style : styles) next.styles.add(style.copy());
        for (Rule rule : rules) {
            Rule copy = new Rule();
            copy.level = rule.level;
            copy.style = rule.style;
            copy.visit = rule.visit;
            copy.surface = rule.surface;
            copy.subtitle = rule.subtitle;
            next.rules.add(copy);
        }
        next.mode = mode;
        next.gap = gap;
        next.limit = limit;
        next.overlapMs = overlapMs;
        next.columns = columns;
        next.legacyLayout = legacyLayout;
        next.legacyFont = legacyFont;
        next.legacySound = legacySound;
        for (List<Layer> component : components) {
            next.components.add(TitleFormat.copies(component));
        }
        for (TitleAnimation animation : animations) next.animations.add(animation.copy());
        if (!components.isEmpty()) TitleComponents.wire(next);
        return next;
    }

    private static boolean sameLayers(List<Layer> first, List<Layer> second) {
        if (first.size() != second.size()) return false;
        for (int i = 0; i < first.size(); i++) {
            Layer a = first.get(i), b = second.get(i);
            if (!a.sameAs(b) || !TitleFollow.same(first, second, a, b) || a.format.anchor == TitleFormat.Anchor.LAYER
                    && first.indexOf(a.format.relative) != second.indexOf(b.format.relative)) return false;
        }
        return true;
    }

    // 历史记录比较创作数据，不含画布选择、时间轴缩放和播放头位置。
    boolean sameAs(TitleProject other) {
        if (mode != other.mode || gap != other.gap || limit != other.limit || overlapMs != other.overlapMs
                || columns != other.columns || legacyLayout != other.legacyLayout || legacyFont != other.legacyFont || legacySound != other.legacySound
                || styles.size() != other.styles.size() || rules.size() != other.rules.size()
                || components.size() != other.components.size() || animations.size() != other.animations.size()) return false;
        for (int i = 0; i < styles.size(); i++) {
            Style a = styles.get(i), b = other.styles.get(i);
            if (a.scaleToScreen != b.scaleToScreen || a.startMs != b.startMs || !a.timing.sameAs(b.timing) || !a.markers.equals(b.markers)
                    || !TitleFollow.sameAudio(a, b) || !sameLayers(a.layers, b.layers)) return false;
        }
        for (int i = 0; i < rules.size(); i++) {
            Rule a = rules.get(i), b = other.rules.get(i);
            if (a.style != b.style || a.level != b.level || a.visit != b.visit
                    || a.subtitle != b.subtitle || a.surface != b.surface) return false;
        }
        for (int i = 0; i < components.size(); i++) {
            if (!sameLayers(components.get(i), other.components.get(i))) return false;
        }
        for (int i = 0; i < animations.size(); i++) {
            if (!animations.get(i).sameAs(other.animations.get(i))) return false;
        }
        return artworkLinks().equals(other.artworkLinks());
    }

    // 两份原稿的像素可以相同。切到独立副本也要记为一次编辑，才能撤销共享关系的改变。
    private List<Integer> artworkLinks() {
        java.util.Map<TitleArtwork, Integer> indices = new java.util.IdentityHashMap<>();
        List<Integer> links = new ArrayList<>();
        eachLayer(layer -> {
            if (layer.art != null) links.add(indices.computeIfAbsent(layer.art, key -> indices.size()));
        });
        return links;
    }

    public int match(TitleContext context, Visit visit) {
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i).matches(context, visit)) return i;
        }
        return -1;
    }

    public void removeStyle(int index) {
        if (index <= 0 || index >= styles.size()) return;
        styles.remove(index);
        for (Rule rule : rules) {
            if (rule.style == index) rule.style = 0;
            else if (rule.style > index) rule.style--;
        }
    }

    public boolean hasCustomLayout() {
        Style defaults = new Style();
        for (Style style : styles) if (!style.sameLayout(defaults, false)) return true;
        return false;
    }

    // 编解码和共享原稿替换使用相同的遍历顺序，包含未激活的组件。
    void eachLayer(java.util.function.Consumer<Layer> action) {
        for (Style style : styles) style.layers.forEach(action);
        for (List<Layer> component : components) component.forEach(action);
    }

    public boolean hasCustomFonts() {
        for (Style style : styles) {
            if (usesFont(style.layers, new java.util.HashSet<>())) return true;
        }
        return false;
    }

    private static boolean usesFont(List<Layer> rows, java.util.Set<Integer> seen) {
        for (Layer layer : rows) {
            if (!layer.format.font.isEmpty()) return true;
            if (layer.source == Source.COMPONENT && layer.definition != null && seen.add(layer.n)
                    && usesFont(layer.definition, seen)) return true;
        }
        return false;
    }

    // 旧版主行只保留每套样式的第一条独立副字幕，其他层的字体此时只存在于原稿中。
    public boolean usesCustomFonts() {
        if (legacyFont) return false;
        if (!legacyLayout) return hasCustomFonts();
        for (Style style : styles) {
            for (Layer layer : style.layers) {
                if (layer.source != Source.SUBTITLE) continue;
                if (!layer.format.font.isEmpty()) return true;
                break;
            }
        }
        return false;
    }

    public boolean hasCustomSound() {
        for (Style style : styles) if (!style.audio.isEmpty()) return true;
        return false;
    }

    // 只接管命中样式的声音，空轨或全部静音也应保持安静。
    public boolean handlesSound(TitleContext context, Visit visit) {
        if (legacySound || visit == null) return false;
        int rule = match(context, visit);
        return !styles.get(rule < 0 ? 0 : rules.get(rule).style).audio.isEmpty();
    }

    boolean usesTypography() {
        if (legacyFont) return true;
        for (Style style : styles) if (formatted(style.layers)) return true;
        for (List<Layer> component : components) if (formatted(component)) return true;
        for (TitleAnimation animation : animations) if (animation.typeset()) return true;
        return false;
    }

    private static boolean formatted(List<Layer> layers) {
        for (Layer layer : layers) {
            if (!layer.format.standard()) return true;
            for (TitleTimeline.Clip clip : layer.clips) if (clip.animation.typeset()) return true;
        }
        return false;
    }

    public boolean advanced() {
        return styles.size() > 1 || !rules.isEmpty() || mode != Mode.REPLACE || overlapMs != 300
                || limit != 4 || gap != 8 || columns || usesTimeline() || hasCustomLayout();
    }

    boolean usesTimeline() {
        if (!components.isEmpty() || !animations.isEmpty() || hasCustomSound()) return true;
        for (Style style : styles) {
            if (style.startMs != 0 || !style.markers.isEmpty()) return true;
            for (Layer layer : style.layers) if (layer.usesTimeline()) return true;
        }
        return false;
    }

    // 旧样式指令只切回标准主行，保留独立副字幕的字体、动画和原有引用关系。
    public Style effectiveStyle(int index) {
        Style style = styles.get(index);
        if (!legacyLayout && (!legacySound || style.audio.isEmpty())) return style;
        Style effective = new Style();
        effective.timing = style.timing;
        effective.startMs = style.startMs;
        // 切回旧提示音只移除播放视图的音轨，画布命中仍引用草稿层。HUD 在到达时另行深拷贝。
        if (!legacyLayout) {
            effective.scaleToScreen = style.scaleToScreen;
            effective.markers.addAll(style.markers);
            effective.layers.clear();
            effective.layers.addAll(style.layers);
        } else {
            Layer originalMain = null, originalSub = null;
            for (Layer layer : style.layers) {
                if (originalMain == null && (layer.source == Source.TITLE || layer.source == Source.CURRENT)) originalMain = layer;
                if (layer.source != Source.SUBTITLE || originalSub != null) continue;
                originalSub = layer;
                Layer subtitle = layer.copy();
                if (TitleFormat.parent(style.layers, layer) != null) {
                    subtitle.format.anchor = TitleFormat.Anchor.LAYER;
                    subtitle.format.relative = effective.layers.get(0);
                }
                effective.layers.set(1, subtitle);
            }
            // 旧主副行只代表原工程中的这两层，引用其他图层的片段保留为缺失绑定。
            List<Layer> origins = java.util.Arrays.asList(originalMain, originalSub);
            for (TitleTimeline.Clip clip : effective.layers.get(1).clips) TitleFollow.remap(clip, origins, effective.layers);
            if (!legacySound && TitleFollow.audio(style)) {
                for (TitleAudio.Track track : style.audio) effective.audio.add(track.copy());
                TitleFollow.remapAudio(origins, effective);
                return effective;
            }
        }
        if (!legacySound) effective.audio.addAll(style.audio);
        return effective;
    }

    public JsonObject toJson() { return TitleProjectCodec.write(this); }
    public static TitleProject read(JsonElement raw) { return TitleProjectCodec.read(raw); }
}
