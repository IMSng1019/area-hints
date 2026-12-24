package areahint.titleeditor;

import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Motion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;

/** 可复用的片段动画。位置和角度相对图层偏移，缩放和透明度为乘数。 */
public final class TitleAnimation {
    public static final int MAX_KEYS = 256, MAX_EFFECTS = 16;

    public enum Property {
        X(-4096, 4096, 0), Y(-4096, 4096, 0), SCALE(0, 10, 1),
        ROTATION(-3600, 3600, 0), OPACITY(0, 1, 1),
        SPACING(-8, 128, 0), OUTLINE(-8, 8, 0), GLOW(-8, 8, 0), BACKGROUND(-100, 100, 0),
        REVEAL(0, 100, 100), WAVE(-128, 128, 0), BLUR(0, 8, 0), PARTICLES(0, 128, 0),
        APERTURE(0, 100, 100);

        public final float min, max, initial;

        Property(float min, float max, float initial) {
            this.min = min;
            this.max = max;
            this.initial = initial;
        }

        float limit(float value) { return Math.max(min, Math.min(max, value)); }
    }

    public enum Curve { LINEAR, HOLD, EASE, BEZIER, ELASTIC }
    public enum Kind { SLIDE, ZOOM, SPIN, BOUNCE, SHAKE, PULSE }

    public static final class Key {
        public long ms;
        public float value;
        public Curve curve = Curve.LINEAR;
        public float x1 = .25f, y1 = .1f, x2 = .25f, y2 = 1;

        public Key(long ms, float value) {
            this.ms = ms;
            this.value = value;
        }

        public Key copy() {
            Key key = new Key(ms, value);
            key.curve = curve;
            key.x1 = x1;
            key.y1 = y1;
            key.x2 = x2;
            key.y2 = y2;
            return key;
        }

        boolean sameAs(Key other) {
            return ms == other.ms && value == other.value && curve == other.curve
                    && x1 == other.x1 && x2 == other.x2 && y1 == other.y1 && y2 == other.y2;
        }

        private static double cubic(double t, float a, float b) {
            double u = 1 - t;
            return 3 * u * u * t * a + 3 * u * t * t * b + t * t * t;
        }

        // 曲线由区间左侧关键帧决定，编辑器绘图与 HUD 采样共用此函数。
        public double progress(double fraction) {
            if (fraction <= 0) return 0;
            if (fraction >= 1) return 1;
            switch (curve) {
                case HOLD: return 0;
                case EASE: return fraction * fraction * (3 - 2 * fraction);
                case ELASTIC:
                    return 1 - Math.pow(2, -10 * fraction) * Math.cos(6.5 * Math.PI * fraction);
                case BEZIER:
                    // 控制点横坐标是时间，必须先反解参数。二分在水平切线处同样稳定。
                    double lo = 0, hi = 1;
                    for (int i = 0; i < 24; i++) {
                        double t = (lo + hi) * .5;
                        if (cubic(t, x1, x2) < fraction) lo = t;
                        else hi = t;
                    }
                    return cubic((lo + hi) * .5, y1, y2);
                default: return fraction;
            }
        }
    }

    public static final class Effect {
        public Kind kind;
        public boolean enabled = true;
        public float amount = 1;

        public Effect(Kind kind) { this.kind = kind; }

        public Effect copy() {
            Effect effect = new Effect(kind);
            effect.enabled = enabled;
            effect.amount = amount;
            return effect;
        }
    }

    // 一行所有文字和装饰共用同一份变换，绘制端只需叠加布局基准。
    public static final class Pose {
        public final float x, y, scale, rotation, alpha;
        public final TitleUnits units;
        public final TitleTiming timing;
        public final long ms;
        final float spacing, outline, glow, background, reveal, inset, wave, blur, particles;
        TitleUnits.Plan plan;

        private Pose(float x, float y, float scale, float rotation, float alpha,
                     TitleAnimation animation, TitleTiming timing, long ms) {
            this.x = x;
            this.y = y;
            this.scale = Property.SCALE.limit(scale);
            this.rotation = rotation;
            this.alpha = Property.OPACITY.limit(alpha);
            // 单元动画使用同一片段的源时间，实际批次由最终排版决定。
            this.units = animation.units;
            this.timing = timing;
            this.ms = ms;
            spacing = animation.value(Property.SPACING, ms);
            outline = animation.value(Property.OUTLINE, ms);
            glow = animation.value(Property.GLOW, ms);
            background = animation.value(Property.BACKGROUND, ms);
            // 从左揭示与居中展开取交集，保留以往只设置单侧揭示的效果。
            inset = (100 - animation.value(Property.APERTURE, ms)) / 200;
            reveal = animation.value(Property.REVEAL, ms) / 100;
            wave = animation.value(Property.WAVE, ms);
            blur = animation.value(Property.BLUR, ms);
            particles = animation.value(Property.PARTICLES, ms);
        }

        float right() { return Math.min(1 - inset, reveal); }

        boolean visible() { return alpha * 255 >= 4 && scale > 0 && right() > inset; }
    }

    private final EnumMap<Property, List<Key>> channels = new EnumMap<>(Property.class);
    public final List<Effect> effects = new ArrayList<>();
    public TitleUnits units = new TitleUnits();

    // 只在实际编辑时分配通道，读取空通道不改变工程或引入空关键帧。
    public List<Key> keys(Property property) {
        return channels.computeIfAbsent(property, ignored -> new ArrayList<>());
    }

    List<Key> channel(Property property) {
        return channels.getOrDefault(property, Collections.emptyList());
    }

    boolean empty() {
        if (!effects.isEmpty() || !units.empty()) return false;
        for (List<Key> keys : channels.values()) if (!keys.isEmpty()) return false;
        return true;
    }

    boolean typeset() {
        if (!units.empty()) return true;
        for (Property p : channels.keySet()) {
            if (p.ordinal() >= Property.SPACING.ordinal() && !channels.get(p).isEmpty()) return true;
        }
        return false;
    }

    public TitleAnimation copy() {
        TitleAnimation copy = new TitleAnimation();
        copy.units = units.copy();
        for (Property property : channels.keySet()) {
            for (Key key : channels.get(property)) copy.keys(property).add(key.copy());
        }
        for (Effect effect : effects) copy.effects.add(effect.copy());
        return copy;
    }

    boolean sameAs(TitleAnimation other) {
        if (effects.size() != other.effects.size() || !units.sameAs(other.units)) return false;
        for (int i = 0; i < effects.size(); i++) {
            Effect a = effects.get(i), b = other.effects.get(i);
            if (a.kind != b.kind || a.enabled != b.enabled || a.amount != b.amount) return false;
        }
        for (Property property : Property.values()) {
            List<Key> a = channels.get(property), b = other.channels.get(property);
            int size = a == null ? 0 : a.size();
            if (size != (b == null ? 0 : b.size())) return false;
            for (int i = 0; i < size; i++) if (!a.get(i).sameAs(b.get(i))) return false;
        }
        return true;
    }

    private static int lowerBound(List<Key> keys, long ms) {
        int lo = 0, hi = keys.size();
        while (lo < hi) {
            int mid = (lo + hi) / 2;
            if (keys.get(mid).ms < ms) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    public void put(Property property, Key key) {
        if (key.ms < 0 || key.ms > TitleTimeline.MAX_MS || !(key.value >= property.min && key.value <= property.max)) {
            throw new IllegalArgumentException("关键帧越界");
        }
        List<Key> list = keys(property);
        int index = lowerBound(list, key.ms);
        if (index < list.size() && list.get(index).ms == key.ms) list.set(index, key);
        else if (list.size() < MAX_KEYS) list.add(index, key);
    }

    public float value(Property property, long ms) {
        List<Key> list = channels.get(property);
        if (list == null || list.isEmpty()) return property.initial;
        int index = lowerBound(list, ms);
        if (index == list.size()) return list.get(index - 1).value;
        Key right = list.get(index);
        if (index == 0 || right.ms == ms) return right.value;
        Key left = list.get(index - 1);
        double fraction = (double) (ms - left.ms) / (right.ms - left.ms);
        return property.limit((float) (left.value + (right.value - left.value) * left.progress(fraction)));
    }

    // 使用源时间直接求值，不对上一帧累加变换。裁剪、循环和反复定位得到同一结果。
    Pose pose(Layer layer, TitleTiming timing, long ms, float opacity) {
        TitleTiming.Frame phase = timing.at(ms);
        float x = value(Property.X, ms), y = value(Property.Y, ms);
        float scale = value(Property.SCALE, ms);
        float rotation = layer.rotation + value(Property.ROTATION, ms);
        float alpha = opacity * layer.opacity * value(Property.OPACITY, ms);
        if (layer.motion != Motion.STATIC) alpha *= phase.alpha;
        // 从属层已随参照层移动，默认退场位移只由最上游施加一次。
        boolean attached = layer.format.anchor == TitleFormat.Anchor.LAYER || layer.format.anchor == TitleFormat.Anchor.GROUP;
        if (layer.motion == Motion.INHERIT && !attached || layer.motion == Motion.RISE) y += phase.offsetY;
        if (layer.motion == Motion.RISE && phase.offsetY == 0) y += (1 - phase.alpha) * 12;

        // 前一个动效产生的位置参与后续缩放和旋转，调序会改变运动路径。
        for (Effect effect : effects) {
            if (!effect.enabled) continue;
            float strength = effect.amount;
            switch (effect.kind) {
                case SLIDE: x -= 48 * strength * (1 - phase.alpha); break;
                case ZOOM:
                    float zoom = 1 + .35f * strength * (1 - phase.alpha);
                    scale *= zoom;
                    x *= zoom;
                    y *= zoom;
                    break;
                case SPIN:
                    float angle = 180 * strength * (phase.alpha - 1);
                    rotation += angle;
                    double radians = Math.toRadians(angle);
                    float oldX = x;
                    x = (float) (oldX * Math.cos(radians) - y * Math.sin(radians));
                    y = (float) (oldX * Math.sin(radians) + y * Math.cos(radians));
                    break;
                case BOUNCE:
                    if (ms < timing.enterMs()) {
                        double t = (double) ms / timing.enterMs();
                        y -= (float) (22 * strength * (1 - t) * Math.abs(Math.sin(3 * Math.PI * t)));
                    }
                    break;
                case SHAKE:
                    x += (float) (2 * strength * Math.sin(ms * .083));
                    y += (float) (2 * strength * Math.sin(ms * .127));
                    break;
                case PULSE: scale *= 1 + (float) (.08 * strength * Math.sin(ms * Math.PI / 500)); break;
            }
        }
        return new Pose(x, y, scale, rotation, alpha, this, timing, ms);
    }
}
