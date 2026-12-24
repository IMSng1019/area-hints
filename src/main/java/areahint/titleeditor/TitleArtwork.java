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

        public Plane copy() {
            try { return (Plane) super.clone(); }
            catch (CloneNotSupportedException impossible) { throw new AssertionError(impossible); }
        }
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
        return media == null || media.missing(this, (int) (Math.max(0, elapsedMs) / frameMs % frames));
    }

    static boolean same(TitleArtwork a, TitleArtwork b) {
        if (a == b) return true;
        if (a == null || b == null || a.width != b.width || a.height != b.height || a.frames != b.frames
                || a.frameMs != b.frameMs || a.layers.size() != b.layers.size() || a.history.size() != b.history.size()) return false;
        for (int i = 0; i < a.layers.size(); i++) {
            Plane p = a.layers.get(i), q = b.layers.get(i);
            if (!p.source.equals(q.source) || !p.ink.equals(q.ink) || !p.mask.equals(q.mask) ||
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
