package areahint.titleeditor;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import static areahint.titleeditor.TitleProjectCodec.*;

/** 时间轴只引用已提交的原稿。画笔、蒙版和历史都用同一个素材库保存，无需在工程里展开像素。 */
public final class TitleArtwork {
    public static final int MAX_SIZE = 512, MAX_LAYERS = 48, MAX_FRAMES = 24, MAX_HISTORY = 5;
    static final int MAX_PATHS = 16;
    public int width, height, frames = 1, frameMs = 100;
    public final List<Plane> layers = new ArrayList<>();
    public final List<TitleArtwork> history = new ArrayList<>();

    public TitleArtwork(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /** 图层仅含不可变文件名和值类型，增绘不会改写原始采样，灰阶蒙版与原稿分别存储。 */
    public static final class Plane implements Cloneable {
        public String source = "", ink = "", mask = "";
        public int frame = -1, opacity = 100, group, x, y, scaleX = 100, scaleY = 100;
        public int rotation, perspective, brightness, contrast, blur, outline, shadow, blend;
        public boolean hidden, adjustment, clip, flipX, flipY;
        // 首条路径保留旧工程的 path 语义，选中哪条路径只由绘画工作区维护。
        TitlePath path;
        private List<TitlePath> others = new ArrayList<>();

        int count() { return path == null ? 0 : others.size() + 1; }

        TitlePath path(int index) {
            return index == 0 ? path : others.get(index - 1);
        }

        void add(TitlePath item) {
            if (count() >= MAX_PATHS) throw new IllegalArgumentException("paths");
            if (path == null) path = item;
            else others.add(item);
        }

        void removePath(int index) {
            if (index == 0) path = others.isEmpty() ? null : others.remove(0);
            else others.remove(index - 1);
        }

        void swap(int first, int second) {
            TitlePath a = path(first), b = path(second);
            if (first == 0) path = b;
            else others.set(first - 1, b);
            if (second == 0) path = a;
            else others.set(second - 1, a);
        }

        boolean has(TitlePath.Mode mode) {
            for (int i = 0; i < count(); i++) if (path(i).mode == mode && !path(i).hidden) return true;
            return false;
        }

        boolean advanced() { return !others.isEmpty() || path != null && path.advanced(); }

        boolean samePaths(Plane other) {
            if (count() != other.count()) return false;
            for (int i = 0; i < count(); i++) if (!TitlePath.same(path(i), other.path(i))) return false;
            return true;
        }

        public Plane copy() {
            try {
                Plane copy = (Plane) super.clone();
                if (path != null) copy.path = path.copy();
                copy.others = new ArrayList<>(others.size());
                for (TitlePath shape : others) copy.others.add(shape.copy());
                return copy;
            }
            catch (CloneNotSupportedException impossible) { throw new AssertionError(impossible); }
        }
    }

    // 已栅格化的当前帧也可能从历史撤销回路径，版本判断必须包含这些历史快照。
    boolean hasPathGroups() {
        for (Plane plane : layers) if (plane.advanced()) return true;
        for (TitleArtwork old : history) if (old.hasPathGroups()) return true;
        return false;
    }

    boolean hasCustomGeometry() {
        for (Plane plane : layers) for (int i = 0; i < plane.count(); i++) if (plane.path(i).customGeometry()) return true;
        for (TitleArtwork old : history) if (old.hasCustomGeometry()) return true;
        return false;
    }

    boolean hasAdvancedGradients() {
        for (Plane plane : layers) for (int i = 0; i < plane.count(); i++) if (plane.path(i).ramp.advanced()) return true;
        for (TitleArtwork old : history) if (old.hasAdvancedGradients()) return true;
        return false;
    }

    boolean hasGradients() {
        for (Plane plane : layers) for (int i = 0; i < plane.count(); i++) if (plane.path(i).ramp.used()) return true;
        for (TitleArtwork old : history) if (old.hasGradients()) return true;
        return false;
    }

    boolean hasPaths() {
        for (Plane plane : layers) if (plane.path != null) return true;
        for (TitleArtwork old : history) if (old.hasPaths()) return true;
        return false;
    }

    // 每条可见运动路径按片段源时间计算相对首点的偏移，不会因裁剪、变速或来回定位累加。
    float motion(long ms, long duration, boolean vertical) {
        double offset = 0;
        int frame = (int) (Math.max(0, ms) / frameMs % frames);
        for (Plane plane : layers) {
            if (plane.hidden || plane.frame >= 0 && plane.frame != frame) continue;
            for (int i = 0; i < plane.count(); i++) {
                TitlePath path = plane.path(i);
                if (path.hidden || path.mode != TitlePath.Mode.MOTION) continue;
                double progress = ms / (double) Math.max(1, duration);
                TitlePath.Node first = path.nodes.get(0);
                offset += TitlePaintComposite.target(plane, width, height, path.point(progress, false),
                        path.point(progress, true), vertical)
                        - TitlePaintComposite.target(plane, width, height, first.px(), first.py(), vertical);
            }
        }
        return (float) offset;
    }

    public TitleArtwork copy() {
        TitleArtwork copy = new TitleArtwork(width, height);
        copy.frames = frames;
        copy.frameMs = frameMs;
        for (Plane plane : layers) copy.layers.add(plane.copy());
        for (TitleArtwork previous : history) copy.history.add(previous.copy());
        return copy;
    }

    void planes(Consumer<Plane> action) {
        layers.forEach(action);
        for (TitleArtwork previous : history) previous.layers.forEach(action);
    }

    // 帧按素材本地时钟求值，拖动播放头、剪辑和循环不依赖前一帧。
    public BufferedImage frame(long elapsedMs, TitleMedia media) {
        return media == null ? null : media.frame(this, (int) (Math.max(0, elapsedMs) / frameMs % frames));
    }

    public boolean missing(long elapsedMs, TitleMedia media) {
        // 只有运动轨迹、没有纹理时沿用文字本身的颜色和字形。
        boolean motion = false;
        int frame = (int) (Math.max(0, elapsedMs) / frameMs % frames);
        for (Plane plane : layers) {
            // 隐藏轨迹或切到没有轨迹的帧只停止位移，不用一张全透明图覆盖文字。
            for (int i = 0; !motion && i < plane.count(); i++) motion = plane.path(i).mode == TitlePath.Mode.MOTION;
            if (plane.hidden || plane.frame >= 0 && plane.frame != frame) continue;
            if (plane.has(TitlePath.Mode.DRAW) || !plane.source.isEmpty() || !plane.ink.isEmpty())
                return media == null || media.missing(this, frame);
        }
        return motion || media == null || media.missing(this, frame);
    }

    static boolean same(TitleArtwork a, TitleArtwork b) {
        if (a == b) return true;
        if (a == null || b == null || a.width != b.width || a.height != b.height || a.frames != b.frames
                || a.frameMs != b.frameMs || a.layers.size() != b.layers.size() || a.history.size() != b.history.size()) return false;
        for (int i = 0; i < a.layers.size(); i++) {
            Plane p = a.layers.get(i), q = b.layers.get(i);
            if (!p.samePaths(q) || !p.source.equals(q.source) || !p.ink.equals(q.ink) || !p.mask.equals(q.mask) ||
                    p.frame != q.frame || p.opacity != q.opacity || p.group != q.group ||
                    p.x != q.x || p.y != q.y || p.scaleX != q.scaleX ||
                    p.scaleY != q.scaleY || p.rotation != q.rotation || p.perspective != q.perspective ||
                    p.brightness != q.brightness || p.contrast != q.contrast || p.blur != q.blur ||
                    p.outline != q.outline || p.shadow != q.shadow || p.blend != q.blend ||
                    p.hidden != q.hidden || p.adjustment != q.adjustment || p.clip != q.clip ||
                    p.flipX != q.flipX || p.flipY != q.flipY) return false;
        }
        for (int i = 0; i < a.history.size(); i++) if (!same(a.history.get(i), b.history.get(i))) return false;
        return true;
    }

    JsonObject json() {
        JsonObject data = new JsonObject();
        data.addProperty("width", width);
        data.addProperty("height", height);
        data.addProperty("frames", frames);
        data.addProperty("frameMs", frameMs);
        JsonArray rows = new JsonArray();
        for (Plane p : layers) {
            JsonObject row = new JsonObject();
            row.addProperty("source", p.source);
            row.addProperty("ink", p.ink);
            row.addProperty("mask", p.mask);
            if (p.advanced()) {
                JsonArray paths = new JsonArray();
                for (int i = 0; i < p.count(); i++) paths.add(p.path(i).json());
                row.add("paths", paths);
            } else if (p.path != null) row.add("path", p.path.json());
            row.addProperty("frame", p.frame);
            row.addProperty("opacity", p.opacity);
            row.addProperty("group", p.group);
            row.addProperty("x", p.x);
            row.addProperty("y", p.y);
            row.addProperty("scaleX", p.scaleX);
            row.addProperty("scaleY", p.scaleY);
            row.addProperty("rotation", p.rotation);
            row.addProperty("perspective", p.perspective);
            row.addProperty("brightness", p.brightness);
            row.addProperty("contrast", p.contrast);
            row.addProperty("blur", p.blur);
            row.addProperty("outline", p.outline);
            row.addProperty("shadow", p.shadow);
            row.addProperty("blend", p.blend);
            row.addProperty("hidden", p.hidden);
            row.addProperty("adjustment", p.adjustment);
            row.addProperty("clip", p.clip);
            row.addProperty("flipX", p.flipX);
            row.addProperty("flipY", p.flipY);
            rows.add(row);
        }
        data.add("layers", rows);
        if (!history.isEmpty()) {
            JsonArray versions = new JsonArray();
            for (TitleArtwork previous : history) versions.add(previous.json());
            data.add("history", versions);
        }
        return data;
    }

    private static String png(JsonObject row, String key) {
        String id = string(row, key);
        if (!id.isEmpty() && !TitleMedia.validImage(id)) throw new IllegalArgumentException(key);
        return id;
    }

    static TitleArtwork read(JsonObject data, boolean allowHistory) {
        TitleArtwork art = new TitleArtwork(integer(data, "width", 1, MAX_SIZE), integer(data, "height", 1, MAX_SIZE));
        art.frames = integer(data, "frames", 1, MAX_FRAMES);
        art.frameMs = integer(data, "frameMs", 20, 10000);
        for (JsonElement item : array(data, "layers", MAX_LAYERS)) {
            JsonObject row = item.getAsJsonObject();
            Plane p = new Plane();
            p.source = png(row, "source");
            p.ink = png(row, "ink");
            p.mask = png(row, "mask");
            if (row.has("paths")) {
                if (row.has("path")) throw new IllegalArgumentException("path");
                for (JsonElement value : array(row, "paths", MAX_PATHS))
                    p.add(TitlePath.read(value.getAsJsonObject(), art.width, art.height));
                if (!p.advanced()) throw new IllegalArgumentException("paths");
            } else if (row.has("path")) {
                p.path = TitlePath.read(row.getAsJsonObject("path"), art.width, art.height);
                if (p.path.advanced()) throw new IllegalArgumentException("path");
            }
            p.frame = integer(row, "frame", -1, art.frames - 1);
            p.opacity = integer(row, "opacity", 0, 100);
            p.group = integer(row, "group", 0, 48);
            p.x = integer(row, "x", -4096, 4096);
            p.y = integer(row, "y", -4096, 4096);
            p.scaleX = integer(row, "scaleX", 1, 1000);
            p.scaleY = integer(row, "scaleY", 1, 1000);
            p.rotation = integer(row, "rotation", -360, 360);
            p.perspective = integer(row, "perspective", -90, 90);
            p.brightness = integer(row, "brightness", -100, 100);
            p.contrast = integer(row, "contrast", -100, 100);
            p.blur = integer(row, "blur", 0, 8);
            p.outline = integer(row, "outline", 0, 4);
            p.shadow = integer(row, "shadow", 0, 8);
            p.blend = integer(row, "blend", 0, 3);
            p.hidden = flag(row, "hidden");
            p.adjustment = flag(row, "adjustment");
            p.clip = flag(row, "clip");
            p.flipX = flag(row, "flipX");
            p.flipY = flag(row, "flipY");
            art.layers.add(p);
        }
        if (art.layers.isEmpty()) throw new IllegalArgumentException("layers");
        if (data.has("history")) {
            if (!allowHistory) throw new IllegalArgumentException("history");
            for (JsonElement entry : array(data, "history", MAX_HISTORY)) art.history.add(read(entry.getAsJsonObject(), false));
        }
        return art;
    }
}
