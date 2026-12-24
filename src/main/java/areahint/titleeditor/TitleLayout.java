package areahint.titleeditor;

import areahint.font.TitleFont;
import areahint.font.TitleSprites;
import areahint.titleeditor.TitleAnimation.Pose;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleSequence.Frame;
import areahint.titleeditor.TitleSequence.Row;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** 各平台只提供实际字体度量和绘制。以游戏逻辑像素排版，之后由编辑器缩放整张画布。 */
public final class TitleLayout {
    public interface Painter {
        List<String> wrap(String text, int width, float scale);
        float width(String text);
        default void font(String id) {}
        default Object metricsKey() { return this; }
        default boolean cpu() { return false; }
        default TitleFont typeface() { return null; }
        default TitleMedia media() { return null; }
        default TitleSprites sprites() { return null; }
        default void sprite(TitleFont.Glyph sprite, float x, float y, float scale, float alpha, boolean shadow) {}
        default float advance(Part part) { return width(part.text); }
        default void box(float left, float top, float width, float height, int argb) {}
        default void glyph(Part part, int index, float x, float y, float scale, float alpha, long millis,
                           boolean shadow) {
            line(Collections.singletonList(part), x + advance(part) * scale / 2, y, scale, alpha, millis);
        }
        default void begin(float x, float y, float rotation, float stretch) {}
        default void end() {}
        void line(List<Part> parts, float x, float y, float scale, float alpha, long millis);
        void decoration(float left, float top, float width, float alpha);
    }

    private TitleLayout() {}

    /** 游戏逻辑坐标中的单行包围框。选框取外接矩形，点选只命中旋转后的实际矩形。 */
    public static final class Bounds {
        public final Layer layer;
        public final float left, top, right, bottom;
        private final float cx, cy, halfWidth, halfHeight, cos, sin;

        public Bounds(Layer layer, float left, float top, float right, float bottom) {
            this(layer, (left + right) / 2, (top + bottom) / 2, 0,
                    (right - left) / 2, (bottom - top) / 2, 1, 0);
        }

        private Bounds(Layer layer, float pivotX, float pivotY, float dy, float halfWidth, float halfHeight,
                       float cos, float sin) {
            this.layer = layer;
            this.halfWidth = halfWidth;
            this.halfHeight = halfHeight;
            this.cos = cos;
            this.sin = sin;
            cx = pivotX - dy * sin;
            cy = pivotY + dy * cos;
            float w = Math.abs(cos) * halfWidth + Math.abs(sin) * halfHeight;
            float h = Math.abs(sin) * halfWidth + Math.abs(cos) * halfHeight;
            left = cx - w;
            right = cx + w;
            top = cy - h;
            bottom = cy + h;
        }

        public boolean contains(float x, float y) {
            float dx = x - cx, dy = y - cy;
            return Math.abs(dx * cos + dy * sin) <= halfWidth && Math.abs(dy * cos - dx * sin) <= halfHeight;
        }
    }

    private static final class Line {
        final List<Part> parts;
        final float y, width;

        Line(List<Part> parts, float y, float scale, Painter painter, boolean measure) {
            this.parts = parts;
            this.y = y;
            float measured = 0;
            // HUD 居中行交由平台绘制时测宽，只有画布命中、并行布局和饰线需要提前测宽。
            if (measure) {
                for (Part part : parts) measured += painter.width(part.text);
            }
            width = measured * scale;
        }
    }

    // 按静态字号换行一次，同层重叠片段复用整份排版，动画不会把下一行挤来挤去。
    private static final class TextLayer {
        final Row row;
        final List<Line> lines = new ArrayList<>();
        final float scale, height, width;
        final TitleTypeset text;
        final String font;
        float x, y;
        TextLayer parent;
        final int advance;

        TextLayer(Row row, int flowY, int screenW, int screenH, float titleScale, float subtitleScale,
                  int fontHeight, Painter painter, boolean measure, Frame frame) {
            this.row = row;
            Layer layer = row.layer;
            font = frame.legacyFont ? "" : layer.format.font;
            painter.font(font);
            x = layer.x;
            y = (layer.floating ? 0 : flowY) + layer.y;
            // 图片按原稿像素排版，不受旧字号命令影响。手动模式允许出屏，其他模式按可用空间缩小。
            if (layer.source == Source.IMAGE) {
                TitleFormat f = layer.format;
                float limit = Math.max(1, screenW - 2 * f.padding);
                if (f.maxWidth > 0) limit = Math.min(limit, f.maxWidth);
                float room = Math.max(1, screenH * .7f - 2 * f.padding) / layer.stretch;
                scale = f.fit == TitleFormat.Fit.MANUAL ? layer.scale
                        : Math.min(layer.scale, Math.min(limit / layer.art.width, room / layer.art.height));
                width = layer.art.width * scale;
                height = layer.art.height * scale;
                text = null;
                advance = layer.floating || f.anchor != TitleFormat.Anchor.FLOW ? 0 : Math.round(height * layer.stretch) + 4;
                return;
            }
            boolean subtitle = layer.source == Source.SUBTITLE;
            scale = layer.scale * (subtitle ? subtitleScale : titleScale);
            if (layer.glyphs != null) {
                text = TitleTypeset.measure(layer, screenW, screenH, scale, fontHeight, painter);
                height = text.height;
                width = text.width;
                advance = layer.floating || layer.format.anchor != TitleFormat.Anchor.FLOW ? 0
                        : Math.round(height * layer.stretch) + (subtitle ? Math.max(0, Math.round(layer.format.leading * text.scale)) : 4);
                return;
            }
            text = null;
            measure |= layer.decoration;
            int step = Math.max(1, Math.round((fontHeight + 2) * scale));
            if (subtitle) {
                Part sub = row.parts.get(0);
                for (String text : painter.wrap(sub.text, screenW, scale)) {
                    List<Part> parts = Collections.singletonList(new Part(text, sub.color));
                    lines.add(new Line(parts, lines.size() * step, scale, painter, measure));
                }
            } else {
                lines.add(new Line(row.parts, 0, scale, painter, measure));
            }
            height = lines.isEmpty() ? 0 : (lines.size() - 1) * step + fontHeight * scale;
            float widest = 0;
            for (Line line : lines) widest = Math.max(widest, line.width);
            width = widest;
            advance = layer.floating ? 0 : subtitle ? Math.round(lines.size() * step * layer.stretch)
                    : Math.round(height * layer.stretch) + 4;
        }

        // 屏幕百分比对齐同侧边缘，图层百分比则向外贴边。相对层使用自身 X/Y 作为间距。
        void position(int screenW, int screenH, Map<Layer, TextLayer> byLayer, Frame frame) {
            Layer layer = row.layer;
            TitleFormat f = layer.format;
            float ax = f.pivotX / 100f, ay = f.pivotY / 100f;
            if (f.anchor == TitleFormat.Anchor.SCREEN) {
                float pad = text == null ? f.padding : text.inset;
                x += (screenW - width - 2 * pad) * (ax - .5f);
                y = layer.y + pad + (screenH - height * layer.stretch - 2 * pad) * ay - screenH / 4;
            }
            parent = byLayer.get(TitleFormat.parent(frame.style.layers, layer));
            if (parent != null) y = layer.y;
        }

        // 同层片段重叠时参照最后绘制的一段。空档仍保留静态包围盒，避免子层突然挪到屏幕中心。
        float origin(boolean horizontal, Pose pose) {
            float result = horizontal ? x : y;
            boolean animated = pose != null;
            for (TextLayer child = this; child.parent != null; child = child.parent) {
                TextLayer p = child.parent;
                float zoom = pose == null ? 1 : pose.scale;
                pose = animated && !p.row.poses.isEmpty() ? p.row.poses.get(p.row.poses.size() - 1) : null;
                float scale = pose == null ? 1 : pose.scale;
                double angle = Math.toRadians(pose == null ? p.row.layer.rotation : pose.rotation);
                float c = (float) Math.abs(Math.cos(angle)), s = (float) Math.abs(Math.sin(angle));
                float w = p.width * scale, h = p.height * p.row.layer.stretch * scale;
                TitleFormat f = child.row.layer.format;
                if (horizontal) {
                    result += p.x + (f.pivotX / 100f - .5f) * (w * c + h * s + child.width * zoom);
                    if (pose != null) result += pose.x;
                } else {
                    float own = child.height * child.row.layer.stretch * zoom;
                    result += p.y + (h - own) / 2 + (f.pivotY / 100f - .5f) * (w * s + h * c + own);
                    if (pose != null) result += pose.y;
                }
            }
            return result;
        }
    }

    private static final class Block {
        final Frame frame;
        final List<TextLayer> layers = new ArrayList<>();
        final int fontHeight;
        float top, bottom, halfWidth;

        Block(Frame frame, int width, int height, float titleScale, float subtitleScale, int fontHeight, Painter painter,
              boolean measure) {
            this.frame = frame;
            this.fontHeight = fontHeight;
            int y = 0;
            boolean relative = false, reflow = false;
            for (Row row : frame.rows) {
                if (TitleFormat.parent(frame.style.layers, row.layer) != null) relative = true;
            }
            Map<Layer, TextLayer> byLayer = relative ? new IdentityHashMap<>() : Collections.emptyMap();
            // 缺失数据的层在绑定时已收起，后面的文字和饰线不留空行。
            for (Row row : frame.rows) {
                TitleTypeset previous = row.layer.measured;
                TextLayer item = new TextLayer(row, y, width, height, titleScale, subtitleScale, fontHeight, painter,
                        measure || relative, frame);
                if (relative) byLayer.put(row.layer, item);
                if (item.text != null && previous != item.text) {
                    row.layer.bind(frame.style, row.parts, true);
                    reflow = true;
                }
                layers.add(item);
                y += item.advance;
            }
            if (reflow) frame.reflow();
            for (TextLayer item : layers) item.position(width, height, byLayer, frame);
        }

        // 并行时只让层的尺寸和角度参与堆叠。若把动画位移也算进锚点，上移退场会被反向抵消。
        private void measure() {
            for (TextLayer item : layers) {
                Layer layer = item.row.layer;
                float pad = layer.source == Source.IMAGE ? 0
                        : item.text == null ? Math.max(4 * item.scale, layer.decoration ? 6 : 0) : item.text.inset;
                float w = item.width / 2 + pad;
                float h = (item.height / 2 + pad / 2) * layer.stretch;
                float x = item.origin(true, null), y = item.origin(false, null);
                float pivot = y + item.height * layer.stretch / 2;
                // 即使片段处于空档也保留文字排版，放大和旋转超出静态范围时为相邻域名让位。
                include(x, pivot, w, h, layer.rotation);
                for (Pose pose : item.row.poses) {
                    if (pose.scale <= 1 && pose.rotation == layer.rotation) continue;
                    float center = y + (pivot - y) * pose.scale;
                    include(x, center, w * pose.scale, h * pose.scale, pose.rotation);
                }
            }
        }

        private void include(float x, float y, float w, float h, float rotation) {
            double angle = Math.toRadians(rotation);
            float cos = (float) Math.abs(Math.cos(angle)), sin = (float) Math.abs(Math.sin(angle));
            float extent = h * cos + w * sin;
            top = Math.min(top, y - extent);
            bottom = Math.max(bottom, y + extent);
            halfWidth = Math.max(halfWidth, Math.abs(x) + w * cos + h * sin);
        }

        void paint(Painter painter, float center, float anchor, float fit, Consumer<Bounds> bounds) {
            for (TextLayer item : layers) {
                painter.font(item.font);
                for (Pose pose : item.row.poses) {
                    // 零缩放和完全透明的片段不产生矩阵、装饰或命中框，静态行高仍保留。
                    if (pose.alpha * 255 < 4 || pose.scale <= 0 || pose.reveal <= 0) continue;
                    float x = center + (item.origin(true, pose) + pose.x) * fit;
                    float y = anchor + (item.origin(false, pose) + pose.y) * fit;
                    paintLayer(item, pose, painter, x, y, pose.scale * fit, bounds);
                }
            }
        }

        // 先按同一个支点计算屏幕包围框与矩阵，再一次变换整层，包括多行副字幕、背景及饰线。
        private void paintLayer(TextLayer item, Pose pose, Painter painter, float x, float top, float factor,
                                Consumer<Bounds> bounds) {
            Layer layer = item.row.layer;
            float scale = item.scale * factor;
            float half = item.height * factor / 2;
            float pivot = top + half * layer.stretch;
            float cos = 1, sin = 0;
            if (bounds != null && pose.rotation != 0) {
                double angle = Math.toRadians(pose.rotation);
                cos = (float) Math.cos(angle);
                sin = (float) Math.sin(angle);
            }
            boolean transform = pose.rotation != 0 || layer.stretch != 1;
            if (transform) painter.begin(x, pivot, pose.rotation, layer.stretch);
            try {
                // 使用片段源时钟，修剪、分割和速率拉伸不破坏动图和纹理的运动连续性。
                BufferedImage image = null;
                if (layer.art != null) {
                    TitleMedia media = painter.media();
                    // 分享包可排除纹理。文字缺件时仍须可读，独立图片则保留其他可用图层。
                    if (layer.source == Source.IMAGE || !layer.art.missing(pose.ms, media))
                        image = layer.art.frame(pose.ms, media);
                }
                if (layer.source == Source.IMAGE) {
                    float w = item.width * factor / 2;
                    if (bounds != null) bounds.accept(new Bounds(layer, x, pivot, 0, w, half * layer.stretch, cos, sin));
                    if (image != null && painter.sprites() != null) {
                        TitleFont.Glyph sprite = painter.sprites().image(image, pose.reveal);
                        if (sprite != null) {
                            float left = x - w, y = pivot - half;
                            float sx = Math.round(image.getWidth() * pose.reveal) / (float) sprite.width;
                            float sy = image.getHeight() / (float) sprite.height;
                            if (sx != sy) painter.begin(left, y, 0, sy / sx);
                            try {
                                painter.sprite(sprite, left, y, scale * sx * TitleFont.SCALE, pose.alpha, false);
                            } finally {
                                if (sx != sy) painter.end();
                            }
                        }
                    }
                    return;
                }
                if (item.text != null) {
                    if (bounds != null) {
                        float pad = item.text.inset * factor;
                        float w = item.width * factor / 2 + (layer.decoration || layer.format.background > 0 ? pad : 0);
                        float h = half + (layer.format.background > 0 ? pad / 2 : layer.decoration ? factor : 0);
                        bounds.accept(new Bounds(layer, x, pivot, 0, w, h * layer.stretch, cos, sin));
                    }
                    item.text.draw(painter, pose, x, pivot - half, factor, frame.elapsed, image, layer.textureSpeed);
                    return;
                }
                for (Line line : item.lines) {
                    float dy = line.y * factor - half;
                    float length = (line.width + 12) * factor;
                    if (bounds != null) {
                        float hw = (layer.decoration ? length : line.width * factor) / 2;
                        float h = fontHeight * scale + (layer.decoration ? factor + 1 : 0);
                        bounds.accept(new Bounds(layer, x, pivot, (dy + h / 2) * layer.stretch,
                                hw, h / 2 * layer.stretch, cos, sin));
                    }
                    float y = pivot + dy;
                    painter.line(line.parts, x, y, scale, pose.alpha, frame.elapsed);
                    if (layer.decoration) {
                        painter.decoration(x - length / 2, y + fontHeight * scale + factor, length, pose.alpha);
                    }
                }
            } finally {
                if (transform) painter.end();
            }
        }
    }

    public static void draw(List<Frame> frames, int width, int height, float titleScale, float subtitleScale,
                            int fontHeight, Painter painter) {
        draw(frames, width, height, titleScale, subtitleScale, fontHeight, painter, null);
    }

    public static void draw(List<Frame> frames, int width, int height, float titleScale, float subtitleScale,
                            int fontHeight, Painter painter, Consumer<Bounds> bounds) {
        if (frames.isEmpty() || width <= 0 || height <= 0) return;
        // 仅含旧文字的工程不初始化图片资源，交叠及并行片段共用同一次提交的图集。
        boolean artwork = false;
        int images = 0;
        for (Frame frame : frames) {
            for (Row row : frame.rows) if (row.layer.art != null) {
                artwork = true;
                if (row.layer.source == Source.IMAGE) images += row.poses.size();
            }
        }
        if (artwork && painter.sprites() != null) painter.sprites().begin(images);
        Frame first = frames.get(0);
        if (first.gap < 0 || frames.size() == 1) {
            for (Frame frame : frames) {
                Block block = new Block(frame, width, height, titleScale, subtitleScale, fontHeight, painter, bounds != null);
                block.paint(painter, width / 2, height / 4, 1, bounds);
            }
            return;
        }

        // 并行模式按实测包围盒堆叠或分栏，过多时等比缩小，间距也受可用空间约束。
        List<Block> blocks = new ArrayList<>();
        float available = first.columns ? width : height * .75f;
        float gap = Math.min(first.gap, available / (2 * frames.size()));
        float extent = 0, cross = 1;
        for (Frame frame : frames) {
            Block block = new Block(frame, width, height, titleScale, subtitleScale, fontHeight, painter, true);
            block.measure();
            blocks.add(block);
            float w = block.halfWidth * 2, h = block.bottom - block.top;
            extent += first.columns ? w : h;
            cross = Math.max(cross, first.columns ? h : w);
        }
        float gaps = gap * (blocks.size() - 1);
        float fit = Math.min(1, Math.min((available - gaps) / Math.max(1, extent),
                (first.columns ? height * .75f : width) / cross));
        float cursor = first.columns ? (width - extent * fit - gaps) / 2 : height / 4;
        for (Block block : blocks) {
            float x = first.columns ? cursor + block.halfWidth * fit : width / 2;
            float y = (first.columns ? height / 4 : cursor) - block.top * fit;
            block.paint(painter, x, y, fit, bounds);
            cursor += (first.columns ? 2 * block.halfWidth : block.bottom - block.top) * fit + gap;
        }
    }
}
